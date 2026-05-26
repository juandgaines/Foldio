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

    /** Per-row clear (×) on a Failed row — view-only removal (AC-W5a-3-040). */
    data class OnClearFailed(val uploadId: String) : SyncAction

    /** "Retry all" section action — re-enqueues every failed upload (AC-W5a-3-041). */
    data object OnRetryAllFailed : SyncAction

    /** "Clear all" section action — view-only removal of all failed rows (AC-W5a-3-042). */
    data object OnClearAllFailed : SyncAction
}
