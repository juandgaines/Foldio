package com.plcoding.foldio.filemanagement.presentation.browser

import com.plcoding.foldio.core.presentation.util.UiText
import com.plcoding.foldio.filemanagement.domain.FileKind
import com.plcoding.foldio.filemanagement.domain.Item
import com.plcoding.foldio.filemanagement.domain.SortBy
import com.plcoding.foldio.filemanagement.domain.SortOrder
import com.plcoding.foldio.filemanagement.domain.StorageUsage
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
    val viewMode: ViewMode = ViewMode.LIST,
    val storageUsage: StorageUsage? = null,
    val isOffline: Boolean = false,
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
)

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
