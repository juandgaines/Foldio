package com.plcoding.foldio.home.presentation

import com.plcoding.foldio.filemanagement.domain.Item

sealed interface HomeAction {
    data object Refresh : HomeAction
    data object OnPullToRefresh : HomeAction
    data object RetrySyncConnection : HomeAction
    data object DismissError : HomeAction
    data object DismissStorageWarning : HomeAction
    data object OnSeeAllRecentsClick : HomeAction
    /**
     * "See all" on the section header while **offline** — the section shows
     * "Available offline" then, so this routes to the Offline Files screen
     * (vs [OnSeeAllRecentsClick] which routes to Recents when online).
     */
    data object OnSeeAllOfflineClick : HomeAction
    data object OnOperationsPillClick : HomeAction
    data object OnStorageWarningClick : HomeAction
    data class OnFileClick(val item: Item) : HomeAction

    // Issue #182 — per-row context-menu via FoldioItemActionsSheet (the DS
    // canonical actions sheet). Long-press OR tap on the overflow opens the
    // sheet by setting [HomeState.selectedItemForActions]; the sheet then
    // dispatches the typed action below per row.
    /** Long-press on a Recents row — opens the actions sheet for [item]. */
    data class OnItemLongPress(val item: Item) : HomeAction
    /** Tap on the per-row overflow (kebab) — opens the actions sheet for [item]. */
    data class OnItemOverflowClick(val item: Item) : HomeAction
    /** Sheet drag-to-dismiss / scrim tap — clears the active selection. */
    data object DismissItemActionsSheet : HomeAction
    /** Sheet "Copy" row — calls `FileRepository.copyFile`. Files + folders. */
    data class OnItemCopyClick(val item: Item) : HomeAction
    /**
     * Sheet "Download" row — W5' preview pivot: SAF export
     * (`ExternalEditor.download`). Plaintext lands at the user-chosen OS
     * location. Files only.
     */
    data class OnItemDownloadClick(val item: Item) : HomeAction
    /**
     * Sheet "Available offline" row — pins the file's ciphertext to the
     * internal `download_cipher_cache/` (`DownloadRepository.queueDownload`).
     * Visible from Settings → Offline Files. Files only.
     */
    data class OnItemAvailableOfflineClick(val item: Item) : HomeAction
    /** #288 — sheet "Remove from offline" row (shown when pinned): evicts the cached copy. */
    data class OnItemRemoveOfflineClick(val item: Item) : HomeAction
    /** Sheet "Delete" row — opens the inline delete-confirmation dialog (parity with Files). */
    data class OnItemDeleteClick(val item: Item) : HomeAction
    /** Delete dialog "Delete" — calls `FileRepository.deleteItem`. */
    data class ConfirmDelete(val item: Item) : HomeAction
    /** Sheet "Versions" row — navigates to the Versions screen. Files only. */
    data class OnItemShowVersionsClick(val item: Item) : HomeAction
    /** Sheet "Rename" row — opens the inline rename dialog (parity with Files). */
    data class OnItemRenameClick(val item: Item) : HomeAction
    /** Rename dialog "Rename" — calls `FileRepository.renameItem`. */
    data class ConfirmRename(val newName: String) : HomeAction
    /** Sheet "Move" row — opens the inline move-folder picker (parity with Files). */
    data class OnItemMoveClick(val item: Item) : HomeAction
    /**
     * Move picker result — `moved = true` after a successful move, `false` on
     * cancel. [folderName] is the destination folder's display name on success
     * (for the unified "Moved to X" snackbar); null on cancel.
     */
    data class OnMovePickerResult(
        val moved: Boolean,
        val folderName: String? = null,
    ) : HomeAction
    /** Cancels the rename / delete dialog and clears the active item selection. */
    data object DismissActionDialog : HomeAction
    /** Sheet "Edit" row — deferred on Home (External-Edit download-gating lives in FileBrowser). */
    data class OnItemEditClick(val item: Item) : HomeAction

    /**
     * Confirm "Download to edit" on the large-file (>15 MB) edit dialog. Reads
     * [HomeState.pendingLargeEditItem], clears it, and proceeds with the SAME
     * warm-cache `edit()` launch as the direct path (never a persistent pin).
     */
    data object OnConfirmLargeEditDownload : HomeAction

    /** Cancel the large-file edit dialog — clears [HomeState.pendingLargeEditItem]. */
    data object OnDismissLargeEditDialog : HomeAction

    // PR #63 fix-loop-2 additions
    /** Tap on the top-bar avatar — opens the account / settings surface. */
    data object OnAccountClick : HomeAction

    /** Primary CTA on the full-error state — re-triggers both loads. */
    data object OnRetryAll : HomeAction
    /** Secondary CTA on the full-error state — routes to offline files. */
    data object OnGoToOfflineFiles : HomeAction

    /**
     * PR2 Item 6 — "Create a file" CTA on the Recents empty state. Routes to
     * the Files (FileBrowser) tab where the upload FAB lives.
     */
    data object OnCreateFileClick : HomeAction
}
