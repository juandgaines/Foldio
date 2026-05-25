package com.plcoding.foldio.sync.presentation

/**
 * W5a-2 aggregate state for the Sync tab "Transferring" section.
 *
 * Holds a `Map<uploadId, SyncTransferRow>` so individual row updates (a chunk
 * of progress, a terminal event) are O(1) and a UI recomposition only diffs
 * the map values. The derived counters ([activeCount], [doneCount] etc.) are
 * stored on the data class purely so Compose does not recompute them on every
 * read — [fromRows] is the single source of truth for the derivation and the
 * aggregator MUST go through it rather than mutating counters by hand
 * (PERF-003: aggregate progress is derived, never a separate mutable counter).
 *
 * Mirrors `filemanagement/presentation/browser/BatchUploadState` so the two
 * upload surfaces (the global batch sheet and this Sync feed) share the same
 * derivation discipline. They stay separate types on a lifecycle/scope axis:
 * the batch sheet tracks the CURRENT picked batch, while this feed tracks ALL
 * of this device's in-flight uploads continuously (see ADR-016). Both show
 * this device's uploads only — in-flight progress is a local concern
 * (DEV-W5a-2-003); other devices' uploads are not surfaced here.
 *
 * See `docs/acceptance-criteria/AC-W5a-2-transfers-feed.md`.
 */
data class SyncActivityState(
    val rows: Map<String, SyncTransferRow>,
    val activeCount: Int,
    val doneCount: Int,
    val failedCount: Int,
    val totalCount: Int,
) {

    /**
     * Ordered list of rows for rendering. Compose lists need a stable iteration
     * order across recompositions; this preserves insertion order
     * (`LinkedHashMap` semantics), which the aggregator maintains by first-seen
     * time (AC-W5a-2-014).
     */
    val transfers: List<SyncTransferRow> get() = rows.values.toList()

    /**
     * Aggregate fill for the footer pill — the mean of every row's fraction
     * (PERF-003). Derived here so it can never drift from the row map. `0f`
     * when there are no rows (the pill is hidden in that case anyway).
     */
    val aggregateFraction: Float
        get() = if (rows.isEmpty()) {
            0f
        } else {
            rows.values.sumOf { it.progressFraction.toDouble() }.toFloat() / rows.size
        }

    companion object {
        val Empty: SyncActivityState = SyncActivityState(
            rows = emptyMap(),
            activeCount = 0,
            doneCount = 0,
            failedCount = 0,
            totalCount = 0,
        )

        /**
         * Derive a fresh [SyncActivityState] from a `Map<uploadId, SyncTransferRow>`,
         * recomputing every aggregate counter. [activeCount] counts only
         * non-terminal rows (`Queued` / `Uploading`) — it is the value wired to
         * the "Transferring" scope-chip badge (AC-W5a-2-023).
         */
        fun fromRows(rows: Map<String, SyncTransferRow>): SyncActivityState {
            var active = 0
            var done = 0
            var failed = 0
            for (row in rows.values) {
                when (row.status) {
                    SyncTransferStatus.Queued, SyncTransferStatus.Uploading -> active++
                    SyncTransferStatus.Done -> done++
                    SyncTransferStatus.Failed -> failed++
                }
            }
            return SyncActivityState(
                rows = rows,
                activeCount = active,
                doneCount = done,
                failedCount = failed,
                totalCount = rows.size,
            )
        }
    }
}

/**
 * W5a-2 per-transfer row in the Sync tab "Transferring" section. Every row is
 * one of THIS device's in-flight uploads (in-flight progress is local-only —
 * DEV-W5a-2-003).
 *
 *  - [uploadId] — server-issued id; the row key, sourced from the local
 *    `UploadProgressObserver` feed.
 *  - [displayName] — file name for the row label (from
 *    `UploadRunningProgress.displayName` / `UploadTerminalEvent.displayName`).
 *  - [progressFraction] — `0f..1f`, monotonically increasing while uploading.
 *  - [status] — finite-state tag; closed enum so the UI `when` is exhaustive.
 */
data class SyncTransferRow(
    val uploadId: String,
    val displayName: String,
    val progressFraction: Float,
    val status: SyncTransferStatus,
)

/**
 * W5a-2 transfer row status. Closed enum so a `when` in the UI is exhaustive
 * without a fallback branch — adding a status surfaces as a compile error in
 * every renderer.
 */
enum class SyncTransferStatus {
    /** Seen but no chunk progress has landed yet. */
    Queued,
    /** Chunks are flowing; [SyncTransferRow.progressFraction] is live. */
    Uploading,
    /** Upload completed. Terminal — lingers briefly then evicts. */
    Done,
    /** Upload failed. Terminal — handed off to the W5a-3 Failed section. */
    Failed,
}
