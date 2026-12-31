package yuanlai.app.data.repository

import kotlinx.coroutines.test.runTest
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import yuanlai.app.core.common.DataResult
import yuanlai.app.core.common.YuanlaiError
import yuanlai.app.core.model.GuideSource
import yuanlai.app.core.model.ReleaseAsset
import yuanlai.app.core.model.RepoFullName
import yuanlai.app.core.network.AccessTokenHolder
import yuanlai.app.core.network.NetworkClient
import java.io.File
import javax.crypto.KeyGenerator

/**
 * 二期账号与数据层测试：轮询状态机、令牌加密、Star 差异、APK 识别校验、
 * AI 导读降级，以及设备授权登录全流程（拦截器伪造传输，不开真实套接字）。
 */
class AccountTest {
    @Test
    fun pollDecisionCoversAllStates() {
        val expires = 1_000_000L
        assertEquals(
            PollDecision.Wait(5),
            nextPollDecision("authorization_pending", false, 5, 0, expires),
        )
        assertEquals(
            PollDecision.Wait(10),
            nextPollDecision("slow_down", false, 5, 0, expires),
        )
        assertEquals(
            PollDecision.Failed(DeviceFlowFailure.EXPIRED),
            nextPollDecision("expired_token", false, 5, 0, expires),
        )
        assertEquals(
            PollDecision.Failed(DeviceFlowFailure.DENIED),
            nextPollDecision("access_denied", false, 5, 0, expires),
        )
        assertEquals(
            PollDecision.Authorized,
            nextPollDecision(null, true, 5, 0, expires),
        )
        assertEquals(
            PollDecision.Failed(DeviceFlowFailure.EXPIRED),
            nextPollDecision("authorization_pending", false, 5, expires, expires),
        )
        assertEquals(
            setOf("read:user", "notifications"),
            parseScopes("read:user notifications"),
        )
    }

    @Test
    fun tokenCipherRoundTripAndTamperRejected() {
        val key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        val cipher = AesGcmTokenCipher(key)
        val encoded = cipher.encrypt("gho_secret_token_value")
        assertFalse(encoded.contains("gho_secret"))
        assertEquals("gho_secret_token_value", cipher.decrypt(encoded))
        val tampered = encoded.dropLast(4) + "AAAA"
        assertNull(cipher.decrypt(tampered))
        assertNull(cipher.decrypt("不是密文"))
    }

    @Test
    fun starSyncPreviewSplitsThreeWays() {
        val preview =
            computeStarSyncPreview(
                localFavorites =
                    listOf(RepoFullName("a/b"), RepoFullName("c/d")),
                starred =
                    listOf(RepoFullName("a/b"), RepoFullName("e/f")),
            )
        assertEquals(listOf("a/b"), preview.both.map { it.value })
        assertEquals(listOf("c/d"), preview.onlyLocal.map { it.value })
        assertEquals(listOf("e/f"), preview.onlyStarred.map { it.value })
    }

    @Test
    fun apkIdentificationSortingAndDigest() {
        val digest = "sha256:" + "a".repeat(64)
        val assets =
            listOf(
                ReleaseAsset("app-x86_64.apk", 10, "https://x/1", null),
                ReleaseAsset("app-universal.apk", 10, "https://x/2", digest),
                ReleaseAsset("app-arm64-v8a.apk", 10, "https://x/3", null),
                ReleaseAsset("app-sources.apk", 10, "https://x/4", null),
                ReleaseAsset("app-javadoc.jar", 10, "https://x/5", null),
                ReleaseAsset("checksums.txt", 10, "https://x/6", null),
                ReleaseAsset("app.apk.sha256", 10, "https://x/7", null),
            )
        val candidates = identifyApks(assets)
        assertEquals(
            listOf("app-arm64-v8a.apk", "app-universal.apk", "app-x86_64.apk"),
            candidates.map { it.asset.name },
        )
        assertEquals("a".repeat(64), candidates[1].sha256)
        assertNull(parseSha256Digest("sha256:xyz"))
        assertNull(parseSha256Digest("md5:" + "a".repeat(32)))
        assertNull(parseSha256Digest(null))
    }

    @Test
    fun apkFileVerificationThreeStates() {
        val file = File.createTempFile("yuanlai-apk-test", ".apk")
        try {
            file.writeBytes("fake-apk-content".toByteArray())
            val actual = sha256Hex(file)
            assertEquals(64, actual.length)
            assertEquals(
                ApkVerification.Verified,
                verifyApkFile(file, actual.uppercase()),
            )
            assertTrue(
                verifyApkFile(file, "b".repeat(64)) is ApkVerification.Mismatch,
            )
            assertTrue(
                verifyApkFile(file, null) is ApkVerification.NotPublished,
            )
        } finally {
            file.delete()
        }
    }

    @Test
    fun aiGuideParseAndDegrade() =
        runTest {
            val name = RepoFullName("owner/repo")
            val guide =
                parseAiGuide(
                    """{"fullName":"owner/repo","title":"标题","oneLiner":"一句",
                    "body":"正文","source":"AI 生成","generatedAtEpochMs":123}""",
                    name,
                )
            assertNotNull(guide)
            assertEquals(GuideSource.AI_GENERATED, guide!!.source)
            assertEquals(123L, guide.writtenAtEpochMs)
            // 无来源标注拒绝呈现
            assertNull(
                parseAiGuide(
                    """{"title":"t","oneLiner":"o","body":"b",
                    "generatedAtEpochMs":1}""",
                    name,
                ),
            )
            // 未配置后端地址明确降级，不发请求
            val client = AiGuideClient(FakePreferences())
            assertEquals(AiGuideResult.NotConfigured, client.guide(name))
        }

    @Test
    fun deviceFlowLoginPollsUntilAuthorized() =
        runTest {
            val fake = FakeGitHub()
            var tokenCalls = 0
            fake.handler = { request ->
                when {
                    request.url.encodedPath == "/login/device/code" ->
                        200 to
                            """{"device_code":"dev123","user_code":"ABCD-EFGH",
                            "verification_uri":"https://github.com/login/device",
                            "expires_in":900,"interval":5}"""
                    request.url.encodedPath == "/login/oauth/access_token" -> {
                        tokenCalls++
                        when (tokenCalls) {
                            1 -> 200 to """{"error":"authorization_pending"}"""
                            2 -> 200 to """{"error":"slow_down"}"""
                            else ->
                                200 to
                                    """{"access_token":"gho_test",
                                    "token_type":"bearer",
                                    "scope":"read:user notifications"}"""
                        }
                    }
                    request.url.encodedPath == "/user" ->
                        200 to """{"login":"alice","name":"Alice"}"""
                    else -> 404 to """{"message":"not found"}"""
                }
            }
            val delays = mutableListOf<Long>()
            val fixture = fixture(fake, delays)
            val authorization = fixture.repository.beginLogin()
            assertTrue(authorization is DataResult.Success)
            assertTrue(
                fixture.repository.state.value is AccountState.Connecting,
            )
            val account =
                fixture.repository.awaitLogin(
                    (authorization as DataResult.Success).value,
                )
            assertTrue(account is DataResult.Success)
            assertEquals("alice", (account as DataResult.Success).value.login)
            // pending 按 5 秒、slow_down 后间隔加大到 10 秒
            assertEquals(listOf(5000L, 5000L, 10000L), delays)
            val state = fixture.repository.state.value
            assertTrue(state is AccountState.Connected)
            assertEquals("gho_test", fixture.holder.token)
            assertEquals("alice", fixture.tokenStore.saved?.login)
            assertFalse(fixture.repository.hasWriteAccess())
            // 只读连接下加 Star 被数据层拦截，不发请求
            val star =
                fixture.repository.setStarred(RepoFullName("a/b"), true)
            assertTrue(star is DataResult.Failure)
            assertTrue(
                (star as DataResult.Failure).error
                    is YuanlaiError.WritePermissionRequired,
            )
            assertTrue(fake.requests.none { it.method == "PUT" })
        }

    @Test
    fun deniedLoginRestoresDisconnected() =
        runTest {
            val fake = FakeGitHub()
            fake.handler = { request ->
                when (request.url.encodedPath) {
                    "/login/device/code" ->
                        200 to
                            """{"device_code":"d","user_code":"U",
                            "verification_uri":"https://github.com/login/device",
                            "expires_in":900,"interval":5}"""
                    "/login/oauth/access_token" ->
                        200 to """{"error":"access_denied"}"""
                    else -> 404 to "{}"
                }
            }
            val fixture = fixture(fake, mutableListOf())
            val authorization =
                (fixture.repository.beginLogin() as DataResult.Success).value
            val result = fixture.repository.awaitLogin(authorization)
            assertTrue(result is DataResult.Failure)
            assertTrue(
                (result as DataResult.Failure).error
                    is YuanlaiError.AuthorizationDenied,
            )
            assertEquals(
                AccountState.Disconnected,
                fixture.repository.state.value,
            )
        }

    @Test
    fun unconfiguredClientIdFailsFast() =
        runTest {
            val fake = FakeGitHub()
            val fixture = fixture(fake, mutableListOf(), clientId = "")
            val result = fixture.repository.beginLogin()
            assertTrue(result is DataResult.Failure)
            assertTrue(
                (result as DataResult.Failure).error
                    is YuanlaiError.NotConfigured,
            )
            assertTrue(fake.requests.isEmpty())
        }

    @Test
    fun unauthorizedClearsTokenAndExpires() =
        runTest {
            val fake = FakeGitHub()
            fake.handler = { 401 to """{"message":"Bad credentials"}""" }
            val fixture = fixture(fake, mutableListOf())
            fixture.tokenStore.saved =
                StoredToken("gho_dead", null, null, null, setOf("read:user"), "alice")
            val state = fixture.repository.restore()
            assertTrue(state is AccountState.Expired)
            assertNull(fixture.holder.token)
            assertNull(fixture.tokenStore.saved)
        }

    @Test
    fun expiredTokenRefreshesBeforeUse() =
        runTest {
            val fake = FakeGitHub()
            fake.handler = { request ->
                when (request.url.encodedPath) {
                    "/login/oauth/access_token" ->
                        200 to
                            """{"access_token":"gho_new","refresh_token":"ghr_new",
                            "expires_in":28800,"scope":"read:user notifications"}"""
                    "/user" -> 200 to """{"login":"alice"}"""
                    else -> 404 to "{}"
                }
            }
            val fixture = fixture(fake, mutableListOf())
            fixture.tokenStore.saved =
                StoredToken(
                    accessToken = "gho_old",
                    refreshToken = "ghr_old",
                    expiresAtEpochMs = 1L,
                    refreshExpiresAtEpochMs = null,
                    scopes = setOf("read:user"),
                    login = "alice",
                )
            val state = fixture.repository.restore()
            assertTrue(state is AccountState.Connected)
            assertEquals("gho_new", fixture.holder.token)
            assertEquals("ghr_new", fixture.tokenStore.saved?.refreshToken)
        }

    @Test
    fun writeAccessStarAndReply() =
        runTest {
            val fake = FakeGitHub()
            fake.handler = { request ->
                when {
                    request.url.encodedPath == "/user" ->
                        200 to """{"login":"alice"}"""
                    request.method == "PUT" -> 204 to ""
                    request.method == "DELETE" -> 204 to ""
                    request.url.encodedPath.endsWith("/comments") &&
                        request.method == "POST" ->
                        201 to
                            """{"id":9,"user":{"login":"alice"},"body":"好",
                            "created_at":"2026-12-28T00:00:00Z"}"""
                    else -> 404 to "{}"
                }
            }
            val fixture = fixture(fake, mutableListOf())
            fixture.tokenStore.saved =
                StoredToken(
                    "gho_w",
                    null,
                    null,
                    null,
                    setOf("read:user", "public_repo"),
                    "alice",
                )
            fixture.repository.restore()
            assertTrue(fixture.repository.hasWriteAccess())
            assertTrue(
                fixture.repository.setStarred(RepoFullName("a/b"), true)
                    is DataResult.Success,
            )
            assertTrue(
                fixture.repository.setStarred(RepoFullName("a/b"), false)
                    is DataResult.Success,
            )
            val reply =
                fixture.repository.replyIssue(RepoFullName("a/b"), 3, "好")
            assertTrue(reply is DataResult.Success)
            assertEquals(9L, (reply as DataResult.Success).value.id)
            // 令牌只发往 api.github.com
            assertTrue(
                fake.requests
                    .filter { it.url.host == "api.github.com" }
                    .all { it.header("Authorization") == "Bearer gho_w" },
            )
        }

    @Test
    fun activityAndNotificationsParse() =
        runTest {
            val fake = FakeGitHub()
            fake.handler = { request ->
                when {
                    request.url.encodedPath == "/user" ->
                        200 to """{"login":"alice"}"""
                    request.url.encodedPath.endsWith("/received_events") ->
                        200 to
                            """[{"id":"1","type":"WatchEvent",
                            "actor":{"login":"bob","avatar_url":"https://a/b.png"},
                            "repo":{"name":"bob/tool"},
                            "payload":{"action":"started"},
                            "created_at":"2026-12-28T00:00:00Z"}]"""
                    request.url.encodedPath == "/notifications" ->
                        200 to
                            """[{"id":"42","reason":"mention","unread":true,
                            "updated_at":"2026-12-28T00:00:00Z",
                            "subject":{"title":"议题标题","type":"Issue"},
                            "repository":{"full_name":"bob/tool",
                            "owner":{"login":"bob"}}}]"""
                    request.method == "PATCH" -> 205 to ""
                    else -> 404 to "{}"
                }
            }
            val fixture = fixture(fake, mutableListOf())
            fixture.tokenStore.saved =
                StoredToken("gho_r", null, null, null, setOf("read:user"), "alice")
            fixture.repository.restore()
            val activity = fixture.repository.activity()
            assertTrue(activity is DataResult.Success)
            val item = (activity as DataResult.Success).value.single()
            assertEquals("bob 给 bob/tool 加了 Star", item.summary)
            val notifications = fixture.repository.notifications()
            assertTrue(notifications is DataResult.Success)
            val notification =
                (notifications as DataResult.Success).value.single()
            assertEquals("42", notification.id)
            assertTrue(notification.isUnread)
            assertTrue(
                fixture.repository.markNotificationRead("42")
                    is DataResult.Success,
            )
        }

    private class FakeTokenStore : TokenStore {
        var saved: StoredToken? = null

        override suspend fun load(): StoredToken? = saved

        override suspend fun save(token: StoredToken) {
            saved = token
        }

        override suspend fun clear() {
            saved = null
        }
    }

    private class FakePreferences(
        private val clientId: String = "test-client-id",
    ) : Phase2Preferences {
        private var ignored: Set<String> = emptySet()

        override suspend fun config(): Phase2Config = Phase2Config(githubClientId = clientId)

        override suspend fun setGithubClientId(clientId: String) = Unit

        override suspend fun setAiGuideBaseUrl(baseUrl: String) = Unit

        override suspend fun ignoredVersions(): Set<String> = ignored

        override suspend fun setVersionIgnored(
            key: String,
            ignored: Boolean,
        ) {
            this.ignored =
                if (ignored) this.ignored + key else this.ignored - key
        }
    }

    private class FakeGitHub {
        val requests = mutableListOf<Request>()
        var handler: (Request) -> Pair<Int, String> = { 404 to "{}" }

        val interceptor =
            Interceptor { chain ->
                val request = chain.request()
                requests += request
                val (code, body) = handler(request)
                Response
                    .Builder()
                    .request(request)
                    .protocol(Protocol.HTTP_1_1)
                    .code(code)
                    .message("fake")
                    .body(body.toResponseBody("application/json".toMediaType()))
                    .build()
            }
    }

    private class Fixture(
        val repository: AccountRepository,
        val tokenStore: FakeTokenStore,
        val holder: AccessTokenHolder,
    )

    private fun fixture(
        fake: FakeGitHub,
        delays: MutableList<Long>,
        clientId: String = "test-client-id",
    ): Fixture {
        val holder = AccessTokenHolder()
        val client =
            NetworkClient.create(
                extraInterceptors = listOf(fake.interceptor),
                tokenHolder = holder,
            )
        val tokenStore = FakeTokenStore()
        val repository =
            AccountRepository(
                api = client.api,
                rateLimitTracker = client.rateLimitTracker,
                tokenStore = tokenStore,
                preferences = FakePreferences(clientId),
                tokenHolder = holder,
                nowEpochMs = { 1_800_000_000_000L },
                delayMs = { delays += it },
            )
        return Fixture(repository, tokenStore, holder)
    }
}
