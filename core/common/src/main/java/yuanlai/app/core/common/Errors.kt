package yuanlai.app.core.common

/**
 * 统一错误模型与大白话文案映射。界面只呈现 message，
 * 不拼装技术细节；retryable 决定是否给重试动作。
 */
sealed class YuanlaiError(
    val message: String,
    val retryable: Boolean,
) {
    /** 未登录每小时 60 次限额已用完，降级为纯缓存模式。 */
    class RateLimited(
        val resetAtEpochMs: Long?,
    ) : YuanlaiError(
            message = " GitHub 免费额度用完了，先看本地缓存，稍后再刷新。".trim(),
            retryable = false,
        )

    class NetworkTimeout :
        YuanlaiError(
            message = "网络有点慢，请求超时了，检查网络后再试。",
            retryable = true,
        )

    class NetworkUnavailable :
        YuanlaiError(
            message = "连不上网络，正在看本地缓存内容。",
            retryable = true,
        )

    class ServerError(
        val httpCode: Int,
    ) : YuanlaiError(
            message = "GitHub 那边暂时出问题了，稍后再试。",
            retryable = true,
        )

    class NotFound :
        YuanlaiError(
            message = "没找到这个项目，可能已被删除或改名。",
            retryable = false,
        )

    class Unauthorized :
        YuanlaiError(
            message = "登录状态已失效，请重新登录。",
            retryable = false,
        )

    class BadData :
        YuanlaiError(
            message = "拿到的数据不完整，已保留本地旧内容。",
            retryable = true,
        )

    /** 写入功能需要单独授权（W2-02），只读连接不受影响。 */
    class WritePermissionRequired :
        YuanlaiError(
            message = "这个操作需要单独授权，授权后才能继续，只读功能不受影响。",
            retryable = false,
        )

    /** 可插拔配置未填写（如 OAuth client_id、AI 导读后端地址），功能未启用。 */
    class NotConfigured(
        val feature: String,
    ) : YuanlaiError(
            message = "$feature 尚未配置，暂时不能使用。",
            retryable = false,
        )

    /** 设备授权码过期（expired_token 或本地到期）。 */
    class AuthorizationExpired :
        YuanlaiError(
            message = "授权码已过期，请重新开始连接。",
            retryable = true,
        )

    /** 用户在浏览器拒绝授权（access_denied）。 */
    class AuthorizationDenied :
        YuanlaiError(
            message = "授权已被拒绝，只读浏览不受影响。",
            retryable = false,
        )

    /** 输入不合法（如空回复），界面保留草稿。 */
    class InvalidInput(
        message: String,
    ) : YuanlaiError(message = message, retryable = false)

    class Unknown :
        YuanlaiError(
            message = "出了点意外，稍后再试。",
            retryable = true,
        )
}

/** 数据层结果类型：成功带值，失败带统一错误，不抛异常穿透到界面。 */
sealed interface DataResult<out T> {
    data class Success<T>(
        val value: T,
    ) : DataResult<T>

    data class Failure(
        val error: YuanlaiError,
    ) : DataResult<Nothing>
}

fun <T, R> DataResult<T>.map(transform: (T) -> R): DataResult<R> =
    when (this) {
        is DataResult.Success -> DataResult.Success(transform(value))
        is DataResult.Failure -> this
    }

/** 计数格式化：12300 显示 12.3k，界面元数据统一口径。 */
fun formatCount(count: Int): String =
    when {
        count < 1000 -> count.toString()
        count < 10_000 -> {
            val text = "%.1f".format(count / 1000.0)
            if (text.endsWith(".0")) "${text.dropLast(2)}k" else "${text}k"
        }
        else -> "${count / 1000}k"
    }

/** 相对时间大白话：刚刚、几分钟前、几小时前、几天前、日期。 */
fun formatRelativeTime(
    epochMs: Long,
    nowEpochMs: Long,
): String {
    val diff = nowEpochMs - epochMs
    val minute = 60_000L
    val hour = 60 * minute
    val day = 24 * hour
    return when {
        diff < minute -> "刚刚"
        diff < hour -> "${diff / minute} 分钟前"
        diff < day -> "${diff / hour} 小时前"
        diff < 30 * day -> "${diff / day} 天前"
        else -> {
            val date =
                java.time.Instant
                    .ofEpochMilli(epochMs)
                    .atZone(java.time.ZoneId.systemDefault())
                    .toLocalDate()
            "${date.year}-${"%02d".format(date.monthValue)}-${"%02d".format(date.dayOfMonth)}"
        }
    }
}
