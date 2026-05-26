package com.plcoding.foldio.sync.presentation

import com.plcoding.foldio.upload.domain.UploadActivity
import com.plcoding.foldio.upload.domain.UploadActivityStatus
import com.plcoding.foldio.upload.domain.UploadError
import com.plcoding.foldio.upload.domain.UploadRunningProgress
import com.plcoding.foldio.upload.domain.UploadTerminalEvent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Unit tests for [SyncActivityAggregator] (W5a durable feed — ADR-017). The
 * aggregator is now a thin projection holder: [SyncActivityAggregator.setActivity]
 * takes the full durable [UploadActivity] snapshot and folds it into one
 * [SyncActivityState]. There is no per-row bookkeeping, no clock, no Done-linger
 * machinery — a re-emission fully describes the new state.
 *
 * Covers the projection rules:
 *  - Queued / Uploading -> Transferring rows; Failed -> the Failed list.
 *  - derived counts (activeCount = uploading, queuedCount, failedCount, totalCount).
 *  - no Done state (a completed upload simply isn't in the feed).
 *  - a re-emission replaces the prior snapshot wholesale (the durable feed is the
 *    single source of truth — Clear/Retry flow back through observeActivity).
 *  - metadata fields (sizeBytes / parentId) thread onto the rows.
 *  - errorCode threads onto Failed rows.
 */
class SyncActivityAggregatorTest {

    private val aggregator = SyncActivityAggregator()

    private val current get() = aggregator.state.value

    private fun uploading(id: String, name: String = "$id.png", fraction: Float = 0.5f) =
        UploadActivity(
            uploadId = id,
            displayName = name,
            status = UploadActivityStatus.Uploading,
            fraction = fraction,
        )

    private fun queued(id: String, name: String = "$id.png") =
        UploadActivity(uploadId = id, displayName = name, status = UploadActivityStatus.Queued)

    private fun failed(id: String, name: String = "$id.png", code: String? = null) =
        UploadActivity(
            uploadId = id,
            displayName = name,
            status = UploadActivityStatus.Failed,
            errorCode = code,
        )

    // region projection

    @Test
    fun `empty activity yields the empty state`() {
        aggregator.setActivity(emptyList())
        assertEquals(SyncActivityState.Empty, current)
    }

    @Test
    fun `uploading and queued activities populate the transferring list`() {
        aggregator.setActivity(listOf(uploading("u1", fraction = 0.4f), queued("u2")))

        assertEquals(listOf("u1", "u2"), current.transfers.map { it.uploadId })
        assertEquals(SyncTransferStatus.Uploading, current.rows.getValue("u1").status)
        assertEquals(SyncTransferStatus.Queued, current.rows.getValue("u2").status)
        assertEquals(0.4f, current.rows.getValue("u1").progressFraction)
        // Queued rows carry no live fraction.
        assertEquals(0f, current.rows.getValue("u2").progressFraction)
    }

    @Test
    fun `failed activities are split into the failed list with their error code`() {
        aggregator.setActivity(listOf(failed("f1", code = "FILE_TOO_LARGE")))

        // Not in the Transferring list...
        assertTrue(current.transfers.isEmpty())
        // ...but in the Failed list with its persisted code.
        assertEquals(1, current.failed.size)
        assertEquals("f1", current.failed.first().uploadId)
        assertEquals("FILE_TOO_LARGE", current.failed.first().errorCode)
    }

    @Test
    fun `failed activity with a null error code keeps it null`() {
        aggregator.setActivity(listOf(failed("f1", code = null)))
        assertNull(current.failed.first().errorCode)
    }

    @Test
    fun `incoming list order is preserved`() {
        aggregator.setActivity(listOf(uploading("u3"), uploading("u1"), uploading("u2")))
        assertEquals(listOf("u3", "u1", "u2"), current.transfers.map { it.uploadId })
    }

    @Test
    fun `progress fraction is clamped to 0 to 1`() {
        aggregator.setActivity(listOf(uploading("u1", fraction = 2.5f), uploading("u2", fraction = -1f)))
        assertEquals(1f, current.rows.getValue("u1").progressFraction)
        assertEquals(0f, current.rows.getValue("u2").progressFraction)
    }

    @Test
    fun `metadata fields thread onto the rows`() {
        aggregator.setActivity(
            listOf(
                UploadActivity(
                    uploadId = "u1",
                    displayName = "a.png",
                    sizeBytes = 2_200_000L,
                    parentId = "p1",
                    status = UploadActivityStatus.Uploading,
                    fraction = 0.5f,
                ),
            ),
        )
        val row = current.rows.getValue("u1")
        assertEquals(2_200_000L, row.sizeBytes)
        assertEquals("p1", row.parentId)
    }

    @Test
    fun `failed row carries its size and parent through`() {
        aggregator.setActivity(
            listOf(
                UploadActivity(
                    uploadId = "f1",
                    displayName = "a.png",
                    sizeBytes = 4_096L,
                    parentId = "p1",
                    status = UploadActivityStatus.Failed,
                    errorCode = "CHECKSUM_MISMATCH",
                ),
            ),
        )
        val failedRow = current.failed.single()
        assertEquals(4_096L, failedRow.sizeBytes)
        assertEquals("p1", failedRow.parentId)
    }

    // endregion

    // region re-emission (durable feed is the single source of truth)

    @Test
    fun `a re-emission replaces the prior snapshot wholesale`() {
        aggregator.setActivity(listOf(uploading("u1"), failed("f1")))
        assertEquals(1, current.transfers.size)
        assertEquals(1, current.failed.size)

        // A row that completed leaves the feed (its pending_uploads row is deleted);
        // a re-enqueued failed row reclassifies to Uploading. The new snapshot fully
        // describes the state — no stale rows survive.
        aggregator.setActivity(listOf(uploading("f1")))

        assertNull(current.rows["u1"])
        assertEquals(0, current.failed.size)
        assertEquals(SyncTransferStatus.Uploading, current.rows.getValue("f1").status)
    }

    @Test
    fun `clearing the feed empties both sections`() {
        aggregator.setActivity(listOf(uploading("u1"), failed("f1")))
        aggregator.setActivity(emptyList())

        assertTrue(current.transfers.isEmpty())
        assertTrue(current.failed.isEmpty())
        assertEquals(0, current.totalCount)
    }

    // endregion

    // region derived counts

    @Test
    fun `active count is uploading-only and queued count is the queued subset`() {
        aggregator.setActivity(
            listOf(uploading("u1"), uploading("u2"), queued("q1"), failed("f1")),
        )

        assertEquals(2, current.activeCount)
        assertEquals(1, current.queuedCount)
        assertEquals(1, current.failedCount)
        assertEquals(4, current.totalCount)
    }

    @Test
    fun `aggregate fraction is the mean of uploading rows only`() {
        // designer Ruling 2 — Queued is NOT "in progress". Its 0f fraction must NOT
        // drag the active-progress mean down, so the aggregate is the mean over the
        // UPLOADING subset alone: one 0.8 uploading row + a queued row -> 0.8, not 0.4.
        aggregator.setActivity(listOf(uploading("u1", fraction = 0.8f), queued("q1")))
        assertEquals(0.8f, current.aggregateFraction)
    }

    @Test
    fun `aggregate fraction is zero with no uploading rows`() {
        // Neither failed nor queued rows are uploading, so the active-progress mean
        // is 0f (the pill that reads it is hidden in this all-queued/failed state).
        aggregator.setActivity(listOf(failed("f1"), queued("q1")))
        assertEquals(0f, current.aggregateFraction)
    }

    @Test
    fun `all-queued snapshot reports zero active count so the pill stays hidden`() {
        // designer Ruling 2 — the footer pill's visibility predicate is
        // uploadingCount > 0 || failedCount > 0. An all-queued snapshot must report
        // activeCount == 0 (and failedCount == 0) so the pill is hidden rather than
        // announcing a nonsensical "Syncing 0 of N".
        aggregator.setActivity(listOf(queued("q1"), queued("q2")))

        assertEquals(0, current.activeCount)
        assertEquals(2, current.queuedCount)
        assertEquals(0, current.failedCount)
        assertEquals(2, current.totalCount)
        // The two per-bucket section lists that drive the headers: nothing under
        // "Transferring", both rows under "Queued".
        assertTrue(current.uploading.isEmpty())
        assertEquals(2, current.queued.size)
    }

    // endregion
}
