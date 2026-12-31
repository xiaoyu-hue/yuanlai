package yuanlai.app.data.repository

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import yuanlai.app.core.common.DataResult
import yuanlai.app.core.common.YuanlaiError
import yuanlai.app.core.database.AccountCacheDao
import yuanlai.app.core.database.AccountCacheEntity
import yuanlai.app.core.database.LibraryDao
import yuanlai.app.core.model.ActivityItem
import yuanlai.app.core.model.AuthorInfo
import yuanlai.app.core.model.GitHubAccount
import yuanlai.app.core.model.GitHubNotification
import yuanlai.app.core.model.IssueComment
import yuanlai.app.core.model.IssueSummary
import yuanlai.app.core.model.RepoFullName
import yuanlai.app.core.model.RepoSummary
import yuanlai.app.core.network.AccessTokenHolder
import yuanlai.app.core.network.ApiOutcome
import yuanlai.app.core.network.CreateCommentDto
import yuanlai.app.core.network.EventDto
import yuanlai.app.core.network.GitHubApi
import yuanlai.app.core.network.RateLimitTracker
import yuanlai.app.core.network.mapTransportError
import yuanlai.app.core.network.toOutcome
import yuanlai.app.core.network.toUnitOutcome

/** 账号连接状态：界面单一数据源，失效时全部页面同步呈现，不保留假连接。 */
sealed interface AccountState {
    data object Disconnected : AccountState

    data class Connecting(
        val userCode: String,
        val verificationUri: String,
        val writeAccess: Boolean,
    ) : AccountState

    /**
     * 已连接。verified 为假表示令牌在本机但本次启动尚未向 GitHub 核实
     * （离线等），界面可明示；核实返回 401 时转 Expired。
     */
    data class Connected(
        val account: GitHubAccount,
        val verified: Boolean = true,
    ) : AccountState

    data class Expired(
        val login: String?,
    ) : AccountState
}

/**
 * 账号与同步数据层（W2-01 至 W2-05、W2-09）：
 * 设备授权登录、令牌续期与失效同步、Star 同步、关注动态、通知、议题。
 * 本机收藏与 GitHub Star 分开保存；取消 Star 不删本机记录，
 * 断开连接不清本机收藏笔记，只清凭据与账号缓存。
 */
class AccountRepository(
    private val api: GitHubApi,
    private val rateLimitTracker: RateLimitTracker,
    private val tokenStore: TokenStore,
    private val preferences: Phase2Preferences,
    private val tokenHolder: AccessTokenHolder,
    private val libraryDao: LibraryDao? = null,
    private val accountCacheDao: AccountCacheDao? = null,
    private val nowEpochMs: () -> Long = System::currentTimeMillis,
    private val delayMs: suspend (Long) -> Unit = { delay(it) },
    private val backgroundScope: CoroutineScope =
        CoroutineScope(SupervisorJob() + Dispatchers.IO),
) {
    private val _state = MutableStateFlow<AccountState>(AccountState.Disconnected)
    val state: StateFlow<AccountState> = _state.asStateFlow()

    @Volatile
    private var storedToken: StoredToken? = null

    /** 进入连接中之前的状态，授权失败或取消时恢复（升级授权不掉只读连接）。 */
    @Volatile
    private var stateBeforeConnecting: AccountState = AccountState.Disconnected

    init {
        tokenHolder.onUnauthorized = { onUnauthorized() }
    }

    val connectedAccount: GitHubAccount?
        get() = (_state.value as? AccountState.Connected)?.account

    fun hasWriteAccess(): Boolean = OAuthConfig.WRITE_SCOPE in (storedToken?.scopes ?: emptySet())

    /**
     * 启动恢复：读加密令牌，过期先续期，再向 GitHub 核实身份。
     * 无令牌为未连接；续期或核实确认失效转 Expired 并清令牌；
     * 仅网络失败时保留已连接（未核实），不误报失效。
     */
    suspend fun restore(): AccountState {
        val token = tokenStore.load()
        if (token == null) {
            _state.value = AccountState.Disconnected
            return _state.value
        }
        storedToken = token
        tokenHolder.token = token.accessToken
        if (token.isExpired(nowEpochMs())) {
            val refreshed = refreshToken()
            if (refreshed is DataResult.Failure) return _state.value
        }
        return when (val result = fetchCurrentAccount()) {
            is DataResult.Success -> {
                _state.value = AccountState.Connected(result.value)
                _state.value
            }
            is DataResult.Failure -> {
                if (result.error is YuanlaiError.Unauthorized) {
                    expire(token.login)
                } else if (token.login != null) {
                    _state.value =
                        AccountState.Connected(
                            account =
                                GitHubAccount(
                                    login = token.login,
                                    name = null,
                                    avatarUrl = null,
                                    htmlUrl = null,
                                    scopes = token.scopes,
                                ),
                            verified = false,
                        )
                } else {
                    _state.value = AccountState.Disconnected
                }
                _state.value
            }
        }
    }

    /**
     * 开始设备授权：申请设备码并进入连接中状态，界面展示用户码与验证地址。
     * writeAccess 为真时在只读基础上追加 public_repo（升级授权，W2-02）。
     */
    suspend fun beginLogin(writeAccess: Boolean = false): DataResult<DeviceAuthorization> {
        val clientId = preferences.config().githubClientId
        if (clientId.isBlank()) {
            return DataResult.Failure(YuanlaiError.NotConfigured("GitHub 登录"))
        }
        val outcome =
            try {
                api
                    .deviceCode(clientId, OAuthConfig.scopes(writeAccess))
                    .toOutcome(rateLimitTracker)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                return DataResult.Failure(mapTransportError(e))
            }
        return when (outcome) {
            is ApiOutcome.Success -> {
                val dto = outcome.body
                val deviceCode = dto.deviceCode
                val userCode = dto.userCode
                val uri = dto.verificationUri
                if (deviceCode.isNullOrBlank() ||
                    userCode.isNullOrBlank() ||
                    uri.isNullOrBlank()
                ) {
                    DataResult.Failure(YuanlaiError.BadData())
                } else {
                    val authorization =
                        DeviceAuthorization(
                            deviceCode = deviceCode,
                            userCode = userCode,
                            verificationUri = uri,
                            expiresAtEpochMs =
                                nowEpochMs() + dto.expiresInSeconds * 1000,
                            intervalSeconds = dto.interval.coerceAtLeast(1),
                            writeAccess = writeAccess,
                        )
                    if (_state.value !is AccountState.Connecting) {
                        stateBeforeConnecting = _state.value
                    }
                    _state.value =
                        AccountState.Connecting(userCode, uri, writeAccess)
                    DataResult.Success(authorization)
                }
            }
            ApiOutcome.NotModified -> DataResult.Failure(YuanlaiError.BadData())
            is ApiOutcome.Failure -> DataResult.Failure(outcome.error)
        }
    }

    /**
     * 轮询等待授权完成。成功后保存令牌、核实身份并转已连接；
     * 失败或取消时恢复进入连接中之前的状态（升级授权失败不掉只读连接）。
     */
    suspend fun awaitLogin(authorization: DeviceAuthorization): DataResult<GitHubAccount> {
        val previous = stateBeforeConnecting
        val clientId = preferences.config().githubClientId
        var intervalSeconds = authorization.intervalSeconds
        try {
            while (true) {
                delayMs(intervalSeconds * 1000)
                val outcome =
                    try {
                        api
                            .accessToken(
                                clientId = clientId,
                                deviceCode = authorization.deviceCode,
                                grantType = DEVICE_GRANT_TYPE,
                            ).toOutcome(rateLimitTracker)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        return failLogin(previous, mapTransportError(e))
                    }
                when (outcome) {
                    is ApiOutcome.Success -> {
                        val dto = outcome.body
                        val decision =
                            nextPollDecision(
                                error = dto.error,
                                hasAccessToken = !dto.accessToken.isNullOrBlank(),
                                intervalSeconds = intervalSeconds,
                                nowEpochMs = nowEpochMs(),
                                expiresAtEpochMs = authorization.expiresAtEpochMs,
                            )
                        when (decision) {
                            is PollDecision.Wait ->
                                intervalSeconds = decision.intervalSeconds
                            PollDecision.Authorized -> {
                                val now = nowEpochMs()
                                val token =
                                    StoredToken(
                                        accessToken = dto.accessToken.orEmpty(),
                                        refreshToken = dto.refreshToken,
                                        expiresAtEpochMs =
                                            dto.expiresInSeconds?.let {
                                                now + it * 1000
                                            },
                                        refreshExpiresAtEpochMs =
                                            dto.refreshTokenExpiresInSeconds?.let {
                                                now + it * 1000
                                            },
                                        scopes = parseScopes(dto.scope),
                                        login = storedToken?.login,
                                    )
                                storedToken = token
                                tokenHolder.token = token.accessToken
                                tokenStore.save(token)
                                return when (
                                    val account = fetchCurrentAccount()
                                ) {
                                    is DataResult.Success -> {
                                        persistLogin(account.value.login)
                                        _state.value =
                                            AccountState.Connected(account.value)
                                        account
                                    }
                                    is DataResult.Failure -> {
                                        // 令牌已拿到但身份核实失败：保留令牌，
                                        // 下次 restore 再核实，不误报登录失败。
                                        val fallback =
                                            GitHubAccount(
                                                login =
                                                    token.login.orEmpty(),
                                                name = null,
                                                avatarUrl = null,
                                                htmlUrl = null,
                                                scopes = token.scopes,
                                            )
                                        _state.value =
                                            AccountState.Connected(
                                                fallback,
                                                verified = false,
                                            )
                                        DataResult.Success(fallback)
                                    }
                                }
                            }
                            is PollDecision.Failed ->
                                return failLogin(
                                    previous,
                                    deviceFlowError(decision.reason),
                                )
                        }
                    }
                    ApiOutcome.NotModified ->
                        return failLogin(previous, YuanlaiError.BadData())
                    is ApiOutcome.Failure ->
                        return failLogin(previous, outcome.error)
                }
            }
        } catch (e: CancellationException) {
            _state.value = previous
            throw e
        }
    }

    /** 断开连接：清本机凭据与账号缓存；GitHub 侧授权撤销由界面给指引。 */
    suspend fun disconnect() {
        storedToken = null
        tokenHolder.token = null
        tokenStore.clear()
        accountCacheDao?.clearAll()
        _state.value = AccountState.Disconnected
    }

    /**
     * 令牌临近过期时用 refresh_token 续期。OAuth App 未开启过期时
     * 无 refresh_token，直接成功。续期被拒转 Expired 并清令牌。
     */
    suspend fun refreshIfNeeded(): DataResult<Unit> {
        val token = storedToken ?: return DataResult.Success(Unit)
        if (!token.isExpired(nowEpochMs())) return DataResult.Success(Unit)
        return refreshToken()
    }

    private suspend fun refreshToken(): DataResult<Unit> {
        val token = storedToken ?: return DataResult.Success(Unit)
        val refresh = token.refreshToken
        if (refresh.isNullOrBlank()) {
            expire(token.login)
            return DataResult.Failure(YuanlaiError.Unauthorized())
        }
        val clientId = preferences.config().githubClientId
        val outcome =
            try {
                api
                    .accessToken(
                        clientId = clientId,
                        grantType = REFRESH_GRANT_TYPE,
                        refreshToken = refresh,
                    ).toOutcome(rateLimitTracker)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                return DataResult.Failure(mapTransportError(e))
            }
        return when (outcome) {
            is ApiOutcome.Success -> {
                val dto = outcome.body
                if (dto.accessToken.isNullOrBlank()) {
                    expire(token.login)
                    DataResult.Failure(YuanlaiError.Unauthorized())
                } else {
                    val now = nowEpochMs()
                    val renewed =
                        token.copy(
                            accessToken = dto.accessToken.orEmpty(),
                            refreshToken = dto.refreshToken ?: token.refreshToken,
                            expiresAtEpochMs =
                                dto.expiresInSeconds?.let { now + it * 1000 },
                            refreshExpiresAtEpochMs =
                                dto.refreshTokenExpiresInSeconds?.let {
                                    now + it * 1000
                                } ?: token.refreshExpiresAtEpochMs,
                            scopes =
                                parseScopes(dto.scope).ifEmpty { token.scopes },
                        )
                    storedToken = renewed
                    tokenHolder.token = renewed.accessToken
                    tokenStore.save(renewed)
                    DataResult.Success(Unit)
                }
            }
            ApiOutcome.NotModified -> DataResult.Failure(YuanlaiError.BadData())
            is ApiOutcome.Failure -> {
                if (outcome.error is YuanlaiError.Unauthorized) {
                    expire(token.login)
                }
                DataResult.Failure(outcome.error)
            }
        }
    }

    /** 401 回调：同步清令牌并发出失效状态，全部界面一致。 */
    fun onUnauthorized() {
        val token = storedToken ?: return
        storedToken = null
        tokenHolder.token = null
        _state.value = AccountState.Expired(token.login)
        backgroundScope.launch {
            tokenStore.clear()
            accountCacheDao?.clearAll()
        }
    }

    private suspend fun expire(login: String?) {
        storedToken = null
        tokenHolder.token = null
        tokenStore.clear()
        accountCacheDao?.clearAll()
        _state.value = AccountState.Expired(login)
    }

    private fun failLogin(
        previous: AccountState,
        error: YuanlaiError,
    ): DataResult<GitHubAccount> {
        _state.value =
            if (previous is AccountState.Connecting) {
                AccountState.Disconnected
            } else {
                previous
            }
        return DataResult.Failure(error)
    }

    private fun deviceFlowError(reason: DeviceFlowFailure): YuanlaiError =
        when (reason) {
            DeviceFlowFailure.EXPIRED -> YuanlaiError.AuthorizationExpired()
            DeviceFlowFailure.DENIED -> YuanlaiError.AuthorizationDenied()
            DeviceFlowFailure.UNKNOWN -> YuanlaiError.Unknown()
        }

    private suspend fun persistLogin(login: String) {
        val token = storedToken ?: return
        if (token.login == login) return
        val updated = token.copy(login = login)
        storedToken = updated
        tokenStore.save(updated)
    }

    private suspend fun fetchCurrentAccount(): DataResult<GitHubAccount> {
        refreshIfNeeded().let {
            if (it is DataResult.Failure) return it
        }
        val outcome =
            try {
                api.currentUser().toOutcome(rateLimitTracker)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                return DataResult.Failure(mapTransportError(e))
            }
        return when (outcome) {
            is ApiOutcome.Success ->
                DataResult.Success(
                    GitHubAccount(
                        login = outcome.body.login,
                        name = outcome.body.name,
                        avatarUrl = outcome.body.avatarUrl,
                        htmlUrl = outcome.body.htmlUrl,
                        scopes = storedToken?.scopes ?: emptySet(),
                    ),
                )
            ApiOutcome.NotModified -> DataResult.Failure(YuanlaiError.BadData())
            is ApiOutcome.Failure -> DataResult.Failure(outcome.error)
        }
    }

    // ---------- Star 同步（W2-03） ----------

    /** 拉取全部 Star（分页，上限 1000 个防失控），并缓存全名列表。 */
    suspend fun starredRepos(): DataResult<List<RepoSummary>> {
        val login =
            connectedAccount?.login
                ?: return DataResult.Failure(YuanlaiError.Unauthorized())
        val summaries = mutableListOf<RepoSummary>()
        var page = 1
        while (page <= MAX_STAR_PAGES) {
            val outcome =
                try {
                    api
                        .starred(perPage = PAGE_SIZE, page = page)
                        .toOutcome(rateLimitTracker)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    return DataResult.Failure(mapTransportError(e))
                }
            when (outcome) {
                is ApiOutcome.Success -> {
                    val now = nowEpochMs()
                    summaries +=
                        outcome.body.mapNotNull { dto ->
                            runCatching {
                                dto.toEntity(null, now).toDetail().summary
                            }.getOrNull()
                        }
                    if (outcome.body.size < PAGE_SIZE) break
                    page++
                }
                ApiOutcome.NotModified ->
                    return DataResult.Failure(YuanlaiError.BadData())
                is ApiOutcome.Failure -> return DataResult.Failure(outcome.error)
            }
        }
        writeCache(
            starredCacheKey(login),
            accountJson.encodeToString(
                summaries.map { it.fullName.value },
            ),
        )
        return DataResult.Success(summaries)
    }

    /** 差异预览：Star 列表与本机收藏对比，不改动任何一侧。 */
    suspend fun starSyncPreview(): DataResult<StarSyncPreview> =
        when (val starred = starredRepos()) {
            is DataResult.Success -> {
                val local =
                    libraryDao?.allFavorites()?.mapNotNull {
                        RepoFullName.parseOrNull(it.fullName)
                    } ?: emptyList()
                DataResult.Success(
                    computeStarSyncPreview(
                        local,
                        starred.value.map { it.fullName },
                    ),
                )
            }
            is DataResult.Failure -> starred
        }

    /** 单个仓库是否已 Star（详情页状态）：204 为已 Star，404 为未 Star。 */
    suspend fun isStarred(fullName: RepoFullName): DataResult<Boolean> {
        if (connectedAccount == null) {
            return DataResult.Failure(YuanlaiError.Unauthorized())
        }
        val response =
            try {
                api.checkStarred(fullName.owner, fullName.name)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                return DataResult.Failure(mapTransportError(e))
            }
        return when {
            response.code() == 204 -> DataResult.Success(true)
            response.code() == 404 -> DataResult.Success(false)
            else ->
                when (val outcome = response.toUnitOutcome(rateLimitTracker)) {
                    is ApiOutcome.Success -> DataResult.Success(true)
                    ApiOutcome.NotModified ->
                        DataResult.Failure(YuanlaiError.BadData())
                    is ApiOutcome.Failure -> DataResult.Failure(outcome.error)
                }
        }
    }

    /**
     * 加 Star 或取消 Star（写入操作，需 public_repo）。
     * 只动 GitHub 侧；本机收藏由界面另行决定，取消 Star 不删本机。
     */
    suspend fun setStarred(
        fullName: RepoFullName,
        starred: Boolean,
    ): DataResult<Unit> {
        if (!hasWriteAccess()) {
            return DataResult.Failure(YuanlaiError.WritePermissionRequired())
        }
        val outcome =
            try {
                val response =
                    if (starred) {
                        api.star(fullName.owner, fullName.name)
                    } else {
                        api.unstar(fullName.owner, fullName.name)
                    }
                response.toUnitOutcome(rateLimitTracker)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                return DataResult.Failure(mapTransportError(e))
            }
        return when (outcome) {
            is ApiOutcome.Success -> {
                connectedAccount?.login?.let {
                    accountCacheDao?.delete(starredCacheKey(it))
                }
                DataResult.Success(Unit)
            }
            ApiOutcome.NotModified -> DataResult.Failure(YuanlaiError.BadData())
            is ApiOutcome.Failure -> DataResult.Failure(outcome.error)
        }
    }

    // ---------- 关注动态（W2-04） ----------

    suspend fun following(): DataResult<List<AuthorInfo>> {
        val authors = mutableListOf<AuthorInfo>()
        var page = 1
        while (page <= MAX_FOLLOWING_PAGES) {
            val outcome =
                try {
                    api
                        .following(perPage = PAGE_SIZE, page = page)
                        .toOutcome(rateLimitTracker)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    return DataResult.Failure(mapTransportError(e))
                }
            when (outcome) {
                is ApiOutcome.Success -> {
                    authors +=
                        outcome.body.map { dto ->
                            AuthorInfo(
                                login = dto.login,
                                name = dto.name,
                                avatarUrl = dto.avatarUrl,
                                bio = dto.bio,
                                publicRepoCount = dto.publicRepos,
                                followerCount = dto.followers,
                                htmlUrl = dto.htmlUrl,
                            )
                        }
                    if (outcome.body.size < PAGE_SIZE) break
                    page++
                }
                ApiOutcome.NotModified ->
                    return DataResult.Failure(YuanlaiError.BadData())
                is ApiOutcome.Failure -> return DataResult.Failure(outcome.error)
            }
        }
        return DataResult.Success(authors)
    }

    /** 关注动态：网络失败时回退缓存旧数据，不展示空白。 */
    suspend fun activity(page: Int = 1): DataResult<List<ActivityItem>> {
        val login =
            connectedAccount?.login
                ?: return DataResult.Failure(YuanlaiError.Unauthorized())
        val cacheKey = "activity:$login"
        val outcome =
            try {
                api
                    .receivedEvents(login, perPage = 30, page = page)
                    .toOutcome(rateLimitTracker)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                return cachedActivity(cacheKey)
                    ?: DataResult.Failure(mapTransportError(e))
            }
        return when (outcome) {
            is ApiOutcome.Success -> {
                val items = outcome.body.map { it.toActivityItem() }
                if (page == 1) {
                    writeCache(
                        cacheKey,
                        accountJson.encodeToString(
                            items.map { it.toRecord() },
                        ),
                    )
                }
                DataResult.Success(items)
            }
            ApiOutcome.NotModified ->
                cachedActivity(cacheKey)
                    ?: DataResult.Failure(YuanlaiError.BadData())
            is ApiOutcome.Failure ->
                cachedActivity(cacheKey) ?: DataResult.Failure(outcome.error)
        }
    }

    private suspend fun cachedActivity(cacheKey: String): DataResult<List<ActivityItem>>? {
        val payload = accountCacheDao?.entry(cacheKey)?.payloadJson ?: return null
        val items =
            runCatching {
                accountJson
                    .decodeFromString<List<ActivityRecord>>(payload)
                    .map { it.toItem() }
            }.getOrNull() ?: return null
        return DataResult.Success(items)
    }

    // ---------- 通知（W2-09） ----------

    /** 通知列表：默认只看未读；网络失败回退缓存。 */
    suspend fun notifications(includeRead: Boolean = false): DataResult<List<GitHubNotification>> {
        val login =
            connectedAccount?.login
                ?: return DataResult.Failure(YuanlaiError.Unauthorized())
        val cacheKey = "notifications:$login"
        val outcome =
            try {
                api
                    .notifications(all = includeRead, perPage = 50)
                    .toOutcome(rateLimitTracker)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                return cachedNotifications(cacheKey)
                    ?: DataResult.Failure(mapTransportError(e))
            }
        return when (outcome) {
            is ApiOutcome.Success -> {
                val items =
                    outcome.body.map { dto ->
                        GitHubNotification(
                            id = dto.id,
                            reason = dto.reason,
                            isUnread = dto.unread,
                            subjectTitle = dto.subject.title,
                            subjectType = dto.subject.type,
                            repoFullName =
                                dto.repository?.fullName?.let {
                                    RepoFullName.parseOrNull(it)
                                },
                            updatedAtEpochMs = parseInstantOrNull(dto.updatedAt),
                        )
                    }
                if (!includeRead) {
                    writeCache(
                        cacheKey,
                        accountJson.encodeToString(
                            items.map { it.toRecord() },
                        ),
                    )
                }
                DataResult.Success(items)
            }
            ApiOutcome.NotModified ->
                cachedNotifications(cacheKey)
                    ?: DataResult.Failure(YuanlaiError.BadData())
            is ApiOutcome.Failure ->
                cachedNotifications(cacheKey)
                    ?: DataResult.Failure(outcome.error)
        }
    }

    suspend fun markNotificationRead(id: String): DataResult<Unit> {
        val outcome =
            try {
                api.markNotificationRead(id).toUnitOutcome(rateLimitTracker)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                return DataResult.Failure(mapTransportError(e))
            }
        return when (outcome) {
            is ApiOutcome.Success -> DataResult.Success(Unit)
            ApiOutcome.NotModified -> DataResult.Failure(YuanlaiError.BadData())
            is ApiOutcome.Failure -> DataResult.Failure(outcome.error)
        }
    }

    private suspend fun cachedNotifications(cacheKey: String): DataResult<List<GitHubNotification>>? {
        val payload = accountCacheDao?.entry(cacheKey)?.payloadJson ?: return null
        val items =
            runCatching {
                accountJson
                    .decodeFromString<List<NotificationRecord>>(payload)
                    .map { it.toNotification() }
            }.getOrNull() ?: return null
        return DataResult.Success(items)
    }

    // ---------- 议题讨论（W2-05） ----------

    suspend fun issues(
        fullName: RepoFullName,
        state: String = "open",
        page: Int = 1,
    ): DataResult<List<IssueSummary>> {
        val outcome =
            try {
                api
                    .issues(fullName.owner, fullName.name, state, 30, page)
                    .toOutcome(rateLimitTracker)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                return DataResult.Failure(mapTransportError(e))
            }
        return when (outcome) {
            is ApiOutcome.Success ->
                DataResult.Success(
                    outcome.body.map { dto ->
                        IssueSummary(
                            number = dto.number,
                            title = dto.title,
                            state = dto.state,
                            authorLogin = dto.user?.login.orEmpty(),
                            commentCount = dto.comments,
                            labels = dto.labels.map { it.name },
                            isPullRequest = dto.pullRequest != null,
                            createdAtEpochMs =
                                parseInstantOrNull(dto.createdAt),
                            updatedAtEpochMs =
                                parseInstantOrNull(dto.updatedAt),
                            htmlUrl = dto.htmlUrl,
                        )
                    },
                )
            ApiOutcome.NotModified -> DataResult.Failure(YuanlaiError.BadData())
            is ApiOutcome.Failure -> DataResult.Failure(outcome.error)
        }
    }

    suspend fun issueComments(
        fullName: RepoFullName,
        number: Int,
        page: Int = 1,
    ): DataResult<List<IssueComment>> {
        val outcome =
            try {
                api
                    .issueComments(fullName.owner, fullName.name, number, 50, page)
                    .toOutcome(rateLimitTracker)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                return DataResult.Failure(mapTransportError(e))
            }
        return when (outcome) {
            is ApiOutcome.Success ->
                DataResult.Success(outcome.body.map { it.toComment() })
            ApiOutcome.NotModified -> DataResult.Failure(YuanlaiError.BadData())
            is ApiOutcome.Failure -> DataResult.Failure(outcome.error)
        }
    }

    /**
     * 回复议题（写入操作，需 public_repo）。失败返回明确错误，
     * 草稿由界面层保留，不在此丢弃。
     */
    suspend fun replyIssue(
        fullName: RepoFullName,
        number: Int,
        body: String,
    ): DataResult<IssueComment> {
        val trimmed = body.trim()
        if (trimmed.isEmpty()) {
            return DataResult.Failure(
                YuanlaiError.InvalidInput("回复内容不能为空。"),
            )
        }
        if (!hasWriteAccess()) {
            return DataResult.Failure(YuanlaiError.WritePermissionRequired())
        }
        val outcome =
            try {
                api
                    .createIssueComment(
                        fullName.owner,
                        fullName.name,
                        number,
                        CreateCommentDto(trimmed),
                    ).toOutcome(rateLimitTracker)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                return DataResult.Failure(mapTransportError(e))
            }
        return when (outcome) {
            is ApiOutcome.Success ->
                DataResult.Success(outcome.body.toComment())
            ApiOutcome.NotModified -> DataResult.Failure(YuanlaiError.BadData())
            is ApiOutcome.Failure -> DataResult.Failure(outcome.error)
        }
    }

    private suspend fun writeCache(
        key: String,
        payloadJson: String,
    ) {
        val now = nowEpochMs()
        accountCacheDao?.upsert(
            AccountCacheEntity(
                cacheKey = key,
                payloadJson = payloadJson,
                fetchedAtEpochMs = now,
                createdAtEpochMs = now,
                updatedAtEpochMs = now,
            ),
        )
    }

    private fun starredCacheKey(login: String): String = "starred:$login"

    companion object {
        const val DEVICE_GRANT_TYPE =
            "urn:ietf:params:oauth:grant-type:device_code"
        const val REFRESH_GRANT_TYPE = "refresh_token"
        const val PAGE_SIZE = 100
        const val MAX_STAR_PAGES = 10
        const val MAX_FOLLOWING_PAGES = 5
    }
}

private val accountJson =
    Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
    }

@Serializable
private data class ActivityRecord(
    val id: String,
    val actorLogin: String,
    val actorAvatarUrl: String? = null,
    val type: String,
    val repoFullName: String? = null,
    val summary: String,
    val createdAtEpochMs: Long? = null,
)

private fun ActivityItem.toRecord(): ActivityRecord =
    ActivityRecord(
        id = id,
        actorLogin = actorLogin,
        actorAvatarUrl = actorAvatarUrl,
        type = type,
        repoFullName = repoFullName?.value,
        summary = summary,
        createdAtEpochMs = createdAtEpochMs,
    )

private fun ActivityRecord.toItem(): ActivityItem =
    ActivityItem(
        id = id,
        actorLogin = actorLogin,
        actorAvatarUrl = actorAvatarUrl,
        type = type,
        repoFullName = repoFullName?.let { RepoFullName.parseOrNull(it) },
        summary = summary,
        createdAtEpochMs = createdAtEpochMs,
    )

@Serializable
private data class NotificationRecord(
    val id: String,
    val reason: String,
    val isUnread: Boolean,
    val subjectTitle: String,
    val subjectType: String,
    val repoFullName: String? = null,
    val updatedAtEpochMs: Long? = null,
)

private fun GitHubNotification.toRecord(): NotificationRecord =
    NotificationRecord(
        id = id,
        reason = reason,
        isUnread = isUnread,
        subjectTitle = subjectTitle,
        subjectType = subjectType,
        repoFullName = repoFullName?.value,
        updatedAtEpochMs = updatedAtEpochMs,
    )

private fun NotificationRecord.toNotification(): GitHubNotification =
    GitHubNotification(
        id = id,
        reason = reason,
        isUnread = isUnread,
        subjectTitle = subjectTitle,
        subjectType = subjectType,
        repoFullName = repoFullName?.let { RepoFullName.parseOrNull(it) },
        updatedAtEpochMs = updatedAtEpochMs,
    )

private fun yuanlai.app.core.network.IssueCommentDto.toComment(): IssueComment =
    IssueComment(
        id = id,
        authorLogin = user?.login.orEmpty(),
        authorAvatarUrl = user?.avatarUrl,
        body = body.orEmpty(),
        createdAtEpochMs = parseInstantOrNull(createdAt),
        htmlUrl = htmlUrl,
    )

/** received_events 归一化：只保留大白话摘要，不穿透原始载荷。 */
internal fun EventDto.toActivityItem(): ActivityItem {
    val actor = actor?.login.orEmpty()
    val repoName = repo?.name
    val summary =
        when (type) {
            "WatchEvent" -> "$actor 给 $repoName 加了 Star"
            "ForkEvent" -> "$actor 复刻了 $repoName"
            "ReleaseEvent" ->
                "$actor 在 $repoName 发布了 ${payload?.release?.tagName ?: "新版本"}"
            "PushEvent" -> "$actor 向 $repoName 推送了更新"
            "CreateEvent" ->
                "$actor 在 $repoName 创建了 ${payload?.ref ?: payload?.refType ?: "新内容"}"
            "IssuesEvent" ->
                "$actor 在 $repoName ${issueActionText(payload?.action)}议题" +
                    (payload?.issue?.title?.let { "「$it」" } ?: "")
            "IssueCommentEvent" -> "$actor 评论了 $repoName 的议题"
            "PullRequestEvent" -> "$actor 在 $repoName 提交了拉取请求"
            "PublicEvent" -> "$actor 公开了 $repoName"
            "MemberEvent" -> "$actor 成为 $repoName 的协作者"
            else -> "$actor 在 $repoName 有新动态"
        }
    return ActivityItem(
        id = id,
        actorLogin = actor,
        actorAvatarUrl = actorAvatarUrl(),
        type = type,
        repoFullName = repoName?.let { RepoFullName.parseOrNull(it) },
        summary = summary,
        createdAtEpochMs = parseInstantOrNull(createdAt),
    )
}

private fun EventDto.actorAvatarUrl(): String? = actor?.avatarUrl

private fun issueActionText(action: String?): String =
    when (action) {
        "opened" -> "新建了"
        "closed" -> "关闭了"
        "reopened" -> "重新打开了"
        else -> "更新了"
    }
