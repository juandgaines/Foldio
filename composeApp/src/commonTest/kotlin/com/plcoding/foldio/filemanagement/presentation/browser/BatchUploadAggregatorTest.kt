package com.plcoding.foldio.filemanagement.presentation.browser

import com.plcoding.foldio.upload.domain.UploadTerminalEvent
import com.plcoding.foldio.upload.domain.UploadError
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * R5.2d unit tests for [BatchUploadAggregator] and [BatchUploadState].
 *
 * Covers:
 *  - AC-R5-2d-024..026 — BatchUploadState shape + per-row derivation
 *  - AC-R5-2d-027 — isVisible only flips when batch size > 1
 *  - AC-R5-2d-028 — dismiss is UI-only (rows continue updating)
 *  - AC-R5-2d-029 — startBatch seeds N Queued rows + emits visible state
 */
class BatchUploadAggregatorTest {

    // ---------- AC-R5-2d-029, AC-R5-2d-027 ----------

    @Test
    fun `startBatch with 3 seeds emits 3 Queued rows and isVisible true`() {
        val aggregator = BatchUploadAggregator()
        aggregator.startBatch(
            listOf(
                BatchUploadSeed("u-0", "a.bin"),
                BatchUploadSeed("u-1", "b.bin"),
                BatchUploadSeed("u-2", "c.bin"),
            )
        )

        val state = aggregator.state.value
        assertEquals(3, state.totalCount)
        assertEquals(0, state.doneCount)
        assertEquals(0, state.failedCount)
        assertEquals(0, state.inProgressCount)
        assertTrue(state.isVisible, "batch > 1 must flip isVisible to true")
        assertTrue(state.uploads.all { it.status == UploadRowStatus.Queued })
        // Insertion order preserved.
        assertEquals(listOf("u-0", "u-1", "u-2"), state.uploads.map { it.uploadId })
        assertEquals(listOf("a.bin", "b.bin", "c.bin"), state.uploads.map { it.displayName })
    }

    @Test
    fun `startBatch with single seed does NOT flip isVisible per AC-R5-2d-027`() {
        val aggregator = BatchUploadAggregator()
        aggregator.startBatch(listOf(BatchUploadSeed("u-solo", "solo.bin")))

        val state = aggregator.state.value
        assertEquals(1, state.totalCount)
        assertFalse(state.isVisible, "single-file batch keeps the snackbar path")
    }

    // ---------- onProgress aggregation ----------

    @Test
    fun `onProgress moves Queued row to Uploading with the new fraction`() {
        val aggregator = BatchUploadAggregator()
        aggregator.startBatch(
            listOf(BatchUploadSeed("u-0", "a.bin"), BatchUploadSeed("u-1", "b.bin"))
        )

        aggregator.onProgress("u-0", 0.25f)

        val state = aggregator.state.value
        val row = state.rows.getValue("u-0")
        assertEquals(UploadRowStatus.Uploading, row.status)
        assertEquals(0.25f, row.progressFraction)
        // Sibling row untouched.
        assertEquals(UploadRowStatus.Queued, state.rows.getValue("u-1").status)
        // Aggregates.
        assertEquals(1, state.inProgressCount)
        assertEquals(0, state.doneCount)
    }

    @Test
    fun `onProgress never moves the progress bar backwards`() {
        val aggregator = BatchUploadAggregator()
        aggregator.startBatch(
            listOf(BatchUploadSeed("u-0", "a.bin"), BatchUploadSeed("u-1", "b.bin"))
        )
        aggregator.onProgress("u-0", 0.5f)

        aggregator.onProgress("u-0", 0.1f)

        assertEquals(0.5f, aggregator.state.value.rows.getValue("u-0").progressFraction)
    }

    @Test
    fun `onProgress for unknown uploadId is a no-op`() {
        val aggregator = BatchUploadAggregator()
        aggregator.startBatch(listOf(BatchUploadSeed("u-0", "a.bin"), BatchUploadSeed("u-1", "b.bin")))

        aggregator.onProgress("u-ghost", 0.5f)

        // Aggregate state unchanged.
        assertEquals(0, aggregator.state.value.inProgressCount)
    }

    // ---------- onTerminal ----------

    @Test
    fun `onTerminal Completed marks row Done and updates aggregates`() {
        val aggregator = BatchUploadAggregator()
        aggregator.startBatch(
            listOf(BatchUploadSeed("u-0", "a.bin"), BatchUploadSeed("u-1", "b.bin"))
        )
        aggregator.onProgress("u-0", 0.5f)

        aggregator.onTerminal(UploadTerminalEvent.Completed("u-0", "a.bin"))

        val state = aggregator.state.value
        val row = state.rows.getValue("u-0")
        assertEquals(UploadRowStatus.Done, row.status)
        assertEquals(1f, row.progressFraction, "completed rows show full progress")
        assertEquals(1, state.doneCount)
        assertEquals(0, state.inProgressCount)
    }

    @Test
    fun `onTerminal Failed marks row Failed`() {
        val aggregator = BatchUploadAggregator()
        aggregator.startBatch(
            listOf(BatchUploadSeed("u-0", "a.bin"), BatchUploadSeed("u-1", "b.bin"))
        )

        aggregator.onTerminal(
            UploadTerminalEvent.Failed("u-0", "a.bin", UploadError.FatalUploadProtocol)
        )

        val state = aggregator.state.value
        assertEquals(UploadRowStatus.Failed, state.rows.getValue("u-0").status)
        assertEquals(1, state.failedCount)
    }

    @Test
    fun `onProgress after terminal Done is ignored sticky terminal`() {
        val aggregator = BatchUploadAggregator()
        aggregator.startBatch(listOf(BatchUploadSeed("u-0", "a.bin"), BatchUploadSeed("u-1", "b.bin")))
        aggregator.onTerminal(UploadTerminalEvent.Completed("u-0", "a.bin"))

        aggregator.onProgress("u-0", 0.2f)

        val row = aggregator.state.value.rows.getValue("u-0")
        assertEquals(UploadRowStatus.Done, row.status)
        assertEquals(1f, row.progressFraction)
    }

    // ---------- markRowFailed (un-enqueued path) ----------

    @Test
    fun `markRowFailed transitions row to Failed for an un-enqueued source`() {
        val aggregator = BatchUploadAggregator()
        aggregator.startBatch(
            listOf(BatchUploadSeed("u-0", "a.bin"), BatchUploadSeed("u-1", "b.bin"))
        )

        aggregator.markRowFailed("u-0", UploadError.KeepBothTokenInvalid)

        val state = aggregator.state.value
        assertEquals(UploadRowStatus.Failed, state.rows.getValue("u-0").status)
        assertEquals(1, state.failedCount)
    }

    // ---------- dismiss is UI-only (AC-R5-2d-028) ----------

    @Test
    fun `dismiss flips isVisible false but rows keep updating from terminal events`() {
        val aggregator = BatchUploadAggregator()
        aggregator.startBatch(
            listOf(BatchUploadSeed("u-0", "a.bin"), BatchUploadSeed("u-1", "b.bin"))
        )
        assertTrue(aggregator.state.value.isVisible)

        aggregator.dismiss()
        assertFalse(aggregator.state.value.isVisible)

        // After dismiss the underlying rows must still update — Workers
        // do not stop just because the user hid the sheet.
        aggregator.onTerminal(UploadTerminalEvent.Completed("u-0", "a.bin"))
        val state = aggregator.state.value
        assertFalse(state.isVisible, "dismiss must not be reverted by row updates")
        assertEquals(1, state.doneCount, "terminal event still applied while hidden")
    }
}
