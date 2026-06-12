package com.plcoding.foldio.filemanagement.presentation.recents

import com.plcoding.foldio.filemanagement.domain.Item

sealed interface RecentsAction {
    data class OnItemClick(val item: Item) : RecentsAction
    data object Refresh : RecentsAction

    // Issue #182 — per-row context-menu via FoldioItemActionsSheet (mirrors
    // HomeAction). Copy / Download / Delete / ShowVersions are handled
    // directly in the VM; Rename / Move / Edit emit OpenInFilesFor* events
    // (deferred — those affordances live in FileBrowser). Share is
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
    data class OnItemDeleteClick(val item: Item) : RecentsAction
    data class OnItemShowVersionsClick(val item: Item) : RecentsAction
    data class OnItemRenameClick(val item: Item) : RecentsAction
    data class OnItemMoveClick(val item: Item) : RecentsAction
    data class OnItemEditClick(val item: Item) : RecentsAction
}
