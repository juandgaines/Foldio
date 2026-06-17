package com.plcoding.foldio.sync.presentation

/**
 * User interactions on the Sync tab (W5a-1). Flows into [SyncViewModel.onAction].
 */
sealed interface SyncAction {

    /** User tapped the "Retry" button in the error banner — re-opens the SSE
     *  connection via `SyncRepository.retry()` (AC-006-105). */
    data object OnRetryClick : SyncAction

    /** User selected a scope chip (AC-W5a-1-009). */
    data class OnChipSelected(val chip: SyncScopeChip) : SyncAction

    /**
     * User tapped the × cancel button on an active Transferring row. Aborts the
     * in-flight upload (`UploadRepository.cancel`) and optimistically removes the
     * row from the Transferring section.
     */
    data class OnCancelTransfer(val uploadId: String) : SyncAction

    /** Per-row retry on a Failed row — re-enqueues the upload Worker (AC-W5a-3-039). */
    data class OnRetryFailed(val uploadId: String) : SyncAction

    /** Per-row clear (×) on a Failed row — destructive: cancels and deletes the
     *  durable `pending_uploads` record + temp cipher file (ADR-017). A view-only
     *  removal would reappear on the next `observeActivity()` emission (AC-W5a-3-040). */
    data class OnClearFailed(val uploadId: String) : SyncAction

    /** "Retry all" section action — re-enqueues every failed upload (AC-W5a-3-041). */
    data object OnRetryAllFailed : SyncAction

    /** "Clear all" section action — destructive: cancels and deletes every durable
     *  failed-row record (ADR-017), not a view-only removal (AC-W5a-3-042). */
    data object OnClearAllFailed : SyncAction

    /**
     * User tapped a Conflicts-section row (AC-W5a-4-009). The row looks tappable
     * because it is a future deep-link to the W5' conflict-resolution screen; the
     * VM handler is a no-op until then. Exists now so W5' can replace the no-op
     * without changing the screen contract.
     */
    data class OnConflictClick(val fileId: String) : SyncAction

    /**
     * User tapped the × on a Conflicts-section row — one-tap, local-only discard
     * (`ConflictRepository.discardLocal`): accept the server's version and drop
     * the local edit. No server call, no confirm dialog. The row leaves the feed
     * on the next `observeConflicts()` emission (ADR-017 — feed is the SoT).
     */
    data class OnDiscardConflict(val fileId: String) : SyncAction

    /**
     * User tapped the × on an in-flight download row (W5b / ADR-018). Aborts the
     * download and drops partial bytes (`DownloadRepository.cancelDownload`). The
     * row disappears on the next `observeDownloads()` emission — no optimistic
     * removal (the feed is the single source of truth).
     */
    data class OnCancelDownload(val fileId: String) : SyncAction

    /**
     * User tapped Retry on a FAILED download row (W5b / ADR-018). Re-queues the
     * download for the same version (`DownloadRepository.queueDownload`); the row
     * reclassifies Failed→Queued/Downloading via the next feed emission. Carries
     * the row's resolved [displayName] so the re-queue passes it straight back
     * (ARCH-001: the caller supplies the name; the downloads layer never resolves
     * it from the file-management data layer).
     */
    data class OnRetryDownload(
        val fileId: String,
        val versionId: String,
        val displayName: String,
    ) : SyncAction
}
