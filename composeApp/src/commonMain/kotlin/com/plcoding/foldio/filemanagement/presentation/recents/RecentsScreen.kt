package com.plcoding.foldio.filemanagement.presentation.recents

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.paging.LoadState
import androidx.paging.PagingData
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.collectAsLazyPagingItems
import com.plcoding.foldio.core.designsystem.components.FileItemRow
import com.plcoding.foldio.core.designsystem.components.ItemSyncStatus
import com.plcoding.foldio.core.designsystem.components.FileTypeIcon
import com.plcoding.foldio.core.designsystem.components.FoldioDeleteConfirmationDialog
import com.plcoding.foldio.core.designsystem.components.FoldioDialog
import com.plcoding.foldio.core.designsystem.components.FoldioDialogKind
import com.plcoding.foldio.core.designsystem.components.FoldioEmptyState
import com.plcoding.foldio.core.designsystem.components.FoldioErrorState
import com.plcoding.foldio.core.designsystem.components.FoldioInlineCard
import com.plcoding.foldio.core.designsystem.components.FoldioItemRenameDialog
import com.plcoding.foldio.core.designsystem.components.FoldioPaginationFooter
import com.plcoding.foldio.core.designsystem.components.FoldioPullToRefresh
import com.plcoding.foldio.core.designsystem.components.FoldioScaffold
import com.plcoding.foldio.core.designsystem.components.FoldioSkeletonRow
import com.plcoding.foldio.core.designsystem.components.FoldioSnackbar
import com.plcoding.foldio.core.designsystem.components.FoldioSnackbarKind
import com.plcoding.foldio.core.designsystem.components.FoldioSnackbarVisuals
import com.plcoding.foldio.core.designsystem.components.SnackbarAction
import com.plcoding.foldio.core.designsystem.components.InlineCardKind
import com.plcoding.foldio.core.designsystem.components.PaginationFooterState
import com.plcoding.foldio.core.designsystem.theme.ListBottomBarClearance
import com.plcoding.foldio.filemanagement.domain.FileType
import com.plcoding.foldio.filemanagement.domain.Item
import com.plcoding.foldio.core.presentation.util.formatFileSize
import com.plcoding.foldio.core.presentation.util.formatRelativeTime
import com.plcoding.foldio.core.presentation.util.resolveRowSyncStatus
import com.plcoding.foldio.filemanagement.presentation.util.RecentSection
import com.plcoding.foldio.filemanagement.presentation.util.categorizeByTime
import foldio.composeapp.generated.resources.Res
import foldio.composeapp.generated.resources.external_edit_large_body
import foldio.composeapp.generated.resources.external_edit_large_cancel
import foldio.composeapp.generated.resources.external_edit_large_download
import foldio.composeapp.generated.resources.external_edit_large_title
import foldio.composeapp.generated.resources.recents_empty_message
import foldio.composeapp.generated.resources.recents_error_message
import foldio.composeapp.generated.resources.recents_error_subtitle
import foldio.composeapp.generated.resources.recents_offline_banner
import foldio.composeapp.generated.resources.recents_refresh_error_banner
import foldio.composeapp.generated.resources.recents_section_earlier
import foldio.composeapp.generated.resources.recents_section_this_week
import foldio.composeapp.generated.resources.recents_section_today
import foldio.composeapp.generated.resources.recents_section_yesterday
import foldio.composeapp.generated.resources.recents_title
import kotlinx.coroutines.flow.Flow
import org.jetbrains.compose.resources.stringResource

/**
 * W7 standalone Recents tab.
 *
 * Paging 3 backs the list — the screen reads from [pagedItems] via
 * `collectAsLazyPagingItems()` and derives loading / error / empty from
 * the paging `LoadState`. Locked decisions (from `docs/specs/W7-recents-acceptance.md`):
 *
 *  - **First page (refresh = Loading, itemCount = 0)** → 6 [FoldioSkeletonRow]s
 *    at 72dp each (Figma Screen 5 `skeleton · Kind=ListRow`).
 *  - **Subsequent pages (append = Loading)** → [FoldioPaginationFooter]
 *    in LOADING state, same as `FileBrowserScreen` (AC-W7-016a).
 *  - **End of list** → [FoldioPaginationFooter] in END state, same as
 *    `FileBrowserScreen` (AC-W7-016b).
 *  - **Pull-to-refresh** → [FoldioPullToRefresh] wraps the LazyColumn; when
 *    items already render the refresh shows only the pull-indicator and
 *    does NOT flash back to the skeleton (AC-W7-016c).
 *  - **Sticky section headers** → [LazyListScope.stickyHeader] keyed by
 *    [RecentSection.name] so headers pin while scrolling within their
 *    section (AC-W7-005, AC-W7-029).
 *  - **Offline banner** → [FoldioInlineCard] kind=INFO above the first
 *    section header when [RecentsState.isOffline] is true (AC-W7-024).
 *
 * The VM-owned `refreshSignal` Flow is collected from the navigation layer
 * (per `FileBrowserScreen`'s contract); the screen does not call
 * `items.refresh()` directly from `onAction` lambdas so the VM stays the
 * single owner of refresh.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecentsScreen(
    state: RecentsState,
    pagedItems: Flow<PagingData<Item>>,
    refreshSignal: Flow<Unit>,
    onAction: (RecentsAction) -> Unit,
    modifier: Modifier = Modifier,
    snackbarHostState: androidx.compose.material3.SnackbarHostState? = null,
) {
    val items: LazyPagingItems<Item> = pagedItems.collectAsLazyPagingItems()

    // VM-initiated refresh (pull-to-refresh action). Mirrors the
    // `FileBrowserScreen` pattern so the VM remains the single refresh
    // owner — the screen never calls items.refresh() directly from a
    // lambda.
    LaunchedEffect(items) {
        refreshSignal.collect { items.refresh() }
    }

    FoldioScaffold(
        modifier = modifier,
        snackbarHostState = snackbarHostState,
        // Issue #182 follow-up — render Recents snackbars through the branded
        // `FoldioSnackbar` so Recents matches the Files section (call sites emit
        // `FoldioSnackbarVisuals(message, kind)`; legacy plain calls → INFO).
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
        topBar = { RecentsTopBar() },
    ) { padding ->
        androidx.compose.foundation.layout.Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            RecentsBody(
                state = state,
                items = items,
                onAction = onAction,
                modifier = Modifier.fillMaxSize(),
            )

            // Issue #182 — per-row context-menu via FoldioItemActionsSheet.
            // Renders over the list body when the user has long-pressed /
            // opened the overflow on a row. Same shape as Home — the sheet is
            // gated off while any inline dialog/picker is active.
            val item = state.selectedItemForActions
            if (item != null && !state.showRenameDialog && !state.showDeleteDialog && !state.showMovePicker) {
                val isAvailableOffline =
                    state.syncStatusByItemId[item.id] == ItemSyncStatus.AVAILABLE
                RecentsItemActionsSheet(
                    item = item,
                    // #288: AVAILABLE = pinned + downloaded → sheet shows "Remove
                    // from offline" instead of "Available offline".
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
                    onConfirm = { onAction(RecentsAction.ConfirmRename(it)) },
                    onCancel = { onAction(RecentsAction.DismissActionDialog) },
                )
            }

            // Inline delete-confirmation dialog (parity with Files).
            if (item != null && state.showDeleteDialog) {
                FoldioDeleteConfirmationDialog(
                    itemName = item.name,
                    isFolder = item.type == FileType.FOLDER,
                    childCount = state.deleteTargetChildCount,
                    onConfirm = { onAction(RecentsAction.ConfirmDelete(item)) },
                    onCancel = { onAction(RecentsAction.DismissActionDialog) },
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
                    onConfirm = { onAction(RecentsAction.OnConfirmLargeEditDownload) },
                    onCancel = { onAction(RecentsAction.OnDismissLargeEditDialog) },
                    kind = FoldioDialogKind.INFO,
                )
            }
        }
    }
}


@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RecentsItemActionsSheet(
    item: Item,
    isAvailableOffline: Boolean,
    isOffline: Boolean,
    isDownloaded: Boolean,
    onAction: (RecentsAction) -> Unit,
) {
    val kind: com.plcoding.foldio.core.designsystem.components.ItemActionsKind =
        if (item.type == FileType.FOLDER) {
            com.plcoding.foldio.core.designsystem.components.ItemActionsKind.Folder(
                name = item.name,
                // Recents rows don't compute child count; leave the subtitle
                // empty (same call as Home — follow-up will plumb the
                // relative-time UiText).
                subtitle = "",
            )
        } else {
            com.plcoding.foldio.core.designsystem.components.ItemActionsKind.File(
                name = item.name,
                subtitle = "",
                extension = item.name.substringAfterLast('.', "").ifBlank { null },
            )
        }
    com.plcoding.foldio.core.designsystem.components.FoldioItemActionsSheet(
        item = kind,
        onRename = { onAction(RecentsAction.OnItemRenameClick(item)) },
        onMove = { onAction(RecentsAction.OnItemMoveClick(item)) },
        onCopy = { onAction(RecentsAction.OnItemCopyClick(item)) },
        onDownload = { onAction(RecentsAction.OnItemDownloadClick(item)) },
        onAvailableOffline = { onAction(RecentsAction.OnItemAvailableOfflineClick(item)) },
        onRemoveOffline = { onAction(RecentsAction.OnItemRemoveOfflineClick(item)) },
        isAvailableOffline = isAvailableOffline,
        // #196 — Edit opens the file in Files (where download-gating lives).
        onEdit = { onAction(RecentsAction.OnItemEditClick(item)) },
        onDelete = { onAction(RecentsAction.OnItemDeleteClick(item)) },
        onShowVersions = { onAction(RecentsAction.OnItemShowVersionsClick(item)) },
        onDismiss = { onAction(RecentsAction.DismissItemActionsSheet) },
        isOffline = isOffline,
        isDownloaded = isDownloaded,
    )
}

/**
 * Top-bar chrome for the Recents screen. Public so screenshot previews of
 * the body-level states (Skeleton, Empty, Error) can render the same
 * scaffold chrome the live screen uses — per Figma Screen 5 the skeleton
 * sits below the `app-bar / browse`, not at y=0.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecentsTopBar() {
    val title = stringResource(Res.string.recents_title)
    CenterAlignedTopAppBar(
        title = {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                // AC-W7-010: explicit semantic for the screen title
                // so screen-reader users know which tab is active.
                modifier = Modifier.semantics { contentDescription = title },
            )
        },
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = MaterialTheme.colorScheme.surface,
            titleContentColor = MaterialTheme.colorScheme.onSurface,
        ),
    )
}

/**
 * Public state-body composable exposed for screenshot previews. Bypasses
 * Paging's first-frame `LoadState.Refresh = Loading` (which always renders
 * skeleton in goldens) by branching on the supplied [LazyPagingItems]
 * directly — the previews construct a synthetic `LazyPagingItems` via the
 * existing `previewLazyPagingItems` helper, allowing populated and other
 * states to render in the layoutlib screenshot pipeline.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecentsBody(
    state: RecentsState,
    items: LazyPagingItems<Item>,
    onAction: (RecentsAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    val refresh = items.loadState.refresh
    val isInitialLoading = refresh is LoadState.Loading && items.itemCount == 0
    val isInitialError = refresh is LoadState.Error && items.itemCount == 0
    val isEmptyAfterLoad = refresh is LoadState.NotLoading && items.itemCount == 0

    when {
        // AC-W7-016 — 6 × 72dp skeleton rows (Figma Screen 5). Replaces the
        // previous centered FoldioLoadingIndicator spinner.
        isInitialLoading -> RecentsSkeletonList(modifier = modifier)
        // AC-W7-020 / AC-W7-021 — full-screen error with retry. items.retry()
        // re-issues the page-1 GET /files/recents.
        isInitialError -> RecentsErrorState(
            onRetry = { items.retry() },
            modifier = modifier,
        )
        // AC-W7-018 / AC-W7-019 — Figma Screen 2 NoRecent empty state.
        isEmptyAfterLoad -> RecentsEmptyState(modifier = modifier)
        else -> RecentsPopulatedList(
            state = state,
            items = items,
            onAction = onAction,
            modifier = modifier,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RecentsPopulatedList(
    state: RecentsState,
    items: LazyPagingItems<Item>,
    onAction: (RecentsAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    val refresh = items.loadState.refresh
    FoldioPullToRefresh(
        // AC-W7-016c: the pull-indicator is the sole refresh affordance
        // when items already render. The skeleton branch above is gated
        // on itemCount == 0 so it cannot fire here.
        isRefreshing = refresh is LoadState.Loading && items.itemCount > 0,
        onRefresh = { onAction(RecentsAction.Refresh) },
        modifier = modifier,
    ) {
        RecentsLoadedBody(
            state = state,
            items = items,
            onItemClick = { onAction(RecentsAction.OnItemClick(it)) },
            onAction = onAction,
        )
    }
}

/**
 * Inner lazy-column body. Exposed for screenshot goldens — the populated
 * preview renders this directly with a synthetic [LazyPagingItems],
 * bypassing [FoldioPullToRefresh] which only paints in a real window.
 *
 * The [onItemClick] callback is hoisted (not derived from `onAction`) so
 * the preview surface can pass `{}` without dragging the full
 * `(RecentsAction) -> Unit` shape through; the live screen passes a
 * thin lambda that dispatches [RecentsAction.OnItemClick].
 *
 * [onAction] is the broader dispatcher for the per-row long-press / overflow
 * affordances (Issue #182). Screenshot previews default it to a no-op so
 * the goldens still render the static populated state.
 */
@Composable
fun RecentsLoadedBody(
    state: RecentsState,
    items: LazyPagingItems<Item>,
    onItemClick: (Item) -> Unit = {},
    onAction: (RecentsAction) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val refresh = items.loadState.refresh
    // AC-W7-022 — inline `inline-card · Kind=Error` banner when a refresh
    // fails on a list that already has items rendered. Dismiss is keyed
    // on the LoadState.Error instance so a subsequent successful refresh
    // (which moves refresh → NotLoading) naturally clears the dismissed
    // state; the next failure-after-dismiss re-shows the banner because
    // Paging emits a fresh Error instance per failure.
    val refreshError = refresh as? LoadState.Error
    val errorKey = refreshError
    var dismissedErrorKey by remember { mutableStateOf<LoadState.Error?>(null) }
    val showRefreshErrorBanner =
        refreshError != null && items.itemCount > 0 && dismissedErrorKey !== refreshError

    // Materialize + group ONCE per Paging snapshot (item-count or refresh-
    // state change) rather than on every recomposition. The groupBy() is
    // O(itemCount) and the LazyColumn body downstream re-evaluates this
    // composable on every scroll tick — without remember{}, deeper-paged
    // recents would re-walk the full snapshot constantly. Keys cover both
    // "more items arrived" (itemCount) and "list invalidated/refreshed"
    // (refresh state). Append-loading is excluded because the new page
    // bumps itemCount anyway.
    val groupedSections: Map<RecentSection, List<Item>> = remember(items.itemCount, refresh) {
        val materialized = (0 until items.itemCount).mapNotNull { items.peek(it) }
        materialized.groupBy { categorizeByTime(it.updatedAt) }
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("recents-list"),
        // contentPadding (not Modifier.padding) lets the last item scroll clear of the bottom bar.
        contentPadding = PaddingValues(bottom = ListBottomBarClearance),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // AC-W7-024 — offline `inline-card · Kind=Info` banner above the
        // first section header. Banner is connectivity-driven, NOT error-
        // driven (AC-W7-025): even if the last fetch failed, when online
        // the banner stays hidden.
        if (state.isOffline) {
            item(key = "offline_banner") {
                FoldioInlineCard(
                    text = stringResource(Res.string.recents_offline_banner),
                    kind = InlineCardKind.INFO,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                        .testTag("recents-offline-banner"),
                )
            }
        }

        // AC-W7-022 — refresh-failure inline banner. Renders above the
        // section list when the user has already-loaded items and Paging's
        // `refresh` lane emits LoadState.Error. Persists until either the
        // user dismisses it or a subsequent refresh succeeds (next Error
        // emission has a different identity, so the banner re-shows). The
        // full-screen error branch in `RecentsBody` covers the
        // itemCount == 0 case; this is the "previously loaded data must
        // stay visible" reliability contract (REL-001).
        if (showRefreshErrorBanner) {
            item(key = "refresh_error_banner") {
                FoldioInlineCard(
                    text = stringResource(Res.string.recents_refresh_error_banner),
                    kind = InlineCardKind.ERROR,
                    onDismiss = { dismissedErrorKey = errorKey },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                        .testTag("recents-refresh-error-banner"),
                )
            }
        }

        recentsSectionedItems(
            grouped = groupedSections,
            syncStatusByItemId = state.syncStatusByItemId,
            isOffline = state.isOffline,
            onItemClick = onItemClick,
            onAction = onAction,
        )

        // AC-W7-016a / AC-W7-016b — append spinner + end-of-list pinned at
        // the foot, same DS atom the file browser uses.
        appendFooter(items = items)
    }
}

/**
 * AC-W7-004 / AC-W7-005 / AC-W7-029 — partition the currently-loaded paged
 * items into stable sections and emit a [stickyHeader] per non-empty
 * section followed by its rows.
 *
 * Items are partitioned eagerly over what Paging has materialized (every
 * snapshot from `LazyPagingItems` is a fully-typed list, so the cost is
 * proportional to itemCount, not to the total catalogue). Sticky-header
 * keys are stable across snapshots ([RecentSection.name]) so list scroll
 * state is preserved as new pages arrive.
 *
 * Row keys are stable ([Item.id]); the section-key prefix avoids the rare
 * case where the same `id` could appear in two sections across page
 * boundaries (it can't on the server, but defensive against future API
 * shape changes).
 */
@OptIn(ExperimentalFoundationApi::class)
private fun LazyListScope.recentsSectionedItems(
    grouped: Map<RecentSection, List<Item>>,
    syncStatusByItemId: Map<String, ItemSyncStatus>,
    isOffline: Boolean,
    onItemClick: (Item) -> Unit,
    onAction: (RecentsAction) -> Unit,
) {
    RecentSection.entries.forEach { section ->
        val sectionItems = grouped[section] ?: return@forEach
        stickyHeader(key = "section_${section.name}") {
            SectionHeader(section = section)
        }
        items(
            count = sectionItems.size,
            key = { idx -> "${section.name}_${sectionItems[idx].id}" },
        ) { idx ->
            val item = sectionItems[idx]
            FileItemRow(
                icon = {
                    FileTypeIcon(
                        isFolder = item.type == FileType.FOLDER,
                        extension = item.name.substringAfterLast('.', ""),
                    )
                },
                name = item.name,
                metadata = formatRelativeTime(item.updatedAt),
                isFolder = item.type == FileType.FOLDER,
                // #277-B item 1: a precomputed AVAILABLE entry already covers
                // cached items, so isDownloaded is implied by precomputed != null;
                // the fallback only fires for offline + no-feed-entry items.
                syncStatus = resolveRowSyncStatus(
                    precomputed = syncStatusByItemId[item.id],
                    isOffline = isOffline,
                    isDownloaded = false,
                ),
                onClick = { onItemClick(item) },
                // Issue #182 — long-press / overflow open the per-row
                // actions sheet via the shared dispatcher. Tapping the
                // row still navigates (no change to AC-W7-007).
                onOverflowClick = { onAction(RecentsAction.OnItemOverflowClick(item)) },
                onLongPress = { onAction(RecentsAction.OnItemLongPress(item)) },
                // Pad rows to 16dp so they sit off the screen edge, in line
                // with the section headers / banners (which already carry it).
                modifier = Modifier
                    .testTag("recents-row-${item.id}")
                    .padding(horizontal = 16.dp),
            )
        }
    }
}

/**
 * AC-W7-016a / AC-W7-016b — pagination footer matching `FileBrowserScreen`.
 * Hidden while page 1 is still loading (the skeleton branch covers that),
 * and hidden while the list is empty (the empty-state branch covers it).
 */
private fun LazyListScope.appendFooter(items: LazyPagingItems<Item>) {
    val appendState = items.loadState.append
    val itemCount = items.itemCount
    val endOfPaginationReached = appendState.endOfPaginationReached
    val footerState: PaginationFooterState? = when {
        appendState is LoadState.Loading -> PaginationFooterState.LOADING
        appendState is LoadState.NotLoading && endOfPaginationReached && itemCount > 0 ->
            PaginationFooterState.END
        // Idle with more pages to load is left to Paging's prefetch — we
        // do NOT expose a manual "Load more" affordance for Recents.
        else -> null
    }
    if (footerState != null) {
        item(key = "recents_append_footer") {
            FoldioPaginationFooter(
                state = footerState,
                totalItemCount = itemCount,
            )
        }
    }
}

@Composable
private fun SectionHeader(section: RecentSection) {
    val label = when (section) {
        RecentSection.TODAY -> stringResource(Res.string.recents_section_today)
        RecentSection.YESTERDAY -> stringResource(Res.string.recents_section_yesterday)
        RecentSection.THIS_WEEK -> stringResource(Res.string.recents_section_this_week)
        RecentSection.EARLIER -> stringResource(Res.string.recents_section_earlier)
    }
    Text(
        text = label,
        style = MaterialTheme.typography.labelMedium.copy(
            fontWeight = FontWeight.Medium,
            letterSpacing = 0.48.sp,
        ),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface)
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .testTag("recents-section-${section.name}"),
    )
}

/**
 * AC-W7-016 — 6-row skeleton placeholder matching Figma Screen 5
 * (`skeleton · Kind=ListRow`). 72dp rows with shimmer. Width fractions
 * vary so the block reads as a natural placeholder list rather than
 * six identical bars. Public so screenshot previews can render the
 * skeleton state directly.
 */
@Composable
fun RecentsSkeletonList(modifier: Modifier = Modifier) {
    val widthFractions = listOf(
        0.60f to 0.35f,
        0.85f to 0.45f,
        0.45f to 0.30f,
        0.70f to 0.40f,
        0.55f to 0.32f,
        0.65f to 0.38f,
    )
    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("recents-skeleton-list"),
        verticalArrangement = Arrangement.spacedBy(4.dp),
        contentPadding = PaddingValues(vertical = 4.dp),
    ) {
        items(
            count = widthFractions.size,
            key = { idx -> "recents_skeleton_$idx" },
        ) { idx ->
            val (title, subtitle) = widthFractions[idx]
            FoldioSkeletonRow(
                titleWidthFraction = title,
                subtitleWidthFraction = subtitle,
            )
        }
    }
}

/**
 * AC-W7-018 / AC-W7-019 — Figma Screen 2 NoRecent empty state.
 */
@Composable
fun RecentsEmptyState(modifier: Modifier = Modifier) {
    FoldioEmptyState(
        message = stringResource(Res.string.recents_empty_message),
        icon = Icons.Default.Schedule,
        modifier = modifier.testTag("recents-empty-state"),
    )
}

/**
 * AC-W7-020 / AC-W7-021 — full-screen retriable error. Used only when the
 * initial page fails with zero cached items; refresh failures with content
 * already on screen are surfaced via Paging's append-error pipeline (the
 * pinned list stays visible per AC-W7-022 / REL-001).
 */
@Composable
fun RecentsErrorState(
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    FoldioErrorState(
        message = stringResource(Res.string.recents_error_message),
        subtitle = stringResource(Res.string.recents_error_subtitle),
        icon = Icons.Default.CloudOff,
        onRetry = onRetry,
        modifier = modifier.testTag("recents-error-state"),
    )
}
