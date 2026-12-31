package yuanlai.app.data.repository

import yuanlai.app.core.model.RepoFullName

/**
 * GitHub 设备授权（Device Flow）轮询状态机纯逻辑。
 * 界面展示 userCode 与 verificationUri，用户在浏览器完成授权后
 * 数据层按 interval 轮询令牌端点；本文件只决定下一步动作，可单测。
 */
data class DeviceAuthorization(
    val deviceCode: String,
    val userCode: String,
    val verificationUri: String,
    val expiresAtEpochMs: Long,
    val intervalSeconds: Long,
    val writeAccess: Boolean,
)

enum class DeviceFlowFailure {
    EXPIRED,
    DENIED,
    UNKNOWN,
}

sealed interface PollDecision {
    /** 继续等待后再次轮询；intervalSeconds 为下一次间隔（slow_down 时已加大）。 */
    data class Wait(
        val intervalSeconds: Long,
    ) : PollDecision

    data object Authorized : PollDecision

    data class Failed(
        val reason: DeviceFlowFailure,
    ) : PollDecision
}

/**
 * 根据令牌端点响应决定下一步：
 * authorization_pending 按原间隔继续；slow_down 间隔加 5 秒（官方要求）；
 * expired_token / access_denied 终止；拿到 access_token 即授权成功；
 * 本地设备码已过期时直接终止，不再发请求。
 */
fun nextPollDecision(
    error: String?,
    hasAccessToken: Boolean,
    intervalSeconds: Long,
    nowEpochMs: Long,
    expiresAtEpochMs: Long,
): PollDecision =
    when {
        hasAccessToken -> PollDecision.Authorized
        nowEpochMs >= expiresAtEpochMs ->
            PollDecision.Failed(DeviceFlowFailure.EXPIRED)
        error == "authorization_pending" -> PollDecision.Wait(intervalSeconds)
        error == "slow_down" ->
            PollDecision.Wait(intervalSeconds + SLOW_DOWN_EXTRA_SECONDS)
        error == "expired_token" ->
            PollDecision.Failed(DeviceFlowFailure.EXPIRED)
        error == "access_denied" ->
            PollDecision.Failed(DeviceFlowFailure.DENIED)
        else -> PollDecision.Failed(DeviceFlowFailure.UNKNOWN)
    }

const val SLOW_DOWN_EXTRA_SECONDS = 5L

/** scope 字符串（空格或逗号分隔）解析为集合。 */
fun parseScopes(scope: String?): Set<String> =
    scope
        ?.split(' ', ',')
        ?.map { it.trim() }
        ?.filter { it.isNotEmpty() }
        ?.toSet()
        ?: emptySet()

/**
 * Star 同步差异预览：本机收藏与 GitHub Star 分开保存，
 * 预览只给出三类集合供界面确认，不自动改动任何一侧。
 */
data class StarSyncPreview(
    /** 两边都有。 */
    val both: List<RepoFullName>,
    /** 只有本机收藏（可选择补加 Star）。 */
    val onlyLocal: List<RepoFullName>,
    /** 只有 GitHub Star（可选择导入本机收藏）。 */
    val onlyStarred: List<RepoFullName>,
)

fun computeStarSyncPreview(
    localFavorites: Collection<RepoFullName>,
    starred: Collection<RepoFullName>,
): StarSyncPreview {
    val local = localFavorites.toSet()
    val remote = starred.toSet()

    fun sorted(names: Set<RepoFullName>): List<RepoFullName> = names.sortedBy { it.value.lowercase() }
    return StarSyncPreview(
        both = sorted(local intersect remote),
        onlyLocal = sorted(local - remote),
        onlyStarred = sorted(remote - local),
    )
}
