package com.plcoding.foldio.sync.presentation

import com.plcoding.foldio.upload.domain.UploadRunningProgress
import com.plcoding.foldio.upload.domain.UploadTerminalEvent
import com.plcoding.foldio.upload.domain.UploadError
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Clock
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

/**
 * Unit tests for [SyncActivityAggregator] (W5a-2). The aggregator folds THIS
 * device's upload feed only — in-flight progress is local-only (ADR-016 +
 * DEV-W5a-2-003), so there is no remote-echo / other-device path to test.
 * Covers the pure aggregation rules:
 *  - monotonic progress (never moves backwards) — AC-W5a-2-006
 *  - terminal handling (Done lingers then evicts, Failed evicts now) — AC-W5a-2-007/008
 *  - progress-after-terminal is ignored (sticky terminal)
 *  - ordering by first-seen — AC-W5a-2-014
 *  - derived counts for the chip badge + pill — AC-W5a-2-018/023, PERF-003
 *
 * Time is driven by an injected [MutableClock] so the Done-linger timeout is
 * deterministic (the aggregator prunes lazily on each mutation).
 */
@OptIn(ExperimentalTime::class)
class SyncActivityAggregatorTest {

    private val clock = MutableClock(0L)
    private val aggregator = SyncActivityAggregator(clock)

    private fun running(id: String, name: String = "$id.png", fraction: Float) =
        UploadRunningProgress(uploadId = id, displayName = name, fraction = fraction)

    private val current get() = aggregator.state.value

    // region monotonic (AC-W5a-2-006)

    @Test
    fun `local progress never moves backwards`() {
        aggregator.onLocalProgress(running("u1", fraction = 0.7f))
        aggregator.onLocalProgress(running("u1", fraction = 0.2f))

        assertEquals(0.7f, current.rows.getValue("u1").progressFraction)
    }

    @Test
    fun `local progress is clamped to 0_1`() {
        aggregator.onLocalProgress(running("u1", fraction = 2.5f))
        assertEquals(1f, current.rows.getValue("u1").progressFraction)

        aggregator.onLocalProgress(running("u2", fraction = -1f))
        assertEquals(0f, current.rows.getValue("u2").progressFraction)
    }

    // endregion

    // region terminal handling (AC-W5a-2-007/008)

    @Test
    fun `completed local upload lingers then evicts after the linger window`() {
        aggregator.onLocalProgress(running("u1", fraction = 0.9f))
        aggregator.onLocalTerminal(UploadTerminalEvent.Completed("u1", "u1.png"))

        // Lingers at 100% so the user sees the tick.
        val done = current.rows.getValue("u1")
        assertEquals(SyncTransferStatus.Done, done.status)
        assertEquals(1f, done.progressFraction)

        // After the linger window, the next mutation prunes it.
        clock.advanceTo(2_000L)
        aggregator.onLocalProgress(running("u2", fraction = 0.1f))
        assertNull(current.rows["u1"])
    }

    @Test
    fun `pruneExpired evicts a lingering Done row with no further activity - BUG-2`() {
        // BUG-2: when the LAST upload completes and no further events arrive, the
        // lazy eviction never fires on its own. pruneExpired() (scheduled by the
        // VM ~linger later) must evict the stuck 100% row on a quiescent feed.
        aggregator.onLocalProgress(running("u1", fraction = 0.95f))
        aggregator.onLocalTerminal(UploadTerminalEvent.Completed("u1", "u1.png"))
        assertEquals(SyncTransferStatus.Done, current.rows.getValue("u1").status)

        // Before the linger elapses, prune is a no-op.
        clock.advanceTo(1_000L)
        aggregator.pruneExpired()
        assertEquals(SyncTransferStatus.Done, current.rows.getValue("u1").status)

        // Past the linger window, prune evicts it without any other event.
        clock.advanceTo(2_200L)
        aggregator.pruneExpired()
        assertNull(current.rows["u1"])
        assertEquals(0, current.transfers.size)
    }

    @Test
    fun `failed local upload is retained in the failed list not the transferring list`() {
        // AC-W5a-3-001 — Failed rows are retained (W5a-3 surface) and split out
        // of the Transferring list (AC-W5a-2-008 preserved).
        aggregator.onLocalProgress(running("u1", fraction = 0.5f))
        aggregator.onLocalTerminal(
            UploadTerminalEvent.Failed("u1", "u1.png", UploadError.FileTooLarge),
        )

        // Not in the Transferring list…
        assertEquals(0, current.transfers.size)
        assertEquals(0, current.activeCount)
        // …but retained in the Failed list with its mapped error.
        assertEquals(1, current.failed.size)
        assertEquals("u1", current.failed.first().uploadId)
        assertEquals("u1.png", current.failed.first().displayName)
        assertEquals(UploadError.FileTooLarge, current.failed.first().error)
        assertEquals(1, current.failedCount)
    }

    @Test
    fun `failed upload without a prior progress row still seeds a failed row`() {
        // ERR-W5a-3-001 — a failure for an id never seen as a Transferring row.
        aggregator.onLocalTerminal(
            UploadTerminalEvent.Failed("u9", "u9.png", error = null),
        )

        assertEquals(1, current.failed.size)
        assertEquals("u9", current.failed.first().uploadId)
        assertNull(current.failed.first().error)
    }

    @Test
    fun `second terminal failure replaces the existing failed row`() {
        // AC-W5a-3-020 / ERR-W5a-3-002 — keyed on uploadId, no duplicate.
        aggregator.onLocalTerminal(
            UploadTerminalEvent.Failed("u1", "u1.png", UploadError.SessionExpired),
        )
        aggregator.onLocalTerminal(
            UploadTerminalEvent.Failed("u1", "u1.png", UploadError.FileTooLarge),
        )

        assertEquals(1, current.failed.size)
        assertEquals(UploadError.FileTooLarge, current.failed.first().error)
    }

    @Test
    fun `failed rows are ordered oldest-failure-first by failedAtMillis`() {
        // WARN-1 / AC-W5a-3-004 — order by FAILURE time, not first-seen time. u3
        // is seen (progress) first but fails last, so it must sort to the end.
        clock.advanceTo(1L)
        aggregator.onLocalProgress(running("u3", fraction = 0.1f))
        clock.advanceTo(2L)
        aggregator.onLocalProgress(running("u1", fraction = 0.1f))
        clock.advanceTo(3L)
        aggregator.onLocalProgress(running("u2", fraction = 0.1f))

        // Fail in the order u1 (t=10), u2 (t=20), u3 (t=30).
        clock.advanceTo(10L)
        aggregator.onLocalTerminal(UploadTerminalEvent.Failed("u1", "u1.png", null))
        clock.advanceTo(20L)
        aggregator.onLocalTerminal(UploadTerminalEvent.Failed("u2", "u2.png", null))
        clock.advanceTo(30L)
        aggregator.onLocalTerminal(UploadTerminalEvent.Failed("u3", "u3.png", null))

        assertEquals(
            listOf("u1", "u2", "u3"),
            current.failed.map { it.uploadId },
        )
        assertEquals(listOf(10L, 20L, 30L), current.failed.map { it.failedAtMillis })
    }

    @Test
    fun `a second failure restamps failedAtMillis and re-sorts to the end`() {
        // WARN-1 / AC-W5a-3-020 — retry → re-fail moves the row to the end.
        clock.advanceTo(10L)
        aggregator.onLocalTerminal(UploadTerminalEvent.Failed("u1", "u1.png", null))
        clock.advanceTo(20L)
        aggregator.onLocalTerminal(UploadTerminalEvent.Failed("u2", "u2.png", null))

        // u1 was oldest; it re-fails at t=30 → now newest.
        clock.advanceTo(30L)
        aggregator.onLocalTerminal(UploadTerminalEvent.Failed("u1", "u1.png", null))

        assertEquals(
            listOf("u2", "u1"),
            current.failed.map { it.uploadId },
        )
        assertEquals(30L, current.failed.last().failedAtMillis)
    }

    @Test
    fun `failed rows do not linger-evict on later mutations`() {
        // AC-W5a-3-001 — unlike Done rows, Failed rows persist past the linger
        // window (only retry / clear remove them).
        aggregator.onLocalTerminal(
            UploadTerminalEvent.Failed("u1", "u1.png", UploadError.FileTooLarge),
        )
        clock.advanceTo(10_000L)
        aggregator.onLocalProgress(running("u2", fraction = 0.1f))

        assertEquals(1, current.failed.size)
        assertEquals(1, current.transfers.size)
    }

    @Test
    fun `retry removes the failed row optimistically`() {
        aggregator.onLocalTerminal(
            UploadTerminalEvent.Failed("u1", "u1.png", UploadError.FileTooLarge),
        )
        aggregator.retry("u1")

        assertEquals(0, current.failed.size)
        assertNull(current.rows["u1"])
    }

    @Test
    fun `clear removes only the targeted failed row`() {
        aggregator.onLocalTerminal(UploadTerminalEvent.Failed("u1", "u1.png", null))
        aggregator.onLocalTerminal(UploadTerminalEvent.Failed("u2", "u2.png", null))
        aggregator.clear("u1")

        assertEquals(listOf("u2"), current.failed.map { it.uploadId })
    }

    @Test
    fun `retryAll removes every failed row`() {
        aggregator.onLocalTerminal(UploadTerminalEvent.Failed("u1", "u1.png", null))
        aggregator.onLocalTerminal(UploadTerminalEvent.Failed("u2", "u2.png", null))
        aggregator.retryAll()

        assertEquals(0, current.failed.size)
    }

    @Test
    fun `clearAll removes every failed row but leaves transferring rows`() {
        aggregator.onLocalProgress(running("u1", fraction = 0.3f))
        aggregator.onLocalTerminal(UploadTerminalEvent.Failed("u2", "u2.png", null))
        aggregator.onLocalTerminal(UploadTerminalEvent.Failed("u3", "u3.png", null))
        aggregator.clearAll()

        assertEquals(0, current.failed.size)
        assertEquals(1, current.transfers.size)
        assertEquals("u1", current.transfers.first().uploadId)
    }

    @Test
    fun `clear on a non-failed id never evicts an active transferring row`() {
        aggregator.onLocalProgress(running("u1", fraction = 0.3f))
        aggregator.clear("u1")

        // u1 is Uploading, not Failed — clear is a no-op for it.
        assertEquals(1, current.transfers.size)
        assertEquals(SyncTransferStatus.Uploading, current.rows.getValue("u1").status)
    }

    @Test
    fun `cancelTransfer removes an active row optimistically`() {
        // sync-row-v2 §4b — the inverse of retry: cancelTransfer drops a
        // Queued/Uploading row from the view.
        aggregator.onLocalProgress(running("u1", fraction = 0.4f))
        assertEquals(1, current.transfers.size)

        aggregator.cancelTransfer("u1")

        assertEquals(0, current.transfers.size)
        assertNull(current.rows["u1"])
    }

    @Test
    fun `cancelTransfer never evicts a failed row`() {
        // Only active rows are cancellable; a Failed row is owned by the Failed
        // section's retry/clear and must survive a stray cancel.
        aggregator.onLocalTerminal(UploadTerminalEvent.Failed("u1", "u1.png", null))
        aggregator.cancelTransfer("u1")

        assertEquals(1, current.failed.size)
        assertEquals(SyncTransferStatus.Failed, current.rows.getValue("u1").status)
    }

    @Test
    fun `progress passes sizeBytes and parentId through to the row`() {
        // sync-row-v2 §3 — the metadata fields thread from UploadRunningProgress
        // onto the row so the UI can render "{folder} · {size} · {percent}".
        aggregator.onLocalProgress(
            UploadRunningProgress(
                uploadId = "u1",
                displayName = "a.png",
                fraction = 0.5f,
                sizeBytes = 2_200_000L,
                parentId = "p1",
            ),
        )

        val row = current.rows.getValue("u1")
        assertEquals(2_200_000L, row.sizeBytes)
        assertEquals("p1", row.parentId)
    }

    @Test
    fun `metadata fields persist when a later progress sample drops them`() {
        // The producer may omit size/parentId on a later emission; the last known
        // non-null value is kept so the row's metadata doesn't flicker.
        aggregator.onLocalProgress(
            UploadRunningProgress("u1", "a.png", 0.3f, sizeBytes = 100L, parentId = "p1"),
        )
        aggregator.onLocalProgress(
            UploadRunningProgress("u1", "a.png", 0.6f, sizeBytes = null, parentId = null),
        )

        val row = current.rows.getValue("u1")
        assertEquals(100L, row.sizeBytes)
        assertEquals("p1", row.parentId)
    }

    @Test
    fun `failed row carries over size and parent from the prior uploading row`() {
        // sync-row-v2 §3 + lead note: UploadTerminalEvent.Failed carries only
        // (uploadId, displayName, error) — no size/parent. When the row was
        // Uploading first, the Failed row must inherit its sizeBytes/parentId so
        // the metadata line still reads "{folder} · {size} · {reason}".
        aggregator.onLocalProgress(
            UploadRunningProgress("u1", "a.png", 0.5f, sizeBytes = 4_096L, parentId = "p1"),
        )
        aggregator.onLocalTerminal(
            UploadTerminalEvent.Failed("u1", "a.png", UploadError.FileTooLarge),
        )

        val failed = current.failed.single()
        assertEquals(4_096L, failed.sizeBytes)
        assertEquals("p1", failed.parentId)
    }

    @Test
    fun `fast-failed row with no prior uploading entry leaves size and parent null`() {
        // The fast-fail path (terminal arrives with no prior Uploading entry) has
        // no size/parent to carry — the Failed row keeps them null and the UI
        // renders just the error tail (no stray separator).
        aggregator.onLocalTerminal(
            UploadTerminalEvent.Failed("u1", "a.png", UploadError.FileTooLarge),
        )

        val failed = current.failed.single()
        assertNull(failed.sizeBytes)
        assertNull(failed.parentId)
    }

    @Test
    fun `progress after terminal is ignored`() {
        aggregator.onLocalProgress(running("u1", fraction = 0.5f))
        aggregator.onLocalTerminal(UploadTerminalEvent.Completed("u1", "u1.png"))
        aggregator.onLocalProgress(running("u1", fraction = 0.6f))

        assertEquals(SyncTransferStatus.Done, current.rows.getValue("u1").status)
        assertEquals(1f, current.rows.getValue("u1").progressFraction)
    }

    @Test
    fun `completed upload without a prior progress row still seeds a Done row`() {
        // A fast Worker can fire Completed before any running sample landed.
        aggregator.onLocalTerminal(UploadTerminalEvent.Completed("u1", "u1.png"))

        val row = current.rows.getValue("u1")
        assertEquals(SyncTransferStatus.Done, row.status)
        assertEquals(1f, row.progressFraction)
    }

    // endregion

    // region ordering (AC-W5a-2-014)

    @Test
    fun `rows are ordered by first-seen time`() {
        clock.advanceTo(1L)
        aggregator.onLocalProgress(running("u1", fraction = 0.1f))
        clock.advanceTo(2L)
        aggregator.onLocalProgress(running("u2", fraction = 0.1f))
        clock.advanceTo(3L)
        aggregator.onLocalProgress(running("u3", fraction = 0.1f))
        // A later progress sample for u1 must NOT move it to the end.
        clock.advanceTo(4L)
        aggregator.onLocalProgress(running("u1", fraction = 0.5f))

        assertEquals(
            listOf("u1", "u2", "u3"),
            current.transfers.map { it.uploadId },
        )
    }

    // endregion

    // region derived counts (AC-W5a-2-018/023, PERF-003)

    @Test
    fun `active count excludes terminal rows`() {
        aggregator.onLocalProgress(running("u1", fraction = 0.5f))
        aggregator.onLocalProgress(running("u2", fraction = 0.2f))
        aggregator.onLocalTerminal(UploadTerminalEvent.Completed("u2", "u2.png"))

        assertEquals(1, current.activeCount)
        assertEquals(1, current.doneCount)
        assertEquals(2, current.totalCount)
    }

    @Test
    fun `aggregate fraction is the mean of row fractions`() {
        aggregator.onLocalProgress(running("u1", fraction = 0.2f))
        aggregator.onLocalProgress(running("u2", fraction = 0.8f))

        assertEquals(0.5f, current.aggregateFraction)
    }

    // endregion
}

@OptIn(ExperimentalTime::class)
private class MutableClock(initialMs: Long) : Clock {
    private var nowMs: Long = initialMs
    fun advanceTo(ms: Long) { nowMs = ms }
    override fun now(): Instant = Instant.fromEpochMilliseconds(nowMs)
}
