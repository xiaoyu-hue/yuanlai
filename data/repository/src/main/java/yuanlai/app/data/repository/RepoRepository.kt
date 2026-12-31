package yuanlai.app.data.repository

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import yuanlai.app.core.common.DataResult
import yuanlai.app.core.common.YuanlaiError
import yuanlai.app.core.database.CacheDao
import yuanlai.app.core.database.ExtraDao
import yuanlai.app.core.database.ReadmeCacheEntity
import yuanlai.app.core.database.ReleaseCacheEntity
import yuanlai.app.core.database.RepoCacheEntity
import yuanlai.app.core.database.SearchCacheEntity
import yuanlai.app.core.database.SourceCacheEntity
import yuanlai.app.core.model.AuthorInfo
import yuanlai.app.core.model.ReleaseAsset
import yuanlai.app.core.model.ReleaseInfo
import yuanlai.app.core.model.RepoDetail
import yuanlai.app.core.model.RepoFullName
import yuanlai.app.core.model.RepoSummary
import yuanlai.app.core.model.SourceEntry
import yuanlai.app.core.network.ApiOutcome
import yuanlai.app.core.network.GitHubApi
import yuanlai.app.core.network.RateLimitTracker
import yuanlai.app.core.network.RepoDto
import yuanlai.app.core.network.mapTransportError
import yuanlai.app.core.network.toOutcome
import java.time.Instant
import java.util.Base64

/**
 * 仓库详情、搜索、README 的缓存优先读取。
 * 请求预算：冷启动零请求由快照承担；详情缓存命中零请求，
 * 未命中单请求；搜索相同条件命中缓存零请求。
 * 过期重验受限额余量门槛约束（P-02 修正口径）。
 */
class RepoRepository(
    private val api: GitHubApi,
    private val cacheDao: CacheDao,
    private val rateLimitTracker: RateLimitTracker,
    private val extraDao: ExtraDao? = null,
    private val nowEpochMs: () -> Long = System::currentTimeMillis,
) {
    /** 本地缓存中的摘要（收藏页、历史页离线呈现）。 */
    suspend fun cachedSummaries(fullNames: List<String>): Map<String, RepoSummary> {
        if (fullNames.isEmpty()) return emptyMap()
        return cacheDao
            .repos(fullNames)
            .associate { it.fullName to it.toDetail().summary }
    }

    /** 源码目录：缓存优先，目录条目以制表符分隔行存储。 */
    suspend fun contents(
        fullName: RepoFullName,
        path: String,
        ref: String = "",
    ): DataResult<List<SourceEntry>> {
        val cached = cacheDao.source(fullName.value, ref, path)
        val decision =
            decideCache(
                hasCache = cached != null && cached.type == "dir",
                fetchedAtEpochMs = cached?.fetchedAtEpochMs,
                ttlMs = CachePolicy.SOURCE_TTL_MS,
                nowEpochMs = nowEpochMs(),
                canRevalidate = rateLimitTracker.canRevalidate(),
            )
        if (decision == CacheDecision.USE_CACHE ||
            decision == CacheDecision.USE_STALE_CACHE
        ) {
            return DataResult.Success(decodeSourceEntries(cached!!.content))
        }
        val outcome =
            try {
                api
                    .contents(
                        fullName.owner,
                        fullName.name,
                        path,
                        ref.ifBlank { null },
                        cached?.etag,
                    ).toOutcome(rateLimitTracker)
            } catch (e: Exception) {
                return if (cached != null && cached.type == "dir") {
                    DataResult.Success(decodeSourceEntries(cached.content))
                } else {
                    DataResult.Failure(mapTransportError(e))
                }
            }
        return when (outcome) {
            is ApiOutcome.Success -> {
                val entries =
                    outcome.body
                        .map {
                            SourceEntry(it.name, it.path, it.type == "dir", it.size)
                        }.sortedWith(
                            compareByDescending<SourceEntry> { it.isDirectory }
                                .thenBy { it.name.lowercase() },
                        )
                val now = nowEpochMs()
                cacheDao.upsertSource(
                    SourceCacheEntity(
                        fullName = fullName.value,
                        ref = ref,
                        path = path,
                        type = "dir",
                        content = encodeSourceEntries(entries),
                        fetchedAtEpochMs = now,
                        etag = outcome.etag,
                        createdAtEpochMs = now,
                        updatedAtEpochMs = now,
                    ),
                )
                DataResult.Success(entries)
            }
            ApiOutcome.NotModified ->
                if (cached != null && cached.type == "dir") {
                    DataResult.Success(decodeSourceEntries(cached.content))
                } else {
                    DataResult.Failure(YuanlaiError.BadData())
                }
            is ApiOutcome.Failure ->
                if (cached != null && cached.type == "dir") {
                    DataResult.Success(decodeSourceEntries(cached.content))
                } else {
                    DataResult.Failure(outcome.error)
                }
        }
    }

    /** 源码文件原文：超过 512 KiB 拒绝渲染，界面给降级入口。 */
    suspend fun fileContent(
        fullName: RepoFullName,
        path: String,
        ref: String = "",
    ): DataResult<String> {
        val cached = cacheDao.source(fullName.value, ref, path)
        val decision =
            decideCache(
                hasCache = cached != null && cached.type == "file",
                fetchedAtEpochMs = cached?.fetchedAtEpochMs,
                ttlMs = CachePolicy.SOURCE_TTL_MS,
                nowEpochMs = nowEpochMs(),
                canRevalidate = rateLimitTracker.canRevalidate(),
            )
        if (decision == CacheDecision.USE_CACHE ||
            decision == CacheDecision.USE_STALE_CACHE
        ) {
            return DataResult.Success(cached!!.content)
        }
        val outcome =
            try {
                api
                    .fileContent(
                        fullName.owner,
                        fullName.name,
                        path,
                        ref.ifBlank { null },
                        cached?.etag,
                    ).toOutcome(rateLimitTracker)
            } catch (e: Exception) {
                return if (cached != null && cached.type == "file") {
                    DataResult.Success(cached.content)
                } else {
                    DataResult.Failure(mapTransportError(e))
                }
            }
        return when (outcome) {
            is ApiOutcome.Success -> {
                if (outcome.body.size > MAX_SOURCE_BYTES) {
                    return DataResult.Failure(YuanlaiError.BadData())
                }
                val text =
                    decodeContent(outcome.body.content)
                        ?: return DataResult.Failure(YuanlaiError.BadData())
                val now = nowEpochMs()
                cacheDao.upsertSource(
                    SourceCacheEntity(
                        fullName = fullName.value,
                        ref = ref,
                        path = path,
                        type = "file",
                        content = text,
                        fetchedAtEpochMs = now,
                        etag = outcome.etag,
                        createdAtEpochMs = now,
                        updatedAtEpochMs = now,
                    ),
                )
                DataResult.Success(text)
            }
            ApiOutcome.NotModified ->
                if (cached != null && cached.type == "file") {
                    DataResult.Success(cached.content)
                } else {
                    DataResult.Failure(YuanlaiError.BadData())
                }
            is ApiOutcome.Failure ->
                if (cached != null && cached.type == "file") {
                    DataResult.Success(cached.content)
                } else {
                    DataResult.Failure(outcome.error)
                }
        }
    }

    /** 发布版本列表：缓存优先，离线可看旧版本。 */
    suspend fun releases(fullName: RepoFullName): DataResult<List<ReleaseInfo>> {
        val cached = extraDao?.releases(fullName.value)
        val decision =
            decideCache(
                hasCache = cached != null,
                fetchedAtEpochMs = cached?.fetchedAtEpochMs,
                ttlMs = CachePolicy.REPO_TTL_MS,
                nowEpochMs = nowEpochMs(),
                canRevalidate = rateLimitTracker.canRevalidate(),
            )
        if (decision == CacheDecision.USE_CACHE ||
            decision == CacheDecision.USE_STALE_CACHE
        ) {
            return DataResult.Success(decodeReleases(cached!!.releasesJson))
        }
        val outcome =
            try {
                api
                    .releases(fullName.owner, fullName.name)
                    .toOutcome(rateLimitTracker)
            } catch (e: Exception) {
                return if (cached != null) {
                    DataResult.Success(decodeReleases(cached.releasesJson))
                } else {
                    DataResult.Failure(mapTransportError(e))
                }
            }
        return when (outcome) {
            is ApiOutcome.Success -> {
                val releases =
                    outcome.body.map { dto ->
                        ReleaseInfo(
                            tagName = dto.tagName,
                            name = dto.name,
                            body = dto.body,
                            publishedAtEpochMs = parseInstantOrNull(dto.publishedAt),
                            htmlUrl = dto.htmlUrl,
                            isPrerelease = dto.prerelease,
                            assetNames = dto.assets.map { it.name },
                            assets =
                                dto.assets.map { asset ->
                                    ReleaseAsset(
                                        name = asset.name,
                                        sizeBytes = asset.size,
                                        downloadUrl = asset.downloadUrl,
                                        digest = asset.digest,
                                    )
                                },
                        )
                    }
                val now = nowEpochMs()
                extraDao?.upsertReleases(
                    ReleaseCacheEntity(
                        fullName = fullName.value,
                        releasesJson = encodeReleases(releases),
                        fetchedAtEpochMs = now,
                        createdAtEpochMs = now,
                        updatedAtEpochMs = now,
                    ),
                )
                DataResult.Success(releases)
            }
            ApiOutcome.NotModified ->
                if (cached != null) {
                    DataResult.Success(decodeReleases(cached.releasesJson))
                } else {
                    DataResult.Failure(YuanlaiError.BadData())
                }
            is ApiOutcome.Failure ->
                if (cached != null) {
                    DataResult.Success(decodeReleases(cached.releasesJson))
                } else {
                    DataResult.Failure(outcome.error)
                }
        }
    }

    /** 作者信息：单请求，无缓存表，失败由界面降级为仅显示登录名。 */
    suspend fun author(login: String): DataResult<AuthorInfo> {
        val outcome =
            try {
                api.user(login).toOutcome(rateLimitTracker)
            } catch (e: Exception) {
                return DataResult.Failure(mapTransportError(e))
            }
        return when (outcome) {
            is ApiOutcome.Success ->
                DataResult.Success(
                    AuthorInfo(
                        login = outcome.body.login,
                        name = outcome.body.name,
                        avatarUrl = outcome.body.avatarUrl,
                        bio = outcome.body.bio,
                        publicRepoCount = outcome.body.publicRepos,
                        followerCount = outcome.body.followers,
                        htmlUrl = outcome.body.htmlUrl,
                    ),
                )
            ApiOutcome.NotModified -> DataResult.Failure(YuanlaiError.BadData())
            is ApiOutcome.Failure -> DataResult.Failure(outcome.error)
        }
    }

    /** 作者项目列表，结果写入仓库缓存供详情复用。 */
    suspend fun authorRepos(login: String): DataResult<List<RepoSummary>> {
        val outcome =
            try {
                api.userRepos(login).toOutcome(rateLimitTracker)
            } catch (e: Exception) {
                return DataResult.Failure(mapTransportError(e))
            }
        return when (outcome) {
            is ApiOutcome.Success -> {
                val now = nowEpochMs()
                val entities = outcome.body.map { it.toEntity(null, now) }
                entities.forEach { cacheDao.upsertRepo(it) }
                DataResult.Success(
                    entities
                        .map { it.toDetail().summary }
                        .sortedByDescending { it.starCount },
                )
            }
            ApiOutcome.NotModified -> DataResult.Failure(YuanlaiError.BadData())
            is ApiOutcome.Failure -> DataResult.Failure(outcome.error)
        }
    }

    suspend fun repoDetail(
        fullName: RepoFullName,
        forceRefresh: Boolean = false,
    ): DataResult<RepoDetail> {
        val cached = cacheDao.repo(fullName.value)
        val decision =
            if (forceRefresh) {
                CacheDecision.REVALIDATE
            } else {
                decideCache(
                    hasCache = cached != null,
                    fetchedAtEpochMs = cached?.fetchedAtEpochMs,
                    ttlMs = CachePolicy.REPO_TTL_MS,
                    nowEpochMs = nowEpochMs(),
                    canRevalidate = rateLimitTracker.canRevalidate(),
                )
            }
        when (decision) {
            CacheDecision.USE_CACHE, CacheDecision.USE_STALE_CACHE ->
                return DataResult.Success(cached!!.toDetail())
            CacheDecision.FETCH, CacheDecision.REVALIDATE -> Unit
        }
        val outcome =
            try {
                api
                    .repo(fullName.owner, fullName.name, cached?.etag)
                    .toOutcome(rateLimitTracker)
            } catch (e: Exception) {
                return cachedFallback(cached, mapTransportError(e))
            }
        return when (outcome) {
            is ApiOutcome.Success -> {
                val entity = outcome.body.toEntity(outcome.etag, nowEpochMs())
                cacheDao.upsertRepo(entity)
                DataResult.Success(entity.toDetail())
            }
            ApiOutcome.NotModified -> {
                if (cached == null) {
                    DataResult.Failure(YuanlaiError.BadData())
                } else {
                    cacheDao.touchRepo(fullName.value, nowEpochMs())
                    DataResult.Success(cached.toDetail())
                }
            }
            is ApiOutcome.Failure -> cachedFallback(cached, outcome.error)
        }
    }

    suspend fun search(
        query: String,
        sort: String? = null,
    ): DataResult<List<RepoSummary>> {
        val queryKey = "q=$query|sort=${sort.orEmpty()}"
        val cached = cacheDao.search(queryKey)
        val decision =
            decideCache(
                hasCache = cached != null,
                fetchedAtEpochMs = cached?.fetchedAtEpochMs,
                ttlMs = CachePolicy.SEARCH_TTL_MS,
                nowEpochMs = nowEpochMs(),
                canRevalidate = rateLimitTracker.canRevalidate(),
            )
        if (decision == CacheDecision.USE_CACHE ||
            decision == CacheDecision.USE_STALE_CACHE
        ) {
            val names = cached!!.fullNamesJoined.split("\n").filter { it.isNotBlank() }
            val rows = cacheDao.repos(names).associateBy { it.fullName }
            return DataResult.Success(
                names.mapNotNull { rows[it]?.toDetail()?.summary },
            )
        }
        val outcome =
            try {
                api.searchRepos(query = query, sort = sort).toOutcome(rateLimitTracker)
            } catch (e: Exception) {
                return DataResult.Failure(mapTransportError(e))
            }
        return when (outcome) {
            is ApiOutcome.Success -> {
                val now = nowEpochMs()
                val entities = outcome.body.items.map { it.toEntity(null, now) }
                entities.forEach { cacheDao.upsertRepo(it) }
                cacheDao.upsertSearch(
                    SearchCacheEntity(
                        queryKey = queryKey,
                        fullNamesJoined = entities.joinToString("\n") { it.fullName },
                        totalCount = outcome.body.totalCount,
                        fetchedAtEpochMs = now,
                        createdAtEpochMs = now,
                        updatedAtEpochMs = now,
                    ),
                )
                DataResult.Success(entities.map { it.toDetail().summary })
            }
            ApiOutcome.NotModified -> DataResult.Failure(YuanlaiError.BadData())
            is ApiOutcome.Failure -> DataResult.Failure(outcome.error)
        }
    }

    suspend fun readme(
        fullName: RepoFullName,
        ref: String = "",
    ): DataResult<String> {
        val cached = cacheDao.readme(fullName.value, ref)
        val decision =
            decideCache(
                hasCache = cached != null,
                fetchedAtEpochMs = cached?.fetchedAtEpochMs,
                ttlMs = CachePolicy.README_TTL_MS,
                nowEpochMs = nowEpochMs(),
                canRevalidate = rateLimitTracker.canRevalidate(),
            )
        if (decision == CacheDecision.USE_CACHE ||
            decision == CacheDecision.USE_STALE_CACHE
        ) {
            return DataResult.Success(cached!!.markdown)
        }
        val outcome =
            try {
                api
                    .readme(
                        fullName.owner,
                        fullName.name,
                        ref.ifBlank { null },
                        cached?.etag,
                    ).toOutcome(rateLimitTracker)
            } catch (e: Exception) {
                return if (cached != null) {
                    DataResult.Success(cached.markdown)
                } else {
                    DataResult.Failure(mapTransportError(e))
                }
            }
        return when (outcome) {
            is ApiOutcome.Success -> {
                val markdown =
                    decodeContent(outcome.body.content)
                        ?: return DataResult.Failure(YuanlaiError.BadData())
                val now = nowEpochMs()
                cacheDao.upsertReadme(
                    ReadmeCacheEntity(
                        fullName = fullName.value,
                        ref = ref,
                        markdown = markdown,
                        fetchedAtEpochMs = now,
                        etag = outcome.etag,
                        createdAtEpochMs = now,
                        updatedAtEpochMs = now,
                    ),
                )
                DataResult.Success(markdown)
            }
            ApiOutcome.NotModified -> {
                if (cached == null) {
                    DataResult.Failure(YuanlaiError.BadData())
                } else {
                    cacheDao.touchReadme(fullName.value, ref, nowEpochMs())
                    DataResult.Success(cached.markdown)
                }
            }
            is ApiOutcome.Failure ->
                if (cached != null) {
                    DataResult.Success(cached.markdown)
                } else {
                    DataResult.Failure(outcome.error)
                }
        }
    }

    private fun cachedFallback(
        cached: RepoCacheEntity?,
        error: YuanlaiError,
    ): DataResult<RepoDetail> =
        if (cached != null) {
            DataResult.Success(cached.toDetail())
        } else {
            DataResult.Failure(error)
        }
}

internal fun decodeContent(base64: String?): String? {
    if (base64.isNullOrBlank()) return null
    return runCatching {
        String(Base64.getMimeDecoder().decode(base64), Charsets.UTF_8)
    }.getOrNull()
}

internal fun parseInstantOrNull(iso: String?): Long? = iso?.let { runCatching { Instant.parse(it).toEpochMilli() }.getOrNull() }

internal fun RepoDto.toEntity(
    etag: String?,
    now: Long,
): RepoCacheEntity =
    RepoCacheEntity(
        fullName = fullName,
        ownerLogin = owner.login,
        ownerAvatarUrl = owner.avatarUrl,
        description = description,
        language = language,
        starCount = starCount,
        forkCount = forkCount,
        licenseName = license?.spdxId ?: license?.name,
        topicsCsv = topics.joinToString(","),
        pushedAtEpochMs = parseInstantOrNull(pushedAt),
        isArchived = archived,
        homepageUrl = homepage?.ifBlank { null },
        defaultBranch = defaultBranch,
        openIssueCount = openIssueCount,
        repoCreatedAtEpochMs = parseInstantOrNull(createdAt),
        repoUpdatedAtEpochMs = parseInstantOrNull(updatedAt),
        fetchedAtEpochMs = now,
        etag = etag,
        createdAtEpochMs = now,
        updatedAtEpochMs = now,
    )

internal fun RepoCacheEntity.toDetail(): RepoDetail =
    RepoDetail(
        summary =
            RepoSummary(
                fullName = RepoFullName(fullName),
                ownerLogin = ownerLogin,
                ownerAvatarUrl = ownerAvatarUrl,
                description = description,
                language = language,
                starCount = starCount,
                forkCount = forkCount,
                licenseName = licenseName,
                topics = topicsCsv.split(",").filter { it.isNotBlank() },
                pushedAtEpochMs = pushedAtEpochMs,
                isArchived = isArchived,
            ),
        homepageUrl = homepageUrl,
        defaultBranch = defaultBranch,
        openIssueCount = openIssueCount,
        createdAtEpochMs = repoCreatedAtEpochMs,
        updatedAtEpochMs = repoUpdatedAtEpochMs,
    )

/** 源码文件渲染上限：512 KiB，超限降级为外链查看。 */
const val MAX_SOURCE_BYTES = 512L * 1024

internal fun encodeSourceEntries(entries: List<SourceEntry>): String =
    entries.joinToString("\n") { entry ->
        listOf(
            entry.name,
            entry.path,
            if (entry.isDirectory) "dir" else "file",
            entry.sizeBytes.toString(),
        ).joinToString("\t")
    }

internal fun decodeSourceEntries(content: String): List<SourceEntry> =
    content.split("\n").filter { it.isNotBlank() }.mapNotNull { line ->
        val parts = line.split("\t")
        if (parts.size != 4) {
            null
        } else {
            SourceEntry(
                name = parts[0],
                path = parts[1],
                isDirectory = parts[2] == "dir",
                sizeBytes = parts[3].toLongOrNull() ?: 0L,
            )
        }
    }

@Serializable
internal data class ReleaseRecord(
    val tagName: String,
    val name: String? = null,
    val body: String? = null,
    val publishedAtEpochMs: Long? = null,
    val htmlUrl: String? = null,
    val isPrerelease: Boolean = false,
    val assetNames: List<String> = emptyList(),
    val assets: List<ReleaseAssetRecord> = emptyList(),
)

@Serializable
internal data class ReleaseAssetRecord(
    val name: String,
    val sizeBytes: Long = 0,
    val downloadUrl: String? = null,
    val digest: String? = null,
)

private val releaseJson =
    Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
    }

internal fun encodeReleases(releases: List<ReleaseInfo>): String =
    releaseJson.encodeToString(
        releases.map {
            ReleaseRecord(
                tagName = it.tagName,
                name = it.name,
                body = it.body,
                publishedAtEpochMs = it.publishedAtEpochMs,
                htmlUrl = it.htmlUrl,
                isPrerelease = it.isPrerelease,
                assetNames = it.assetNames,
                assets =
                    it.assets.map { asset ->
                        ReleaseAssetRecord(
                            name = asset.name,
                            sizeBytes = asset.sizeBytes,
                            downloadUrl = asset.downloadUrl,
                            digest = asset.digest,
                        )
                    },
            )
        },
    )

internal fun decodeReleases(text: String): List<ReleaseInfo> =
    runCatching {
        releaseJson.decodeFromString<List<ReleaseRecord>>(text).map {
            ReleaseInfo(
                tagName = it.tagName,
                name = it.name,
                body = it.body,
                publishedAtEpochMs = it.publishedAtEpochMs,
                htmlUrl = it.htmlUrl,
                isPrerelease = it.isPrerelease,
                assetNames = it.assetNames,
                assets =
                    it.assets.map { asset ->
                        ReleaseAsset(
                            name = asset.name,
                            sizeBytes = asset.sizeBytes,
                            downloadUrl = asset.downloadUrl,
                            digest = asset.digest,
                        )
                    },
            )
        }
    }.getOrDefault(emptyList())
