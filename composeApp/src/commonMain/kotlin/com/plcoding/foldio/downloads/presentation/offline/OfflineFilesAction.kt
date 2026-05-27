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
}
