package yuanlai.app.core.network

import okhttp3.Interceptor
import okhttp3.Response

/**
 * 访问令牌持有者：账号层写入，认证拦截器同步读取。
 * 令牌只存在于内存与加密存储，禁止写入日志。
 */
class AccessTokenHolder {
    @Volatile
    var token: String? = null

    /** api.github.com 返回 401 且请求带了令牌时回调，账号层据此清令牌并同步失效状态。 */
    @Volatile
    var onUnauthorized: (() -> Unit)? = null
}

/**
 * 认证拦截器：仅对 api.github.com 附加 Authorization Bearer，
 * 设备授权等 github.com 域名请求永不带令牌，防止令牌发往非接口域名。
 */
class AuthInterceptor(
    private val holder: AccessTokenHolder,
) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val token = holder.token?.takeIf { it.isNotBlank() }
        val isApiHost = request.url.host == API_HOST
        val outgoing =
            if (token != null && isApiHost) {
                request
                    .newBuilder()
                    .header("Authorization", "Bearer $token")
                    .build()
            } else {
                request
            }
        val response = chain.proceed(outgoing)
        if (response.code == 401 && token != null && isApiHost) {
            holder.onUnauthorized?.invoke()
        }
        return response
    }

    companion object {
        const val API_HOST = "api.github.com"
    }
}
