package yuanlai.app.core.network

import kotlinx.serialization.json.Json
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import yuanlai.app.core.common.YuanlaiError
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit

/**
 * 网络客户端组装与错误映射。
 * 选型：OkHttp + Retrofit。理由：架构文档 11.1 已定 Retrofit 声明接口；
 * OkHttp 拦截器链统一处理限额头与条件请求；与 kotlinx.serialization 配套。
 * Ktor Client 不引入，避免两套网络栈并存。
 */
object NetworkConfig {
    const val BASE_URL = "https://api.github.com/"
    const val ACCEPT_HEADER = "application/vnd.github+json"
    const val API_VERSION_HEADER = "2022-11-28"
    const val USER_AGENT = "Yuanlai-Android"
    const val CONNECT_TIMEOUT_SECONDS = 10L
    const val READ_TIMEOUT_SECONDS = 20L
    const val CALL_TIMEOUT_SECONDS = 30L
}

class NetworkClient(
    val api: GitHubApi,
    val rateLimitTracker: RateLimitTracker,
) {
    companion object {
        fun create(
            baseUrl: String = NetworkConfig.BASE_URL,
            tracker: RateLimitTracker = RateLimitTracker(),
            extraInterceptors: List<Interceptor> = emptyList(),
            tokenHolder: AccessTokenHolder? = null,
        ): NetworkClient {
            val json =
                Json {
                    ignoreUnknownKeys = true
                    coerceInputValues = true
                }
            val okHttp =
                OkHttpClient
                    .Builder()
                    .connectTimeout(NetworkConfig.CONNECT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
                    .readTimeout(NetworkConfig.READ_TIMEOUT_SECONDS, TimeUnit.SECONDS)
                    .callTimeout(NetworkConfig.CALL_TIMEOUT_SECONDS, TimeUnit.SECONDS)
                    .addInterceptor { chain ->
                        val request =
                            chain
                                .request()
                                .newBuilder()
                                .header("Accept", NetworkConfig.ACCEPT_HEADER)
                                .header("X-GitHub-Api-Version", NetworkConfig.API_VERSION_HEADER)
                                .header("User-Agent", NetworkConfig.USER_AGENT)
                                .build()
                        chain.proceed(request)
                    }.apply {
                        if (tokenHolder != null) addInterceptor(AuthInterceptor(tokenHolder))
                    }.addInterceptor(RateLimitInterceptor(tracker))
                    .apply { extraInterceptors.forEach { addInterceptor(it) } }
                    .build()
            val retrofit =
                Retrofit
                    .Builder()
                    .baseUrl(baseUrl)
                    .client(okHttp)
                    .addConverterFactory(
                        json.asConverterFactory("application/json".toMediaType()),
                    ).build()
            return NetworkClient(retrofit.create(GitHubApi::class.java), tracker)
        }
    }
}

/** HTTP 状态到统一错误的映射。限额与认证错误不自动重试。 */
fun mapHttpError(
    code: Int,
    rateLimitResetAtEpochMs: Long? = null,
): YuanlaiError =
    when (code) {
        401 -> YuanlaiError.Unauthorized()
        403, 429 -> YuanlaiError.RateLimited(rateLimitResetAtEpochMs)
        404 -> YuanlaiError.NotFound()
        in 500..599 -> YuanlaiError.ServerError(code)
        else -> YuanlaiError.Unknown()
    }

/** 传输异常到统一错误的映射。 */
fun mapTransportError(throwable: Throwable): YuanlaiError =
    when (throwable) {
        is SocketTimeoutException -> YuanlaiError.NetworkTimeout()
        is UnknownHostException -> YuanlaiError.NetworkUnavailable()
        is IOException -> YuanlaiError.NetworkUnavailable()
        else -> YuanlaiError.Unknown()
    }

/** 响应分类：成功、未变化（304）、失败。数据层据此决定落库或只更新获取时间。 */
sealed interface ApiOutcome<out T> {
    data class Success<T>(
        val body: T,
        val etag: String?,
    ) : ApiOutcome<T>

    data object NotModified : ApiOutcome<Nothing>

    data class Failure(
        val error: YuanlaiError,
    ) : ApiOutcome<Nothing>
}

fun <T> Response<T>.toOutcome(tracker: RateLimitTracker): ApiOutcome<T> =
    when {
        code() == 304 -> ApiOutcome.NotModified
        isSuccessful -> {
            val body = body()
            if (body == null) {
                ApiOutcome.Failure(YuanlaiError.BadData())
            } else {
                ApiOutcome.Success(body, headers()["ETag"])
            }
        }
        else ->
            ApiOutcome.Failure(
                mapHttpError(code(), tracker.state.value.resetAtEpochMs),
            )
    }

/** 无响应体写操作（204 / 205）的结果映射，body 为空不算坏数据。 */
fun Response<Unit>.toUnitOutcome(tracker: RateLimitTracker): ApiOutcome<Unit> =
    when {
        isSuccessful -> ApiOutcome.Success(Unit, headers()["ETag"])
        else ->
            ApiOutcome.Failure(
                mapHttpError(code(), tracker.state.value.resetAtEpochMs),
            )
    }
