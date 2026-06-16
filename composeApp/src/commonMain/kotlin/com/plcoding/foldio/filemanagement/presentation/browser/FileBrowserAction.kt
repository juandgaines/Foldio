package com.plcoding.foldio.filemanagement.presentation.browser

import com.plcoding.foldio.core.presentation.filepicker.PickResult
import com.plcoding.foldio.filemanagement.domain.FileKind
import com.plcoding.foldio.filemanagement.domain.Item
import com.plcoding.foldio.filemanagement.domain.SortBy
import com.plcoding.foldio.filemanagement.domain.SortOrder

sealed interface FileBrowserAction {
    data class NavigateToFolder(val folder: Item) : FileBrowserAction

    /**
     * Deep-link into a folder by id (AC-002-057, AC-002-063). The VM fetches
     * the folder via FileRepository.getItem, then delegates to the regular
     * NavigateToFolder path so the stack + top-bar title stay consistent with
     * hand-navigation.
     */
    data class OpenFolder(val folderId: String) : FileBrowserAction
    data object NavigateUp : FileBrowserAction
    data object NavigateToRoot : FileBrowserAction
    data object ToggleViewMode : FileBrowserAction
    data object Refresh : FileBrowserAction
    data class OnItemClick(val item: Item) : FileBrowserAction
    data class OnItemLongPress(val item: Item) : FileBrowserAction
    /**
     * UPG-010 UX FIX: explicit per-row overflow (kebab) tap. Opens the
     * single-item FileContextMenu by setting [FileBrowserState.selectedItem].
     * Does NOT enter selection mode — long-press is the only way to do that.
     */
    data class OnItemOverflowClick(val item: Item) : FileBrowserAction

    /**
     * R5.2a: FAB tap now triggers the OS file picker for upload (the
     * "New folder" action moved to a dedicated top-bar IconButton). The
     * ViewModel handles this by emitting a one-time
     * [FileBrowserUploadEvent.OpenUploadPicker] event; the Screen
     * launches the platform picker via `rememberFilePickerLauncher` and
     * dispatches [PickerResult] when the user returns from the OS UI.
     */
    data object OnFabClick : FileBrowserAction

    /**
     * R5.2a: result of the OS file picker, dispatched by the Screen
     * after the platform launcher's callback fires.
     *
     *  - [PickResult.Cancelled] → no event (neutral user action,
     *    AC-R5-2a-007 / AC-R5-2a-020).
     *  - [PickResult.Unreadable] → emit `UploadFailed` snackbar event.
     *  - [PickResult.Picked] → resolve the `PickedFile` into a
     *    `SourceFile` via `SourceFileFactory` and start
     *    `UploadRepository.upload(parentId = currentFolderId, ...)`.
     */
    data class PickerResult(val result: PickResult) : FileBrowserAction

    /**
     * R5.2a: user tapped "Retry" on the upload-error snackbar. Re-runs
     * the upload pipeline with the last picked file (held in
     * [FileBrowserState.lastUploadAttempt]) so the user does not have
     * to re-open the OS picker.
     */
    data object RetryUpload : FileBrowserAction

    /**
     * Name-collision dialog (`FoldioNameCollisionDialog`) actions, raised when
     * `/uploads/initiate` returned `409 FILE_DUPLICATE_NAME` for a new-file
     * upload. Replace re-uploads as a new version of the existing file;
     * KeepBoth re-uploads under `name (1).ext`; Skip/Dismiss abort.
     */
    data object OnReplaceCollision : FileBrowserAction
    data object OnKeepBothCollision : FileBrowserAction
    data object OnSkipCollision : FileBrowserAction
    data object OnDismissCollision : FileBrowserAction

    /**
     * RENAME name-collision dialog actions, raised when `PATCH /files/{id}`
     * returns `409 FILE_DUPLICATE_NAME`. Replace deletes the colliding item then
     * renames; KeepBoth renames to `name (1)`; Skip/Dismiss abandon the rename.
     */
    data object OnReplaceRenameCollision : FileBrowserAction
    data object OnKeepBothRenameCollision : FileBrowserAction
    data object OnSkipRenameCollision : FileBrowserAction
    data object OnDismissRenameCollision : FileBrowserAction

    // -----------------------------------------------------------------
    // R5.2d — batch-upload control actions
    //
    // W5a-5 (ADR-015) retired the `BatchUploadProgressSheet`; the global
    // ongoing-operations pill (`GlobalBatchUploadSheetHost`) replaced its
    // visible surface. These actions remain live: they are still dispatched
    // by `FileBrowserViewModel` (and exercised by its tests) to drive the
    // shared `BatchUploadAggregator` / `UploadRepository` from the Files
    // screen.
    // -----------------------------------------------------------------

    /**
     * R5.2d: cancel every in-flight Worker in the current batch and clear the
     * aggregator state (AC-R5-2d-048).
     */
    data object CancelAllBatchUploads : FileBrowserAction

    /**
     * R5.2d: per-row Cancel. Cancels ONLY the targeted upload; sibling rows
     * continue (AC-R5-2d-047).
     */
    data class CancelBatchUploadRow(val uploadId: String) : FileBrowserAction

    /**
     * R5.2d: per-row Retry. Re-enqueues ONLY the failed upload's Worker
     * (AC-R5-2d-046). Re-encryption is avoided — the `PendingUploadEntity`
     * row + temp cipher blob from the original attempt are reused.
     */
    data class RetryBatchUploadRow(val uploadId: String) : FileBrowserAction

    /**
     * R5.2d: UI-only hide of the batch state via
     * [com.plcoding.foldio.filemanagement.presentation.browser.BatchUploadAggregator.dismiss].
     * Does NOT cancel any Worker — underlying rows continue to update
     * (AC-R5-2d-028, AC-R5-2d-035).
     */
    data object DismissBatchUploadSheet : FileBrowserAction

    // Dialog actions
    data class CreateFolder(val name: String) : FileBrowserAction
    data class RenameItem(val newName: String) : FileBrowserAction
    data class ConfirmDelete(val item: Item) : FileBrowserAction
    data object DismissDialog : FileBrowserAction
    data object ShowCreateFolderDialog : FileBrowserAction
    data class ShowRenameDialog(val item: Item) : FileBrowserAction
    data class ShowDeleteDialog(val item: Item) : FileBrowserAction
    data class ShowMovePicker(val item: Item) : FileBrowserAction
    data object OnSearchClick : FileBrowserAction

    // Wave 3 sync indicator (AC-006-105, AC-006-101 auto-hide)
    data object RetrySyncConnection : FileBrowserAction
    data object HideSyncPill : FileBrowserAction

    // -----------------------------------------------------------------
    // Program scaffold (ADR-018/019/020) — file-actions-sheet entries the
    // Downloads (C) and External-Edit (D) features each fill. Pre-added so
    // both features land disjoint VM branches instead of colliding on the
    // exhaustive `when`. The sheet already shows a Download affordance
    // (FileBrowserScreen.kt); Edit is net-new.
    // -----------------------------------------------------------------

    /**
     * W5' preview pivot — kebab Download is now SAF export via
     * [com.plcoding.foldio.externaledit.domain.ExternalEditor.download]. The
     * plaintext lands at the user-chosen OS location. Mirrors the past-version
     * Download in `FileVersionsViewModel`. The internal-cache pin (the old
     * semantic of this action) moves to [OnAvailableOfflineClick].
     */
    data class OnDownloadClick(val item: Item) : FileBrowserAction

    /**
     * W5' preview pivot — "Available offline" pins the file's ciphertext to
     * the internal `download_cipher_cache/` via
     * [com.plcoding.foldio.downloads.domain.DownloadRepository.queueDownload].
     * Visible from Settings → Offline Files. Progress surfaces in the Sync
     * feed (ADR-018).
     */
    data class OnAvailableOfflineClick(val item: Item) : FileBrowserAction

    /**
     * #288 — counter-action to [OnAvailableOfflineClick]: when [item] is already
     * pinned (downloaded), the kebab shows "Remove from offline" which evicts the
     * cached ciphertext via
     * [com.plcoding.foldio.downloads.domain.DownloadRepository.evictDownload].
     */
    data class OnRemoveOfflineClick(val item: Item) : FileBrowserAction

    /**
     * Edit [item] with an external app (ADR-020). Filled by the External-Edit
     * feature: download-gate (download first if not offline-available) then
     * fire the SAF edit round-trip; the edited result returns as a new version.
     * No-op until the External-Edit feature lands.
     */
    data class OnEditClick(val item: Item) : FileBrowserAction

    /**
     * Confirm "Download to edit" on the large-file (>15 MB) edit dialog. Reads
     * [FileBrowserState.pendingLargeEditItem], clears it, and proceeds with the
     * SAME warm-cache `edit()` launch as the direct path (never a persistent pin).
     */
    data object OnConfirmLargeEditDownload : FileBrowserAction

    /** Cancel the large-file edit dialog — clears [FileBrowserState.pendingLargeEditItem]. */
    data object OnDismissLargeEditDialog : FileBrowserAction

    /**
     * AC-005-003: open the per-file Version History screen for [item]. The VM
     * emits [FileBrowserEvent.NavigateToVersions] carrying `(itemId, itemName)`;
     * the host NavGraph navigates to `FileVersionsRoute(...)`. Folder rows
     * never dispatch this — the actions sheet hides the row for `Kind=Folder`.
     */
    data class OnShowVersionsClick(val item: Item) : FileBrowserAction

    /**
     * Issue #194 — **stages** [item] into the in-memory clipboard
     * ([FileBrowserState.clipboardItem]) per the Figma `1173:5025` Copy → Paste
     * here flow. **Does NOT** call `POST /files/{id}/copy` — that fires later
     * from [OnPasteHereClick] with the user-chosen destination folder.
     *
     * Semantics change vs PR #190 (which dispatched the network request on
     * Copy with `parentId = null` / same-parent + server-default name). The
     * regression that motivated #194 was that users had no way to pick the
     * destination — every copy landed in the source folder. The new flow:
     *
     *  1. **OnCopyClick** → stage clipboard + dismiss the actions sheet. No
     *     repo call. Floating **Paste here** button appears in
     *     [FileBrowserScreen] above the bottom-nav.
     *  2. User navigates anywhere within Files (clipboard persists across
     *     folder navigation; it's bound to the VM, not the current folder).
     *  3. **[OnPasteHereClick]** → fires `copyFile(sourceFileId = clipboard.fileId,
     *     parentId = currentFolder?.id, ...)`. On success the clipboard auto-
     *     clears + success snackbar; on failure the clipboard stays armed so
     *     the user can retry in a different folder.
     *
     * Folder source uses the same clipboard flow — tap Copy on a folder →
     * stage; Paste here → fires the copy returning 202 + the existing
     * `CopyOutcome.AsyncFolderCopy` path + info snackbar
     * ([FileBrowserEvent.ShowCopyInflightSnackbar]).
     */
    data class OnCopyClick(val item: Item) : FileBrowserAction

    /**
     * Issue #194 — fires `POST /files/{clipboard.fileId}/copy` with
     * `parentId = state.currentFolder?.id`. Reads
     * [FileBrowserState.clipboardItem] for the source file id + kind. No-op
     * when the clipboard is empty (defensive — the UI hides the Paste here
     * button while empty, so this should be unreachable through the normal
     * surface).
     *
     * Outcome paths match the data-layer [com.plcoding.foldio.filemanagement.domain.CopyOutcome]
     * fork from PR #186:
     *  - `SyncFileCopy` (file source → 200) → clear clipboard, emit
     *    [FileBrowserEvent.ShowCopySuccessSnackbar], poke `_refreshSignal` so
     *    storage usage / pager cursors re-sync.
     *  - `AsyncFolderCopy` (folder source → 202) → clear clipboard, emit
     *    [FileBrowserEvent.ShowCopyInflightSnackbar]. Sync feed surfaces
     *    progress via the existing `operationType="COPY"` SSE events.
     *  - Failure (e.g. 409 DUPLICATE_NAME when pasting into the source folder,
     *    409 STORAGE_QUOTA_EXCEEDED, 404 NOT_FOUND) → emit
     *    [FileBrowserEvent.ShowError]; clipboard is intentionally NOT cleared
     *    so the user can navigate elsewhere and retry.
     *
     * Paste-on-self-folder (same parent) is allowed to round-trip to the
     * server; the existing 409 `FILE_DUPLICATE_NAME` → `DuplicateName` mapping
     * surfaces the typed error. No client-side pre-validation per the v1
     * scope decisions.
     */
    data object OnPasteHereClick : FileBrowserAction

    /**
     * Issue #194 — explicit clipboard clear. No UI affordance in v1 (per
     * scope decision: no cancel gesture; clipboard stays armed until paste
     * succeeds or VM dies). Public as a test seam + future-proofing for the
     * v1.1 long-press-X / undo affordance designer requested.
     */
    data object ClearClipboard : FileBrowserAction

    // UPG-002 R3: sort + filter (AC UPG-002-016, UPG-002-019..021)

    /**
     * Open / close the combined sort+filter bottom sheet. Both summary chips
     * dispatch this; the sheet itself is the only place where SetSort /
     * SetKindFilter are emitted from.
     */
    data class SetSortFilterSheetOpen(val open: Boolean) : FileBrowserAction

    /**
     * Apply a new sort key + direction (UPG-002-016). Restarts the
     * `pagedItems` flow via the ViewModel's sortFlow, which propagates the
     * new params to `FilesApiService.getItems`.
     */
    data class SetSort(
        val sortBy: SortBy,
        val sortOrder: SortOrder,
    ) : FileBrowserAction

    /**
     * Apply a new kind filter (UPG-002-020). `null` = "All". Same restart
     * semantics as [SetSort].
     */
    data class SetKindFilter(val kind: FileKind?) : FileBrowserAction

    // UPG-002 R3: batch selection + ops (AC UPG-002-027..031)

    /**
     * Enter selection mode and pre-select [item] (long-press on a row).
     */
    data class EnterSelectionMode(val item: Item) : FileBrowserAction

    /**
     * Leave selection mode and clear [FileBrowserState.selectedIds].
     */
    data object ExitSelectionMode : FileBrowserAction

    /**
     * Toggle [item] in/out of [FileBrowserState.selectedIds] while in
     * selection mode. Removing the last selected item leaves selection mode.
     */
    data class ToggleItemSelected(val item: Item) : FileBrowserAction

    /**
     * UPG-010-011: open the multi-item delete confirmation dialog. The Delete
     * action in the batch action bar dispatches this; the dialog's confirm
     * button dispatches [ConfirmBatchDelete].
     */
    data object ShowBatchDeleteDialog : FileBrowserAction

    /**
     * Trigger a batch delete of [FileBrowserState.selectedIds]. The VM
     * routes to the sync or async endpoint based on the selection size
     * (UPG-002-027).
     */
    data object ConfirmBatchDelete : FileBrowserAction

    /**
     * Trigger a batch move of [FileBrowserState.selectedIds] to
     * [targetParentId]. Null target = move to root.
     */
    data class ConfirmBatchMove(val targetParentId: String?) : FileBrowserAction

    /**
     * UPG-014: open the multi-item Move picker DIALOG (was full-screen route
     * pre-UPG-014). The VM snapshots `selectedIds` into
     * [FileBrowserState.showBatchMovePickerForIds] WITHOUT clearing selection
     * state so a picker-cancel returns the user to the same selection
     * (R-013-003).
     */
    data object ShowBatchMovePicker : FileBrowserAction

    /**
     * UPG-014: close the single-item Move picker dialog. Dispatched on
     * cancel / outside-tap / system back from the picker. Clears
     * [FileBrowserState.showMovePickerFor]. No selection state to preserve
     * here (single-item case is not in selection mode).
     */
    data object DismissMovePicker : FileBrowserAction

    /**
     * UPG-014: close the batch Move picker dialog. Dispatched on cancel.
     * Clears [FileBrowserState.showBatchMovePickerForIds]; selection state
     * (`isSelectionMode` + `selectedIds`) is intentionally preserved so a
     * picker-cancel returns the user to the same selection.
     */
    data object DismissBatchMovePicker : FileBrowserAction

    /**
     * UPG-014: signal that the single-item Move picker completed the PATCH
     * itself. Dismisses the dialog (clears [FileBrowserState.showMovePickerFor])
     * and triggers a Refresh so secondary state (storage usage, pager cursors)
     * re-syncs. Paging item list updates via Room observation regardless.
     * [folderName] is the destination folder's display name for the unified
     * "Moved to X" snackbar.
     */
    data class OnMovePickerSucceeded(val folderName: String) : FileBrowserAction

    /**
     * Dismiss the live async batch progress card (after completion or after
     * the user acknowledges a failure).
     */
    data object DismissBatchProgress : FileBrowserAction

    // UPG-010 E-flow-1: drag + multi-select + delete additions

    /**
     * UPG-010-018/019: a drag gesture started on [item]. Routes into either
     * `SingleItemDrag` (if `isSelectionMode == false`) or `MultiSelectDrag`
     * (if `isSelectionMode == true`). Offline-gated by the VM (UPG-010-028).
     */
    data class DragStarted(val item: Item) : FileBrowserAction

    /**
     * UPG-010-021/022/023: drag pointer is hovering [hoveredItemId] (null
     * when off-list / over the source row). Updates `hoveredTargetId` on the
     * active drag variant. Chip offset is NOT propagated through this action —
     * it's held in a screen-local `mutableStateOf<Offset>` per UPG-010-020.
     */
    data class DragUpdated(val hoveredItemId: String?) : FileBrowserAction

    /**
     * UPG-010-025: drag released over an invalid target (file row, source row,
     * empty space). Resets `dragState` to `Idle`. No API call. Preserves
     * `isSelectionMode` and `selectedIds` in the `MultiSelectDrag` case.
     */
    data object DragCancelled : FileBrowserAction

    /**
     * UPG-010-024: drag released over a valid folder target. The VM extracts
     * item IDs from the active drag variant and dispatches `batchMove`,
     * resets `dragState` to `Idle`, and exits selection mode if it was a
     * `MultiSelectDrag`. [targetFolderName] is captured for the success
     * snackbar copy "Moved to [folder name]" (UPG-010-026).
     */
    data class DragDropped(
        val targetFolderId: String,
        val targetFolderName: String,
    ) : FileBrowserAction

    /**
     * UPG-010 UX FIX: drag-drop now stages the move in `pendingMoveTarget`
     * and asks the user to confirm before firing batchMove. This dispatches
     * the confirmed batchMove on the staged target.
     */
    data object ConfirmPendingMove : FileBrowserAction

    /**
     * UPG-010 UX FIX: user cancelled the drag-drop confirmation dialog.
     * Clears `pendingMoveTarget`. No API call. Selection mode preserved
     * for MultiSelectDrag origin so the user can re-drag.
     */
    data object CancelPendingMove : FileBrowserAction

    /**
     * UPG-010-029/031/032: dismiss the most recent batch error snackbar.
     * Clears [FileBrowserState.batchDeleteRetryIds] and
     * [FileBrowserState.batchMoveRetryTarget] so a future error has clean
     * slate state. Selection mode is preserved.
     */
    data object DismissErrorSnackbar : FileBrowserAction

    /**
     * UPG-010-030: Retry tapped in the delete-error snackbar. Re-submits the
     * same [itemIds] via `batchDelete`, bypassing the confirmation dialog
     * (the user has already confirmed once).
     */
    data class RetryBatchDelete(val itemIds: List<String>) : FileBrowserAction

    /**
     * UPG-010-031: Retry tapped in the move-error snackbar. Re-submits the
     * same [itemIds] to [targetParentId] via `batchMove`. `null` target = root.
     */
    data class RetryBatchMove(
        val itemIds: List<String>,
        val targetParentId: String?,
    ) : FileBrowserAction

    // UPG-011 E-flow-3 — tablet folder-tree rail (left pane) navigation
    //
    // The rail navigates independently from the content pane but drives it:
    // tapping a rail folder ALSO navigates the content pane into that folder
    // (and clears selection mode per UPG-011-025). The rail's drill-down
    // stack is independent state from `folderStack` so the rail can be at a
    // deeper level than the content pane (e.g. content is at Root, rail is
    // exploring `Documents/Q1/Reports`).

    /**
     * UPG-011-010/011: drill the rail into [folder] and navigate the content
     * pane to its children. Clears selection mode per UPG-011-025.
     */
    data class RailNavigateInto(val folder: Item) : FileBrowserAction

    /**
     * UPG-011-013: jump the rail (and content pane) up to a breadcrumb
     * ancestor at [crumbIndex]. Index 0 = root; higher indices walk back
     * down the rail stack. Clears selection mode.
     */
    data class RailNavigateUp(val crumbIndex: Int) : FileBrowserAction

    /**
     * UPG-011-014: open the existing create-folder dialog scoped to the rail's
     * current folder (`railCurrentFolder`) as parent. The dialog is the same
     * one the FAB triggers; the only difference is the parent the new folder
     * is created under (GAP-011-004 RESOLVED — reuse, no fork).
     */
    data object RailCreateFolder : FileBrowserAction

    /**
     * UPG-016 Pattern A — the adaptive container reports whether the current
     * window class renders as two-pane (rail + content) or single-pane.
     * The VM forwards [isTwoPane] into the `pagedItems` flow's `filesOnly`
     * input so the content pane shows files-only on tablet two-pane (rail
     * already shows folders) and the mixed list everywhere else. Dispatched
     * via a `LaunchedEffect(useTwoPane)` from `FileBrowserAdaptiveContainer`
     * so it fires on first composition and on every window-class change
     * (rotation, multi-window split).
     */
    data class OnTwoPaneChange(val isTwoPane: Boolean) : FileBrowserAction

    /**
     * UPG-011 MAJOR-001 fix: prime the rail's root-level folders. Dispatched
     * exclusively by [FileBrowserAdaptiveContainer]'s two-pane branch via a
     * `LaunchedEffect(Unit)` — so the network round-trip ONLY happens on
     * tablet / desktop windows where the rail actually renders. Phone-portrait
     * and phone-landscape sessions never dispatch this and never pay the cost.
     *
     * The VM handler is idempotent: if `railEntries.isNotEmpty()`, it skips
     * the reload (avoids re-fetching on configuration change / process death
     * restore where the rail data is already in state).
     */
    data object LoadRailRoot : FileBrowserAction
}
