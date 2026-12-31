package yuanlai.app.core.network

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import okhttp3.Interceptor
import okhttp3.Response

/**
 * 限额感知与请求预算日志。
 *
 * P-02 实测修正口径：未登录状态下条件请求返回 304 照样扣额度，
 * 只省流量不省额度。因此条件重验只在缓存过期且剩余额度充足时
 * 由数据层决定发出，本层只负责记录与估算，不自动重验。
 */
data class RateLimitState(
    val limit: Int? = null,
    val remaining: Int? = null,
    val resetAtEpochMs: Long? = null,
    val resource: String? = null,
    val updatedAtEpochMs: Long = 0L,
) {
    /** 剩余量紧张：暂停发现流在线补充与榜单拉新，优先保障详情与搜索。 */
    val isTight: Boolean
        get() = remaining != null && remaining <= TIGHT_THRESHOLD

    val isExhausted: Boolean
        get() = remaining != null && remaining <= 0

    companion object {
        /** 未登录每小时 60 次，剩余不超过 10 次视为紧张。 */
        const val TIGHT_THRESHOLD = 10

        /** 条件重验的最低余量门槛，低于此值不发重验请求。 */
        const val REVALIDATE_MIN_REMAINING = 15
    }
}

/** 单次请求记录，供请求预算核对。脱敏：不含令牌与请求头原文。 */
data class RequestLogEntry(
    val method: String,
    val path: String,
    val httpCode: Int,
    val conditional: Boolean,
    val remainingAfter: Int?,
    val atEpochMs: Long,
)

class RateLimitTracker(
    private val nowEpochMs: () -> Long = System::currentTimeMillis,
    private val logCapacity: Int = 200,
) {
    private val _state = MutableStateFlow(RateLimitState())
    val state: StateFlow<RateLimitState> = _state.asStateFlow()

    private val _log = MutableStateFlow<List<RequestLogEntry>>(emptyList())
    val log: StateFlow<List<RequestLogEntry>> = _log.asStateFlow()

    fun onResponse(
        method: String,
        path: String,
        httpCode: Int,
        conditional: Boolean,
        headers: Map<String, String>,
    ) {
        val limit = headers["x-ratelimit-limit"]?.toIntOrNull()
        val remaining = headers["x-ratelimit-remaining"]?.toIntOrNull()
        val resetSeconds = headers["x-ratelimit-reset"]?.toLongOrNull()
        if (limit != null || remaining != null) {
            _state.value =
                RateLimitState(
                    limit = limit,
                    remaining = remaining,
                    resetAtEpochMs = resetSeconds?.times(1000),
                    resource = headers["x-ratelimit-resource"],
                    updatedAtEpochMs = nowEpochMs(),
                )
        }
        val entry =
            RequestLogEntry(
                method = method,
                path = path,
                httpCode = httpCode,
                conditional = conditional,
                remainingAfter = remaining,
                atEpochMs = nowEpochMs(),
            )
        _log.value = (_log.value + entry).takeLast(logCapacity)
    }

    /** 是否允许发条件重验请求：余量未知时允许一次探明，已知不足时禁止。 */
    fun canRevalidate(): Boolean {
        val remaining = _state.value.remaining ?: return true
        return remaining > RateLimitState.REVALIDATE_MIN_REMAINING
    }
}

/** 读取限额响应头并写入跟踪器；不改动请求与响应。 */
class RateLimitInterceptor(
    private val tracker: RateLimitTracker,
) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val response = chain.proceed(request)
        val headers =
            response.headers.names().associateWith { name ->
                response.header(name).orEmpty()
            }
        tracker.onResponse(
            method = request.method,
            path = request.url.encodedPath,
            httpCode = response.code,
            conditional = request.header("If-None-Match") != null,
            headers = headers,
        )
        return response
    }
}
