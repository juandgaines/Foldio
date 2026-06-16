package com.plcoding.foldio.filemanagement.presentation.recents

import com.plcoding.foldio.core.designsystem.components.ItemSyncStatus
import com.plcoding.foldio.core.presentation.util.UiText
import com.plcoding.foldio.filemanagement.domain.Item

/**
 * State for the standalone Recents tab. After the W7 Paging 3 migration the
 * items list itself lives in `RecentsViewModel.pagedItems`
 * (`Flow<PagingData<Item>>`), not in this state — the screen collects pages
 * via `collectAsLazyPagingItems()` and reads `loadState` for the
 * loading / error / empty branches.
 *
 * This state only carries cross-cutting flags that the paging stream cannot
 * express on its own — currently [isOffline] for the offline banner, plus
 * Issue #182's per-row action-sheet selection.
 */
data class RecentsState(
    val isOffline: Boolean = false,
    /**
     * Issue #182 — the row the user long-pressed / opened the overflow on.
     * Non-null while the `FoldioItemActionsSheet` is displayed. Each VM
     * handler clears this to `null` before launching the operation so the
     * sheet auto-dismisses.
     */
    val selectedItemForActions: Item? = null,
    /**
     * Inline item-action dialogs (parity with the Files section). While any is
     * active the actions sheet is hidden and the matching dialog / folder picker
     * renders for [selectedItemForActions].
     */
    val showRenameDialog: Boolean = false,
    val showDeleteDialog: Boolean = false,
    val showMovePicker: Boolean = false,
    val deleteTargetChildCount: Int? = null,
    val dialogError: UiText? = null,
    val isDialogLoading: Boolean = false,
    /**
     * Set when the user taps Edit on a file larger than
     * [com.plcoding.foldio.filemanagement.domain.EditPolicy.LARGE_EDIT_THRESHOLD_BYTES]
     * that is not yet downloaded — drives the ">15 MB, download to edit?" dialog. Confirm
     * proceeds to the same warm-cache `edit()` launch; Cancel clears this. Null
     * = no dialog.
     */
    val pendingLargeEditItem: Item? = null,
    /**
     * #197 — per-item sync badge state, keyed by item id. Computed in
     * [RecentsViewModel] from the download/offline-readiness flows via
     * `resolveItemSyncStatus`. Items absent from the map get no badge. STALE is
     * forward-compat (no freshness signal yet — TODO(#197)).
     */
    val syncStatusByItemId: Map<String, ItemSyncStatus> = emptyMap(),
)
