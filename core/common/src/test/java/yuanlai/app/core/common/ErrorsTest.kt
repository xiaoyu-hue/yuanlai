package yuanlai.app.core.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ErrorsTest {
    @Test
    fun `format count`() {
        assertEquals("999", formatCount(999))
        assertEquals("1k", formatCount(1000))
        assertEquals("12k", formatCount(12300))
        assertEquals("9.5k", formatCount(9500))
    }

    @Test
    fun `relative time`() {
        val now = 1_700_000_000_000L
        assertEquals("刚刚", formatRelativeTime(now - 30_000, now))
        assertEquals("5 分钟前", formatRelativeTime(now - 5 * 60_000, now))
        assertEquals("3 小时前", formatRelativeTime(now - 3 * 3_600_000, now))
        assertEquals("2 天前", formatRelativeTime(now - 2 * 86_400_000, now))
    }

    @Test
    fun `error retryable flags`() {
        assertFalse(YuanlaiError.RateLimited(null).retryable)
        assertTrue(YuanlaiError.NetworkTimeout().retryable)
        assertFalse(YuanlaiError.NotFound().retryable)
    }
}
