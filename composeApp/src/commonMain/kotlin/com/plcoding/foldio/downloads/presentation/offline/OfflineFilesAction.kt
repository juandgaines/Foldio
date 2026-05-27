package com.plcoding.foldio.downloads.presentation.offline

/**
 * User interactions on the Offline Files screen (W5b). Flows into
 * [OfflineFilesViewModel.onAction].
 */
sealed interface OfflineFilesAction {

    /** User tapped the system / top-bar back affordance — pops to Settings. */
    data object OnBackClick : OfflineFilesAction

    /**
     * User tapped a row's remove/evict affordance. ADDED on top of the Figma
     * frame (which has no remove control — see `docs/pending/figma-impl-gaps.md`).
     * Evicts the cached ciphertext via `DownloadRepository.evictDownload`; the row
     * disappears from the next `observeDownloads()` emission.
     */
    data class OnRemoveClick(val fileId: String) : OfflineFilesAction

    /**
     * User tapped a row to open the file read-only with an external app
     * ("Open with…", ADR-020). The file is already cached (every row is a
     * COMPLETED download), so the VM calls `ExternalEditor.view` directly with no
     * download-gating. NO_APP / FAILED surface a snackbar via
     * [OfflineFilesEvent.ShowMessage].
     */
    data class OnFileClick(val fileId: String) : OfflineFilesAction
}
