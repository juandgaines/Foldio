package com.plcoding.foldio.filemanagement.presentation.browser

import com.plcoding.foldio.core.designsystem.components.ItemSyncStatus
import com.plcoding.foldio.core.presentation.filepicker.PickedFile
import com.plcoding.foldio.core.presentation.util.UiText
import com.plcoding.foldio.filemanagement.domain.FileKind
import com.plcoding.foldio.filemanagement.domain.FolderCrumb
import com.plcoding.foldio.filemanagement.domain.Item
import com.plcoding.foldio.filemanagement.domain.SortBy
import com.plcoding.foldio.filemanagement.domain.SortOrder
import com.plcoding.foldio.core.domain.storage.StorageUsage
import com.plcoding.foldio.sync.domain.SyncStatus

/**
 * File browser state. The item list is NOT part of state — it is a
 * `LazyPagingItems<Item>` collected directly in the screen from
 * [FileBrowserViewModel.pagedItems]. Loading / error / empty states are
 * derived from `LoadState` on the paging items, not from ViewModel booleans.
 */
data class FileBrowserState(
    val currentFolder: Item? = null,
    val folderStack: List<Item> = emptyList(),
    /** #106: authoritative server trail; preferred over [folderStack] when non-empty (correct on any arrival path). */
    val serverBreadcrumb: List<FolderCrumb> = emptyList(),
    val viewMode: ViewMode = ViewMode.LIST,
    val storageUsage: StorageUsage? = null,
    val isOffline: Boolean = false,
    /**
     * Snapshot of file IDs that have a COMPLETED row in the downloads feed
     * right now (offline-available locally). Drives the offline-Edit gate
     * in `FileContextMenu`: a downloaded file can be edited offline even
     * when [isOffline] is true — the save-back goes through the existing
     * `BackgroundUploadScheduler` which retries on network failure
     * (WorkManager backoff on Android, BGTask retry on iOS).
     *
     * Sourced from `DownloadRepository.observeDownloads()`; updated as
     * statuses transition into / out of COMPLETED. Empty until the first
     * observation tick.
     */
    val downloadedFileIds: Set<String> = emptySet(),
    /**
     * #197 — per-item sync badge state, keyed by item id, computed from the
     * downloads feed via `resolveItemSyncStatus` (Activity → Freshness →
     * Offline readiness). Items absent from the map get no badge. STALE is
     * forward-compat — no freshness signal exists yet (TODO(#197)).
     */
    val syncStatusByItemId: Map<String, ItemSyncStatus> = emptyMap(),
    val selectedItem: Item? = null,
    val showCreateFolderDialog: Boolean = false,
    val showRenameDialog: Boolean = false,
    val showDeleteDialog: Boolean = false,
    /**
     * Cached child count for the folder that's about to be deleted (AC-002-041).
     * `null` means either "not yet loaded" or "the selected item is a file".
     * Populated by `FileBrowserViewModel.ShowDeleteDialog` via `ItemDao.countByParent`.
     */
    val deleteTargetChildCount: Int? = null,
    val showMovePickerFor: Item? = null,
    /**
     * UPG-014: when non-null the batch (multi-item) Move picker dialog is
     * open and the picker VM operates on these item IDs. Snapshot of
     * `selectedIds` at the moment the user tapped Move; preserved here so
     * `selectedIds` itself stays untouched (selection survives a cancel).
     */
    val showBatchMovePickerForIds: List<String>? = null,
    val dialogError: UiText? = null,
    val isDialogLoading: Boolean = false,
    /**
     * Wave 3 sync status (AC-006-100..107). Driven by `SyncRepository.status`
     * — the ViewModel observes it in `onStart` and mirrors into state.
     */
    val syncStatus: SyncStatus = SyncStatus.CONNECTING,
    /**
     * True when sync is paused because of the Wi-Fi-only user setting on
     * mobile data (AC-006-103). Wired up once SyncPreferences × NetworkObserver
     * plumbing lands; for now the field exists so the pill renders the correct
     * "Sync paused (Wi-Fi only)" copy without a second VM change.
     */
    val syncWifiOnly: Boolean = false,
    /**
     * Controls visibility of the ambient sync pill. Always flips to `true`
     * on a status change and is flipped back to `false` by the VM after a
     * 3-second delay while the status is still SYNCED (the happy-path
     * auto-hide per the wave-3-sync design cache). The delay lives in the
     * VM, not the component, per `feedback_no_remember_in_ds_components`.
     */
    val showSyncPill: Boolean = false,
    /**
     * Sort key for the active `pagedItems` flow (UPG-002-015). Default
     * [SortBy.NAME] matches the prior baseline (no sort param sent ↔ name asc).
     */
    val sortBy: SortBy = SortBy.NAME,
    /**
     * Sort direction for the active `pagedItems` flow (UPG-002-015). Default
     * [SortOrder.ASC] matches the prior baseline.
     */
    val sortOrder: SortOrder = SortOrder.ASC,
    /**
     * Active kind filter for the active `pagedItems` flow (UPG-002-015 +
     * UPG-002-020). `null` means "All" — no `kind` parameter on the wire.
     */
    val kindFilter: FileKind? = null,
    /**
     * Drives the combined sort/filter bottom sheet (`FoldioSortFilterSheet`).
     * Both summary chips open the same sheet; `false` keeps it dismissed.
     */
    val showSortFilterSheet: Boolean = false,
    /**
     * Batch selection state (UPG-002-027..031). `true` means the user is
     * mid-selection; row taps add/remove from [selectedIds] instead of
     * navigating. Long-press on any row in the default state turns this on
     * and adds the long-pressed row to the set.
     */
    val isSelectionMode: Boolean = false,
    /**
     * IDs of currently-selected items in batch mode. Empty when
     * [isSelectionMode] is false.
     */
    val selectedIds: Set<String> = emptySet(),
    /**
     * Live progress of an in-flight async batch operation (UPG-002-029).
     * `null` between operations; populated when the user triggers an async
     * batch that returns an operationId, then mutated by SSE
     * `OPERATION_PROGRESS` / `OPERATION_COMPLETED` / `OPERATION_FAILED` events.
     */
    val activeBatchOperation: BatchProgress? = null,
    /**
     * UPG-010-011: visibility of the multi-item delete confirmation
     * `FoldioDialog`. `true` means the dialog is up; tapping Delete in the
     * batch action bar flips this on, ConfirmBatchDelete or DismissDialog
     * flips it off.
     */
    val showBatchDeleteDialog: Boolean = false,
    /**
     * UPG-010 UX FIX: pending drag-drop move target. Populated when the user
     * releases a drag over a valid folder; cleared on confirm or cancel of
     * the move-confirmation dialog. Null while no move is pending.
     */
    val pendingMoveTarget: PendingMoveTarget? = null,
    /**
     * UPG-010 E-flow-1: three-state drag machine.
     * `Idle` is the default; `SingleItemDrag` and `MultiSelectDrag` are the
     * two transient drag-in-flight states. Chip pointer offset is held
     * screen-locally (NOT here) so per-frame updates do not trigger ViewModel
     * state recomposition (UPG-010-020).
     */
    val dragState: DragState = DragState.Idle,
    /**
     * UPG-010-029/030: pending batch-delete retry list. Populated when
     * `batchDelete` fails so a Retry tap in the error snackbar can re-submit
     * the same IDs without forcing the user back into selection mode.
     * Cleared on success or `DismissErrorSnackbar`.
     */
    val batchDeleteRetryIds: List<String> = emptyList(),
    /**
     * UPG-010-031: pending batch-move retry IDs. Populated when `batchMove`
     * fails so a Retry tap in the error snackbar can re-submit the same IDs
     * with the same target. Cleared on success or `DismissErrorSnackbar`.
     */
    val batchMoveRetryItemIds: List<String> = emptyList(),
    /**
     * UPG-010-031: pending batch-move retry target. `null` = no pending retry
     * (Retry hidden); non-null is the target parent ID (empty string = root).
     */
    val batchMoveRetryTarget: String? = null,
    /**
     * UPG-011-011: rail drill-down stack. Mirrors `folderStack`'s shape but is
     * scoped to the tablet folder-tree rail (left pane). The rail navigates
     * independently from the content pane — tapping a rail row updates BOTH
     * (the content pane navigates into the tapped folder, and the rail drills
     * into it so the user sees its children + selected-row highlight).
     *
     * Empty list = rail is at root; entries are ancestors leading up to
     * [railCurrentFolder]. Always [].size == [railCurrentFolder].depth-from-root.
     */
    val railFolderStack: List<Item> = emptyList(),
    /**
     * UPG-011-011: folder whose children the rail currently shows. `null` = rail
     * is at root (showing top-level folders). Drives:
     *  - The rail header: `Root` vs `Nested(crumbs)`.
     *  - The selected-row treatment per UPG-011-012 (when this matches an entry
     *    in the rail's loaded entries, the row renders `isSelected = true`).
     *  - The `parentId` passed to `FileRepository.getItems` when refreshing the
     *    rail's entry list.
     */
    val railCurrentFolder: Item? = null,
    /**
     * UPG-011-011: rail's currently-loaded list of folder children at
     * [railCurrentFolder]. Populated by the VM via `FileRepository.getItems`
     * on rail drill events; `isLoading` below drives the skeleton state.
     *
     * Filtered to `FileType.FOLDER` only — the rail is a folder navigator,
     * not a file list. Sorted by name ascending to match the breadcrumb-style
     * navigation pattern (deterministic alphabetic).
     */
    val railEntries: List<Item> = emptyList(),
    /**
     * UPG-011-011: true while the rail is fetching the children of
     * [railCurrentFolder] from the repository. Drives `FolderTreeState.Loading`
     * (skeleton rows). Cleared when entries arrive (success or empty).
     */
    val railIsLoading: Boolean = false,
    /**
     * UPG-011-014 + GAP-011-004: parent folder id for the next CreateFolder
     * confirmation. `null` means "use [currentFolder]?.id" (the legacy FAB +
     * breadcrumb path). Non-null means "use this id — the dialog was opened
     * from the rail header against [railCurrentFolder]."
     *
     * Cleared on dialog dismiss / success so a subsequent FAB-driven open
     * defaults back to the content-pane scope.
     */
    val pendingCreateFolderParentId: String? = null,
    /**
     * R5.2a: snapshot of the last picked file plus the folder it was uploaded
     * into. Held only so the "Retry" action on an error snackbar can re-fire
     * the upload without forcing the user back through the OS picker. Cleared
     * on upload success or when the user dismisses the snackbar by initiating
     * a new upload.
     *
     * Holds METADATA + the opaque platform reference only (per AC-R5-2a-035) —
     * never plaintext bytes. The reference is the same `String` the picker
     * returned; the upload pipeline re-opens it via [SourceFileFactory].
     */
    val lastUploadAttempt: UploadAttempt? = null,
    /**
     * Non-null while the server-authoritative name-collision dialog is up
     * (Figma `1167:4434`). Populated when `/uploads/initiate` returns
     * `409 FILE_DUPLICATE_NAME` for a new-file upload; drives
     * `FoldioNameCollisionDialog`. The picked source + the resolution payload
     * live in a VM-private field — this holds display data only.
     */
    val nameCollision: NameCollisionUi? = null,
    /**
     * Non-null while the RENAME name-collision dialog is up — renaming an item
     * to a name already taken in its folder (`409 FILE_DUPLICATE_NAME` from
     * `PATCH /files/{id}`). Drives the same `FoldioNameCollisionDialog`
     * (Replace / Keep both / Skip). The pending rename context lives in a
     * VM-private field; this holds display data only.
     */
    val renameCollision: NameCollisionUi? = null,
    /**
     * Track D (ADR-020): the file currently being prepared for external edit,
     * or `null` when no edit is gating. While non-null the file-actions sheet's
     * Edit row shows a "Preparing…/Downloading…" affordance and is non-tappable
     * so the user can't fire a second edit on the same item. Set the moment the
     * user taps Edit, cleared once the editor has been launched (or on failure).
     * Holds the [Item.id] only — the row metadata is already rendered from the
     * selected item.
     */
    val editGatingItemId: String? = null,
    /**
     * Set when the user taps Edit on a file larger than
     * [com.plcoding.foldio.filemanagement.domain.EditPolicy.LARGE_EDIT_THRESHOLD_BYTES]
     * that is not yet downloaded — drives the ">15 MB, download to edit?" confirmation dialog.
     * Confirm proceeds to the same `edit()` launch (still warm, never a
     * persistent pin); Cancel clears this without launching. Null = no dialog.
     */
    val pendingLargeEditItem: Item? = null,
    /**
     * Issue #194 — armed clipboard item for the Copy → Paste here flow per Figma
     * `1173:5025`. Non-null = floating Paste here button renders (above bottom-
     * nav, replacing the upload FAB while armed). Null = no clipboard, default
     * FAB visible.
     *
     * After the scope correction landed (PR #195 feedback): this field is a
     * **mirror** of the app-global
     * [com.plcoding.foldio.filemanagement.domain.clipboard.CopyClipboard]
     * singleton, kept in lockstep via the VM's `observeClipboard` collector
     * (started in `init {}` so it tracks even before the screen subscribes).
     * The mirror exists so the screen's existing `state.clipboardItem != null`
     * wire-up keeps working without exposing a second flow; the source of
     * truth is the singleton, which Home + Recents also stage into. See
     * [ClipboardItem] for v1 scope decisions (single item, in-memory only,
     * auto-clear on successful paste, no UI cancel gesture).
     */
    val clipboardItem: ClipboardItem? = null,
    /**
     * Issue #194 polish-5 — true while the Paste here API call is in flight.
     * Flipped on at the start of `onPasteHereClick`, off again on terminal
     * (success or failure). The screen renders the Paste here pill only when
     * `clipboardItem != null && !pasteInFlight` — so the pill **disappears
     * the moment** the user taps it (prevents double-tap + matches the
     * Figma frame 42 → 43 transition where the destination view replaces
     * the pill once the paste fires). The inflight Info snackbar fires
     * synchronously with this flag flipping on; the terminal success/error
     * snackbar replaces it once the API returns.
     *
     * On failure the flag flips back to false (Paste here re-appears) so
     * the user can retry without re-staging. On success the flag flips back
     * AND [clipboardItem] is cleared, so the FAB slot rehydrates with the
     * upload affordance.
     */
    val pasteInFlight: Boolean = false,
)

/**
 * R5.2a: snapshot of a previously-attempted upload, used to support the
 * Retry action on the upload-error snackbar without re-launching the OS
 * picker. See [FileBrowserState.lastUploadAttempt].
 */
data class UploadAttempt(
    val picked: PickedFile,
    val parentId: String?,
)

/**
 * Display data for the upload name-collision dialog (`FoldioNameCollisionDialog`,
 * Figma `1167:4434`). All values come from the server `409 FILE_DUPLICATE_NAME`
 * payload — no local cache read. The picked source + resolution payload needed
 * to actually re-run the upload live in a VM-private field, not here.
 */
data class NameCollisionUi(
    val existingName: String,
    val existingExtension: String?,
    val sizeLabel: String?,
)

/**
 * UPG-010 E-flow-1: three-state drag machine (GAP-010-001 resolved — Option A).
 *
 * - [Idle] — default, no drag in flight. No `FoldioDragOverlay` rendered.
 * - [SingleItemDrag] — drag started from a single row while NOT in selection
 *   mode. The chip shows the dragged item's filename (UPG-010-034).
 * - [MultiSelectDrag] — drag started while in selection mode; carries the
 *   full selected set + the dragged row. Chip shows "N items" (UPG-010-035).
 *
 * `hoveredTargetId` in both active variants is the folder ID currently under
 * the pointer (null when hovering non-target areas), driving per-row Drag axis
 * (DropValid / DropInvalid) overrides in the screen.
 */
sealed interface DragState {
    data object Idle : DragState
    data class SingleItemDrag(
        val itemId: String,
        val hoveredTargetId: String? = null,
    ) : DragState
    data class MultiSelectDrag(
        val selectedIds: Set<String>,
        val hoveredTargetId: String? = null,
    ) : DragState
}

/**
 * Snapshot of an in-flight async batch operation (UPG-002-029). Pure VM
 * state — no UI work in here.
 */
data class BatchProgress(
    val operationId: String,
    val kind: BatchKind,
    val totalItems: Int,
    val progress: Int = 0,
    val isComplete: Boolean = false,
)

enum class BatchKind { DELETE, MOVE }

enum class ViewMode { LIST, GRID }

/**
 * UPG-010 UX FIX: pending drag-drop move target. Holds the resolved
 * destination folder + the ids that will be moved on confirmation. The
 * batchMove API call is gated behind a confirmation dialog (per user
 * request) so accidental drops can be cancelled.
 */
data class PendingMoveTarget(
    val targetFolderId: String,
    val targetFolderName: String,
    val itemIds: List<String>,
    val wasMultiSelect: Boolean,
)
