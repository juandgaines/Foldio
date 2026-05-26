package com.plcoding.foldio.sync.presentation

import com.plcoding.foldio.upload.domain.UploadTerminalEvent

import com.plcoding.foldio.upload.domain.UploadRunningProgress

import com.plcoding.foldio.upload.domain.UploadProgressObserver

import com.plcoding.foldio.upload.domain.BackgroundUploadScheduler

import com.plcoding.foldio.upload.domain.UploadError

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
    val failed: List<SyncFailedRow>,
    val activeCount: Int,
    val doneCount: Int,
    val failedCount: Int,
    val totalCount: Int,
) {

    /**
     * Ordered list of NON-FAILED rows for the "Transferring" section (Queued /
     * Uploading / Done). W5a-3 splits Failed rows out into [failed] so the
     * Transferring section never shows a failed row — the two surfaces own
     * disjoint sets. Compose lists need a stable iteration order across
     * recompositions; this preserves insertion order (`LinkedHashMap`
     * semantics), which the aggregator maintains by first-seen time
     * (AC-W5a-2-014).
     */
    val transfers: List<SyncTransferRow>
        get() = rows.values.filter { it.status != SyncTransferStatus.Failed }

    /**
     * Aggregate fill for the footer pill — the mean of every row's fraction
     * (PERF-003). Derived here so it can never drift from the row map. `0f`
     * when there are no rows (the pill is hidden in that case anyway).
     */
    val aggregateFraction: Float
        get() {
            val transferring = transfers
            return if (transferring.isEmpty()) {
                0f
            } else {
                transferring.sumOf { it.progressFraction.toDouble() }.toFloat() / transferring.size
            }
        }

    companion object {
        val Empty: SyncActivityState = SyncActivityState(
            rows = emptyMap(),
            failed = emptyList(),
            activeCount = 0,
            doneCount = 0,
            failedCount = 0,
            totalCount = 0,
        )

        /**
         * Derive a fresh [SyncActivityState] from a `Map<uploadId, SyncTransferRow>`,
         * recomputing every aggregate counter. [activeCount] counts only
         * non-terminal rows (`Queued` / `Uploading`) — it is the value wired to
         * the "Transferring" scope-chip badge (AC-W5a-2-023). `Failed` rows are
         * split into [failed] (the W5a-3 surface) and counted into [failedCount],
         * but they are NOT part of the Transferring [transfers] list.
         *
         * [errorByUploadId] supplies the optional [UploadError] for each failed
         * row (the aggregator carries it per entry; [rows] only models the visual
         * status). Absent ids map to a `null` error → generic "Upload failed"
         * copy in the UI (AC-W5a-3-003).
         *
         * [failedAtByUploadId] supplies the failure timestamp per failed id. The
         * [failed] list is sorted by it ascending (oldest failure first —
         * AC-W5a-3-004 / WARN-1); absent ids fall back to `0L` (sorts first).
         */
        fun fromRows(
            rows: Map<String, SyncTransferRow>,
            errorByUploadId: Map<String, UploadError?> = emptyMap(),
            failedAtByUploadId: Map<String, Long> = emptyMap(),
        ): SyncActivityState {
            var active = 0
            var done = 0
            var failed = 0
            val failedRows = ArrayList<SyncFailedRow>()
            for (row in rows.values) {
                when (row.status) {
                    SyncTransferStatus.Queued, SyncTransferStatus.Uploading -> active++
                    SyncTransferStatus.Done -> done++
                    SyncTransferStatus.Failed -> {
                        failed++
                        failedRows += SyncFailedRow(
                            uploadId = row.uploadId,
                            displayName = row.displayName,
                            error = errorByUploadId[row.uploadId],
                            failedAtMillis = failedAtByUploadId[row.uploadId] ?: 0L,
                            // Carry the metadata fields through from the transfer
                            // row so the Failed card renders the same
                            // "{folder} · {size} · {reason}" line (sync-rows-spec §3).
                            sizeBytes = row.sizeBytes,
                            parentId = row.parentId,
                            folderName = row.folderName,
                        )
                    }
                }
            }
            return SyncActivityState(
                rows = rows,
                // WARN-1: oldest failure first so failures read in occurrence order.
                failed = failedRows.sortedBy { it.failedAtMillis },
                activeCount = active,
                doneCount = done,
                failedCount = failed,
                totalCount = rows.size,
            )
        }
    }
}

/**
 * W5a-3 per-failure row in the Sync tab "Failed" section. A terminally-failed
 * upload retained by [SyncActivityAggregator] (it does NOT linger-evict like a
 * Done row — it persists until the user retries or clears it).
 *
 *  - [uploadId] — the row key; the id passed to
 *    `BackgroundUploadScheduler.enqueueUpload` on retry.
 *  - [displayName] — file name for the row label.
 *  - [error] — best-effort mapped [UploadError]; `null` when the terminal event
 *    carried no error (the UI maps `null` to a generic "Upload failed" string —
 *    AC-W5a-3-003). The renderer never surfaces crypto / server-internal detail
 *    (SEC-W5a-3-002): mapping goes through `UploadError.toUploadUiText()`.
 */
data class SyncFailedRow(
    val uploadId: String,
    val displayName: String,
    val error: UploadError?,
    /**
     * Epoch-millis at which the `UploadTerminalEvent.Failed` was received
     * (W5a-3 review WARN-1). The Failed section is ordered by this ascending
     * (oldest failure first) so failures read in the order they occurred. A
     * retry → second-failure restamps this so the row re-sorts to the end
     * (AC-W5a-3-004 / AC-W5a-3-020).
     */
    val failedAtMillis: Long,
    /**
     * File byte count for the failed row's `{folder} · {size} · {reason}`
     * metadata line (sync-rows-spec §3). Carried through from the row's last
     * known progress sample; `null` → size segment omitted.
     */
    val sizeBytes: Long? = null,
    /**
     * Destination folder id, used by the VM to resolve [folderName]. `null` for
     * a root-level upload → no folder segment.
     */
    val parentId: String? = null,
    /**
     * Resolved parent folder display name (sync-rows-spec §0). Filled by the
     * VM's parentId→name resolution; `null` until resolved or for root uploads.
     */
    val folderName: String? = null,
)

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
 *  - [sizeBytes] — file byte count for the `{folder} · {size} · {percent}`
 *    metadata line (sync-rows-spec §3). Nullable: the platform producer may not
 *    carry it on every emission (a RUNNING WorkInfo recovered without its
 *    `PendingUpload` row) — the renderer omits the size segment when `null`.
 *  - [parentId] — the upload's destination folder id, used by the VM to resolve
 *    [folderName]. Nullable; `null` means root ("My Files") → no folder segment.
 *  - [folderName] — resolved parent folder display name (sync-rows-spec §0 — the
 *    first metadata segment is the FOLDER name, not a file-type category). Filled
 *    asynchronously by `SyncViewModel`'s parentId→name resolution; `null` until
 *    resolved (or for a root-level upload), in which case the segment is omitted.
 */
data class SyncTransferRow(
    val uploadId: String,
    val displayName: String,
    val progressFraction: Float,
    val status: SyncTransferStatus,
    val sizeBytes: Long? = null,
    val parentId: String? = null,
    val folderName: String? = null,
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
