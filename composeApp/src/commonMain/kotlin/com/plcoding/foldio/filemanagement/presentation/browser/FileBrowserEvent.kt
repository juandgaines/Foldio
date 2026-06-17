package com.plcoding.foldio.filemanagement.presentation.browser

import com.plcoding.foldio.core.presentation.util.UiText

sealed interface FileBrowserEvent {
    data class ShowError(val message: UiText) : FileBrowserEvent
    data class NavigateToFileDetail(val itemId: String) : FileBrowserEvent
    /**
     * AC-W6-030: carries the user's current folder id so the Search screen
     * can default to the "Current" scope chip. Null when the user is at
     * root — the Search screen then hides "Current" and runs Everywhere-only.
     *
     * [currentFolderName] is plumbed to the Search screen so the "Current"
     * scope-chip label can show the actual folder name ("Projects") instead
     * of the generic "Current". Null when at root (chip hidden anyway).
     */
    data class NavigateToSearch(
        val currentFolderId: String?,
        val currentFolderName: String?,
    ) : FileBrowserEvent
    // UPG-014: NavigateToMovePicker / NavigateToBatchMovePicker removed.
    // The Move picker is now a dialog hosted from FileBrowserScreen and
    // driven by `showMovePickerFor` / `showBatchMovePickerForIds` state
    // fields — no NavGraph round-trip.

    // UPG-010 E-flow-1: batch-outcome snackbars

    // Post-delete success snackbar dropped (policy: errors + essential-info
    // only) — the list emptying via SSE ITEM_DELETED is the success signal.
    // Batch delete now only surfaces the in-flight [ShowDeleteInflightSnackbar]
    // and, on enqueue failure, [ShowDeleteErrorSnackbar] + Retry.

    /**
     * Available-offline pin queued (parity with Home / Recents). The Sync feed
     * surfaces progress; this is the immediate "Downloading … for offline"
     * acknowledgement. `Kind=Info`, short.
     */
    data class ShowAvailableOfflineStartedSnackbar(val displayName: String) : FileBrowserEvent

    /**
     * #298: kebab Download now places the file directly into `Download/Foldio/`
     * (no SAF picker). Since placement is automatic and silent, this success
     * confirmation tells the user where the file went. `Kind=Success`, short.
     */
    data class ShowDownloadSavedSnackbar(val displayName: String) : FileBrowserEvent

    /**
     * UPG-010-016/029: post-delete `FoldioSnackbar(Kind=Error)` + Retry. Carries
     * [retryIds] so the Retry tap can dispatch [FileBrowserAction.RetryBatchDelete]
     * with the same set.
     */
    data class ShowDeleteErrorSnackbar(
        val failedCount: Int,
        val retryIds: List<String>,
    ) : FileBrowserEvent

    /**
     * UPG-010-026: post-drop `FoldioSnackbar(Kind=Move)` — "Moved to [folder
     * name]". Drag-drop only; the action-sheet Move uses MovePicker.
     */
    data class ShowMoveSuccessSnackbar(val folderName: String) : FileBrowserEvent

    /**
     * UPG-010-027/031: post-move `FoldioSnackbar(Kind=Error)` + Retry. Carries
     * [retryIds] + [targetParentId] for the Retry tap.
     */
    data class ShowMoveErrorSnackbar(
        val failedCount: Int,
        val retryIds: List<String>,
        val targetParentId: String?,
    ) : FileBrowserEvent

    /**
     * Optimistic in-flight snackbar fired the moment the async batch-delete
     * endpoint accepts the request. Replaces the deprecated BatchProgressCard
     * UX — server-side completion is signalled implicitly by the items
     * disappearing from the list as ITEM_DELETED SSE events arrive.
     * `Kind=Info`, short duration.
     */
    data class ShowDeleteInflightSnackbar(val count: Int) : FileBrowserEvent

    /**
     * Optimistic in-flight snackbar fired the moment the async batch-move
     * endpoint accepts the request. [targetFolderName] is the destination
     * folder's display name as a [UiText] — a [UiText.DynamicString] for a
     * resolved folder name, or a [UiText.Resource] for the localised "root"
     * / generic-destination fallbacks. String resolution stays in the UI
     * layer (HomeNavGraph), not the ViewModel. `Kind=Move`, short duration.
     */
    data class ShowMoveInflightSnackbar(
        val count: Int,
        val targetFolderName: UiText,
    ) : FileBrowserEvent

    /**
     * AC-005-003: navigate to the per-file Version History screen. Emitted
     * by the VM when the file actions sheet "Versions" entry is tapped.
     * The host NavGraph dispatches `FileVersionsRoute(itemId, itemName)`.
     */
    data class NavigateToVersions(
        val itemId: String,
        val itemName: String,
    ) : FileBrowserEvent

    // Issue #149 — file-copy success (200 sync) no longer fires a snackbar:
    // the copied row is upserted to Room by [FileRepositoryImpl] and appears
    // in the pager on its own, so a success snackbar is redundant (policy:
    // errors + essential-info only). The upfront [ShowCopyInflightSnackbar]
    // remains the single in-app cue.

    /**
     * Issue #149 — folder-copy accepted (`POST /files/{sourceFileId}/copy` →
     * 202 async). Fired the moment the repository returns
     * [com.plcoding.foldio.filemanagement.domain.CopyOutcome.AsyncFolderCopy].
     *
     * `Kind=Info`, short duration ("Copying folder…"). Progress is observable
     * in the Sync feed via the SSE `operationType="COPY"` events; this
     * snackbar is only the in-flight acknowledgement and intentionally does
     * NOT persist until SSE completion — see the PR body's "Contract decisions"
     * section for the rationale.
     */
    data object ShowCopyInflightSnackbar : FileBrowserEvent

    /**
     * Issue #194 polish-1 — fired the moment Copy is tapped on a Files row
     * after [com.plcoding.foldio.filemanagement.domain.clipboard.CopyClipboard.stage].
     * Mirrors the Home / Recents variants so all three surfaces give the same
     * stage-time feedback. `Kind=Info`, carries the staged file's display name
     * for the formatted snackbar copy.
     */
    data class ShowClipboardStagedSnackbar(val displayName: String) : FileBrowserEvent
}
