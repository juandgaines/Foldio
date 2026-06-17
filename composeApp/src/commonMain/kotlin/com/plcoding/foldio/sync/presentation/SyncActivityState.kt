package com.plcoding.foldio.sync.presentation

import com.plcoding.foldio.upload.domain.BackgroundUploadScheduler
import com.plcoding.foldio.upload.domain.UploadActivity
import com.plcoding.foldio.upload.domain.UploadActivityStatus
import com.plcoding.foldio.upload.domain.UploadError
import com.plcoding.foldio.upload.domain.UploadProgressObserver
import com.plcoding.foldio.upload.domain.UploadRunningProgress
import com.plcoding.foldio.upload.domain.UploadTerminalEvent

/**
 * W5a durable-feed (ADR-017) aggregate state for the Sync tab's
 * Transferring / Queued / Failed feed.
 *
 * Holds a `Map<uploadId, SyncTransferRow>` so a UI recomposition only diffs the
 * map values. The derived counters ([activeCount], [queuedCount] etc.) are
 * stored on the data class purely so Compose does not recompute them on every
 * read — [fromActivities] is the single source of truth for the derivation and
 * the aggregator MUST go through it (PERF-003: aggregate progress is derived,
 * never a separate mutable counter).
 *
 * Mirrors `filemanagement/presentation/browser/BatchUploadState` so the two
 * upload surfaces (the global batch sheet and this Sync feed) share the same
 * derivation discipline. They stay separate on a lifecycle/scope axis: the batch
 * sheet tracks the CURRENT picked batch from the live progress streams, while
 * this feed projects the DURABLE `pending_uploads` snapshot (`observeActivity()`)
 * so failed / queued / in-flight uploads survive process death (ADR-017).
 *
 * There is **no Done state** (ADR-017): a completed upload's `pending_uploads`
 * row is deleted, so it simply disappears from the feed.
 *
 * See `docs/acceptance-criteria/AC-W5a-2-transfers-feed.md`.
 */
data class SyncActivityState(
    val rows: Map<String, SyncTransferRow>,
    val failed: List<SyncFailedRow>,
    val activeCount: Int,
    val queuedCount: Int,
    val failedCount: Int,
    val totalCount: Int,
) {

    /**
     * Ordered list of NON-FAILED rows (Uploading + Queued). Failed rows are split
     * out into [failed] so this set never shows a failed row — the two surfaces
     * own disjoint sets. Preserves insertion order (`LinkedHashMap` semantics),
     * which [fromActivities] maintains from the durable feed's order.
     *
     * Computed ONCE and cached as a `val` (not a getter) so grouping into the
     * [uploading] / [queued] section buckets does not re-scan the row map per read
     * (code-review note 2). The Compose body reads [uploading] and [queued]
     * separately to render per-bucket section headers (designer Ruling 1).
     */
    val transfers: List<SyncTransferRow> =
        rows.values.filter { it.status != SyncTransferStatus.Failed }

    /**
     * The Uploading subset of [transfers] — rows under the "Transferring" section
     * header. Derived once from the single [transfers] scan above. Its size equals
     * [activeCount] and drives the Transferring chip + the footer pill's active
     * number.
     */
    val uploading: List<SyncTransferRow> =
        transfers.filter { it.status == SyncTransferStatus.Uploading }

    /**
     * The Queued subset of [transfers] — rows under the "Queued" section header.
     * Derived once from the single [transfers] scan above. Its size equals
     * [queuedCount]. Queued is NOT "in progress": it does not drive the pill's
     * active number and does not make the pill visible (designer Ruling 2).
     */
    val queued: List<SyncTransferRow> =
        transfers.filter { it.status == SyncTransferStatus.Queued }

    /**
     * Aggregate fill for the footer pill — the mean of every UPLOADING row's
     * fraction (PERF-003). Derived from [uploading] (not [transfers]) so a queued
     * row's `0f` fraction never drags the active-progress mean down. `0f` when
     * nothing is uploading (the pill is hidden then anyway).
     */
    val aggregateFraction: Float =
        if (uploading.isEmpty()) {
            0f
        } else {
            uploading.sumOf { it.progressFraction.toDouble() }.toFloat() / uploading.size
        }

    companion object {
        val Empty: SyncActivityState = SyncActivityState(
            rows = emptyMap(),
            failed = emptyList(),
            activeCount = 0,
            queuedCount = 0,
            failedCount = 0,
            totalCount = 0,
        )

        /**
         * Project a durable [UploadActivity] snapshot into a fresh
         * [SyncActivityState], recomputing every aggregate counter.
         *
         *  - `Uploading` / `Queued` activities become Transferring [rows] (both
         *    render in the Transferring section). [activeCount] counts only the
         *    `Uploading` subset — the value wired to the Transferring scope-chip
         *    badge + the footer pill's "Syncing N of M" (sync-rows-spec §9 / §7:
         *    phone-A shows Transferring=2 for two uploading rows, with Queued as a
         *    separate chip). [queuedCount] counts the `Queued` subset → the Queued
         *    chip badge.
         *  - `Failed` activities become [failed] rows; [failedCount] counts them.
         *    The persisted `errorCode` is carried straight onto the row (the UI
         *    maps it via `uploadErrorCodeToUiText(errorCode)`); a `null` code →
         *    generic "Upload failed" copy.
         *
         * The incoming list order is preserved for both surfaces (the platform
         * actuals order `pending_uploads` deterministically). The Failed list is
         * NOT re-sorted here — ordering is the feed's responsibility now that the
         * durable table is the single source of truth.
         */
        fun fromActivities(activities: List<UploadActivity>): SyncActivityState {
            var active = 0
            var queued = 0
            var failed = 0
            val rows = LinkedHashMap<String, SyncTransferRow>(activities.size)
            val failedRows = ArrayList<SyncFailedRow>(activities.size)
            for (activity in activities) {
                rows[activity.uploadId] = activity.toTransferRow()
                when (activity.status) {
                    UploadActivityStatus.Queued -> queued++
                    UploadActivityStatus.Uploading -> active++
                    UploadActivityStatus.Failed -> {
                        failed++
                        failedRows += SyncFailedRow(
                            uploadId = activity.uploadId,
                            displayName = activity.displayName,
                            errorCode = activity.errorCode,
                            sizeBytes = activity.sizeBytes,
                            parentId = activity.parentId,
                            folderName = null,
                        )
                    }
                }
            }
            return SyncActivityState(
                rows = rows,
                failed = failedRows,
                activeCount = active,
                queuedCount = queued,
                failedCount = failed,
                totalCount = activities.size,
            )
        }

        private fun UploadActivity.toTransferRow(): SyncTransferRow = SyncTransferRow(
            uploadId = uploadId,
            displayName = displayName,
            progressFraction = fraction.coerceIn(0f, 1f),
            status = status.asTransferStatus,
            sizeBytes = sizeBytes,
            parentId = parentId,
            folderName = null,
        )
    }
}

/**
 * W5a per-failure row in the Sync tab "Failed" section. A terminally-failed
 * upload whose durable `pending_uploads` row survives (it does NOT linger-evict;
 * it persists across restarts until the user retries or clears it — ADR-017).
 *
 *  - [uploadId] — the row key; the id passed to
 *    `BackgroundUploadScheduler.enqueueUpload` on retry, and to
 *    `UploadRepository.cancel` on clear (which deletes the durable record).
 *  - [displayName] — file name for the row label.
 *  - [errorCode] — the persisted failure-reason code (from `lastErrorCode`);
 *    `null` when the Worker died before persisting one. The UI maps it via
 *    `uploadErrorCodeToUiText(errorCode)` — null/unknown → generic "Upload
 *    failed" (SEC: never surfaces crypto / server-internal detail).
 */
data class SyncFailedRow(
    val uploadId: String,
    val displayName: String,
    val errorCode: String?,
    /**
     * File byte count for the failed row's `{folder} · {size} · {reason}`
     * metadata line (sync-rows-spec §3); `null` → size segment omitted.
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
 * W5a-4 per-conflict row in the Sync tab "Conflicts" section. A single open file-
 * version conflict projected from `ConflictRepository.observeConflicts()`
 * (`status == ConflictRecord.STATUS_DETECTED` / `STATUS_RESOLVING`).
 *
 * Read-only this wave: the row LOOKS tappable (a future W5' deep-link to the
 * resolution screen) but its tap is a stubbed no-op. A conflict is always exactly
 * two versions (`ConflictRecord.mineVersionId` + `theirsVersionId`), so the
 * supporting copy hardcodes "2 versions · tap to resolve" — there is no count
 * field to derive (AMBIGUOUS-001 ruling).
 *
 * SEC-W5a-4-001/002: carries only [fileId] (the row key + future deep-link
 * target) and the resolved [displayName] — never `mineVersionId` / `theirsVersionId`
 * / file content / keys.
 *
 *  - [fileId] — the conflicting file's id; the row key and the future deep-link arg.
 *  - [displayName] — resolved file name for the row label. Falls back to a generic
 *    name when the file is not yet in the local cache (the row is never blocked on
 *    the lookup — mirrors the folder-name resolution pattern).
 */
data class SyncConflictRow(
    val fileId: String,
    val displayName: String,
)

/**
 * W5a per-transfer row in the Sync tab "Transferring" section. Every row is one
 * of THIS device's surviving `pending_uploads` rows projected from the durable
 * feed (`observeActivity()`).
 *
 *  - [uploadId] — server-issued id; the row key.
 *  - [displayName] — file name for the row label.
 *  - [progressFraction] — `0f..1f`; `0f` for Queued, the live value for Uploading.
 *  - [status] — finite-state tag; closed enum so the UI `when` is exhaustive.
 *  - [sizeBytes] — file byte count for the metadata line; nullable → segment omitted.
 *  - [parentId] — destination folder id; `null` means root → no folder segment.
 *  - [folderName] — resolved parent folder display name (sync-rows-spec §0).
 *    Filled asynchronously by `SyncViewModel`'s parentId→name resolution; `null`
 *    until resolved (or for a root-level upload).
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
 * W5a transfer row status. Closed enum so a `when` in the UI is exhaustive
 * without a fallback branch — adding a status surfaces as a compile error in
 * every renderer. There is no `Done` (ADR-017): completion deletes the durable
 * row, so a completed upload never appears in the feed.
 */
enum class SyncTransferStatus {
    /** ENQUEUED / BLOCKED Worker — no chunk progress yet (`progressFraction` 0f). */
    Queued,
    /** Chunks are flowing; [SyncTransferRow.progressFraction] is live. */
    Uploading,
    /** Upload failed. Terminal — surfaced in the W5a Failed section, retryable. */
    Failed,
}

/**
 * W5b per-download row in the Sync tab "Transferring" section (ADR-018 unified
 * transfers). A download is the mirror image of an upload row: same card chrome,
 * a ⬇ direction icon/label instead of ⬆. Projected from
 * `DownloadRepository.observeDownloads()` — a SECOND source feeding the Sync feed
 * alongside the durable upload feed (ADR-017), kept separate so the upload
 * aggregator (a pure projection of `pending_uploads`) is untouched.
 *
 * Unlike uploads, downloads carry their OWN lifecycle on the row
 * ([DownloadState]) rather than splitting Failed into a separate section: the
 * download feed is small (foreground, v1) and a failed download is shown inline
 * with a Retry affordance. A COMPLETED download leaves the IN-FLIGHT feed (it
 * surfaces on the Offline Files screen instead), so the Sync feed only ever
 * renders QUEUED / DOWNLOADING / PAUSED / FAILED download rows.
 *
 *  - [fileId] — the downloaded item's id; the row key + the id passed to
 *    `DownloadRepository.cancelDownload` / `retry` (queueDownload).
 *  - [versionId] — the version being fetched; carried so a Retry re-queues the
 *    same version.
 *  - [displayName] — file name for the row label.
 *  - [state] — the download lifecycle stage (drives icon / progress / actions).
 *  - [progressFraction] — `0f..1f`; the live value while DOWNLOADING, `0f` otherwise.
 *  - [sizeBytes] — plaintext byte count for the metadata line; nullable → omitted.
 */
data class SyncDownloadRow(
    val fileId: String,
    val versionId: String,
    val displayName: String,
    val state: SyncDownloadState,
    val progressFraction: Float,
    val sizeBytes: Long? = null,
)

/**
 * Presentation mirror of `downloads.domain.DownloadState`, minus `COMPLETED`
 * (completed downloads leave the in-flight Sync feed for the Offline Files
 * screen). Closed enum so the row renderer `when` is exhaustive. Kept in the
 * presentation package so the Sync UI never imports the downloads domain enum
 * directly — the VM maps domain → this at the projection boundary.
 */
enum class SyncDownloadState {
    /** Queued, not yet started — no progress. */
    Queued,
    /** Bytes are flowing; [SyncDownloadRow.progressFraction] is live. */
    Downloading,
    /** Paused by the user; resumable. No active progress. */
    Paused,
    /** Download failed. Terminal until retried (re-queued). */
    Failed,
}

/**
 * An in-flight pinned refresh surfaced in the unified transfer feed (#282).
 *
 * Distinct from [SyncDownloadRow]: the file's `downloads` row stays COMPLETED
 * during a refresh, so this is a SEPARATE feed row sourced from `refresh_budget`.
 * A refresh is atomic — there is no progress fraction — so the row renders an
 * indeterminate "Updating…" indicator, never a determinate bar.
 *
 *  - [fileId] — the refreshing file's id; the row key.
 *  - [displayName] — file name for the row label (resolved from the COMPLETED
 *    downloads row by the repository join; falls back to the id if absent).
 *  - [versionNumber] — the target version's display number for the "Updating to
 *    v{N}…" sub-line; null → plain "Updating…".
 */
data class SyncRefreshRow(
    val fileId: String,
    val displayName: String,
    val versionNumber: Int? = null,
)
