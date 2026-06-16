package com.plcoding.foldio.filemanagement.presentation.browser

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.OfflinePin
import androidx.compose.material.icons.automirrored.filled.DriveFileMove
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.paging.LoadState
import androidx.paging.PagingData
import androidx.paging.compose.LazyPagingItems
import com.plcoding.foldio.core.data.paging.DataErrorException
import com.plcoding.foldio.filemanagement.presentation.util.toDispatchedUiText
import foldio.composeapp.generated.resources.Res
import foldio.composeapp.generated.resources.cancel_button
import foldio.composeapp.generated.resources.cd_new_folder
import foldio.composeapp.generated.resources.cd_paste_here_with_name
import foldio.composeapp.generated.resources.cd_upload_fab
import foldio.composeapp.generated.resources.delete_file_body
import foldio.composeapp.generated.resources.external_edit_large_body
import foldio.composeapp.generated.resources.external_edit_large_cancel
import foldio.composeapp.generated.resources.external_edit_large_download
import foldio.composeapp.generated.resources.external_edit_large_title
import foldio.composeapp.generated.resources.external_edit_preparing
import foldio.composeapp.generated.resources.file_action_edit
import foldio.composeapp.generated.resources.offline_files_remove_action
import foldio.composeapp.generated.resources.delete_folder_body
import foldio.composeapp.generated.resources.delete_folder_empty_body
import foldio.composeapp.generated.resources.ds_filter_chip_all
import foldio.composeapp.generated.resources.ds_filter_kind_all
import foldio.composeapp.generated.resources.ds_filter_kind_archives
import foldio.composeapp.generated.resources.ds_filter_kind_audio
import foldio.composeapp.generated.resources.ds_filter_kind_documents
import foldio.composeapp.generated.resources.ds_filter_kind_images
import foldio.composeapp.generated.resources.ds_filter_kind_other
import foldio.composeapp.generated.resources.ds_filter_kind_videos
import foldio.composeapp.generated.resources.ds_sort_arrow_asc
import foldio.composeapp.generated.resources.ds_sort_arrow_desc
import foldio.composeapp.generated.resources.ds_sort_filter_section_filter_by_type
import foldio.composeapp.generated.resources.ds_sort_filter_section_order
import foldio.composeapp.generated.resources.ds_sort_filter_section_sort_by
import foldio.composeapp.generated.resources.ds_sort_filter_title
import foldio.composeapp.generated.resources.ds_sort_option_date_modified
import foldio.composeapp.generated.resources.ds_sort_option_name
import foldio.composeapp.generated.resources.ds_sort_option_size
import foldio.composeapp.generated.resources.ds_sort_option_type
import foldio.composeapp.generated.resources.error_unknown
import foldio.composeapp.generated.resources.delete_button
import foldio.composeapp.generated.resources.files_batch_completed_delete
import foldio.composeapp.generated.resources.files_batch_completed_move
import foldio.composeapp.generated.resources.files_batch_delete
import foldio.composeapp.generated.resources.files_batch_delete_dialog_body
import foldio.composeapp.generated.resources.files_batch_move_dialog_body
import foldio.composeapp.generated.resources.files_batch_move_dialog_confirm
import foldio.composeapp.generated.resources.files_batch_move_dialog_title_plural
import foldio.composeapp.generated.resources.files_batch_move_dialog_title_singular
import foldio.composeapp.generated.resources.files_batch_delete_dialog_title
import foldio.composeapp.generated.resources.files_batch_delete_dialog_title_plural
import foldio.composeapp.generated.resources.files_batch_dismiss
import foldio.composeapp.generated.resources.files_batch_move
import foldio.composeapp.generated.resources.files_batch_progress_delete
import foldio.composeapp.generated.resources.files_batch_progress_move
import foldio.composeapp.generated.resources.files_batch_selected_count
import foldio.composeapp.generated.resources.versions_action_versions
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource
import androidx.paging.compose.collectAsLazyPagingItems
import androidx.paging.compose.itemKey
import com.plcoding.foldio.core.designsystem.components.BottomSheetAction
import com.plcoding.foldio.core.designsystem.components.BreadcrumbItem
import com.plcoding.foldio.core.designsystem.util.DeviceConfiguration
import com.plcoding.foldio.core.designsystem.util.currentDeviceConfiguration
import com.plcoding.foldio.core.designsystem.components.FileItemRow
import com.plcoding.foldio.core.designsystem.components.FileItemRowDragState
import com.plcoding.foldio.core.designsystem.components.FileItemRowSelection
import com.plcoding.foldio.core.designsystem.components.FileTypeIcon
import com.plcoding.foldio.core.designsystem.components.FoldioDragOverlay
import com.plcoding.foldio.core.designsystem.components.FoldioDragOverlayContent
import com.plcoding.foldio.core.designsystem.components.FoldioBottomSheet
import com.plcoding.foldio.core.designsystem.components.FoldioBreadcrumb
import com.plcoding.foldio.core.designsystem.components.FoldioDeleteConfirmationDialog
import com.plcoding.foldio.core.designsystem.components.FoldioDialog
import com.plcoding.foldio.core.designsystem.components.FoldioDialogCancelVariant
import com.plcoding.foldio.core.designsystem.components.FoldioDialogKind
import com.plcoding.foldio.core.designsystem.components.FoldioItemRenameDialog
import com.plcoding.foldio.core.designsystem.components.FoldioNameCollisionDialog
import com.plcoding.foldio.core.designsystem.components.FoldioEmptyState
import com.plcoding.foldio.core.designsystem.components.FoldioErrorState
import com.plcoding.foldio.core.designsystem.components.FoldioFab
import com.plcoding.foldio.core.designsystem.components.FoldioPasteHereButton
import com.plcoding.foldio.core.designsystem.components.FoldioGridCard
import com.plcoding.foldio.core.designsystem.components.FoldioPaginationFooter
import com.plcoding.foldio.core.designsystem.components.FoldioPullToRefresh
import com.plcoding.foldio.core.designsystem.components.FoldioScaffold
import com.plcoding.foldio.core.designsystem.components.FoldioSnackbar
import com.plcoding.foldio.core.designsystem.components.FoldioSnackbarKind
import com.plcoding.foldio.core.designsystem.components.FoldioSnackbarVisuals
import com.plcoding.foldio.core.designsystem.components.SnackbarAction
import com.plcoding.foldio.core.designsystem.components.FoldioSkeletonGridCard
import com.plcoding.foldio.core.designsystem.components.FoldioSkeletonRow
import com.plcoding.foldio.core.designsystem.components.FoldioRadioRow
import com.plcoding.foldio.core.designsystem.components.PaginationFooterState
import com.plcoding.foldio.core.designsystem.components.FoldioSortChipsRow
import com.plcoding.foldio.core.designsystem.components.FoldioSortDirectionToggle
import com.plcoding.foldio.core.designsystem.components.FoldioSortFilterSheet
import com.plcoding.foldio.core.designsystem.components.FoldioSortFilterSummary
import com.plcoding.foldio.core.designsystem.components.FoldioSyncErrorBanner
import com.plcoding.foldio.core.designsystem.components.FoldioSyncStatusPill
import com.plcoding.foldio.core.designsystem.components.FoldioTextField
import com.plcoding.foldio.core.designsystem.components.SortDirection
import com.plcoding.foldio.sync.domain.SyncStatus
import com.plcoding.foldio.core.designsystem.theme.extended
import com.plcoding.foldio.filemanagement.domain.FileKind
import com.plcoding.foldio.filemanagement.domain.FolderCrumb
import com.plcoding.foldio.filemanagement.domain.Item
import com.plcoding.foldio.filemanagement.domain.FileType
import com.plcoding.foldio.filemanagement.domain.SortBy
import com.plcoding.foldio.filemanagement.domain.SortOrder
import com.plcoding.foldio.core.presentation.util.formatFileSize
import com.plcoding.foldio.core.presentation.util.resolveRowSyncStatus
import com.plcoding.foldio.filemanagement.presentation.util.formatFileMetadata
import kotlinx.coroutines.flow.Flow

/**
 * @param onChipOffsetChange Optional hoist of the drag-chip pointer position.
 *   When non-null (the canonical path used by `FileBrowserAdaptiveContainer`),
 *   the screen propagates window-root pointer offsets to the parent and the
 *   parent owns the [FoldioDragOverlay] render — this keeps the chip in the
 *   coordinate space shared with the rail in two-pane mode so the chip
 *   tracks the finger correctly across both panes. When null (existing
 *   screenshot previews / direct callers), the screen keeps an internal
 *   `dragChipOffset` mutableState and renders the overlay inline.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FileBrowserScreen(
    state: FileBrowserState,
    pagedItems: Flow<PagingData<Item>>,
    refreshSignal: Flow<Unit>,
    onAction: (FileBrowserAction) -> Unit,
    modifier: Modifier = Modifier,
    snackbarHostState: SnackbarHostState? = null,
    onChipOffsetChange: ((Offset) -> Unit)? = null,
    // UPG-011 follow-up: in tablet two-pane mode the rail already renders a
    // breadcrumb in its header; the content-pane breadcrumb is redundant.
    // Default false preserves the existing single-pane look.
    hideBreadcrumb: Boolean = false,
    // UPG-016 C1 — enable the mobile-only expanded popover on the content-pane
    // breadcrumb. The adaptive container opts in for COMPACT (mobile) and
    // keeps it false on tablet so the rail's breadcrumb stays read-only.
    breadcrumbExpandable: Boolean = false,
) {
    val items: LazyPagingItems<Item> = pagedItems.collectAsLazyPagingItems()

    // VM-initiated refresh (pull-to-refresh action, post-CRUD). Paging listens to
    // Room changes automatically, so most CRUDs refresh without this — but some
    // ops (refresh button, create/rename/move/delete) explicitly emit to force
    // a RemoteMediator REFRESH and re-sync cursors.
    LaunchedEffect(items) {
        refreshSignal.collect { items.refresh() }
    }

    // AC-002-090: when pull-to-refresh fails on a non-empty list, the list
    // stays visible (that's the AC-002-080 cache-first behaviour) but the
    // user needs to know the refresh didn't land. Surface a snackbar; the
    // "blank screen + retry" branch at isInitialError below covers the
    // empty-cache case.
    val refreshState = items.loadState.refresh
    LaunchedEffect(refreshState, items.itemCount) {
        if (refreshState is LoadState.Error && items.itemCount > 0 && snackbarHostState != null) {
            snackbarHostState.currentSnackbarData?.dismiss()
            val dataError = (refreshState.error as? DataErrorException)?.dataError
            val message = dataError?.toDispatchedUiText()?.asStringAsync()
                ?: refreshState.error.message
                ?: getString(Res.string.error_unknown)
            snackbarHostState.showSnackbar(message)
        }
    }

    // UPG-010 UX FIX: OS back gesture should exit selection mode before
    // popping the nav stack. Deferred: CMP `ui-backhandler` module not on
    // composeApp's classpath; needs a `androidx.compose.ui:ui-backhandler`
    // gradle dep add before BackHandler(enabled = state.isSelectionMode) {
    //     onAction(FileBrowserAction.ExitSelectionMode) }
    // can be wired here. Tracked as follow-up; close-button in the top bar
    // already covers the explicit exit path.

    // UPG-010-020: chip pointer offset is screen-local — never pushed through
    // FileBrowserState or the ViewModel. Per-frame mutations would re-emit
    // state for every drag tick.
    //
    // UPG-011-031 fix: when `onChipOffsetChange` is hoisted (the canonical
    // two-pane path via `FileBrowserAdaptiveContainer`), pass offsets to the
    // parent and skip the inline overlay. The parent renders the overlay at
    // the adaptive-container's root Box so the chip tracks the finger across
    // both panes. When the callback is null we fall back to the legacy
    // self-contained path (existing screenshot previews / direct callers).
    var internalDragChipOffset by remember { mutableStateOf(Offset.Zero) }
    val effectiveChipOffsetCallback: (Offset) -> Unit = if (onChipOffsetChange != null) {
        onChipOffsetChange
    } else {
        { internalDragChipOffset = it }
    }
    val renderInlineOverlay = onChipOffsetChange == null
    // Track per-item row bounds in root coordinates so drag hover detection
    // can map the pointer position to a row id without re-emitting state on
    // every pointer event. Keyed by item id; cleared on dispose of the row.
    val rowBoundsByItemId = remember { mutableStateMapOf<String, Rect>() }

    FoldioScaffold(
        modifier = modifier,
        snackbarHostState = snackbarHostState,
        // R5.2a: route every snackbar through `FoldioSnackbar` so the upload
        // success/error snackbars (and any other call site that opts in via
        // `FoldioSnackbarVisuals`) render with the DS chrome. Legacy call
        // sites that still call `showSnackbar(message)` without custom
        // visuals fall through to the INFO kind by default.
        snackbarContent = { data ->
            val visuals = data.visuals as? FoldioSnackbarVisuals
            val kind = visuals?.kind ?: FoldioSnackbarKind.INFO
            val actionLabel = data.visuals.actionLabel
            FoldioSnackbar(
                message = data.visuals.message,
                kind = kind,
                action = if (actionLabel != null) {
                    SnackbarAction(label = actionLabel, onClick = { data.performAction() })
                } else {
                    null
                },
            )
        },
        topBar = {
            FileBrowserTopBar(
                title = state.currentFolder?.name ?: "Files",
                showBackArrow = state.currentFolder != null,
                viewMode = state.viewMode,
                onBackClick = { onAction(FileBrowserAction.NavigateUp) },
                onSearchClick = { onAction(FileBrowserAction.OnSearchClick) },
                onNewFolderClick = { onAction(FileBrowserAction.ShowCreateFolderDialog) },
                onViewModeToggle = { onAction(FileBrowserAction.ToggleViewMode) },
                isSelectionMode = state.isSelectionMode,
                selectedCount = state.selectedIds.size,
                onExitSelectionMode = { onAction(FileBrowserAction.ExitSelectionMode) },
                onBatchDelete = { onAction(FileBrowserAction.ShowBatchDeleteDialog) },
                // UPG-013-004: dispatch the new ShowBatchMovePicker action.
                onBatchMove = { onAction(FileBrowserAction.ShowBatchMovePicker) },
                isOffline = state.isOffline,
            )
        },
        floatingActionButton = {
            // UPG-010 BUG FIX: the FAB sits in the Scaffold's bottom-end
            // slot and overlaps the BatchActionBar's right edge — including
            // the Delete IconButton. Users in selection mode could see the
            // count text but not the Delete affordance. Hide the FAB while
            // selection mode is active; "Create folder" is meaningless in
            // that context anyway.
            //
            // Issue #194 polish-3: while the Files clipboard is armed, hide
            // the upload FAB and render the bottom-CENTER Paste here pill as
            // a separate overlay inside the scaffold body (NOT in this slot —
            // the slot is bottom-end). Per Figma 1173:5192 the pill sits at
            // (125, 719) in a 390-wide frame → bottom-center, not bottom-end.
            // Frame 42 shows the FAB hidden when the pill is up, matching
            // the gesture-focus rationale ("user initiated a copy intent;
            // next expected gesture is the paste").
            if (!state.isSelectionMode && state.clipboardItem == null) {
                // R5.2a: FAB is the upload affordance. The default DS icon
                // is `Icons.Default.Add` (DS source-of-truth at Figma
                // 813:265 — see r5-2a-upload-trigger.md §1); we override
                // the content description so TalkBack/VoiceOver announces
                // upload intent instead of the generic "Add" used elsewhere.
                FoldioFab(
                    onClick = { onAction(FileBrowserAction.OnFabClick) },
                    enabled = !state.isOffline,
                    // Track B test-infra: stable id so `FileBrowserRobot`
                    // can locate the upload FAB without depending on icon
                    // CD copy.
                    modifier = Modifier.testTag(FileBrowserTestTags.UPLOAD_FAB),
                    icon = {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = stringResource(Res.string.cd_upload_fab),
                            tint = if (!state.isOffline) {
                                MaterialTheme.colorScheme.onPrimary
                            } else {
                                MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.6f)
                            },
                        )
                    },
                )
            }
        },
    ) { padding ->
      Box(
          modifier = Modifier
              .fillMaxSize()
              .padding(padding),
      ) {
        Column(
            modifier = Modifier.fillMaxSize(),
        ) {
            if (state.isOffline) OfflineBanner()

            // Wave 3 sync indicator. Merge rule (design cache §Interaction with
            // OfflineBanner): device-offline banner always wins — never stack
            // an "offline" sync pill under an already-shown OfflineBanner.
            // The pill's own OFFLINE/ERROR branches short-circuit so callers
            // don't have to duplicate this check.
            if (!state.isOffline && state.showSyncPill) {
                when (state.syncStatus) {
                    SyncStatus.ERROR -> FoldioSyncErrorBanner(
                        onRetry = { onAction(FileBrowserAction.RetrySyncConnection) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    // OFFLINE is intentionally a no-op here — already covered by
                    // the existing OfflineBanner above when state.isOffline is
                    // true. When the sync-layer reports OFFLINE but the device
                    // layer has not yet flipped isOffline, the pill simply hides
                    // rather than rendering a conflicting chip.
                    SyncStatus.OFFLINE -> Unit
                    SyncStatus.CONNECTING,
                    SyncStatus.SYNCED,
                    SyncStatus.PAUSED -> FoldioSyncStatusPill(
                        status = state.syncStatus,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                        wifiOnly = state.syncWifiOnly,
                    )
                }
            }

            if (!hideBreadcrumb) {
            val breadcrumbPath = buildBreadcrumbPath(state.serverBreadcrumb, state.folderStack, state.currentFolder)
            // UPG-016 C3 — expanded popover state hoisted at the screen level
            // and keyed on the current folder id so navigating dismisses the
            // popover automatically. Presentation-only state — fine to live in
            // `remember`; not part of any persisted ViewModel surface.
            var breadcrumbExpanded by remember(state.currentFolder?.id) {
                mutableStateOf(false)
            }
            FoldioBreadcrumb(
                path = breadcrumbPath,
                onItemClick = { folderId ->
                    // `state` in this lambda is the snapshot from the last composition;
                    // a synchronous while-loop here would never see the updated
                    // currentFolder and would spin-fire NavigateUp until the UI freezes
                    // (PR #13 review). Collapse the whole traversal into one ViewModel
                    // action that clears stack + currentFolder atomically.
                    // UPG-016 ARCH-001 — ancestor (non-null) crumbs route through
                    // `OpenFolder(id)` so the user actually navigates to that
                    // ancestor instead of silently no-op'ing.
                    if (folderId == null) {
                        onAction(FileBrowserAction.NavigateToRoot)
                    } else {
                        onAction(FileBrowserAction.OpenFolder(folderId))
                    }
                },
                // UPG-016 pinned-trailing — pill must fill the row so the
                // pinned-trailing current crumb can sit flush against the
                // screen's right edge margin. Without `fillMaxWidth()` the
                // pill grows intrinsically and there is no right edge for
                // the trailing region to pin to (the very bug this fix
                // exists to close — issue surfaced via screenshot of
                // `Root > … > xasqwe > qweqweqw` clipped on the right).
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                expandable = breadcrumbExpandable,
                expanded = breadcrumbExpanded,
                onExpandedChange = { breadcrumbExpanded = it },
            )
            }

            // UPG-002-019/020: sort+filter summary pill row, below breadcrumb,
            // above list/grid. Per files-browsing-r3-delta cache §2.1.
            FoldioSortFilterSummary(
                sortLabel = formatSortChipLabel(state.sortBy, state.sortOrder),
                kindLabel = formatKindChipLabel(state.kindFilter),
                onSortClick = { onAction(FileBrowserAction.SetSortFilterSheetOpen(true)) },
                onFilterClick = { onAction(FileBrowserAction.SetSortFilterSheetOpen(true)) },
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                enabled = !state.isOffline,
            )

            // AC-002-070/071/072 storage indicator removed from the Files screen
            // per user direction (2026-05-15): the indicator belongs on the
            // Home / Settings surface, not the file browser. The VM still
            // fetches `storageUsage` so other consumers can read it from
            // the same VM if needed, but this screen does not render it.

            FileBrowserContent(
                items = items,
                state = state,
                onAction = onAction,
                rowBoundsByItemId = rowBoundsByItemId,
                onChipOffsetChange = effectiveChipOffsetCallback,
            )
        }

        // UPG-010 UX FIX: bottom BatchActionBar removed. Delete now lives in
        // the top app bar's actions slot during selection mode (see
        // FileBrowserTopBar). Removing the bottom bar de-duplicates the
        // affordance and reclaims the space the FoldioFab used to cover.

        // BatchProgressCard removed: batch delete/move now use an optimistic
        // FoldioSnackbar fired the moment the async endpoint accepts the
        // request. The card's progress bar was misleading (SSE
        // OperationProgress arrived inconsistently through ngrok / on
        // congested networks, leaving the bar stuck mid-flight). The list
        // visibly emptying via SSE ITEM_DELETED is the completion signal.

        // UPG-010-020 / 035: floating drag overlay chip. Rendered above the
        // list whenever a drag is in flight. Position is `dragChipOffset`
        // (screen-local state) so per-frame updates don't churn the VM.
        //
        // UPG-011-031 fix: in two-pane mode the adaptive container owns the
        // overlay (it sits in the outer Box that wraps both rail + content
        // panes), so the screen skips this inline render. The container
        // exposes the same `DragOverlay` signature it imports from here.
        if (renderInlineOverlay) {
            DragOverlay(
                dragState = state.dragState,
                chipOffset = internalDragChipOffset,
                items = items,
            )
        }

        // Issue #194 polish-3: bottom-CENTER Paste here pill per Figma
        // 1173:5192's (125, 719) position in a 390-wide phone frame. The
        // scaffold's `floatingActionButton` slot is bottom-end, which was
        // the v1 mistake — we render the pill as our own overlay aligned
        // bottom-center inside the scaffold body so it sits at the same
        // y-baseline the FAB normally would but centred horizontally.
        // Scaffold's `padding` already includes the nav-bar / safeDrawing
        // inset, so the pill sits above the bottom-nav rail without any
        // extra inset math.
        // Issue #194 polish-5: hide the Paste here pill the moment the user
        // taps it — `pasteInFlight` flips true synchronously in the VM
        // before the API call starts. The inflight "Copying…" snackbar fires
        // alongside; on success the clipboard clears (pill stays gone +
        // FAB rehydrates); on failure pasteInFlight flips back to false
        // (pill returns, clipboard still armed for retry).
        if (state.clipboardItem != null && !state.pasteInFlight) {
            FoldioPasteHereButton(
                onClick = { onAction(FileBrowserAction.OnPasteHereClick) },
                onClear = { onAction(FileBrowserAction.ClearClipboard) },
                contentDescription = pasteHereContentDescription(
                    displayName = state.clipboardItem.displayName,
                ),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 16.dp)
                    .testTag(FileBrowserTestTags.PASTE_HERE_BUTTON),
            )
        }
      }
    }

    // Suppress the legacy single-item context menu while a batch selection
    // is active — long-press is overloaded for "enter selection".
    if (state.selectedItem != null &&
        !state.showRenameDialog &&
        !state.showDeleteDialog &&
        !state.isSelectionMode
    ) {
        FileContextMenu(
            item = state.selectedItem,
            isOffline = state.isOffline,
            isDownloaded = state.selectedItem.id in state.downloadedFileIds,
            isEditGating = state.editGatingItemId == state.selectedItem.id,
            onDismiss = { onAction(FileBrowserAction.DismissDialog) },
            onRename = { onAction(FileBrowserAction.ShowRenameDialog(state.selectedItem)) },
            onMove = { onAction(FileBrowserAction.ShowMovePicker(state.selectedItem)) },
            onCopy = { onAction(FileBrowserAction.OnCopyClick(state.selectedItem)) },
            onDelete = { onAction(FileBrowserAction.ShowDeleteDialog(state.selectedItem)) },
            onDownload = { onAction(FileBrowserAction.OnDownloadClick(state.selectedItem)) },
            onAvailableOffline = { onAction(FileBrowserAction.OnAvailableOfflineClick(state.selectedItem)) },
            onRemoveOffline = { onAction(FileBrowserAction.OnRemoveOfflineClick(state.selectedItem)) },
            onEdit = { onAction(FileBrowserAction.OnEditClick(state.selectedItem)) },
            onShowVersions = { onAction(FileBrowserAction.OnShowVersionsClick(state.selectedItem)) },
        )
    }

    if (state.showCreateFolderDialog) {
        CreateFolderDialog(
            isLoading = state.isDialogLoading,
            error = state.dialogError?.asString(),
            onConfirm = { name -> onAction(FileBrowserAction.CreateFolder(name)) },
            onCancel = { onAction(FileBrowserAction.DismissDialog) },
        )
    }

    if (state.showRenameDialog && state.selectedItem != null) {
        FoldioItemRenameDialog(
            currentName = state.selectedItem.name,
            isLoading = state.isDialogLoading,
            error = state.dialogError?.asString(),
            onConfirm = { newName -> onAction(FileBrowserAction.RenameItem(newName)) },
            onCancel = { onAction(FileBrowserAction.DismissDialog) },
        )
    }

    if (state.showDeleteDialog && state.selectedItem != null) {
        FoldioDeleteConfirmationDialog(
            itemName = state.selectedItem.name,
            isFolder = state.selectedItem.type == FileType.FOLDER,
            childCount = state.deleteTargetChildCount,
            onConfirm = { onAction(FileBrowserAction.ConfirmDelete(state.selectedItem)) },
            onCancel = { onAction(FileBrowserAction.DismissDialog) },
        )
    }

    // Large-file (>15 MB) edit-open confirmation: opening pulls bytes into the
    // warm cache, so confirm before launching the editor.
    state.pendingLargeEditItem?.let { largeItem ->
        FoldioDialog(
            title = stringResource(Res.string.external_edit_large_title),
            body = stringResource(
                Res.string.external_edit_large_body,
                formatFileSize(largeItem.sizeBytes),
            ),
            confirmText = stringResource(Res.string.external_edit_large_download),
            cancelText = stringResource(Res.string.external_edit_large_cancel),
            onConfirm = { onAction(FileBrowserAction.OnConfirmLargeEditDownload) },
            onCancel = { onAction(FileBrowserAction.OnDismissLargeEditDialog) },
            kind = FoldioDialogKind.INFO,
        )
    }

    if (state.showSortFilterSheet) {
        SortFilterSheet(state = state, onAction = onAction)
    }

    // UPG-010-011/012/013/014: multi-item delete confirmation dialog. Body
    // shows the count only (no enumeration of names — space constraint per
    // Figma state 39 screenshot).
    if (state.showBatchDeleteDialog && state.selectedIds.isNotEmpty()) {
        BatchDeleteConfirmationDialog(
            count = state.selectedIds.size,
            onConfirm = { onAction(FileBrowserAction.ConfirmBatchDelete) },
            onCancel = { onAction(FileBrowserAction.DismissDialog) },
        )
    }

    // UPG-010 UX FIX: drag-drop move confirmation. Surfaced when the user
    // releases a drag over a valid folder; gates the batchMove API call
    // behind an explicit confirmation. Cancel preserves selection so the
    // user can re-drag or pick a different target.
    state.pendingMoveTarget?.let { target ->
        BatchMoveConfirmationDialog(
            target = target,
            onConfirm = { onAction(FileBrowserAction.ConfirmPendingMove) },
            onCancel = { onAction(FileBrowserAction.CancelPendingMove) },
        )
    }

    // Server-authoritative upload name collision (Figma 1167:4434). Raised when
    // `/uploads/initiate` returns 409 FILE_DUPLICATE_NAME; the actions re-run
    // the upload as Replace (new version) / Keep both (name (1)) / Skip (abort).
    state.nameCollision?.let { collision ->
        FoldioNameCollisionDialog(
            existingName = collision.existingName,
            existingExtension = collision.existingExtension,
            sizeLabel = collision.sizeLabel,
            onReplace = { onAction(FileBrowserAction.OnReplaceCollision) },
            onKeepBoth = { onAction(FileBrowserAction.OnKeepBothCollision) },
            onSkip = { onAction(FileBrowserAction.OnSkipCollision) },
            onCancel = { onAction(FileBrowserAction.OnDismissCollision) },
        )
    }

    // Rename name-collision (PATCH 409 FILE_DUPLICATE_NAME): same Replace /
    // Keep both / Skip dialog. Replace deletes the colliding item then renames.
    state.renameCollision?.let { collision ->
        FoldioNameCollisionDialog(
            existingName = collision.existingName,
            existingExtension = collision.existingExtension,
            sizeLabel = collision.sizeLabel,
            onReplace = { onAction(FileBrowserAction.OnReplaceRenameCollision) },
            onKeepBoth = { onAction(FileBrowserAction.OnKeepBothRenameCollision) },
            onSkip = { onAction(FileBrowserAction.OnSkipRenameCollision) },
            onCancel = { onAction(FileBrowserAction.OnDismissRenameCollision) },
        )
    }
}

/**
 * UPG-010-011/012: confirmation dialog for batch delete. Body says only
 * "Delete N items?" + the destructive footer; no list of names (Figma state
 * 39). Wraps [FoldioDialog] in DESTRUCTIVE kind to surface the red-icon
 * affordance + destructive-button styling.
 */
@Composable
private fun BatchDeleteConfirmationDialog(
    count: Int,
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
) {
    val title = if (count == 1) {
        stringResource(Res.string.files_batch_delete_dialog_title, count)
    } else {
        stringResource(Res.string.files_batch_delete_dialog_title_plural, count)
    }
    FoldioDialog(
        title = title,
        body = stringResource(Res.string.files_batch_delete_dialog_body),
        confirmText = stringResource(Res.string.delete_button),
        cancelText = stringResource(Res.string.cancel_button),
        onConfirm = onConfirm,
        onCancel = onCancel,
        kind = FoldioDialogKind.DESTRUCTIVE,
        // UPG-010 M1: Destructive Kind in Figma `dialog` (820:244) renders the
        // Cancel pill as a ghost text button — no blue outline next to the red
        // Confirm. Default OUTLINED preserves Info / Warning Cancel styling.
        cancelButtonVariant = FoldioDialogCancelVariant.GHOST,
    )
}

/**
 * UPG-010 UX FIX: drag-drop move confirmation. Title shows the count;
 * body shows the destination folder name. Confirm = "Move"; Cancel
 * preserves selection state so the user can retry without re-selecting.
 */
@Composable
private fun BatchMoveConfirmationDialog(
    target: PendingMoveTarget,
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
) {
    val count = target.itemIds.size
    val title = if (count == 1) {
        stringResource(Res.string.files_batch_move_dialog_title_singular)
    } else {
        stringResource(Res.string.files_batch_move_dialog_title_plural, count)
    }
    FoldioDialog(
        title = title,
        body = stringResource(Res.string.files_batch_move_dialog_body, target.targetFolderName),
        confirmText = stringResource(Res.string.files_batch_move_dialog_confirm),
        cancelText = stringResource(Res.string.cancel_button),
        onConfirm = onConfirm,
        onCancel = onCancel,
        kind = FoldioDialogKind.INFO,
    )
}

/**
 * UPG-010-020/035: floating drag overlay chip. Positioned via
 * [Modifier.offset] driven by the screen-local [chipOffset]; the chip itself
 * is the canonical [FoldioDragOverlay] DS atom (PR #84). When [dragState] is
 * `Idle`, renders nothing.
 *
 * Single-item drag (UPG-010-034) → `Single` variant carrying the dragged
 * item's filename. Multi-select drag (UPG-010-035) → `Bulk` variant carrying
 * `selectedIds.size`.
 */
@Composable
internal fun DragOverlay(
    dragState: DragState,
    chipOffset: Offset,
    items: LazyPagingItems<Item>,
) {
    val density = LocalDensity.current
    val content: FoldioDragOverlayContent? = when (dragState) {
        DragState.Idle -> null
        is DragState.SingleItemDrag -> {
            // Look up the dragged item's name from the loaded paging snapshot.
            val name = itemNameForId(items, dragState.itemId)
                ?: return // not yet loaded — skip render this frame
            FoldioDragOverlayContent.Single(
                name = name,
                icon = {
                    FileTypeIcon(
                        isFolder = false,
                        extension = name.substringAfterLast('.', ""),
                    )
                },
            )
        }
        is DragState.MultiSelectDrag -> FoldioDragOverlayContent.Bulk(
            itemCount = dragState.selectedIds.size,
        )
    }
    if (content == null) return
    FoldioDragOverlay(
        content = content,
        modifier = Modifier
            .offset {
                IntOffset(
                    x = chipOffset.x.toInt(),
                    y = chipOffset.y.toInt(),
                )
            }
            // Touch density to avoid unused-import warnings on platforms that
            // need explicit conversions.
            .padding(start = with(density) { 0.dp }),
    )
}

private fun itemNameForId(items: LazyPagingItems<Item>, id: String): String? {
    repeat(items.itemCount) { index ->
        val item = items.peek(index) ?: return@repeat
        if (item.id == id) return item.name
    }
    return null
}

/**
 * Combined sort+filter bottom sheet (UPG-002-019/020). Per
 * files-browsing-r3-delta §2.3 the sheet hosts radios for sort key + chip
 * pair for direction + chip row for kind filter, plus Reset/Apply.
 *
 * Hoists [SheetState] internally (default `rememberModalBottomSheetState`)
 * — the DS component [FoldioSortFilterSheet] requires it as a non-default
 * parameter per `feedback_no_remember_in_ds_components` so the caller can
 * pre-configure expansion. The screen takes ownership here because the
 * sheet's lifetime is tied to a single state.showSortFilterSheet edge.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SortFilterSheet(
    state: FileBrowserState,
    onAction: (FileBrowserAction) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    // Draft state: radios + chips mutate locally; nothing commits to the VM
    // until the user taps Apply. The sheet's enter/exit (`if
    // (state.showSortFilterSheet) { SortFilterSheet(...) }` in the caller)
    // means this composable re-enters composition on every open, so the
    // initial values re-snapshot the live VM state each time the user opens
    // the sheet. Dismiss (back / swipe-down) discards the draft by leaving
    // composition.
    //
    // `rememberSaveable` (not plain `remember`) so config-change rotations
    // while the sheet is open preserve the in-progress draft selections
    // instead of bouncing them back to the live VM state mid-edit.
    var draftSortBy by rememberSaveable(stateSaver = SortBySaver) {
        mutableStateOf(state.sortBy)
    }
    var draftSortOrder by rememberSaveable(stateSaver = SortOrderSaver) {
        mutableStateOf(state.sortOrder)
    }
    var draftKindFilter by rememberSaveable(stateSaver = KindFilterSaver) {
        mutableStateOf(state.kindFilter)
    }

    FoldioSortFilterSheet(
        title = stringResource(Res.string.ds_sort_filter_title),
        sheetState = sheetState,
        onApply = {
            // Commit only the deltas. Two flows update independently in the
            // VM, so back-to-back dispatches may produce two paging-flow
            // emissions — acceptable for the Apply tempo (sub-second).
            if (draftSortBy != state.sortBy || draftSortOrder != state.sortOrder) {
                onAction(FileBrowserAction.SetSort(draftSortBy, draftSortOrder))
            }
            if (draftKindFilter != state.kindFilter) {
                onAction(FileBrowserAction.SetKindFilter(draftKindFilter))
            }
            onAction(FileBrowserAction.SetSortFilterSheetOpen(false))
        },
        onReset = {
            // Reset the draft only — committed state stays put until Apply.
            draftSortBy = SortBy.NAME
            draftSortOrder = SortOrder.ASC
            draftKindFilter = null
        },
        onDismiss = { onAction(FileBrowserAction.SetSortFilterSheetOpen(false)) },
    ) {
        Text(
            text = stringResource(Res.string.ds_sort_filter_section_sort_by),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        SortBy.entries.forEach { option ->
            FoldioRadioRow(
                selected = draftSortBy == option,
                onSelect = { draftSortBy = option },
                label = sortOptionLabel(option),
            )
        }

        Text(
            text = stringResource(Res.string.ds_sort_filter_section_order),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FoldioSortDirectionToggle(
            direction = draftSortOrder.toDirection(),
            onDirectionChange = { newDirection ->
                draftSortOrder = newDirection.toSortOrder()
            },
        )

        Text(
            text = stringResource(Res.string.ds_sort_filter_section_filter_by_type),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        // UPG-002-020 + Phase 2 resolution: 7 chips — "All" sentinel +
        // 6 backend FileKind values. Selected key uses null = All convention.
        // Pre-resolve chip labels here because FoldioSortChipsRow's `label`
        // lambda is non-composable; stringResource only works in @Composable
        // scope.
        val kindOptions: List<FileKind?> = listOf(null) + FileKind.entries
        val kindLabels: Map<FileKind?, String> = kindOptions.associateWith { kindChipLabel(it) }
        FoldioSortChipsRow(
            options = kindOptions,
            selected = draftKindFilter,
            onSelect = { draftKindFilter = it },
            label = { kind -> kindLabels.getValue(kind) },
        )
    }
}

@Composable
private fun formatSortChipLabel(sortBy: SortBy, sortOrder: SortOrder): String {
    val key = sortOptionLabel(sortBy)
    val arrow = when (sortOrder) {
        SortOrder.ASC -> stringResource(Res.string.ds_sort_arrow_asc)
        SortOrder.DESC -> stringResource(Res.string.ds_sort_arrow_desc)
    }
    return "$key $arrow"
}

@Composable
private fun formatKindChipLabel(kind: FileKind?): String = kindLabel(kind)

/**
 * Issue #194 — accessibility label for the Paste here button that embeds the
 * staged file name. The visible label stays "Paste here" (Figma 1173:5192);
 * TalkBack / VoiceOver announces "Paste contract.pdf here" so the user knows
 * which item is about to be pasted without re-opening the actions sheet.
 */
@Composable
private fun pasteHereContentDescription(displayName: String): String =
    stringResource(Res.string.cd_paste_here_with_name, displayName)

@Composable
private fun sortOptionLabel(sortBy: SortBy): String = stringResource(
    when (sortBy) {
        SortBy.NAME -> Res.string.ds_sort_option_name
        SortBy.DATE -> Res.string.ds_sort_option_date_modified
        SortBy.SIZE -> Res.string.ds_sort_option_size
        SortBy.TYPE -> Res.string.ds_sort_option_type
    },
)

/**
 * Label for the kind-filter chip row inside the sheet. Uses the short
 * "All" sentinel for the null entry — distinct from the summary pill which
 * displays the longer "All types" so the user sees what the active filter
 * is in the collapsed view.
 */
@Composable
private fun kindChipLabel(kind: FileKind?): String = stringResource(
    when (kind) {
        null -> Res.string.ds_filter_chip_all
        FileKind.IMAGE -> Res.string.ds_filter_kind_images
        FileKind.VIDEO -> Res.string.ds_filter_kind_videos
        FileKind.DOCUMENT -> Res.string.ds_filter_kind_documents
        FileKind.AUDIO -> Res.string.ds_filter_kind_audio
        FileKind.ARCHIVE -> Res.string.ds_filter_kind_archives
        FileKind.OTHER -> Res.string.ds_filter_kind_other
    },
)

@Composable
private fun kindLabel(kind: FileKind?): String = stringResource(
    when (kind) {
        null -> Res.string.ds_filter_kind_all
        FileKind.IMAGE -> Res.string.ds_filter_kind_images
        FileKind.VIDEO -> Res.string.ds_filter_kind_videos
        FileKind.DOCUMENT -> Res.string.ds_filter_kind_documents
        FileKind.AUDIO -> Res.string.ds_filter_kind_audio
        FileKind.ARCHIVE -> Res.string.ds_filter_kind_archives
        FileKind.OTHER -> Res.string.ds_filter_kind_other
    },
)

private fun SortOrder.toDirection(): SortDirection = when (this) {
    SortOrder.ASC -> SortDirection.ASC
    SortOrder.DESC -> SortDirection.DESC
}

private fun SortDirection.toSortOrder(): SortOrder = when (this) {
    SortDirection.ASC -> SortOrder.ASC
    SortDirection.DESC -> SortOrder.DESC
}

/**
 * Batch action bar (UPG-002-027/028). Anchored at the bottom of the screen
 * while [FileBrowserState.isSelectionMode] is active and at least one item
 * is selected. Drives sync or async batch endpoints via the ViewModel.
 */
@Composable
private fun BatchActionBar(
    selectedCount: Int,
    isOffline: Boolean,
    onDelete: () -> Unit,
    @Suppress("UnusedParameter") onMove: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(Res.string.files_batch_selected_count, selectedCount),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        // UPG-010 WARN-002: the Move button previously dispatched
        // ConfirmBatchMove(state.currentFolder?.id) — a no-op that moved the
        // selected items to the folder they're already in. Hidden for now;
        // batch-move-via-picker integration is E-flow-2's responsibility
        // (TODO: re-enable once MovePicker accepts a Set<itemId> entry point
        // and wires through ShowBatchMovePicker; drag-to-move covers the
        // primary path in E-flow-1 already).
        IconButton(
            onClick = onDelete,
            // UPG-010 WARN-001 / AC-002-082 / UPG-010-017: batch actions are
            // disabled offline. The VM blocks the operation anyway (the
            // request fails fast on NO_INTERNET), but the affordance must
            // visibly disable for parity with the sort/filter/FAB offline
            // gating elsewhere on the screen.
            enabled = !isOffline,
        ) {
            Icon(
                imageVector = Icons.Default.Delete,
                contentDescription = stringResource(Res.string.files_batch_delete),
                tint = if (isOffline) {
                    MaterialTheme.colorScheme.error.copy(alpha = 0.4f)
                } else {
                    MaterialTheme.colorScheme.error
                },
            )
        }
    }
}

/**
 * UPG-012-017/018: skeleton row count for the initial-load placeholder. 6 is
 * the default chosen to fill a typical phone viewport at the FoldioSkeletonRow
 * 72dp row height — ~11 rows are visible on a standard 844dp portrait phone,
 * and 6 produces a natural partial fill per the Figma state 25 reference.
 */
private const val SKELETON_ITEM_COUNT = 6

/**
 * UPG-012-019: varied title widths so the skeleton block reads as a natural-
 * looking placeholder list instead of N identical bars. Cycles through
 * SKELETON_ITEM_COUNT entries; if the constant grows, the list wraps.
 */
private val SKELETON_TITLE_WIDTH_FRACTIONS: List<Float> = listOf(
    0.60f,
    0.85f,
    0.45f,
    0.65f,
    0.75f,
    0.50f,
)

/**
 * UPG-012-017/018/019/020/023/024: initial-load placeholder for the file
 * browser. Branches on [viewMode]:
 *
 *  - LIST -> LazyColumn of SKELETON_ITEM_COUNT [FoldioSkeletonRow] items with
 *    varied title widths per [SKELETON_TITLE_WIDTH_FRACTIONS] (Figma state 25).
 *  - GRID -> LazyVerticalGrid (2 columns) of SKELETON_ITEM_COUNT
 *    [FoldioSkeletonGridCard] items. Spacing matches [FileGridContent] exactly
 *    so the skeleton-to-real-data swap has zero layout shift (Figma state 26).
 */
@Composable
private fun FileBrowserInitialLoadingSkeleton(
    viewMode: ViewMode,
) {
    when (viewMode) {
        ViewMode.LIST -> LazyColumn(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = 4.dp),
        ) {
            items(
                count = SKELETON_ITEM_COUNT,
                key = { index -> "skeleton_row_$index" },
            ) { index ->
                val widthFraction = SKELETON_TITLE_WIDTH_FRACTIONS[
                    index % SKELETON_TITLE_WIDTH_FRACTIONS.size
                ]
                FoldioSkeletonRow(
                    titleWidthFraction = widthFraction,
                )
            }
        }
        ViewMode.GRID -> LazyVerticalGrid(
            columns = GridCells.Fixed(fileBrowserGridColumns(currentDeviceConfiguration())),
            modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(
                count = SKELETON_ITEM_COUNT,
                key = { index -> "skeleton_grid_card_$index" },
            ) { _ ->
                FoldioSkeletonGridCard()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FileBrowserContent(
    items: LazyPagingItems<Item>,
    state: FileBrowserState,
    onAction: (FileBrowserAction) -> Unit,
    rowBoundsByItemId: androidx.compose.runtime.snapshots.SnapshotStateMap<String, Rect>,
    onChipOffsetChange: (Offset) -> Unit,
) {
    val refresh = items.loadState.refresh
    val isInitialLoading = refresh is LoadState.Loading && items.itemCount == 0
    val isInitialError = refresh is LoadState.Error && items.itemCount == 0
    val isEmptyAfterLoad = refresh is LoadState.NotLoading && items.itemCount == 0

    when {
        // UPG-012-017/018/019/020/023/024: initial-load placeholder. Replaces
        // the full-screen `FoldioLoadingIndicator()` spinner with view-mode-
        // branched skeleton placeholders (FoldioSkeletonRow x N for LIST,
        // FoldioSkeletonGridCard x N for GRID) so the skeleton-to-real-data
        // swap has zero layout shift. See Figma states 25 (list) + 26 (grid).
        isInitialLoading -> FileBrowserInitialLoadingSkeleton(viewMode = state.viewMode)

        isInitialError -> FoldioErrorState(
            message = "Couldn't load files",
            subtitle = "Check your connection and try again",
            icon = Icons.Default.CloudOff,
            onRetry = { items.retry() },
        )

        isEmptyAfterLoad -> {
            if (state.currentFolder == null) {
                FoldioEmptyState(
                    message = "No files yet",
                    subtitle = "Create a folder to get started",
                    icon = Icons.Default.FolderOpen,
                    actionText = "Create folder",
                    onAction = { onAction(FileBrowserAction.ShowCreateFolderDialog) },
                )
            } else {
                FoldioEmptyState(
                    message = "This folder is empty",
                    subtitle = "Add files using the + button below",
                    icon = Icons.Default.FolderOpen,
                )
            }
        }

        else -> {
            // UPG-012-001/002/003/004/005/006: pull-to-refresh routes through the
            // canonical DS atom `FoldioPullToRefresh` (PR #80). The wrapper locks
            // the indicator tint to `colorScheme.primary` and overlays the
            // "Refreshing…" caption pill above the indicator while the refresh is
            // in flight. Both LIST and GRID view modes are wrapped — the gesture
            // is owned by the lazy list inside `content`, regardless of which
            // branch runs.
            //
            // VM owns the refresh: Refresh action -> _refreshSignal -> the
            // LaunchedEffect above calls items.refresh(), and VM also refreshes
            // storage usage. Calling items.refresh() directly here would fire
            // the mediator REFRESH twice (PR #13 review).
            FoldioPullToRefresh(
                isRefreshing = refresh is LoadState.Loading && items.itemCount > 0,
                onRefresh = { onAction(FileBrowserAction.Refresh) },
                modifier = Modifier.fillMaxSize(),
            ) {
                when (state.viewMode) {
                    ViewMode.LIST -> FileListContent(
                        items = items,
                        state = state,
                        onAction = onAction,
                        rowBoundsByItemId = rowBoundsByItemId,
                        onChipOffsetChange = onChipOffsetChange,
                    )
                    ViewMode.GRID -> FileGridContent(
                        items = items,
                        state = state,
                        onAction = onAction,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FileBrowserTopBar(
    title: String,
    showBackArrow: Boolean,
    viewMode: ViewMode,
    onBackClick: () -> Unit,
    onSearchClick: () -> Unit,
    onNewFolderClick: () -> Unit,
    onViewModeToggle: () -> Unit,
    isSelectionMode: Boolean,
    selectedCount: Int,
    onExitSelectionMode: () -> Unit,
    onBatchDelete: () -> Unit,
    // UPG-013-001: Move callback for the top-bar actions slot in
    // selection mode. Defaulted to a no-op so screenshot-preview
    // call-sites that don't pass it still compile (R-013-005).
    onBatchMove: () -> Unit = {},
    isOffline: Boolean,
) {
    // UPG-010-005/009: in selection mode the top bar swaps to a Variant=
    // Selection chrome — close (X) on the left, "N selected" as the title,
    // and the navigation actions (Search / view-toggle) hidden. Tapping
    // close dispatches ExitSelectionMode (clears isSelectionMode +
    // selectedIds in the VM).
    val effectiveTitle = if (isSelectionMode) {
        stringResource(Res.string.files_batch_selected_count, selectedCount)
    } else {
        title
    }
    CenterAlignedTopAppBar(
        title = {
            Text(
                text = effectiveTitle,
                style = MaterialTheme.typography.titleLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        navigationIcon = {
            when {
                isSelectionMode -> IconButton(onClick = onExitSelectionMode) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Exit selection mode",
                    )
                }
                showBackArrow -> IconButton(onClick = onBackClick) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Default.ArrowBack,
                        contentDescription = "Navigate up",
                    )
                }
            }
        },
        actions = {
            if (isSelectionMode) {
                // UPG-013-002: Move IconButton sits BEFORE Delete in the
                // actions slot (i.e. to the left). Same offline gate as
                // Delete (UPG-013-003). Tinted with `onSurface` so it
                // visually anchors as a neutral chrome action — Delete
                // keeps its `colorScheme.error` tint to signal a
                // destructive operation. DEV-E1-001 RESOLVED on merge.
                IconButton(
                    onClick = onBatchMove,
                    enabled = !isOffline && selectedCount > 0,
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Default.DriveFileMove,
                        contentDescription = stringResource(Res.string.files_batch_move),
                        tint = if (isOffline) {
                            MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                    )
                }
                // UPG-010 UX FIX: Delete lives in the top-app-bar's actions
                // slot in selection mode (replaces the bottom BatchActionBar
                // which is now removed). Download / Share are still
                // deferred — see PR description for scoping.
                IconButton(
                    onClick = onBatchDelete,
                    enabled = !isOffline && selectedCount > 0,
                ) {
                    Icon(
                        imageVector = Icons.Default.Delete,
                        contentDescription = stringResource(Res.string.files_batch_delete),
                        tint = if (isOffline) {
                            MaterialTheme.colorScheme.error.copy(alpha = 0.4f)
                        } else {
                            MaterialTheme.colorScheme.error
                        },
                    )
                }
            } else {
                IconButton(onClick = onSearchClick) {
                    Icon(
                        imageVector = Icons.Default.Search,
                        contentDescription = "Search",
                    )
                }
                // R5.2a: the FAB now owns "upload" (it used to open
                // CreateFolder). New folder moves into the TopAppBar so
                // the affordance remains discoverable. Same offline gate
                // as the FAB — folder creation requires the backend round-
                // trip too. Empty-state CTA at the list level still
                // dispatches ShowCreateFolderDialog directly.
                IconButton(
                    onClick = onNewFolderClick,
                    enabled = !isOffline,
                ) {
                    Icon(
                        imageVector = Icons.Default.CreateNewFolder,
                        contentDescription = stringResource(Res.string.cd_new_folder),
                        tint = if (isOffline) {
                            MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                    )
                }
                IconButton(onClick = onViewModeToggle) {
                    Icon(
                        imageVector = when (viewMode) {
                            ViewMode.LIST -> Icons.Default.GridView
                            ViewMode.GRID -> Icons.AutoMirrored.Default.ViewList
                        },
                        contentDescription = "Toggle view",
                    )
                }
            }
        },
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = MaterialTheme.colorScheme.surface,
            titleContentColor = MaterialTheme.colorScheme.onSurface,
            actionIconContentColor = MaterialTheme.colorScheme.onSurface,
            navigationIconContentColor = MaterialTheme.colorScheme.onSurface,
        ),
    )
}

@Composable
private fun OfflineBanner() {
    val warningColor = MaterialTheme.colorScheme.extended.warning
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(warningColor.copy(alpha = 0.15f))
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = Icons.Default.WifiOff,
            contentDescription = null,
            tint = warningColor,
            modifier = Modifier.size(20.dp),
        )
        Text(
            text = "You're offline \u2014 showing cached files",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(start = 8.dp),
        )
    }
}

@Composable
private fun FileListContent(
    items: LazyPagingItems<Item>,
    state: FileBrowserState,
    onAction: (FileBrowserAction) -> Unit,
    rowBoundsByItemId: androidx.compose.runtime.snapshots.SnapshotStateMap<String, Rect>,
    onChipOffsetChange: (Offset) -> Unit,
) {
    // UPG-010 CRIT-001/002: resolve an Item by id from the paging snapshot at
    // the parent (LazyPagingItems is only available in this scope). Used at
    // drag-drop time so onDragEnd can read the hovered folder's name + type
    // out of the live paging snapshot — instead of off a stale `dragState`
    // closure captured inside `pointerInput`.
    val resolveItem: (String) -> Item? = { id ->
        var found: Item? = null
        for (index in 0 until items.itemCount) {
            val peeked = items.peek(index) ?: continue
            if (peeked.id == id) {
                found = peeked
                break
            }
        }
        found
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        // UPG-010 UX FIX: 4dp vertical gap between rows so the
        // primaryContainer selection-state background reads as discrete
        // chips instead of one continuous blob across selected items.
        verticalArrangement = Arrangement.spacedBy(4.dp),
        // A little breathing room top/bottom so the first/last row isn't flush
        // against the filter chips / bottom nav.
        contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = 12.dp),
    ) {
        items(
            count = items.itemCount,
            key = items.itemKey { it.id },
        ) { index ->
            val item = items[index] ?: return@items
            FileItemRowWithDrag(
                item = item,
                state = state,
                onAction = onAction,
                rowBoundsByItemId = rowBoundsByItemId,
                onChipOffsetChange = onChipOffsetChange,
                resolveItem = resolveItem,
            )
        }
        appendLoadStateItem(
            appendState = items.loadState.append,
            endOfPaginationReached = items.loadState.append.endOfPaginationReached,
            itemCount = items.itemCount,
            onLoadMore = { items.retry() },
        )
    }
}

/**
 * UPG-010 E-flow-1: wraps [FileItemRow] with the drag gesture recognizer +
 * per-row Drag axis + Selection axis. The drag recognizer uses
 * `detectDragGesturesAfterLongPress` so [combinedClickable]'s `onLongClick`
 * still fires for the non-drag case (R-003 regression guard — long-press
 * without movement must enter selection mode).
 *
 * Wiring:
 *  - [onDragStart] dispatches [FileBrowserAction.DragStarted].
 *  - [onDrag] updates the screen-local chip offset AND recomputes the hovered
 *    target id from the row-bounds registry, dispatching [DragUpdated] only
 *    when the hovered id actually changes (distinctUntilChanged).
 *  - [onDragEnd] resolves the drop: if the hovered target is a folder ID
 *    distinct from the dragged item, dispatch [DragDropped]; otherwise
 *    [DragCancelled].
 *  - [onDragCancel] dispatches [DragCancelled].
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FileItemRowWithDrag(
    item: Item,
    state: FileBrowserState,
    onAction: (FileBrowserAction) -> Unit,
    rowBoundsByItemId: androidx.compose.runtime.snapshots.SnapshotStateMap<String, Rect>,
    onChipOffsetChange: (Offset) -> Unit,
    resolveItem: (String) -> Item?,
) {
    val itemId = item.id
    val isOffline = state.isOffline
    val dragState = state.dragState
    // UPG-010 BUG FIX (self-drop + stale gesture): the pointerInput block
    // keys only on (itemId, isOffline) so the gesture handler survives
    // selection changes mid-touch (e.g. long-press → OnItemLongPress flips
    // isSelectionMode; we don't want the handler to cancel and restart
    // with a fresh awaitFirstDown that ignores the still-pressed finger).
    // canSkipLongPress + dragState + selectedIds are read fresh via
    // rememberUpdatedState so the lambda always sees the latest values.
    val latestDragState = rememberUpdatedState(state.dragState)
    val latestSelectedIds = rememberUpdatedState(state.selectedIds)
    val canSkipLongPress = rememberUpdatedState(state.isSelectionMode && itemId in state.selectedIds)

    // Per-row Drag axis (UPG-010-021/022/023).
    val rowDragState = computeRowDragState(item = item, dragState = dragState)
    // Per-row Selection axis (UPG-010-006/007).
    val selection: FileItemRowSelection = when {
        !state.isSelectionMode -> FileItemRowSelection.None
        itemId in state.selectedIds -> FileItemRowSelection.Checked
        else -> FileItemRowSelection.Unchecked
    }

    // Register row bounds in the screen-level map so the drag handler can
    // resolve the hovered target without each frame re-scanning the LazyList.
    DisposableEffect(itemId) {
        onDispose { rowBoundsByItemId.remove(itemId) }
    }

    var rowOriginInRoot by remember { mutableStateOf(Offset.Zero) }

    // UPG-010 CRIT-001 fix: track the last pointer position in root
    // coordinates in a row-local mutableState. `pointerInput` keys on
    // `(itemId, isOffline)` only, so anything read off `dragState` inside
    // its lambdas is a stale snapshot from composition time. Reading the
    // hovered id from `dragState` in `onDragEnd` previously always returned
    // the captured `null` and made every drop fall through to
    // `DragCancelled`. We now resolve the hovered id at drop time from the
    // live `rowBoundsByItemId` registry using this position, the same way
    // `onDrag` already does.
    var lastPointerInRoot by remember { mutableStateOf(Offset.Zero) }

    FileItemRow(
        modifier = Modifier
            .onGloballyPositioned { coords ->
                val origin = coords.positionInRoot()
                rowOriginInRoot = origin
                rowBoundsByItemId[itemId] = Rect(
                    offset = origin,
                    size = androidx.compose.ui.geometry.Size(
                        width = coords.size.width.toFloat(),
                        height = coords.size.height.toFloat(),
                    ),
                )
            }
            .pointerInput(itemId, isOffline) {
                // UPG-010-028: never start a drag when offline.
                if (isOffline) return@pointerInput
                // UPG-010 UX FIX: in-selection-mode-on-a-selected-row variant
                // skips the long-press wait. Tap toggles selection (via
                // combinedClickable.onClick which we don't consume); movement
                // past half touch-slop starts drag immediately.
                if (canSkipLongPress.value) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val startPos = down.position
                        val dragThreshold = viewConfiguration.touchSlop / 2f
                        var dragActive = false
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id }
                                ?: break
                            if (!change.pressed) {
                                if (dragActive) {
                                    val hoveredId = resolveHoveredTarget(
                                        pointerInRoot = lastPointerInRoot,
                                        rowBoundsByItemId = rowBoundsByItemId,
                                    )
                                    val hoveredItem = hoveredId?.let(resolveItem)
                                    val isFolder = hoveredItem != null &&
                                        hoveredItem.type == FileType.FOLDER
                                    val isSelfDrop = isHoveredIdSelf(hoveredId, latestDragState.value)
                                    if (hoveredItem != null && isFolder && !isSelfDrop) {
                                        onAction(
                                            FileBrowserAction.DragDropped(
                                                targetFolderId = hoveredItem.id,
                                                targetFolderName = hoveredItem.name,
                                            ),
                                        )
                                    } else {
                                        onAction(FileBrowserAction.DragCancelled)
                                    }
                                }
                                // else: not dragging → combinedClickable.onClick
                                // fires and toggles the row's selection. No
                                // dispatch from this handler.
                                return@awaitEachGesture
                            }
                            if (!dragActive) {
                                val delta = change.position - startPos
                                val dist = kotlin.math.sqrt(delta.x * delta.x + delta.y * delta.y)
                                if (dist > dragThreshold) {
                                    change.consume()
                                    dragActive = true
                                    val pointerInRoot = rowOriginInRoot + change.position
                                    lastPointerInRoot = pointerInRoot
                                    onChipOffsetChange(pointerInRoot)
                                    onAction(FileBrowserAction.DragStarted(item))
                                    val hovered = resolveHoveredTarget(
                                        pointerInRoot = pointerInRoot,
                                        rowBoundsByItemId = rowBoundsByItemId,
                                    )
                                    onAction(FileBrowserAction.DragUpdated(hovered))
                                }
                            } else {
                                change.consume()
                                val pointerInRoot = rowOriginInRoot + change.position
                                lastPointerInRoot = pointerInRoot
                                onChipOffsetChange(pointerInRoot)
                                val hovered = resolveHoveredTarget(
                                    pointerInRoot = pointerInRoot,
                                    rowBoundsByItemId = rowBoundsByItemId,
                                )
                                onAction(FileBrowserAction.DragUpdated(hovered))
                            }
                        }
                        if (dragActive) {
                            onAction(FileBrowserAction.DragCancelled)
                        }
                    }
                    return@pointerInput
                }
                // UPG-010 BUG FIX (post-acceptance): combinedClickable inside
                // FileItemRow also detects long-press, and the prior
                // detectDragGesturesAfterLongPress fired DragStarted at the
                // SAME instant the long-press handler entered selection mode
                // — racing two dispatches on a single gesture. The user-
                // observed effect was "every drag attempt just selects the
                // item." Unified handler below detects the long-press, then
                // races touch-slop movement vs pointer release: movement →
                // DragStarted (no selection-mode side effect); release with
                // no movement → OnItemLongPress (selection mode). The
                // combinedClickable.onLongClick is now a no-op for this row
                // (see FileItemRow call below) so it cannot fire selection
                // mode in parallel.
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val longPress = awaitLongPressOrCancellation(down.id)
                        ?: return@awaitEachGesture
                    // UX FIX: enter selection mode at the long-press tick,
                    // not on release. The user sees the row select
                    // immediately and can either lift to stop, or keep
                    // holding + move to drag the just-selected item.
                    onAction(FileBrowserAction.OnItemLongPress(item))
                    val startPos = longPress.position
                    var dragActive = false
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == longPress.id }
                            ?: break
                        change.consume()
                        if (!change.pressed) {
                            // Pointer up.
                            if (dragActive) {
                                // Drag end → resolve drop using live
                                // registry + paging snapshot (CRIT-001/002).
                                val hoveredId = resolveHoveredTarget(
                                    pointerInRoot = lastPointerInRoot,
                                    rowBoundsByItemId = rowBoundsByItemId,
                                )
                                val hoveredItem = hoveredId?.let(resolveItem)
                                val isFolder = hoveredItem != null &&
                                    hoveredItem.type == FileType.FOLDER
                                val isSelfDrop = isHoveredIdSelf(hoveredId, latestDragState.value)
                                if (hoveredItem != null && isFolder && !isSelfDrop) {
                                    onAction(
                                        FileBrowserAction.DragDropped(
                                            targetFolderId = hoveredItem.id,
                                            targetFolderName = hoveredItem.name,
                                        ),
                                    )
                                } else {
                                    onAction(FileBrowserAction.DragCancelled)
                                }
                            }
                            // else: selection mode already entered at the
                            // long-press tick — no further dispatch.
                            return@awaitEachGesture
                        }
                        if (!dragActive) {
                            val delta = change.position - startPos
                            if (delta.x != 0f || delta.y != 0f) {
                                dragActive = true
                                val pointerInRoot = rowOriginInRoot + change.position
                                lastPointerInRoot = pointerInRoot
                                onChipOffsetChange(pointerInRoot)
                                onAction(FileBrowserAction.DragStarted(item))
                                val hovered = resolveHoveredTarget(
                                    pointerInRoot = pointerInRoot,
                                    rowBoundsByItemId = rowBoundsByItemId,
                                )
                                onAction(FileBrowserAction.DragUpdated(hovered))
                            }
                        } else {
                            val pointerInRoot = rowOriginInRoot + change.position
                            lastPointerInRoot = pointerInRoot
                            onChipOffsetChange(pointerInRoot)
                            val hovered = resolveHoveredTarget(
                                pointerInRoot = pointerInRoot,
                                rowBoundsByItemId = rowBoundsByItemId,
                            )
                            onAction(FileBrowserAction.DragUpdated(hovered))
                        }
                    }
                    // Pointer stream ended without an up event.
                    if (dragActive) {
                        onAction(FileBrowserAction.DragCancelled)
                    }
                }
            },
        icon = {
            FileTypeIcon(
                isFolder = item.type == FileType.FOLDER,
                extension = item.name.substringAfterLast('.', ""),
            )
        },
        name = item.name,
        metadata = formatFileMetadata(item),
        isFolder = item.type == FileType.FOLDER,
        syncStatus = resolveRowSyncStatus(
            precomputed = state.syncStatusByItemId[item.id],
            isOffline = state.isOffline,
            isDownloaded = item.id in state.downloadedFileIds,
        ),
        onClick = { onAction(FileBrowserAction.OnItemClick(item)) },
        onOverflowClick = { onAction(FileBrowserAction.OnItemOverflowClick(item)) },
        // UPG-010 BUG FIX: the unified gesture handler on the outer modifier
        // owns long-press → it dispatches OnItemLongPress when long-press
        // fires without subsequent movement, and DragStarted when movement
        // follows. Letting combinedClickable also fire onLongPress would
        // race the drag handler on the same gesture (user-observed bug:
        // "every drag just selects the item"). No-op here is intentional.
        onLongPress = {},
        selection = selection,
        dragState = rowDragState,
        onSelectionToggle = if (state.isSelectionMode) {
            { onAction(FileBrowserAction.ToggleItemSelected(item)) }
        } else null,
    )
}

/**
 * UPG-010-021/022/023/034: compute the per-row drag axis for [item] given
 * the active [dragState].
 *
 * Rules:
 *  - [DragState.Idle] → None.
 *  - [DragState.SingleItemDrag] with this row as the source → Pickup.
 *  - Hovered + folder + not self → DropValid.
 *  - Hovered + not folder OR hovered + self → DropInvalid.
 *  - Otherwise → None.
 */
private fun computeRowDragState(
    item: Item,
    dragState: DragState,
): FileItemRowDragState = when (dragState) {
    DragState.Idle -> FileItemRowDragState.None
    is DragState.SingleItemDrag -> {
        when {
            item.id == dragState.itemId -> FileItemRowDragState.Pickup
            dragState.hoveredTargetId == item.id && item.type == FileType.FOLDER &&
                item.id != dragState.itemId -> FileItemRowDragState.DropValid
            dragState.hoveredTargetId == item.id -> FileItemRowDragState.DropInvalid
            else -> FileItemRowDragState.None
        }
    }
    is DragState.MultiSelectDrag -> {
        when {
            item.id in dragState.selectedIds -> FileItemRowDragState.Pickup
            dragState.hoveredTargetId == item.id && item.type == FileType.FOLDER &&
                item.id !in dragState.selectedIds -> FileItemRowDragState.DropValid
            dragState.hoveredTargetId == item.id -> FileItemRowDragState.DropInvalid
            else -> FileItemRowDragState.None
        }
    }
}

/**
 * UPG-010-021/023: scan registered row bounds and return the id of the row
 * the pointer is currently inside. Returns null if the pointer is over an
 * empty area or off-list.
 */
private fun resolveHoveredTarget(
    pointerInRoot: Offset,
    rowBoundsByItemId: androidx.compose.runtime.snapshots.SnapshotStateMap<String, Rect>,
): String? {
    for ((id, rect) in rowBoundsByItemId) {
        if (rect.contains(pointerInRoot)) return id
    }
    return null
}

/**
 * UPG-010-023: dropping onto the source row in SingleItemDrag or onto any
 * row in the dragged set in MultiSelectDrag is a no-op. Centralised here so
 * the gesture handler stays a thin dispatcher.
 */
private fun isHoveredIdSelf(hoveredId: String?, dragState: DragState): Boolean {
    if (hoveredId == null) return false
    return when (dragState) {
        DragState.Idle -> false
        is DragState.SingleItemDrag -> hoveredId == dragState.itemId
        is DragState.MultiSelectDrag -> hoveredId in dragState.selectedIds
    }
}

/**
 * Placeholder lookup hook — the registry doesn't carry the source items, so
 * this returns null. Kept for parity with the gesture handler so the
 * surrounding code reads as "look up target before dropping". Real target
 * resolution happens in the ViewModel; the screen passes the id only.
 */
@Suppress("UnusedParameter", "FunctionOnlyReturningConstant")
private fun findItemAcrossRegistry(id: String): Item? = null

@Composable
private fun FileGridContent(
    items: LazyPagingItems<Item>,
    state: FileBrowserState,
    onAction: (FileBrowserAction) -> Unit,
) {
    LazyVerticalGrid(
        columns = GridCells.Fixed(fileBrowserGridColumns(currentDeviceConfiguration())),
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(
            count = items.itemCount,
            key = items.itemKey { it.id },
        ) { index ->
            val item = items[index] ?: return@items
            // UPG-010-007 / WARN-005: render via the canonical FoldioGridCard
            // DS atom (Figma `grid-card` 1120:1608). The screenshot golden
            // Upg010GridSelectionModeDarkPreview targets this atom, so the
            // grid view must use it to keep production parity. Drag-from-grid
            // is not part of the E-flow-1 grid scope (Figma states 21 + 29
            // cover grid selection; drag is list-only in states 35–38).
            FoldioGridCard(
                icon = {
                    FileTypeIcon(
                        isFolder = item.type == FileType.FOLDER,
                        extension = item.name.substringAfterLast('.', ""),
                    )
                },
                name = item.name,
                metadata = formatFileMetadata(item),
                onClick = { onAction(FileBrowserAction.OnItemClick(item)) },
                onLongPress = { onAction(FileBrowserAction.OnItemLongPress(item)) },
                isSelected = item.id in state.selectedIds,
                // #277-A: grid badge + kebab reach list-view parity. Same per-row
                // resolver (offline-unreachable fallback) and same overflow
                // handler the list rows use, fed the same syncStatusByItemId map.
                isFolder = item.type == FileType.FOLDER,
                syncStatus = resolveRowSyncStatus(
                    precomputed = state.syncStatusByItemId[item.id],
                    isOffline = state.isOffline,
                    isDownloaded = item.id in state.downloadedFileIds,
                ),
                onOverflowClick = { onAction(FileBrowserAction.OnItemOverflowClick(item)) },
            )
        }
        // UPG-012-014/015: pagination footer spanning the full grid width.
        // Replaces the previous inline `if (Loading) { item { AppendSpinner } }`
        // with the canonical FoldioPaginationFooter atom (LOADING / IDLE / END).
        appendLoadStateItemGrid(
            appendState = items.loadState.append,
            endOfPaginationReached = items.loadState.append.endOfPaginationReached,
            itemCount = items.itemCount,
            onLoadMore = { items.retry() },
        )
    }
}

/**
 * UPG-012-008/009/010/011/012/013: pagination footer for the list view.
 * Replaces the previous bare `CircularProgressIndicator` (`AppendSpinner`) with
 * the canonical [FoldioPaginationFooter] DS atom (PR #80) and surfaces all
 * three semantic states:
 *
 *  - LoadState.Loading                       -> PaginationFooterState.LOADING
 *  - NotLoading + endOfPaginationReached      -> PaginationFooterState.END
 *  - NotLoading + !endOfPaginationReached     -> PaginationFooterState.IDLE
 *  - LoadState.Error                          -> no footer (snackbar surface)
 *
 * IDLE is rendered only when [itemCount] > 0 so a fully-empty list never gets
 * a "Load more" affordance pinned beneath an empty state. END passes
 * `totalItemCount = items.itemCount` so the live count renders in the
 * "End of list · N items" copy (UPG-012-013).
 */
private fun androidx.compose.foundation.lazy.LazyListScope.appendLoadStateItem(
    appendState: LoadState,
    endOfPaginationReached: Boolean,
    itemCount: Int,
    onLoadMore: () -> Unit,
) {
    val footerState = paginationFooterStateFor(appendState, endOfPaginationReached, itemCount)
        ?: return
    item(key = "pagination_footer") {
        FoldioPaginationFooter(
            state = footerState,
            onLoadMore = onLoadMore,
            totalItemCount = itemCount,
        )
    }
}

/**
 * UPG-012-014/015: grid equivalent of [appendLoadStateItem]. The footer spans
 * the full grid width via `GridItemSpan(maxLineSpan)` so it appears as a
 * single full-width row beneath the last grid row.
 */
private fun androidx.compose.foundation.lazy.grid.LazyGridScope.appendLoadStateItemGrid(
    appendState: LoadState,
    endOfPaginationReached: Boolean,
    itemCount: Int,
    onLoadMore: () -> Unit,
) {
    val footerState = paginationFooterStateFor(appendState, endOfPaginationReached, itemCount)
        ?: return
    item(key = "pagination_footer", span = { GridItemSpan(maxLineSpan) }) {
        FoldioPaginationFooter(
            state = footerState,
            onLoadMore = onLoadMore,
            totalItemCount = itemCount,
        )
    }
}

/**
 * Resolves the [PaginationFooterState] for the given Paging 3 append state.
 * Returns null when the footer should not render at all (LoadState.Error, or
 * IDLE with an empty list — the empty-folder branch handles that case).
 */
private fun paginationFooterStateFor(
    appendState: LoadState,
    endOfPaginationReached: Boolean,
    itemCount: Int,
): PaginationFooterState? = when {
    appendState is LoadState.Loading -> PaginationFooterState.LOADING
    appendState is LoadState.NotLoading && endOfPaginationReached -> PaginationFooterState.END
    appendState is LoadState.NotLoading && !endOfPaginationReached && itemCount > 0 ->
        PaginationFooterState.IDLE
    // LoadState.Error: the screen surfaces append errors via the refresh
    // snackbar pipeline already; Figma `pagination-footer` does not define an
    // inline error treatment (per FoldioPaginationFooter.kt KDoc).
    else -> null
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FileContextMenu(
    item: Item,
    isOffline: Boolean,
    isDownloaded: Boolean,
    isEditGating: Boolean,
    onDismiss: () -> Unit,
    onRename: () -> Unit,
    onMove: () -> Unit,
    onCopy: () -> Unit,
    onDelete: () -> Unit,
    onDownload: () -> Unit,
    onAvailableOffline: () -> Unit,
    onRemoveOffline: () -> Unit,
    onEdit: () -> Unit,
    onShowVersions: () -> Unit,
) {
    // Track D (ADR-020): while the VM is download-gating this item the Edit row
    // shows a "Preparing…/Downloading…" label and is non-tappable so the user
    // can't fire a second edit. The full transfer progress shows in the Sync
    // feed (ADR-018); this is just the in-sheet affordance.
    val editLabel = if (isEditGating) {
        stringResource(Res.string.external_edit_preparing, item.name)
    } else {
        stringResource(Res.string.file_action_edit)
    }
    // A file with a current version is editable; folders + version-less items
    // are not (matches the Download enablement rule).
    val canEdit = item.type != FileType.FOLDER && item.currentVersionId != null
    FoldioBottomSheet(
        onDismiss = onDismiss,
        header = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FileTypeIcon(
                    isFolder = item.type == FileType.FOLDER,
                    extension = item.name.substringAfterLast('.', ""),
                )
                Column(modifier = Modifier.padding(start = 12.dp)) {
                    Text(
                        text = item.name,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = formatFileMetadata(item),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        actions = buildList {
            add(
                BottomSheetAction(
                    icon = Icons.Default.Edit,
                    label = "Rename",
                    enabled = !isOffline,
                    onClick = onRename,
                ),
            )
            add(
                BottomSheetAction(
                    icon = Icons.AutoMirrored.Default.DriveFileMove,
                    label = "Move",
                    enabled = !isOffline,
                    onClick = onMove,
                ),
            )
            add(
                BottomSheetAction(
                    icon = Icons.Default.ContentCopy,
                    label = "Copy",
                    enabled = !isOffline,
                    onClick = onCopy,
                ),
            )
            // SAF export needs local plaintext — only available once pinned.
            if (isDownloaded) {
                add(
                    BottomSheetAction(
                        icon = Icons.Default.Download,
                        label = "Download",
                        onClick = onDownload,
                    ),
                )
            }
            // W5' preview pivot — "Available offline" pins to the internal
            // download_cipher_cache/. Distinct from Download (SAF export).
            // #288: a pinned (downloaded) file flips this to "Remove from
            // offline" (evict) so one row toggles both directions.
            if (isDownloaded) {
                add(
                    BottomSheetAction(
                        icon = Icons.Default.CloudOff,
                        label = stringResource(Res.string.offline_files_remove_action),
                        onClick = onRemoveOffline,
                    ),
                )
            } else {
                add(
                    BottomSheetAction(
                        icon = Icons.Default.OfflinePin,
                        label = "Available offline",
                        enabled = item.type != FileType.FOLDER && item.currentVersionId != null,
                        onClick = onAvailableOffline,
                    ),
                )
            }
            add(
                BottomSheetAction(
                    icon = Icons.Default.EditNote,
                    label = editLabel,
                    // ADR-020 + issue #190 follow-up: editable files only; disabled
                    // while download-gating. Offline policy: a DOWNLOADED file can
                    // still be edited offline — the cached envelope decrypts locally
                    // (PR #191) and the save-back is queued through the existing
                    // BackgroundUploadScheduler, which retries on network failure
                    // (WorkManager backoff on Android, BGTask retry on iOS). A
                    // NOT-downloaded file still requires network so the download-
                    // gating fetch can run.
                    enabled = canEdit && (isDownloaded || !isOffline) && !isEditGating,
                    onClick = onEdit,
                ),
            )
            // #262: the "Share" row was a `/* Future wave */` no-op stub — a
            // tappable-but-inert row reads as broken. Removed until real
            // ACTION_SEND / content-URI share support lands (then re-add
            // intentionally).
            // AC-005-003 / design-cache §7 — "Versions" inserted for FILE rows
            // only. Folders have no version history.
            if (item.type != FileType.FOLDER) {
                add(
                    BottomSheetAction(
                        icon = Icons.Default.History,
                        label = stringResource(Res.string.versions_action_versions),
                        onClick = onShowVersions,
                    ),
                )
            }
            add(
                BottomSheetAction(
                    icon = Icons.Default.Delete,
                    label = "Delete",
                    isDestructive = true,
                    enabled = !isOffline,
                    onClick = onDelete,
                ),
            )
        },
    )
}

@Composable
private fun CreateFolderDialog(
    isLoading: Boolean,
    error: String?,
    onConfirm: (String) -> Unit,
    onCancel: () -> Unit,
) {
    var folderName by rememberSaveable { mutableStateOf("") }

    FoldioDialog(
        title = "New Folder",
        confirmText = "Create",
        cancelText = stringResource(Res.string.cancel_button),
        onConfirm = { onConfirm(folderName) },
        onCancel = onCancel,
        isConfirmLoading = isLoading,
        isConfirmEnabled = folderName.isNotBlank(),
        content = {
            FoldioTextField(
                value = folderName,
                onValueChange = { folderName = it },
                label = "FOLDER NAME",
                placeholder = "Assets",
                error = error,
            )
        },
    )
}

private fun buildBreadcrumbPath(
    serverBreadcrumb: List<FolderCrumb>,
    folderStack: List<Item>,
    currentFolder: Item?,
): List<BreadcrumbItem> {
    // #106: prefer the server trail (correct on any arrival path); the crumb
    // list already ends at the current folder, so just prepend Root.
    if (serverBreadcrumb.isNotEmpty()) {
        return buildList {
            add(BreadcrumbItem(id = null, name = "Root"))
            serverBreadcrumb.forEach { add(BreadcrumbItem(id = it.id, name = it.name)) }
        }
    }

    // Fallback (offline / not yet fetched): the locally-walked stack.
    if (currentFolder == null) return emptyList()
    val path = mutableListOf(BreadcrumbItem(id = null, name = "Root"))
    folderStack.forEach { folder ->
        path.add(BreadcrumbItem(id = folder.id, name = folder.name))
    }
    path.add(BreadcrumbItem(id = currentFolder.id, name = currentFolder.name))
    return path
}

// --- Sort/filter draft-state savers (rememberSaveable) ---
//
// `rememberSaveable` round-trips through `SavedStateRegistry`, which only knows
// how to store primitive types — enums need a custom Saver. We save the enum's
// `.name` (a String) and restore via `valueOf`. The kind-filter saver handles
// the nullable case via the empty-string sentinel `""` (FileKind.entries never
// contains an empty-named value, so this is safe).

private val SortBySaver: Saver<SortBy, String> = Saver(
    save = { it.name },
    restore = { SortBy.valueOf(it) },
)

private val SortOrderSaver: Saver<SortOrder, String> = Saver(
    save = { it.name },
    restore = { SortOrder.valueOf(it) },
)

/**
 * Stable test-tag identifiers for `FileBrowserScreen` Compose UI tests
 * (Track B test-infra). The constants are public so the `FileBrowserRobot`
 * (in :androidApp/src/test) can locate nodes without coupling to copy that
 * may be localised or restyled.
 *
 * Keep the set small — prefer matching by user-visible text or
 * `contentDescription` for accessibility-grade affordances. Add a testTag
 * only when (a) there is no human-readable label, or (b) the human label is
 * ambiguous (two FABs on the screen, two same-label rows, etc.).
 */
object FileBrowserTestTags {
    const val UPLOAD_FAB: String = "fileBrowserUploadFab"
    /**
     * Issue #194 — floating **Paste here** button rendered above the bottom-
     * nav while [FileBrowserState.clipboardItem] is non-null. Stable id so
     * UI tests / `FileBrowserRobot` can drive the paste without depending
     * on the localised label.
     */
    const val PASTE_HERE_BUTTON: String = "fileBrowserPasteHereButton"
}

private val KindFilterSaver: Saver<FileKind?, String> = Saver(
    save = { it?.name.orEmpty() },
    restore = { name -> if (name.isEmpty()) null else FileKind.valueOf(name) },
)

// #148 grid column count by window size: phone 2, foldable/tablet-portrait 3,
// tablet-landscape + desktop 4. Replaces the old fixed-2 + tablet two-pane rail.
private fun fileBrowserGridColumns(config: DeviceConfiguration): Int = when (config) {
    DeviceConfiguration.MOBILE_PORTRAIT,
    DeviceConfiguration.MOBILE_LANDSCAPE -> 2
    DeviceConfiguration.TABLET_PORTRAIT -> 3
    DeviceConfiguration.TABLET_LANDSCAPE,
    DeviceConfiguration.DESKTOP -> 4
}
