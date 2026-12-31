package yuanlai.app.data.repository

import org.junit.Assert.assertEquals
import org.junit.Test

class CachePolicyTest {
    private val now = 1_700_000_000_000L
    private val ttl = CachePolicy.REPO_TTL_MS

    @Test
    fun `no cache fetches`() {
        assertEquals(
            CacheDecision.FETCH,
            decideCache(false, null, ttl, now, canRevalidate = true),
        )
    }

    @Test
    fun `fresh cache used without request`() {
        assertEquals(
            CacheDecision.USE_CACHE,
            decideCache(true, now - 1000, ttl, now, canRevalidate = false),
        )
    }

    @Test
    fun `stale cache revalidates when quota allows`() {
        assertEquals(
            CacheDecision.REVALIDATE,
            decideCache(true, now - ttl - 1000, ttl, now, canRevalidate = true),
        )
    }

    @Test
    fun `stale cache kept when quota tight`() {
        // P-02 修正口径：未登录 304 照样扣额度，余量不足不发重验请求
        assertEquals(
            CacheDecision.USE_STALE_CACHE,
            decideCache(true, now - ttl - 1000, ttl, now, canRevalidate = false),
        )
    }
}
