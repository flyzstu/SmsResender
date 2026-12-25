package cn.wx2020.smsresender

import cn.wx2020.smsresender.core.IngestPolicy
import cn.wx2020.smsresender.data.model.ForwardStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 覆盖「回扫补发近 7 天未转发短信」策略及其配套防线。 */
class IngestPolicyTest {

    private val now = 1_700_000_000_000L
    private val day = 24L * 60 * 60 * 1000

    @Test
    fun `7天内放行7天外只归档`() {
        assertTrue(IngestPolicy.shouldForwardOnCatchUp(now - 6 * day, now))
        assertTrue("窗口边界内侧放行", IngestPolicy.shouldForwardOnCatchUp(now - IngestPolicy.BACKFILL_WINDOW_MS, now))
        assertFalse("超过 7 天只归档", IngestPolicy.shouldForwardOnCatchUp(now - IngestPolicy.BACKFILL_WINDOW_MS - 1, now))
    }

    @Test
    fun `5分钟上界容差`() {
        assertTrue(IngestPolicy.shouldForwardOnCatchUp(now + 4 * 60_000L, now))
        assertFalse("超前超过 5 分钟不放行", IngestPolicy.shouldForwardOnCatchUp(now + IngestPolicy.FUTURE_TOLERANCE_MS + 1, now))
    }

    @Test
    fun `SKIPPED不回炉SUCCESS也不回炉`() {
        assertFalse("归档记录永不回炉", IngestPolicy.shouldRequeueExisting(ForwardStatus.SKIPPED))
        assertFalse("成功记录永不回炉", IngestPolicy.shouldRequeueExisting(ForwardStatus.SUCCESS))
        assertTrue(IngestPolicy.shouldRequeueExisting(ForwardStatus.PENDING))
        assertTrue(IngestPolicy.shouldRequeueExisting(ForwardStatus.FAILED))
    }

    @Test
    fun `开关关闭时不转发`() {
        assertFalse("开关关闭完全退回只归档", IngestPolicy.shouldForwardOnCatchUp(now, now, replayEnabled = false))
        assertTrue(IngestPolicy.shouldForwardOnCatchUp(now, now, replayEnabled = true))
    }

    @Test
    fun `单次上限20条且按receivedAt升序取最旧`() {
        // 模拟 45 条 stuck 记录，id 越大越新
        val stuck = (1..45).map { id -> id to (now - (46 - id) * 60_000L) }
        val picked = stuck
            .filter { IngestPolicy.shouldForwardOnCatchUp(it.second, now) }
            .sortedBy { it.second }
            .take(IngestPolicy.MAX_STUCK_REQUEUE_PER_SCAN)

        assertEquals(20, picked.size)
        assertEquals("取最旧的 20 条（id 1..20）", (1..20).toList(), picked.map { it.first })
    }
}
