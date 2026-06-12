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

    data class OnOverflowClick(val fileId: String) : OfflineFilesAction

    /**
     * "Edit" — opens the cached offline copy in an external editor via
     * `ExternalEditor.edit`; a save mints a new version (#290).
     */
    data class OnEditClick(val fileId: String) : OfflineFilesAction

    data object DismissActionsSheet : OfflineFilesAction
}
