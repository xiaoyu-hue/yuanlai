package yuanlai.app.data.repository

/**
 * 缓存有效期与请求预算口径，集中定义，禁止散落字面量。
 * 有效期基线见架构文档 10.2；请求预算见 10.3 与实施计划 5.3。
 */
object CachePolicy {
    const val FEED_TTL_MS = 30 * 60 * 1000L
    const val CHANNEL_TTL_MS = 15 * 60 * 1000L
    const val SEARCH_TTL_MS = 10 * 60 * 1000L
    const val RANK_TTL_MS = 2 * 60 * 60 * 1000L
    const val REPO_TTL_MS = 30 * 60 * 1000L
    const val README_TTL_MS = 6 * 60 * 60 * 1000L
    const val SOURCE_TTL_MS = 6 * 60 * 60 * 1000L

    /** 搜索输入防抖。 */
    const val SEARCH_DEBOUNCE_MS = 400L

    fun isFresh(
        fetchedAtEpochMs: Long,
        ttlMs: Long,
        nowEpochMs: Long,
    ): Boolean = nowEpochMs - fetchedAtEpochMs in 0 until ttlMs
}

/**
 * 缓存决策：新鲜直接用；过期且余量充足才条件重验；
 * 过期但余量不足则继续用旧缓存并明示过期，不发请求。
 * 依据 P-02 修正口径：未登录 304 照样扣额度。
 */
enum class CacheDecision {
    USE_CACHE,
    REVALIDATE,
    USE_STALE_CACHE,
    FETCH,
}

fun decideCache(
    hasCache: Boolean,
    fetchedAtEpochMs: Long?,
    ttlMs: Long,
    nowEpochMs: Long,
    canRevalidate: Boolean,
): CacheDecision =
    when {
        !hasCache -> CacheDecision.FETCH
        fetchedAtEpochMs != null &&
            CachePolicy.isFresh(fetchedAtEpochMs, ttlMs, nowEpochMs) ->
            CacheDecision.USE_CACHE
        canRevalidate -> CacheDecision.REVALIDATE
        else -> CacheDecision.USE_STALE_CACHE
    }
