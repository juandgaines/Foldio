package com.plcoding.foldio.downloads.presentation.offline

/**
 * User interactions on the Offline Files screen (W5b). Flows into
 * [OfflineFilesViewModel.onAction].
 */
sealed interface OfflineFilesAction {

    /** User tapped the system / top-bar back affordance — pops to Settings. */
    data object OnBackClick : OfflineFilesAction

    /**
     * "Remove from offline" — evicts the cached ciphertext via
     * `DownloadRepository.evictDownload`; the row leaves on the next
     * `observeDownloads()` emission. (#261)
     */
    data class OnRemoveClick(val fileId: String) : OfflineFilesAction

    /** Row kebab tapped — opens the actions sheet for that row. (#146) */
    data class OnOverflowClick(val fileId: String) : OfflineFilesAction

    /** Dismiss the actions sheet. */
    data object DismissActionsSheet : OfflineFilesAction
}
