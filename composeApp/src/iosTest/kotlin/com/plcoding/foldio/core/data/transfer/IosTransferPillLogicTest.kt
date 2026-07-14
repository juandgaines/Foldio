package com.plcoding.foldio.core.data.transfer

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Pure-logic coverage for the iOS 26 transfer progress-pill decision surface. The pill's UIKit /
 * `BGContinuedProcessingTask` surface can't run headless (needs the simulator's
 * `_simulateLaunchForTaskWithIdentifier:` lldb hook), so we exercise the side-effect-free seams the
 * runner delegates to: [TransferPillMapper], [TransferPillPolicy], [TransferPillReducer],
 * [TransferPillGuard].
 */
class IosTransferPillLogicTest {

    // ---- fraction -> pill units / label ----

    @Test
    fun completedUnits_maps_and_clamps_fraction() {
        assertEquals(0L, TransferPillMapper.completedUnits(0f))
        assertEquals(50L, TransferPillMapper.completedUnits(0.5f))
        assertEquals(100L, TransferPillMapper.completedUnits(1f))
        assertEquals(0L, TransferPillMapper.completedUnits(-0.4f))
        assertEquals(100L, TransferPillMapper.completedUnits(1.7f))
    }

    @Test
    fun percentLabel_formats_and_clamps() {
        assertEquals("0%", TransferPillMapper.percentLabel(0f))
        assertEquals("42%", TransferPillMapper.percentLabel(0.42f))
        assertEquals("100%", TransferPillMapper.percentLabel(1f))
        assertEquals("100%", TransferPillMapper.percentLabel(2f))
    }

    // ---- start decision ----

    @Test
    fun shouldSubmitPill_requires_foreground_and_ios26() {
        assertTrue(TransferPillPolicy.shouldSubmitPill(isForeground = true, osSupportsPill = true))
        assertFalse(TransferPillPolicy.shouldSubmitPill(isForeground = false, osSupportsPill = true))
        assertFalse(TransferPillPolicy.shouldSubmitPill(isForeground = true, osSupportsPill = false))
        assertFalse(TransferPillPolicy.shouldSubmitPill(isForeground = false, osSupportsPill = false))
    }

    // ---- reducer ----

    @Test
    fun reducer_renders_active_snapshot() {
        val tick = TransferPillReducer.next(
            snapshot = TransferPillSnapshot(title = "report.pdf", fraction = 0.5f),
            cancelledByUser = false,
            consecutiveIdleTicks = 0,
        )
        assertTrue(tick is PillTick.Render)
        assertEquals(50L, tick.completedUnits)
        assertEquals("report.pdf", tick.title)
        assertEquals("50%", tick.label)
    }

    @Test
    fun reducer_keeps_idle_below_grace() {
        val tick = TransferPillReducer.next(
            snapshot = null,
            cancelledByUser = false,
            consecutiveIdleTicks = TransferPillPolicy.IDLE_GRACE_TICKS - 2,
        )
        assertTrue(tick is PillTick.KeepIdle)
    }

    @Test
    fun reducer_ends_success_when_idle_grace_reached() {
        val tick = TransferPillReducer.next(
            snapshot = null,
            cancelledByUser = false,
            // +1 in the reducer crosses the threshold on this tick.
            consecutiveIdleTicks = TransferPillPolicy.IDLE_GRACE_TICKS - 1,
        )
        assertTrue(tick is PillTick.End)
        assertFalse(tick.cancelledByUser)
    }

    @Test
    fun reducer_cancel_takes_precedence_over_active_snapshot() {
        val tick = TransferPillReducer.next(
            snapshot = TransferPillSnapshot(title = "big.zip", fraction = 0.9f),
            cancelledByUser = true,
            consecutiveIdleTicks = 0,
        )
        assertTrue(tick is PillTick.End)
        assertTrue(tick.cancelledByUser)
    }

    // ---- dedup guard ----

    @Test
    fun guard_dedups_until_released() {
        val id = "test.pill.guard"
        TransferPillGuard.release(id) // ensure clean state across test ordering
        assertTrue(TransferPillGuard.tryAcquire(id))
        assertFalse(TransferPillGuard.tryAcquire(id)) // second submit deduped
        TransferPillGuard.release(id)
        assertTrue(TransferPillGuard.tryAcquire(id)) // reusable after release
        TransferPillGuard.release(id)
    }
}
