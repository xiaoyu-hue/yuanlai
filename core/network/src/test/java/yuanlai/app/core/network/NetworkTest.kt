package yuanlai.app.core.network

import kotlinx.coroutines.test.runTest
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import yuanlai.app.core.common.YuanlaiError
import java.net.SocketTimeoutException

/**
 * 网络层模拟响应测试：成功、未变化（304）、限额、超时四类场景。
 * 以拦截器伪造传输层，不开真实套接字，云端与 CI 均可复现。
 */
class NetworkTest {
    private fun clientReturning(
        code: Int,
        body: String = "",
        headers: Map<String, String> = emptyMap(),
    ): NetworkClient {
        val fake =
            Interceptor { chain ->
                val builder =
                    Response
                        .Builder()
                        .request(chain.request())
                        .protocol(Protocol.HTTP_1_1)
                        .code(code)
                        .message("fake")
                        .body(body.toResponseBody("application/json".toMediaType()))
                headers.forEach { (k, v) -> builder.header(k, v) }
                builder.build()
            }
        return NetworkClient.create(
            baseUrl = "https://api.github.com/",
            extraInterceptors = listOf(fake),
        )
    }

    @Test
    fun `success parses repo and records rate limit`() =
        runTest {
            val client =
                clientReturning(
                    code = 200,
                    body = """{"full_name":"a/b","owner":{"login":"a"},
                "stargazers_count":42,"default_branch":"main"}""",
                    headers =
                        mapOf(
                            "ETag" to "W/\"abc\"",
                            "x-ratelimit-limit" to "60",
                            "x-ratelimit-remaining" to "59",
                            "x-ratelimit-reset" to "1700003600",
                        ),
                )
            val outcome = client.api.repo("a", "b").toOutcome(client.rateLimitTracker)
            assertTrue(outcome is ApiOutcome.Success)
            outcome as ApiOutcome.Success
            assertEquals(42, outcome.body.starCount)
            assertEquals("W/\"abc\"", outcome.etag)
            assertEquals(59, client.rateLimitTracker.state.value.remaining)
            assertEquals(1, client.rateLimitTracker.log.value.size)
            assertFalse(
                client.rateLimitTracker.log.value
                    .first()
                    .conditional,
            )
        }

    @Test
    fun `not modified maps to NotModified`() =
        runTest {
            val client =
                clientReturning(
                    code = 304,
                    headers = mapOf("x-ratelimit-remaining" to "58"),
                )
            val outcome =
                client.api
                    .repo("a", "b", etag = "W/\"abc\"")
                    .toOutcome(client.rateLimitTracker)
            assertEquals(ApiOutcome.NotModified, outcome)
            assertTrue(
                client.rateLimitTracker.log.value
                    .first()
                    .conditional,
            )
        }

    @Test
    fun `rate limited maps to RateLimited error`() =
        runTest {
            val client =
                clientReturning(
                    code = 403,
                    body = """{"message":"API rate limit exceeded"}""",
                    headers =
                        mapOf(
                            "x-ratelimit-remaining" to "0",
                            "x-ratelimit-reset" to "1700003600",
                        ),
                )
            val outcome = client.api.repo("a", "b").toOutcome(client.rateLimitTracker)
            assertTrue(outcome is ApiOutcome.Failure)
            val error = (outcome as ApiOutcome.Failure).error
            assertTrue(error is YuanlaiError.RateLimited)
            assertFalse(error.retryable)
            assertTrue(client.rateLimitTracker.state.value.isExhausted)
            assertFalse(client.rateLimitTracker.canRevalidate())
        }

    @Test
    fun `timeout maps to NetworkTimeout`() =
        runTest {
            val fake = Interceptor { throw SocketTimeoutException("fake timeout") }
            val client =
                NetworkClient.create(
                    baseUrl = "https://api.github.com/",
                    extraInterceptors = listOf(fake),
                )
            val error =
                try {
                    client.api.repo("a", "b")
                    null
                } catch (e: Exception) {
                    mapTransportError(e)
                }
            assertTrue(error is YuanlaiError.NetworkTimeout)
            assertTrue(error!!.retryable)
        }

    @Test
    fun `auth token only sent to api host and 401 notifies`() =
        runTest {
            val seen = mutableListOf<Pair<String, String?>>()
            val fake =
                Interceptor { chain ->
                    val request = chain.request()
                    seen += request.url.host to request.header("Authorization")
                    Response
                        .Builder()
                        .request(request)
                        .protocol(Protocol.HTTP_1_1)
                        .code(
                            if (request.url.encodedPath == "/user") 401 else 200,
                        ).message("fake")
                        .body(
                            (
                                if (request.url.encodedPath == "/user") {
                                    "{}"
                                } else {
                                    "{\"device_code\":\"d\"}"
                                }
                            ).toResponseBody("application/json".toMediaType()),
                        ).build()
                }
            val holder = AccessTokenHolder().apply { token = "gho_test" }
            var unauthorized = 0
            holder.onUnauthorized = { unauthorized++ }
            val client =
                NetworkClient.create(
                    extraInterceptors = listOf(fake),
                    tokenHolder = holder,
                )
            client.api.deviceCode("cid", "read:user")
            client.api.currentUser()
            assertEquals("github.com" to null, seen[0])
            assertEquals("api.github.com" to "Bearer gho_test", seen[1])
            assertEquals(1, unauthorized)
        }

    @Test
    fun `http error mapping`() {
        assertTrue(mapHttpError(401) is YuanlaiError.Unauthorized)
        assertTrue(mapHttpError(404) is YuanlaiError.NotFound)
        assertTrue(mapHttpError(503) is YuanlaiError.ServerError)
        assertTrue(mapHttpError(429) is YuanlaiError.RateLimited)
    }
}
