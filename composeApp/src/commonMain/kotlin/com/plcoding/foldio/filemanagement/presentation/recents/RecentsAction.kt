package com.plcoding.foldio.filemanagement.presentation.recents

import com.plcoding.foldio.filemanagement.domain.Item

sealed interface RecentsAction {
    data class OnItemClick(val item: Item) : RecentsAction
    data object Refresh : RecentsAction

    // Issue #182 — per-row context-menu via FoldioItemActionsSheet (mirrors
    // HomeAction). Copy / Download / Delete / Rename / Move / Edit are all
    // handled inline in the VM (parity with the Files section). Share is
    // future-wave everywhere.
    data class OnItemLongPress(val item: Item) : RecentsAction
    data class OnItemOverflowClick(val item: Item) : RecentsAction
    data object DismissItemActionsSheet : RecentsAction
    data class OnItemCopyClick(val item: Item) : RecentsAction
    /** Sheet "Download" row — W5' preview pivot: SAF export via [ExternalEditor.download]. */
    data class OnItemDownloadClick(val item: Item) : RecentsAction
    /** Sheet "Available offline" row — pin to internal cache via [DownloadRepository.queueDownload]. */
    data class OnItemAvailableOfflineClick(val item: Item) : RecentsAction
    /** #288 — sheet "Remove from offline" row (shown when pinned): evicts the cached copy. */
    data class OnItemRemoveOfflineClick(val item: Item) : RecentsAction
    /** Sheet "Delete" row — opens the inline delete-confirmation dialog (parity with Files). */
    data class OnItemDeleteClick(val item: Item) : RecentsAction
    /** Delete dialog "Delete" — calls `FileRepository.deleteItem`. */
    data class ConfirmDelete(val item: Item) : RecentsAction
    data class OnItemShowVersionsClick(val item: Item) : RecentsAction
    /** Sheet "Rename" row — opens the inline rename dialog (parity with Files). */
    data class OnItemRenameClick(val item: Item) : RecentsAction
    /** Rename dialog "Rename" — calls `FileRepository.renameItem`. */
    data class ConfirmRename(val newName: String) : RecentsAction
    /** Sheet "Move" row — opens the inline move-folder picker (parity with Files). */
    data class OnItemMoveClick(val item: Item) : RecentsAction
    /**
     * Move picker result — `moved = true` after a successful move, `false` on
     * cancel. [folderName] is the destination folder's display name on success
     * (for the unified "Moved to X" snackbar); null on cancel.
     */
    data class OnMovePickerResult(
        val moved: Boolean,
        val folderName: String? = null,
    ) : RecentsAction
    /** Cancels the rename / delete dialog and clears the active item selection. */
    data object DismissActionDialog : RecentsAction
    /** Sheet "Edit" row — deferred on Recents (External-Edit download-gating lives in FileBrowser). */
    data class OnItemEditClick(val item: Item) : RecentsAction

    /**
     * Confirm "Download to edit" on the large-file (>15 MB) edit dialog. Reads
     * [RecentsState.pendingLargeEditItem], clears it, and proceeds with the SAME
     * warm-cache `edit()` launch as the direct path (never a persistent pin).
     */
    data object OnConfirmLargeEditDownload : RecentsAction

    /** Cancel the large-file edit dialog — clears [RecentsState.pendingLargeEditItem]. */
    data object OnDismissLargeEditDialog : RecentsAction
}
