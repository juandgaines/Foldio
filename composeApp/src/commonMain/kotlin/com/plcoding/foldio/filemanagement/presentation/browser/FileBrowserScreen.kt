package com.plcoding.foldio.filemanagement.presentation.browser

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.automirrored.filled.DriveFileMove
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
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
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.paging.LoadState
import androidx.paging.PagingData
import androidx.paging.compose.LazyPagingItems
import com.plcoding.foldio.core.data.paging.DataErrorException
import com.plcoding.foldio.filemanagement.presentation.util.toDispatchedUiText
import foldio.composeapp.generated.resources.Res
import foldio.composeapp.generated.resources.cancel_button
import foldio.composeapp.generated.resources.delete_file_body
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
import foldio.composeapp.generated.resources.files_batch_completed_delete
import foldio.composeapp.generated.resources.files_batch_completed_move
import foldio.composeapp.generated.resources.files_batch_delete
import foldio.composeapp.generated.resources.files_batch_dismiss
import foldio.composeapp.generated.resources.files_batch_move
import foldio.composeapp.generated.resources.files_batch_progress_delete
import foldio.composeapp.generated.resources.files_batch_progress_move
import foldio.composeapp.generated.resources.files_batch_selected_count
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource
import androidx.paging.compose.collectAsLazyPagingItems
import androidx.paging.compose.itemKey
import com.plcoding.foldio.core.designsystem.components.BottomSheetAction
import com.plcoding.foldio.core.designsystem.components.BreadcrumbItem
import com.plcoding.foldio.core.designsystem.components.FileItemRow
import com.plcoding.foldio.core.designsystem.components.FileTypeIcon
import com.plcoding.foldio.core.designsystem.components.FoldioBottomSheet
import com.plcoding.foldio.core.designsystem.components.FoldioBreadcrumb
import com.plcoding.foldio.core.designsystem.components.FoldioDialog
import com.plcoding.foldio.core.designsystem.components.FoldioEmptyState
import com.plcoding.foldio.core.designsystem.components.FoldioErrorState
import com.plcoding.foldio.core.designsystem.components.FoldioFab
import com.plcoding.foldio.core.designsystem.components.FoldioLoadingIndicator
import com.plcoding.foldio.core.designsystem.components.FoldioScaffold
import com.plcoding.foldio.core.designsystem.components.FoldioRadioRow
import com.plcoding.foldio.core.designsystem.components.FoldioSortChipsRow
import com.plcoding.foldio.core.designsystem.components.FoldioSortDirectionToggle
import com.plcoding.foldio.core.designsystem.components.FoldioSortFilterSheet
import com.plcoding.foldio.core.designsystem.components.FoldioSortFilterSummary
import com.plcoding.foldio.core.designsystem.components.FoldioSyncErrorBanner
import com.plcoding.foldio.core.designsystem.components.FoldioSyncStatusPill
import com.plcoding.foldio.core.designsystem.components.FoldioTextField
import com.plcoding.foldio.core.designsystem.components.SortDirection
import com.plcoding.foldio.core.designsystem.components.StorageIndicator
import com.plcoding.foldio.sync.domain.SyncStatus
import com.plcoding.foldio.core.designsystem.theme.FoldioTheme
import com.plcoding.foldio.core.designsystem.theme.extended
import com.plcoding.foldio.filemanagement.domain.FileKind
import com.plcoding.foldio.filemanagement.domain.Item
import com.plcoding.foldio.filemanagement.domain.FileType
import com.plcoding.foldio.filemanagement.domain.SortBy
import com.plcoding.foldio.filemanagement.domain.SortOrder
import com.plcoding.foldio.filemanagement.presentation.util.formatFileMetadata
import kotlinx.coroutines.flow.Flow

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FileBrowserScreen(
    state: FileBrowserState,
    pagedItems: Flow<PagingData<Item>>,
    refreshSignal: Flow<Unit>,
    onAction: (FileBrowserAction) -> Unit,
    modifier: Modifier = Modifier,
    snackbarHostState: SnackbarHostState? = null,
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

    FoldioScaffold(
        modifier = modifier,
        snackbarHostState = snackbarHostState,
        topBar = {
            FileBrowserTopBar(
                title = state.currentFolder?.name ?: "Files",
                showBackArrow = state.currentFolder != null,
                viewMode = state.viewMode,
                onBackClick = { onAction(FileBrowserAction.NavigateUp) },
                onSearchClick = { onAction(FileBrowserAction.OnSearchClick) },
                onViewModeToggle = { onAction(FileBrowserAction.ToggleViewMode) },
            )
        },
        floatingActionButton = {
            FoldioFab(
                onClick = { onAction(FileBrowserAction.OnFabClick) },
                enabled = !state.isOffline,
            )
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

            val breadcrumbPath = buildBreadcrumbPath(state.folderStack, state.currentFolder)
            FoldioBreadcrumb(
                path = breadcrumbPath,
                onItemClick = { folderId ->
                    // `state` in this lambda is the snapshot from the last composition;
                    // a synchronous while-loop here would never see the updated
                    // currentFolder and would spin-fire NavigateUp until the UI freezes
                    // (PR #13 review). Collapse the whole traversal into one ViewModel
                    // action that clears stack + currentFolder atomically.
                    if (folderId == null) {
                        onAction(FileBrowserAction.NavigateToRoot)
                    }
                },
            )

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

            // AC-002-070/071: display "X GB of Y GB used" in the file browser.
            // Values come from GET /api/v1/storage/usage — fetched by the VM's
            // loadStorageUsage() on start and after pull-to-refresh (AC-002-072).
            state.storageUsage?.let { usage ->
                StorageIndicator(
                    usedBytes = usage.usedBytes,
                    totalBytes = usage.totalBytes,
                )
            }

            FileBrowserContent(
                items = items,
                state = state,
                onAction = onAction,
            )
        }

        // UPG-002-028: bottom action bar visible whenever there's at least
        // one selected item, anchored to the screen content (over the FAB).
        if (state.isSelectionMode && state.selectedIds.isNotEmpty()) {
            BatchActionBar(
                selectedCount = state.selectedIds.size,
                onDelete = { onAction(FileBrowserAction.ConfirmBatchDelete) },
                onMove = { onAction(FileBrowserAction.ConfirmBatchMove(state.currentFolder?.id)) },
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }

        // UPG-002-029: in-flight async batch progress card.
        state.activeBatchOperation?.let { progress ->
            BatchProgressCard(
                progress = progress,
                onDismiss = { onAction(FileBrowserAction.DismissBatchProgress) },
                modifier = Modifier.align(Alignment.BottomCenter),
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
            onDismiss = { onAction(FileBrowserAction.DismissDialog) },
            onRename = { onAction(FileBrowserAction.ShowRenameDialog(state.selectedItem)) },
            onMove = { onAction(FileBrowserAction.ShowMovePicker(state.selectedItem)) },
            onDelete = { onAction(FileBrowserAction.ShowDeleteDialog(state.selectedItem)) },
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
        RenameDialog(
            currentName = state.selectedItem.name,
            isLoading = state.isDialogLoading,
            error = state.dialogError?.asString(),
            onConfirm = { newName -> onAction(FileBrowserAction.RenameItem(newName)) },
            onCancel = { onAction(FileBrowserAction.DismissDialog) },
        )
    }

    if (state.showDeleteDialog && state.selectedItem != null) {
        DeleteConfirmationDialog(
            item = state.selectedItem,
            childCount = state.deleteTargetChildCount,
            onConfirm = { onAction(FileBrowserAction.ConfirmDelete(state.selectedItem)) },
            onCancel = { onAction(FileBrowserAction.DismissDialog) },
        )
    }

    if (state.showSortFilterSheet) {
        SortFilterSheet(state = state, onAction = onAction)
    }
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
    onDelete: () -> Unit,
    onMove: () -> Unit,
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
        IconButton(onClick = onMove) {
            Icon(
                imageVector = Icons.AutoMirrored.Default.DriveFileMove,
                contentDescription = stringResource(Res.string.files_batch_move),
                tint = MaterialTheme.colorScheme.onSurface,
            )
        }
        IconButton(onClick = onDelete) {
            Icon(
                imageVector = Icons.Default.Delete,
                contentDescription = stringResource(Res.string.files_batch_delete),
                tint = MaterialTheme.colorScheme.error,
            )
        }
    }
}

/**
 * In-flight async batch progress card (UPG-002-029). Renders progress
 * percent + status label, plus a dismiss affordance once the operation
 * completes. Updates flow in from `observeBatchSyncEvents` in the VM.
 */
@Composable
private fun BatchProgressCard(
    progress: BatchProgress,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val statusLabel = when {
        progress.isComplete -> when (progress.kind) {
            BatchKind.DELETE -> stringResource(
                Res.string.files_batch_completed_delete,
                progress.totalItems,
            )
            BatchKind.MOVE -> stringResource(
                Res.string.files_batch_completed_move,
                progress.totalItems,
            )
        }
        else -> when (progress.kind) {
            BatchKind.DELETE -> stringResource(
                Res.string.files_batch_progress_delete,
                progress.totalItems,
            )
            BatchKind.MOVE -> stringResource(
                Res.string.files_batch_progress_move,
                progress.totalItems,
            )
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = statusLabel,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            if (progress.isComplete) {
                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.Default.Delete,
                        contentDescription = stringResource(Res.string.files_batch_dismiss),
                        tint = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }
        if (!progress.isComplete) {
            androidx.compose.material3.LinearProgressIndicator(
                progress = { progress.progress / 100f },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FileBrowserContent(
    items: LazyPagingItems<Item>,
    state: FileBrowserState,
    onAction: (FileBrowserAction) -> Unit,
) {
    val refresh = items.loadState.refresh
    val isInitialLoading = refresh is LoadState.Loading && items.itemCount == 0
    val isInitialError = refresh is LoadState.Error && items.itemCount == 0
    val isEmptyAfterLoad = refresh is LoadState.NotLoading && items.itemCount == 0

    when {
        isInitialLoading -> FoldioLoadingIndicator()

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
            // Pull-to-refresh triggers a full REFRESH on the LazyPagingItems,
            // which re-runs RemoteMediator.load(REFRESH) for the current parent.
            PullToRefreshBox(
                isRefreshing = refresh is LoadState.Loading && items.itemCount > 0,
                // VM owns the refresh: Refresh action -> _refreshSignal -> the
                // LaunchedEffect above calls items.refresh(), and VM also refreshes
                // storage usage. Calling items.refresh() directly here would fire
                // the mediator REFRESH twice (PR #13 review).
                onRefresh = { onAction(FileBrowserAction.Refresh) },
                modifier = Modifier.fillMaxSize(),
            ) {
                when (state.viewMode) {
                    ViewMode.LIST -> FileListContent(items = items, onAction = onAction)
                    ViewMode.GRID -> FileGridContent(items = items, onAction = onAction)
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
    onViewModeToggle: () -> Unit,
) {
    CenterAlignedTopAppBar(
        title = {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        navigationIcon = {
            if (showBackArrow) {
                IconButton(onClick = onBackClick) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Default.ArrowBack,
                        contentDescription = "Navigate up",
                    )
                }
            }
        },
        actions = {
            IconButton(onClick = onSearchClick) {
                Icon(
                    imageVector = Icons.Default.Search,
                    contentDescription = "Search",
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
    onAction: (FileBrowserAction) -> Unit,
) {
    LazyColumn(modifier = Modifier.fillMaxSize()) {
        items(
            count = items.itemCount,
            key = items.itemKey { it.id },
        ) { index ->
            val item = items[index] ?: return@items
            FileItemRow(
                icon = {
                    FileTypeIcon(
                        isFolder = item.type == FileType.FOLDER,
                        extension = item.name.substringAfterLast('.', ""),
                    )
                },
                name = item.name,
                metadata = formatFileMetadata(item),
                onClick = { onAction(FileBrowserAction.OnItemClick(item)) },
                onOverflowClick = { onAction(FileBrowserAction.OnItemLongPress(item)) },
                onLongPress = { onAction(FileBrowserAction.OnItemLongPress(item)) },
            )
        }
        appendLoadStateItem(items.loadState.append)
    }
}

@Composable
private fun FileGridContent(
    items: LazyPagingItems<Item>,
    onAction: (FileBrowserAction) -> Unit,
) {
    LazyVerticalGrid(
        columns = GridCells.Fixed(2),
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(
            count = items.itemCount,
            key = items.itemKey { it.id },
        ) { index ->
            val item = items[index] ?: return@items
            FileGridCard(
                item = item,
                onClick = { onAction(FileBrowserAction.OnItemClick(item)) },
                onLongPress = { onAction(FileBrowserAction.OnItemLongPress(item)) },
            )
        }
        if (items.loadState.append is LoadState.Loading) {
            item(key = "append_spinner") { AppendSpinner() }
        }
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.appendLoadStateItem(
    appendState: LoadState,
) {
    if (appendState is LoadState.Loading) {
        item(key = "append_spinner") { AppendSpinner() }
    }
}

@Composable
private fun AppendSpinner() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp),
        contentAlignment = Alignment.Center,
    ) {
        CircularProgressIndicator(
            modifier = Modifier.size(24.dp),
            color = MaterialTheme.colorScheme.primary,
            strokeWidth = 2.dp,
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FileGridCard(
    item: Item,
    onClick: () -> Unit,
    onLongPress: () -> Unit,
) {
    val shapes = FoldioTheme.shapes

    Column(
        modifier = Modifier
            .clip(shapes.cardShape)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongPress,
            ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .padding(4.dp),
            contentAlignment = Alignment.Center,
        ) {
            FileTypeIcon(
                isFolder = item.type == FileType.FOLDER,
                extension = item.name.substringAfterLast('.', ""),
                modifier = Modifier.size(48.dp),
            )
        }
        Text(
            text = item.name,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FileContextMenu(
    item: Item,
    isOffline: Boolean,
    onDismiss: () -> Unit,
    onRename: () -> Unit,
    onMove: () -> Unit,
    onDelete: () -> Unit,
) {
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
        actions = listOf(
            BottomSheetAction(
                icon = Icons.Default.Edit,
                label = "Rename",
                enabled = !isOffline,
                onClick = onRename,
            ),
            BottomSheetAction(
                icon = Icons.AutoMirrored.Default.DriveFileMove,
                label = "Move",
                enabled = !isOffline,
                onClick = onMove,
            ),
            BottomSheetAction(
                icon = Icons.Default.ContentCopy,
                label = "Copy",
                enabled = !isOffline,
                onClick = { /* Future wave */ },
            ),
            BottomSheetAction(
                icon = Icons.Default.Download,
                label = "Download",
                onClick = { /* Future wave */ },
            ),
            BottomSheetAction(
                icon = Icons.Default.Share,
                label = "Share",
                onClick = { /* Future wave */ },
            ),
            BottomSheetAction(
                icon = Icons.Default.Delete,
                label = "Delete",
                isDestructive = true,
                enabled = !isOffline,
                onClick = onDelete,
            ),
        ),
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

@Composable
private fun RenameDialog(
    currentName: String,
    isLoading: Boolean,
    error: String?,
    onConfirm: (String) -> Unit,
    onCancel: () -> Unit,
) {
    var name by rememberSaveable { mutableStateOf(currentName) }

    FoldioDialog(
        title = "Rename",
        confirmText = "Rename",
        cancelText = stringResource(Res.string.cancel_button),
        onConfirm = { onConfirm(name) },
        onCancel = onCancel,
        isConfirmLoading = isLoading,
        isConfirmEnabled = name.isNotBlank() && name != currentName,
        content = {
            FoldioTextField(
                value = name,
                onValueChange = { name = it },
                label = "NAME",
                error = error,
            )
        },
    )
}

@Composable
private fun DeleteConfirmationDialog(
    item: Item,
    childCount: Int?,
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
) {
    // AC-002-041: pick the empty-folder variant when we know the folder has
    // zero cached children. `null` is "still loading / file" — in that case
    // fall back to the with-contents body (conservative — safer to warn about
    // contents that might exist than to undersell what "delete" will remove).
    val body = when {
        item.type == FileType.REGULAR -> stringResource(Res.string.delete_file_body)
        childCount == 0 -> stringResource(Res.string.delete_folder_empty_body)
        else -> stringResource(Res.string.delete_folder_body)
    }

    FoldioDialog(
        title = "Delete ${item.name}?",
        body = body,
        confirmText = "Delete",
        cancelText = stringResource(Res.string.cancel_button),
        onConfirm = onConfirm,
        onCancel = onCancel,
        isDestructive = true,
    )
}

private fun buildBreadcrumbPath(
    folderStack: List<Item>,
    currentFolder: Item?,
): List<BreadcrumbItem> {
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

private val KindFilterSaver: Saver<FileKind?, String> = Saver(
    save = { it?.name.orEmpty() },
    restore = { name -> if (name.isEmpty()) null else FileKind.valueOf(name) },
)
