package com.plcoding.foldio.home.presentation

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.plcoding.foldio.core.designsystem.components.EmptyStateDensity
import com.plcoding.foldio.core.designsystem.components.ErrorIconPlate
import com.plcoding.foldio.core.designsystem.components.FileItemRow
import com.plcoding.foldio.core.designsystem.components.ItemSyncStatus
import com.plcoding.foldio.core.designsystem.components.FileTypeIcon
import com.plcoding.foldio.core.designsystem.components.FoldioAvatar
import com.plcoding.foldio.core.designsystem.components.FoldioBrandTopBar
import com.plcoding.foldio.core.designsystem.components.FoldioDeleteConfirmationDialog
import com.plcoding.foldio.core.designsystem.components.FoldioDialog
import com.plcoding.foldio.core.designsystem.components.FoldioDialogKind
import com.plcoding.foldio.core.designsystem.components.FoldioEmptyState
import com.plcoding.foldio.core.designsystem.components.FoldioItemRenameDialog
import com.plcoding.foldio.core.designsystem.components.FoldioErrorState
import com.plcoding.foldio.core.designsystem.components.FoldioFileKind
import com.plcoding.foldio.core.designsystem.components.FoldioInlineCard
import com.plcoding.foldio.core.designsystem.components.FoldioItemActionsSheet
import com.plcoding.foldio.core.designsystem.components.ItemActionsKind
import com.plcoding.foldio.core.designsystem.components.FoldioListSectionHeader
import com.plcoding.foldio.core.designsystem.components.FoldioOperationsPill
import com.plcoding.foldio.core.designsystem.components.FoldioPullToRefresh
import com.plcoding.foldio.core.designsystem.components.FoldioScaffold
import com.plcoding.foldio.core.designsystem.components.FoldioSnackbar
import com.plcoding.foldio.core.designsystem.components.FoldioSnackbarKind
import com.plcoding.foldio.core.designsystem.components.FoldioSnackbarVisuals
import com.plcoding.foldio.core.designsystem.components.SnackbarAction
import com.plcoding.foldio.core.designsystem.components.FoldioStorageBreakdownCard
import com.plcoding.foldio.core.designsystem.components.FoldioStorageBreakdownItem
import com.plcoding.foldio.core.designsystem.components.FoldioStorageCard
import com.plcoding.foldio.core.designsystem.components.InlineCardKind
import com.plcoding.foldio.core.designsystem.components.OperationsPillState
import com.plcoding.foldio.core.designsystem.components.StorageBreakdownLayout
import com.plcoding.foldio.core.designsystem.components.StorageCardLayout
import com.plcoding.foldio.core.designsystem.components.StorageSegment
import com.plcoding.foldio.core.designsystem.components.SyncCardState
import com.plcoding.foldio.core.designsystem.components.formatStorageBytes
import com.plcoding.foldio.core.designsystem.theme.ListBottomBarClearance
import com.plcoding.foldio.core.designsystem.theme.extended
import com.plcoding.foldio.core.designsystem.util.DeviceConfiguration
import com.plcoding.foldio.core.designsystem.util.currentDeviceConfiguration
import com.plcoding.foldio.filemanagement.domain.FileKind
import com.plcoding.foldio.filemanagement.domain.FileType
import com.plcoding.foldio.filemanagement.domain.Item
import com.plcoding.foldio.core.domain.storage.StorageUsage
import com.plcoding.foldio.core.presentation.util.formatFileSize
import com.plcoding.foldio.core.presentation.util.formatRelativeTime
import com.plcoding.foldio.core.presentation.util.resolveRowSyncStatus
import com.plcoding.foldio.home.presentation.components.HomeSkeleton
import com.plcoding.foldio.sync.domain.SyncStatus
import foldio.composeapp.generated.resources.Res
import foldio.composeapp.generated.resources.external_edit_large_body
import foldio.composeapp.generated.resources.external_edit_large_cancel
import foldio.composeapp.generated.resources.external_edit_large_download
import foldio.composeapp.generated.resources.external_edit_large_title
import foldio.composeapp.generated.resources.home_available_offline_section_title
import foldio.composeapp.generated.resources.home_brand_avatar_a11y
import foldio.composeapp.generated.resources.home_empty_cta
import foldio.composeapp.generated.resources.home_offline_empty_subtitle
import foldio.composeapp.generated.resources.home_offline_empty_title
import foldio.composeapp.generated.resources.home_empty_subtitle
import foldio.composeapp.generated.resources.home_empty_title
import foldio.composeapp.generated.resources.home_full_error_offline_files
import foldio.composeapp.generated.resources.home_full_error_retry
import foldio.composeapp.generated.resources.home_full_error_subtitle
import foldio.composeapp.generated.resources.home_full_error_title
import foldio.composeapp.generated.resources.home_offline_banner
import foldio.composeapp.generated.resources.home_recent_section_title
import foldio.composeapp.generated.resources.home_recent_see_all
import foldio.composeapp.generated.resources.home_storage_critical_banner
import foldio.composeapp.generated.resources.home_sync_error_banner
import org.jetbrains.compose.resources.stringResource

/** Left-pane width when the body renders side-by-side on mobile landscape. */
private val LandscapeLeftPaneWidth: Dp = 360.dp

/**
 * PR #63 fix-loop-2b — illustration-plate fill for the Home full-error
 * state, per Figma `907:802` drilldown. Captured as a literal so the design
 * intent is traceable; if other surfaces start needing the same plate we can
 * promote it to an `extended.errorPlate` token.
 */
private val HomeFullErrorPlateFill: Color = Color(0xFF3A1820)

@Composable
fun HomeScreen(
    state: HomeState,
    onAction: (HomeAction) -> Unit,
    modifier: Modifier = Modifier,
    snackbarHostState: androidx.compose.material3.SnackbarHostState? = null,
) {
    FoldioScaffold(
        modifier = modifier,
        snackbarHostState = snackbarHostState,
        // Issue #182 follow-up — render Home snackbars through the branded
        // `FoldioSnackbar` (icon + semantic colour) so Home/Recents match the
        // Files section. Call sites emit `FoldioSnackbarVisuals(message, kind)`;
        // any legacy plain `showSnackbar(message)` falls through to INFO.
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
            val avatarA11y = stringResource(Res.string.home_brand_avatar_a11y)
            FoldioBrandTopBar(
                trailing = {
                    FoldioAvatar(
                        initial = state.userInitial ?: "?",
                        onClick = { onAction(HomeAction.OnAccountClick) },
                        contentDescription = avatarA11y,
                    )
                },
            )
        },
    ) { padding ->
        val deviceConfig = currentDeviceConfiguration()
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            when {
                // PR #63 fix-loop-4 — first-ever load with no cached data yet.
                // Renders a centered progress indicator under the brand top
                // bar so the populated Home body never paints empty during
                // the initial fetch (which previously caused the full-error
                // state to "flicker over" the rendered body). Subsequent
                // loads (navigation back to Home with cache) skip this branch
                // because `storageSummary` / `recentFiles` are non-empty.
                state.isInitialLoading -> {
                    // PR3 Item 7 — first-ever load (no cached data) now renders
                    // responsive shimmer skeletons matching the body that's
                    // about to paint, instead of a bare centered spinner. The
                    // skeleton gates on the SAME `deviceConfig` input as
                    // [HomeBody] so the skeleton-to-data swap doesn't shift the
                    // page.
                    HomeSkeleton(deviceConfig = deviceConfig)
                }
                state.isFullErrorNoCache -> {
                    HomeFullErrorState(onAction = onAction)
                }
                else -> {
                    // Skeleton and full-error branches are intentionally outside — they have no scrollable content to refresh.
                    FoldioPullToRefresh(
                        isRefreshing = state.isRefreshing,
                        onRefresh = { onAction(HomeAction.OnPullToRefresh) },
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        HomeBody(
                            state = state,
                            deviceConfig = deviceConfig,
                            onAction = onAction,
                        )
                    }
                }
            }

            // Issue #182 — per-row context-menu via FoldioItemActionsSheet.
            // Rendered over the body when the user has long-pressed / opened
            // the overflow on a Recents row. Always overlays the Box so the
            // sheet is reachable from any body branch (it only renders when
            // the gate is non-null, so the initial-loading / full-error
            // branches are unaffected).
            // Sheet renders only when no inline dialog/picker is active for the
            // selected item (parity with FileBrowser's FileContextMenu gate).
            val item = state.selectedItemForActions
            if (item != null && !state.showRenameDialog && !state.showDeleteDialog && !state.showMovePicker) {
                val isAvailableOffline =
                    state.syncStatusByItemId[item.id] == ItemSyncStatus.AVAILABLE
                HomeItemActionsSheet(
                    item = item,
                    // #288: AVAILABLE = pinned + downloaded → the sheet shows
                    // "Remove from offline" instead of "Available offline".
                    isAvailableOffline = isAvailableOffline,
                    isOffline = state.isOffline,
                    isDownloaded = isAvailableOffline,
                    onAction = onAction,
                )
            }

            // Inline rename dialog — the SAME shared component the Files section
            // uses, so the three surfaces are identical.
            if (item != null && state.showRenameDialog) {
                FoldioItemRenameDialog(
                    currentName = item.name,
                    isLoading = state.isDialogLoading,
                    error = state.dialogError?.asString(),
                    onConfirm = { onAction(HomeAction.ConfirmRename(it)) },
                    onCancel = { onAction(HomeAction.DismissActionDialog) },
                )
            }

            // Inline delete-confirmation dialog (parity with Files).
            if (item != null && state.showDeleteDialog) {
                FoldioDeleteConfirmationDialog(
                    itemName = item.name,
                    isFolder = item.type == FileType.FOLDER,
                    childCount = state.deleteTargetChildCount,
                    onConfirm = { onAction(HomeAction.ConfirmDelete(item)) },
                    onCancel = { onAction(HomeAction.DismissActionDialog) },
                )
            }

            // Large-file (>15 MB) edit-open confirmation: opening pulls bytes
            // into the warm cache, so confirm before launching the editor.
            state.pendingLargeEditItem?.let { largeItem ->
                FoldioDialog(
                    title = stringResource(Res.string.external_edit_large_title),
                    body = stringResource(
                        Res.string.external_edit_large_body,
                        formatFileSize(largeItem.sizeBytes),
                    ),
                    confirmText = stringResource(Res.string.external_edit_large_download),
                    cancelText = stringResource(Res.string.external_edit_large_cancel),
                    onConfirm = { onAction(HomeAction.OnConfirmLargeEditDownload) },
                    onCancel = { onAction(HomeAction.OnDismissLargeEditDialog) },
                    kind = FoldioDialogKind.INFO,
                )
            }
        }
    }
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun HomeItemActionsSheet(
    item: Item,
    isAvailableOffline: Boolean,
    isOffline: Boolean,
    isDownloaded: Boolean,
    onAction: (HomeAction) -> Unit,
) {
    val kind: ItemActionsKind = if (item.type == FileType.FOLDER) {
        ItemActionsKind.Folder(
            name = item.name,
            // Home doesn't compute child count / mtime for folders; pass an
            // empty subtitle (the DS sheet tolerates an empty subtitle —
            // the trailing Text just renders blank without a dot separator).
            subtitle = "",
        )
    } else {
        ItemActionsKind.File(
            name = item.name,
            // Same — Home rows surface a relative time, but the sheet
            // header re-renders that later. Empty for now; follow-up can
            // plumb `formatRelativeTime(item.updatedAt)` once we move that
            // helper into a UiText-aware form.
            subtitle = "",
            extension = item.name.substringAfterLast('.', "").ifBlank { null },
        )
    }
    FoldioItemActionsSheet(
        item = kind,
        onRename = { onAction(HomeAction.OnItemRenameClick(item)) },
        onMove = { onAction(HomeAction.OnItemMoveClick(item)) },
        onCopy = { onAction(HomeAction.OnItemCopyClick(item)) },
        onDownload = { onAction(HomeAction.OnItemDownloadClick(item)) },
        onAvailableOffline = { onAction(HomeAction.OnItemAvailableOfflineClick(item)) },
        onRemoveOffline = { onAction(HomeAction.OnItemRemoveOfflineClick(item)) },
        isAvailableOffline = isAvailableOffline,
        // #196 — Edit opens the file in Files (where download-gating lives).
        onEdit = { onAction(HomeAction.OnItemEditClick(item)) },
        onDelete = { onAction(HomeAction.OnItemDeleteClick(item)) },
        onShowVersions = { onAction(HomeAction.OnItemShowVersionsClick(item)) },
        onDismiss = { onAction(HomeAction.DismissItemActionsSheet) },
        isOffline = isOffline,
        isDownloaded = isDownloaded,
    )
}


/**
 * Single composable that branches on [DeviceConfiguration] to keep all
 * responsive variants in one place. Supersedes the three legacy
 * `HomePhonePortraitBody` / `HomeTabletBody` / `HomeMobileLandscapeBody`
 * pieces that drifted in shape and made cross-variant changes hard to
 * audit.
 */
@Composable
private fun HomeBody(
    state: HomeState,
    deviceConfig: DeviceConfiguration,
    onAction: (HomeAction) -> Unit,
) {
    Column(modifier = Modifier.fillMaxSize()) {
        HomeBanners(state = state, onAction = onAction)

        when (deviceConfig) {
            DeviceConfiguration.MOBILE_LANDSCAPE -> HomeMobileLandscape(
                state = state,
                onAction = onAction,
            )
            // Item #4 — tablet landscape lays the Recents list out as a
            // 2-column grid (per Figma `1080:1159`): the storage card + "Recent"
            // header span the full width, then recents flow two-per-row. DESKTOP
            // shares this wider treatment. The skeleton ([HomeSkeleton]) mirrors
            // the same span pattern so the load-to-data swap doesn't shift.
            DeviceConfiguration.TABLET_LANDSCAPE,
            DeviceConfiguration.DESKTOP -> HomeTabletLandscape(
                state = state,
                onAction = onAction,
            )
            DeviceConfiguration.TABLET_PORTRAIT -> HomeSinglePane(
                state = state,
                onAction = onAction,
                breakdownLayout = StorageBreakdownLayout.TABLET,
            )
            DeviceConfiguration.MOBILE_PORTRAIT -> HomeSinglePane(
                state = state,
                onAction = onAction,
                breakdownLayout = StorageBreakdownLayout.PHONE,
            )
        }
    }
}

@Composable
private fun HomeBanners(
    state: HomeState,
    onAction: (HomeAction) -> Unit,
) {
    val storageSummary = state.storageSummary
    val isCritical = state.isStorageCritical

    if (state.isOffline) {
        FoldioInlineCard(
            text = stringResource(Res.string.home_offline_banner),
            kind = InlineCardKind.WARNING,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
        )
    }
    // "Can't reach server" inline banner. Shown when a refresh/sync attempt
    // failed while cached data is present (recents or storage non-empty) and
    // we are not offline (the offline banner above takes precedence). The
    // failed-refresh path sets `inlineError` (see HomeViewModel.applyResults);
    // a degraded SSE connection sets `syncStatus == ERROR`. Either signal,
    // combined with cached content, surfaces the banner. Pull-to-refresh is
    // the retry affordance, so the card only carries the X-to-close glyph.
    val hasCachedData = state.recentFiles.isNotEmpty() || state.storageSummary != null
    val refreshOrSyncFailed = state.inlineError != null ||
        (state.syncStatus == SyncStatus.ERROR && !state.syncErrorDismissed)
    if (!state.isOffline && hasCachedData && refreshOrSyncFailed) {
        FoldioInlineCard(
            text = stringResource(Res.string.home_sync_error_banner),
            kind = InlineCardKind.ERROR,
            onDismiss = { onAction(HomeAction.DismissError) },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
        )
    }
    if (isCritical && storageSummary != null && state.inlineWarning == null) {
        FoldioInlineCard(
            text = stringResource(
                Res.string.home_storage_critical_banner,
                formatStorageBytes(storageSummary.usedBytes),
                formatStorageBytes(storageSummary.totalBytes),
            ),
            kind = InlineCardKind.WARNING,
            onDismiss = { onAction(HomeAction.DismissStorageWarning) },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
        )
    }
}

@Composable
private fun HomeSinglePane(
    state: HomeState,
    onAction: (HomeAction) -> Unit,
    breakdownLayout: StorageBreakdownLayout,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = ListBottomBarClearance),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                StorageSection(
                    state = state,
                    breakdownLayout = breakdownLayout,
                )
                Spacer(modifier = Modifier.height(14.dp))
                if (state.activeOperationsCount > 0) {
                    FoldioOperationsPill(
                        state = OperationsPillState.ACTIVE,
                        activeCount = state.activeOperationsCount,
                        onClick = { onAction(HomeAction.OnOperationsPillClick) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                }
            }
            RecentSectionHeader(state = state, onAction = onAction)
        }
        recentsItems(
            state = state,
            onAction = onAction,
        )
    }
}

/**
 * Tablet-landscape (and desktop) variant — Item #4. The storage card +
 * breakdown, the operations pill and the "Recent" section header span the full
 * content width, then the Recents list flows as a **2-column grid** (per Figma
 * `1080:1159`). Implemented with a single [LazyVerticalGrid] so the whole
 * surface scrolls as one and the full-width header blocks are emitted as
 * `maxLineSpan` items. [HomeSkeleton]'s tablet-landscape variant mirrors this
 * exact span pattern so the skeleton-to-data swap doesn't shift the page.
 */
@Composable
private fun HomeTabletLandscape(
    state: HomeState,
    onAction: (HomeAction) -> Unit,
) {
    LazyVerticalGrid(
        columns = GridCells.Fixed(2),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = ListBottomBarClearance),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "tablet-storage", span = { GridItemSpan(maxLineSpan) }) {
            Column {
                StorageSection(
                    state = state,
                    breakdownLayout = StorageBreakdownLayout.TABLET,
                )
                if (state.activeOperationsCount > 0) {
                    Spacer(modifier = Modifier.height(14.dp))
                    FoldioOperationsPill(
                        state = OperationsPillState.ACTIVE,
                        activeCount = state.activeOperationsCount,
                        onClick = { onAction(HomeAction.OnOperationsPillClick) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
        item(key = "tablet-recents-header", span = { GridItemSpan(maxLineSpan) }) {
            RecentSectionHeader(state = state, onAction = onAction)
        }
        recentsGridItems(
            state = state,
            onAction = onAction,
        )
    }
}

/**
 * Mobile-landscape variant. Per the fix-loop-3 designer drilldown the
 * storage card stays vertical (COLUMN layout) on the left while the
 * breakdown card sits above the Recents list in the right pane (AC-W45-home-034).
 * This keeps the storage-at-a-glance card narrow and reserves the wider
 * right pane for the breakdown + scrolling recents.
 */
@Composable
private fun HomeMobileLandscape(
    state: HomeState,
    onAction: (HomeAction) -> Unit,
) {
    val summary = state.storageSummary ?: emptyStorage()
    Row(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .width(LandscapeLeftPaneWidth)
                .fillMaxHeight()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            FoldioStorageCard(
                usedBytes = summary.usedBytes,
                totalBytes = summary.totalBytes,
                syncState = syncCardState(state),
                layout = StorageCardLayout.COLUMN,
                breakdown = summary.toSegments(),
            )
            if (state.activeOperationsCount > 0) {
                FoldioOperationsPill(
                    state = OperationsPillState.ACTIVE,
                    activeCount = state.activeOperationsCount,
                    onClick = { onAction(HomeAction.OnOperationsPillClick) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        // PR #63 fix-loop-4 — right pane was Column(static breakdown card +
        // static section header + LazyColumn of recents), which meant on a
        // ~360dp-tall mobile landscape the breakdown + header consumed most
        // of the pane and the LazyColumn shrank to ~0dp — effectively nothing
        // scrolled (user-reported). Fix: put breakdown + header INSIDE the
        // LazyColumn as item {} blocks so the whole right pane scrolls as one
        // surface (mirrors `HomeSinglePane`).
        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight(),
            contentPadding = PaddingValues(bottom = ListBottomBarClearance),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item(key = "landscape-breakdown") {
                FoldioStorageBreakdownCard(
                    breakdown = summary.toBreakdownRows(),
                    versionHistory = summary.toVersionHistoryRow(),
                    reserved = summary.toReservedRow(),
                    layout = StorageBreakdownLayout.PHONE_LANDSCAPE,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
            item(key = "landscape-recents-header") {
                RecentSectionHeader(state = state, onAction = onAction)
            }
            recentsItems(
                state = state,
                onAction = onAction,
            )
        }
    }
}

@Composable
private fun StorageSection(
    state: HomeState,
    breakdownLayout: StorageBreakdownLayout,
) {
    val summary = state.storageSummary ?: emptyStorage()
    FoldioStorageCard(
        usedBytes = summary.usedBytes,
        totalBytes = summary.totalBytes,
        syncState = syncCardState(state),
        layout = StorageCardLayout.ROW,
        breakdown = summary.toSegments(),
    )
    Spacer(modifier = Modifier.height(14.dp))
    FoldioStorageBreakdownCard(
        breakdown = summary.toBreakdownRows(),
        versionHistory = summary.toVersionHistoryRow(),
        reserved = summary.toReservedRow(),
        layout = breakdownLayout,
    )
}

private fun emptyStorage(): StorageUsage = StorageUsage(
    totalBytes = 0L,
    usedBytes = 0L,
    versionHistoryBytes = 0L,
)

// "Syncing" now means real pinned-content sync — a pinned/offline-available
// file is actively being re-downloaded because it changed server-side
// ([HomeState.isPinnedSyncing]) — NOT raw SSE connection state. When online and
// nothing is refreshing, the card rests on SYNCED even while the event stream
// reconnects; only an actual loss of network shows OFFLINE.
private fun syncCardState(state: HomeState): SyncCardState = when {
    state.isOffline -> SyncCardState.OFFLINE
    state.syncStatus == SyncStatus.OFFLINE -> SyncCardState.OFFLINE
    // An in-flight upload OR a pinned re-download both count as live
    // content-sync activity → the card shows "Syncing".
    state.isPinnedSyncing || state.isUploading -> SyncCardState.SYNCING
    else -> SyncCardState.SYNCED
}

/**
 * Section header above the Home list. When [HomeState.isOffline] the section
 * swaps from "Recent" to "Available offline" and "See all" routes to the
 * Offline Files screen instead of Recents (the list below swaps to
 * [HomeState.offlineFiles] in lockstep — see [recentsItems]).
 */
@Composable
private fun RecentSectionHeader(state: HomeState, onAction: (HomeAction) -> Unit) {
    val offline = state.isOffline
    FoldioListSectionHeader(
        label = stringResource(
            if (offline) Res.string.home_available_offline_section_title
            else Res.string.home_recent_section_title,
        ),
        trailing = {
            TextButton(
                onClick = {
                    onAction(
                        if (offline) HomeAction.OnSeeAllOfflineClick
                        else HomeAction.OnSeeAllRecentsClick,
                    )
                },
            ) {
                Text(
                    text = stringResource(Res.string.home_recent_see_all),
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        },
    )
}

/**
 * The Home list rows. When [HomeState.isOffline] the source swaps from
 * [HomeState.recentFiles] to [HomeState.offlineFiles] (the user's pinned
 * "Available offline" files, already resolved to full [Item]s by the VM) and
 * the empty state swaps to the offline copy. Because both lists are `List<Item>`
 * the row rendering + interactions ([HomeFileRow]) are byte-for-byte identical
 * online and offline.
 */
private fun androidx.compose.foundation.lazy.LazyListScope.recentsItems(
    state: HomeState,
    onAction: (HomeAction) -> Unit,
) {
    val rows = if (state.isOffline) state.offlineFiles else state.recentFiles
    if (rows.isEmpty() && !state.isLoading) {
        item(key = "recents-empty") {
            SectionEmptyState(
                isOffline = state.isOffline,
                onAction = onAction,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 24.dp),
            )
        }
    } else {
        items(
            items = rows,
            key = { it.id },
        ) { item ->
            HomeFileRow(
                item = item,
                syncStatus = resolveRowSyncStatus(
                    precomputed = state.syncStatusByItemId[item.id],
                    isOffline = state.isOffline,
                    isDownloaded = false,
                ),
                onAction = onAction,
                // Phone/portrait + mobile-landscape: rows are emitted into a
                // LazyColumn with no horizontal contentPadding, so pad them to
                // 16dp to match the storage card / section header / banners and
                // keep content off the screen edge. The 2-column grid variant
                // applies its 16dp via the grid's contentPadding instead.
                modifier = Modifier.padding(horizontal = 16.dp),
            )
        }
    }
}

/**
 * 2-column-grid analogue of [recentsItems] for [HomeTabletLandscape]. The empty
 * state spans the full grid width (`maxLineSpan`); populated rows each occupy
 * one cell so they flow two-per-row. Same offline/online swap as [recentsItems].
 */
private fun androidx.compose.foundation.lazy.grid.LazyGridScope.recentsGridItems(
    state: HomeState,
    onAction: (HomeAction) -> Unit,
) {
    val rows = if (state.isOffline) state.offlineFiles else state.recentFiles
    if (rows.isEmpty() && !state.isLoading) {
        item(key = "recents-empty", span = { GridItemSpan(maxLineSpan) }) {
            SectionEmptyState(
                isOffline = state.isOffline,
                onAction = onAction,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 24.dp),
            )
        }
    } else {
        items(
            items = rows,
            key = { it.id },
        ) { item ->
            HomeFileRow(
                item = item,
                syncStatus = resolveRowSyncStatus(
                    precomputed = state.syncStatusByItemId[item.id],
                    isOffline = state.isOffline,
                    isDownloaded = false,
                ),
                onAction = onAction,
            )
        }
    }
}

/**
 * A single Home list row. Shared by the single-column and 2-column-grid
 * emitters AND by both the online (recents) and offline (available-offline)
 * lists, so the row layout + interactions are guaranteed identical everywhere.
 * Offline rows reuse the exact same tap (`OnFileClick` → open in viewer) and
 * overflow (`OnItemOverflowClick` → actions sheet) wiring as online rows.
 */
@Composable
private fun HomeFileRow(
    item: Item,
    syncStatus: ItemSyncStatus?,
    onAction: (HomeAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    FileItemRow(
        modifier = modifier,
        icon = {
            FileTypeIcon(
                isFolder = item.type == FileType.FOLDER,
                extension = item.name.substringAfterLast('.', ""),
            )
        },
        name = item.name,
        metadata = formatRelativeTime(item.updatedAt),
        isFolder = item.type == FileType.FOLDER,
        syncStatus = syncStatus,
        onClick = { onAction(HomeAction.OnFileClick(item)) },
        onOverflowClick = { onAction(HomeAction.OnItemOverflowClick(item)) },
        onLongPress = { onAction(HomeAction.OnItemLongPress(item)) },
    )
}

/**
 * Empty state for the Home list — branches on connectivity. Online: the
 * "No files yet" + "Create a file" CTA. Offline: an informational "No offline
 * files" card with no CTA (pinning a file for offline access needs a network
 * connection, so there is no actionable recovery while offline).
 */
@Composable
private fun SectionEmptyState(
    isOffline: Boolean,
    onAction: (HomeAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (isOffline) {
        OfflineFilesEmptyState(modifier = modifier)
    } else {
        RecentsEmptyState(onAction = onAction, modifier = modifier)
    }
}

/** Offline empty state — same card container as [RecentsEmptyState], no CTA. */
@Composable
private fun OfflineFilesEmptyState(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(MaterialTheme.colorScheme.extended.surfaceElevated)
                .border(
                    width = 1.dp,
                    color = MaterialTheme.colorScheme.extended.outlineSubtle,
                    shape = RoundedCornerShape(14.dp),
                )
                .padding(vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            FoldioEmptyState(
                message = stringResource(Res.string.home_offline_empty_title),
                subtitle = stringResource(Res.string.home_offline_empty_subtitle),
                density = EmptyStateDensity.CARD,
            )
        }
    }
}

@Composable
private fun RecentsEmptyState(onAction: (HomeAction) -> Unit, modifier: Modifier = Modifier) {
    // PR2 Item 6 — the "No files yet" empty state now (a) carries a "Create a
    // file" CTA that routes to the Files section and (b) sits on a distinct
    // card surface so it reads clearly against the screen background. Pre-PR2
    // the empty state was bare CARD-density text with no container, which had
    // poor contrast against the screen surface and offered no recovery path.
    //
    // Container token matches the established Home cards (FoldioStorageCard /
    // FoldioStorageBreakdownCard both use `extended.surfaceElevated` + a 1dp
    // `extended.outlineSubtle` border at 14dp radius) so the empty state is
    // visually consistent with the rest of the Home body.
    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(MaterialTheme.colorScheme.extended.surfaceElevated)
                .border(
                    width = 1.dp,
                    color = MaterialTheme.colorScheme.extended.outlineSubtle,
                    shape = RoundedCornerShape(14.dp),
                )
                .padding(vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            FoldioEmptyState(
                message = stringResource(Res.string.home_empty_title),
                subtitle = stringResource(Res.string.home_empty_subtitle),
                actionText = stringResource(Res.string.home_empty_cta),
                onAction = { onAction(HomeAction.OnCreateFileClick) },
                density = EmptyStateDensity.CARD,
            )
        }
    }
}

/**
 * Full-screen error variant rendered when both loads failed AND no cached
 * data exists. Composes `FoldioErrorState` (illustration plate + "Try again"
 * primary CTA) with a secondary `TextButton` for "Go to Offline files" since
 * the DS component doesn't expose a second action slot.
 */
@Composable
private fun HomeFullErrorState(onAction: (HomeAction) -> Unit) {
    // PR2 Item 5 — the primary "Try again" CTA and the secondary "Go to
    // Offline files" TextButton must read as one group, centered together in
    // the available space. The previous layout gave FoldioErrorState
    // `weight(1f)` and rendered the secondary button in a SEPARATE bottom-
    // anchored Column, stranding it at the bottom of the screen. Now the
    // secondary button is passed into FoldioErrorState's `secondaryAction`
    // slot, so it renders directly under the primary CTA inside the same
    // vertically-centered column — one group, centered as a whole.
    FoldioErrorState(
        message = stringResource(Res.string.home_full_error_title),
        subtitle = stringResource(Res.string.home_full_error_subtitle),
        onRetry = { onAction(HomeAction.OnRetryAll) },
        // PR #63 fix-loop-2b — render the 96dp `#3A1820` plate behind the
        // error icon and use "Try again" copy instead of the generic "Retry",
        // both per Figma `907:802` drilldown (`home.md` § A).
        icon = Icons.Default.ErrorOutline,
        iconPlate = ErrorIconPlate(
            backgroundColor = HomeFullErrorPlateFill,
            iconTint = MaterialTheme.colorScheme.error,
        ),
        primaryActionText = stringResource(Res.string.home_full_error_retry),
        secondaryAction = {
            TextButton(onClick = { onAction(HomeAction.OnGoToOfflineFiles) }) {
                Text(
                    text = stringResource(Res.string.home_full_error_offline_files),
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        },
        modifier = Modifier.fillMaxSize(),
    )
}

// ---- Mappers from StorageUsage to DS component inputs ----

internal fun StorageUsage.toSegments(): List<StorageSegment> {
    if (totalBytes <= 0L) return emptyList()
    return breakdown
        .filter { it.value > 0L }
        .mapNotNull { (wireKind, bytes) ->
            // breakdown is now wire-keyed (Phase 6c, PR #125 — StorageUsage
            // moved to core/domain so it can't depend on the file-management
            // FileKind enum). Decode each wire string locally; drop unknown.
            val kind = runCatching { FileKind.valueOf(wireKind) }.getOrNull()
                ?: return@mapNotNull null
            StorageSegment(
                kind = kind.toFoldioFileKind(),
                fraction = bytes.toFloat() / totalBytes.toFloat(),
            )
        }
}

internal fun StorageUsage.toBreakdownRows(): List<FoldioStorageBreakdownItem> {
    // Always render all 6 design-system kinds so the grid keeps a stable
    // shape. `isEmpty` is reserved EXCLUSIVELY for the OTHER row when no
    // unclassified files exist (per `home-recon.md` § 4 LegendRow) — that
    // is the placeholder slot that renders the dimmed "more_horiz" plate.
    // All other kinds with zero bytes still show their proper label, dot
    // colour and per-kind Material icon (e.g. "Audio | 0 B") so the user
    // can tell "I have no audio files" from "I have a lot of audio files".
    val visualOrder = listOf(
        FoldioFileKind.IMAGES,
        FoldioFileKind.VIDEOS,
        FoldioFileKind.DOCUMENTS,
        FoldioFileKind.AUDIO,
        FoldioFileKind.ARCHIVES,
        FoldioFileKind.OTHER,
    )
    val byKind: Map<FoldioFileKind, Long> = breakdown
        .mapNotNull { (wireKind, bytes) ->
            runCatching { FileKind.valueOf(wireKind) }.getOrNull()
                ?.let { it.toFoldioFileKind() to bytes }
        }
        .toMap()
    return visualOrder.map { kind ->
        val bytes = byKind[kind] ?: 0L
        FoldioStorageBreakdownItem(
            kind = kind,
            bytes = bytes,
            isEmpty = (kind == FoldioFileKind.OTHER && bytes <= 0L),
        )
    }
}

/**
 * Version-history footer row. Always shown (renders "0 B" when there is no
 * non-current version history, like the per-kind + Reserved rows) so the
 * breakdown layout stays stable instead of the row appearing/disappearing.
 */
internal fun StorageUsage.toVersionHistoryRow(): FoldioStorageBreakdownItem =
    FoldioStorageBreakdownItem(
        kind = FoldioFileKind.VERSION_HISTORY,
        bytes = versionHistoryBytes.coerceAtLeast(0L),
    )

/**
 * Reserved-bytes footer row — quota held by in-flight uploads
 * (GET /storage/usage → reservedBytes). Always shown (renders "0 B" when nothing
 * is reserved, like the per-kind rows) so the breakdown layout stays stable and
 * the user can always see their in-flight reservation headroom — it no longer
 * appears/disappears as uploads come and go.
 */
internal fun StorageUsage.toReservedRow(): FoldioStorageBreakdownItem =
    FoldioStorageBreakdownItem(
        kind = FoldioFileKind.RESERVED,
        bytes = reservedBytes.coerceAtLeast(0L),
    )

internal fun FileKind.toFoldioFileKind(): FoldioFileKind = when (this) {
    FileKind.IMAGE -> FoldioFileKind.IMAGES
    FileKind.VIDEO -> FoldioFileKind.VIDEOS
    FileKind.AUDIO -> FoldioFileKind.AUDIO
    FileKind.DOCUMENT -> FoldioFileKind.DOCUMENTS
    FileKind.ARCHIVE -> FoldioFileKind.ARCHIVES
    FileKind.OTHER -> FoldioFileKind.OTHER
}
