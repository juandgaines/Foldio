package com.plcoding.foldio.filemanagement.presentation.browser

import com.plcoding.foldio.upload.domain.UploadProgressSource

import com.plcoding.foldio.upload.domain.UploadProgressObserver

import com.plcoding.foldio.upload.domain.BackgroundUploadScheduler

/**
 * R5.2d aggregate state for a multi-file upload batch surfaced by
 * `BatchUploadProgressSheet`.
 *
 * Aggregates a `Map<uploadId, UploadRowState>` so individual row updates
 * (terminal events from `UploadProgressObserver`, per-chunk progress from
 * `WorkManagerUploadProgressSource` / `IosUploadProgressObserver`) are
 * O(1) and a `UI` recomposition only has to diff the map values.
 *
 * The aggregate counters ([totalCount], [doneCount], [failedCount],
 * [inProgressCount]) are derived from [rows] — they are stored on the
 * data class purely so Compose recomposition does not have to recompute
 * them on every read. The companion object's [fromRows] factory is the
 * single source of truth for the derivation; ViewModels MUST go through
 * it rather than constructing counters by hand.
 *
 * See `docs/acceptance/r5-2d-multi-file-batch.md` AC-R5-2d-024..028.
 */
data class BatchUploadState(
    val rows: Map<String, UploadRowState>,
    val totalCount: Int,
    val doneCount: Int,
    val failedCount: Int,
    val inProgressCount: Int,
    val isVisible: Boolean,
    // Sync-UI corrections: the persistent ops pill stays visible after a clean
    // completion until the user taps its × (no auto-hide). This flag latches that
    // dismissal; a new batch ([BatchUploadAggregator.beginBatch] / [startBatch])
    // clears it. Distinct from [isVisible] (the retired sheet's >1-row gate).
    val userDismissed: Boolean = false,
) {

    /**
     * Ordered list of rows for rendering — Compose lists need an iteration
     * order that is stable across recompositions. Preserves the order in
     * which rows were inserted into [rows] (`LinkedHashMap` semantics);
     * the VM is responsible for inserting in pick order.
     */
    val uploads: List<UploadRowState> get() = rows.values.toList()

    companion object {
        val Empty: BatchUploadState = BatchUploadState(
            rows = emptyMap(),
            totalCount = 0,
            doneCount = 0,
            failedCount = 0,
            inProgressCount = 0,
            isVisible = false,
        )

        /**
         * Derive a fresh [BatchUploadState] from a `Map<uploadId, UploadRowState>`,
         * recomputing the aggregate counters. [isVisible] and [userDismissed] are
         * preserved from the caller (both are UI-only flags that must not be
         * flipped back by a state update — AC-R5-2d-028 / the persistent-pill
         * dismissal must survive subsequent progress/terminal ticks).
         */
        fun fromRows(
            rows: Map<String, UploadRowState>,
            isVisible: Boolean,
            userDismissed: Boolean = false,
        ): BatchUploadState {
            var done = 0
            var failed = 0
            var inProgress = 0
            for (row in rows.values) {
                when (row.status) {
                    UploadRowStatus.Done -> done++
                    UploadRowStatus.Failed -> failed++
                    UploadRowStatus.Uploading -> inProgress++
                    UploadRowStatus.Queued -> Unit
                }
            }
            return BatchUploadState(
                rows = rows,
                totalCount = rows.size,
                doneCount = done,
                failedCount = failed,
                inProgressCount = inProgress,
                isVisible = isVisible,
                userDismissed = userDismissed,
            )
        }
    }
}

/**
 * R5.2d per-file row in the `BatchUploadProgressSheet`. Carries everything
 * needed to render the row without re-querying the repository:
 *
 *  - [uploadId] — server-issued id (matches `PendingUploadEntity.uploadId`).
 *  - [displayName] — file name for the row label (resolved from
 *    `PickedFile.displayName` at enqueue time).
 *  - [progressFraction] — `0f..1f`, monotonically increasing during
 *    `Uploading`. Always `0f` for [UploadRowStatus.Queued]; always `1f`
 *    for [UploadRowStatus.Done]; last-seen-progress for [UploadRowStatus.Failed].
 *  - [status] — finite-state tag for which action button to render.
 */
data class UploadRowState(
    val uploadId: String,
    val displayName: String,
    val progressFraction: Float,
    val status: UploadRowStatus,
)

/**
 * R5.2d row status. Closed enum so a `when` in the UI is exhaustive without
 * a fallback branch — adding a new status MUST surface as a compile error
 * in every renderer.
 */
enum class UploadRowStatus {
    /** Enqueued via [com.plcoding.foldio.upload.domain.BackgroundUploadScheduler] but no chunk has landed yet. */
    Queued,
    /** Worker / BGTask has started uploading chunks; [UploadRowState.progressFraction] is live. */
    Uploading,
    /** `/uploads/complete` returned `Result.Success` for this row. Terminal. */
    Done,
    /** Worker `Result.failure` or user-initiated row cancel. Terminal. */
    Failed,
}
