package com.plcoding.foldio.filemanagement.presentation.browser

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.backhandler.BackHandler
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.paging.PagingData
import androidx.paging.compose.collectAsLazyPagingItems
import com.plcoding.foldio.core.designsystem.components.BreadcrumbItem
import com.plcoding.foldio.core.designsystem.components.FolderEntry
import com.plcoding.foldio.core.designsystem.components.FolderTreeHeader
import com.plcoding.foldio.core.designsystem.components.FolderTreeState
import com.plcoding.foldio.core.designsystem.components.FoldioFolderTreeDrawer
import com.plcoding.foldio.core.designsystem.util.DeviceConfiguration
import com.plcoding.foldio.core.designsystem.util.currentDeviceConfiguration
import com.plcoding.foldio.filemanagement.domain.Item
import kotlinx.coroutines.flow.Flow

/**
 * UPG-011 E-flow-3 — adaptive container for the File Browser.
 *
 * Branches on [currentDeviceConfiguration]:
 *  - `TABLET_PORTRAIT` / `TABLET_LANDSCAPE` / `DESKTOP` → two-pane layout
 *    with a persistent [FoldioFolderTreeDrawer] rail (280dp) at start and the
 *    [FileBrowserScreen] content pane filling the remainder.
 *  - `MOBILE_PORTRAIT` / `MOBILE_LANDSCAPE` → single-pane layout, unchanged
 *    from the pre-UPG-011 baseline. Phone-landscape gets no persistent rail
 *    (GAP-011-002 RESOLVED — single-pane consistent with Figma state 9).
 *
 * The container does NOT wrap [FileBrowserScreen] in a second scaffold or
 * add chrome of its own. The screen retains its own scaffold, top bar, FAB,
 * and selection-mode chrome. The rail and the screen sit side-by-side inside
 * a [Row]; the top-app-bar lives inside the screen's scaffold, so it spans
 * only the content pane — which matches the existing single-pane baseline.
 * Selection-mode chrome (Close / count / Delete) appears in that scaffold's
 * top bar; per UPG-011-023 the rail remains visible on the start edge of the
 * screen while selection mode is active.
 *
 * UPG-011-031 — drag-chip overlay placement
 * -----------------------------------------
 * The chip's pointer offset is in window-root coordinates (via
 * `positionInRoot()` inside each row's `onGloballyPositioned`). Rendering
 * the chip inside the content pane's Box would offset it by the rail's
 * 292dp leading width — the chip would float significantly to the right
 * of the finger on tablet. So the chip is rendered at this container's
 * OUTER Box (above both panes for two-pane, above the screen for
 * single-pane), and the same coordinate space the rows write into is the
 * one the chip reads from. The screen propagates pointer offsets up via
 * `onChipOffsetChange` and skips its own inline overlay when that
 * callback is supplied.
 *
 * Rule 1 (Upgrade) — additive only. Existing call sites of
 * [FileBrowserScreen] continue to work unchanged because
 * `onChipOffsetChange` defaults to null on the screen signature.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun FileBrowserAdaptiveContainer(
    state: FileBrowserState,
    pagedItems: Flow<PagingData<Item>>,
    refreshSignal: Flow<Unit>,
    onAction: (FileBrowserAction) -> Unit,
    modifier: Modifier = Modifier,
    snackbarHostState: SnackbarHostState? = null,
) {
    val config = currentDeviceConfiguration()
    val useTwoPane = when (config) {
        DeviceConfiguration.TABLET_PORTRAIT,
        DeviceConfiguration.TABLET_LANDSCAPE,
        DeviceConfiguration.DESKTOP -> true
        DeviceConfiguration.MOBILE_PORTRAIT,
        DeviceConfiguration.MOBILE_LANDSCAPE -> false
    }

    // UPG-016 Pattern A — propagate two-pane mode to the ViewModel so the
    // content pane's paging stream filters out folders when the rail is
    // showing them. Fires on first composition AND every window-class
    // change (rotation, multi-window split). The VM dedupes via its
    // `MutableStateFlow` + the `distinctUntilChanged` on the combine.
    LaunchedEffect(useTwoPane) {
        onAction(FileBrowserAction.OnTwoPaneChange(useTwoPane))
    }

    // UPG-016 C1 — only the mobile single-pane content-pane breadcrumb is
    // expandable. Tablet two-pane mode hides the content-pane breadcrumb
    // entirely (`hideBreadcrumb = true`) and the rail breadcrumb stays
    // non-expandable per Figma.
    val breadcrumbExpandable = !useTwoPane

    // UPG-011 BUG FIX: hardware/OS back must walk the folder stack first
    // (and clear selection mode if active) BEFORE the nav graph pops the
    // screen. Same precedence as the top-bar back arrow:
    //  1. Selection mode active → ExitSelectionMode
    //  2. Drilled into a subfolder → NavigateUp (pops folder stack + rail)
    //  3. At root with no selection → BackHandler disabled, system pops
    //     the nav stack normally.
    val backHandlerEnabled = state.isSelectionMode ||
        state.folderStack.isNotEmpty() ||
        state.currentFolder != null
    BackHandler(enabled = backHandlerEnabled) {
        when {
            state.isSelectionMode -> onAction(FileBrowserAction.ExitSelectionMode)
            else -> onAction(FileBrowserAction.NavigateUp)
        }
    }

    // UPG-011-031: chip offset hoisted to this composable so the overlay
    // renders at the container root — same coordinate space the rows
    // record their bounds into. Per-frame mutations stay screen-local and
    // never round-trip through the ViewModel.
    var dragChipOffset by remember { mutableStateOf(Offset.Zero) }
    // Separate LazyPagingItems snapshot for the chip's filename lookup.
    // The VM's pagedItems flow is `.cachedIn(viewModelScope)` so the
    // underlying paging machinery is shared; the second collector here
    // is a cheap independent state holder over the same cache. Used only
    // by the DragOverlay to look up the dragged item's name when the
    // drag is in flight.
    val itemsForOverlay = pagedItems.collectAsLazyPagingItems()

    Box(modifier = modifier.fillMaxSize()) {
        if (useTwoPane) {
            // UPG-011 (rail/content same-source): the rail's folder list is
            // observed reactively from Room via the VM's observeRailFolders
            // flow — no prime needed here. The flow is always-on but cheap
            // (Room observation only; no network round-trip). Phones never
            // render the rail, but they pay the same near-zero subscription
            // cost regardless.
            TwoPaneLayout(
                state = state,
                pagedItems = pagedItems,
                refreshSignal = refreshSignal,
                onAction = onAction,
                snackbarHostState = snackbarHostState,
                onChipOffsetChange = { dragChipOffset = it },
            )
        } else {
            // RR-01 portrait baseline preservation + GAP-011-002 (no rail
            // in MOBILE_LANDSCAPE). Pass `onChipOffsetChange` so the screen
            // hoists the chip up to this container's root Box — keeps the
            // overlay placement consistent across configurations and
            // avoids drift if the screen's scaffold ever introduces
            // padding that would otherwise offset an inline overlay.
            FileBrowserScreen(
                state = state,
                pagedItems = pagedItems,
                refreshSignal = refreshSignal,
                onAction = onAction,
                snackbarHostState = snackbarHostState,
                onChipOffsetChange = { dragChipOffset = it },
                breadcrumbExpandable = breadcrumbExpandable,
            )
        }

        // UPG-010-020 / 035 + UPG-011-031: floating drag chip rendered at
        // the container's root Box so its coordinate space matches the
        // window-root pointer offsets the rows publish. The chip tracks
        // the finger across both panes in two-pane mode.
        DragOverlay(
            dragState = state.dragState,
            chipOffset = dragChipOffset,
            items = itemsForOverlay,
        )
    }
}

@Composable
private fun TwoPaneLayout(
    state: FileBrowserState,
    pagedItems: Flow<PagingData<Item>>,
    refreshSignal: Flow<Unit>,
    onAction: (FileBrowserAction) -> Unit,
    snackbarHostState: SnackbarHostState?,
    onChipOffsetChange: (Offset) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        // UPG-011-007: fixed 280dp width, full content-area height, always
        // visible. Surrounded by 8dp leading + 4dp trailing padding so the
        // 1dp outlineVariant divider feels distinct from the content pane
        // edge.
        Box(
            modifier = Modifier
                .width(RailPanelOuterWidth)
                .fillMaxHeight()
                .padding(start = 8.dp, top = 8.dp, bottom = 8.dp, end = 4.dp)
                .testTag("file-browser-rail"),
        ) {
            FileBrowserRailPane(
                state = state,
                onAction = onAction,
            )
        }
        // UPG-011-009: 1dp outlineVariant vertical divider between rail and
        // content. Drawn as a thin Box rather than `VerticalDivider` so the
        // divider follows the full container height — the content pane's
        // scaffold top bar starts ~64dp inset, but the divider needs to
        // reach the very top of the canvas.
        Box(
            modifier = Modifier
                .width(1.dp)
                .fillMaxHeight()
                .background(MaterialTheme.colorScheme.outlineVariant),
        )
        // Content pane — keeps its own FoldioScaffold + top bar + FAB.
        // weight(1f) so it fills the remainder after the rail's 280dp.
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .weight(1f)
                .testTag("file-browser-content-pane"),
        ) {
            FileBrowserScreen(
                state = state,
                pagedItems = pagedItems,
                refreshSignal = refreshSignal,
                onAction = onAction,
                snackbarHostState = snackbarHostState,
                onChipOffsetChange = onChipOffsetChange,
                // UPG-011 follow-up: rail header already shows the breadcrumb
                // in two-pane mode — hiding it in the content pane avoids
                // double-breadcrumb chrome.
                hideBreadcrumb = true,
            )
        }
    }
}

/**
 * UPG-011-010/011/012/013/014 — the rail's mapped state.
 *
 * Reads `state.railCurrentFolder` / `state.railFolderStack` / `state.railEntries`
 * / `state.railIsLoading` / `state.currentFolder` to build the
 * [FolderTreeHeader] + [FolderTreeState] inputs for [FoldioFolderTreeDrawer],
 * then dispatches the three new rail actions on user interaction.
 *
 * UPG-011-012: the row that matches `state.currentFolder?.id` renders with
 * `isSelected = true` — the rail's selected-highlight reflects the folder
 * currently scoping the CONTENT PANE.
 */
@Composable
private fun FileBrowserRailPane(
    state: FileBrowserState,
    onAction: (FileBrowserAction) -> Unit,
) {
    // Rail anchor = CURRENT folder; rail entries are current's children. The
    // header breadcrumb is the full path Root → ancestors → current so the
    // user always sees where they are. Tapping a row drills INTO that
    // folder (it becomes the new current; rail re-anchors).
    val header: FolderTreeHeader = if (state.folderStack.isEmpty() && state.currentFolder == null) {
        FolderTreeHeader.Root
    } else {
        val crumbs = buildList {
            add(BreadcrumbItem(id = null, name = "Folders"))
            state.folderStack.forEach { folder ->
                add(BreadcrumbItem(id = folder.id, name = folder.name))
            }
            state.currentFolder?.let { current ->
                add(BreadcrumbItem(id = current.id, name = current.name))
            }
        }
        FolderTreeHeader.Nested(crumbs = crumbs)
    }

    val treeState: FolderTreeState = when {
        state.railIsLoading && state.railEntries.isEmpty() -> FolderTreeState.Loading
        state.railEntries.isEmpty() -> FolderTreeState.Empty
        else -> FolderTreeState.Loaded(
            entries = state.railEntries.map { item ->
                FolderEntry(
                    id = item.id,
                    name = item.name,
                    // No row is "selected" — the current folder is conveyed via
                    // the header breadcrumb (last crumb). Rail entries are
                    // exclusively children-to-drill-into.
                    isSelected = false,
                )
            },
        )
    }

    FoldioFolderTreeDrawer(
        header = header,
        state = treeState,
        onFolderClick = { folderId ->
            val tappedFolder = state.railEntries.firstOrNull { it.id == folderId }
                ?: return@FoldioFolderTreeDrawer
            onAction(FileBrowserAction.RailNavigateInto(tappedFolder))
        },
        onCreateFolder = { onAction(FileBrowserAction.RailCreateFolder) },
        onBreadcrumbCrumbClick = { idx ->
            // Crumb 0 = "Folders" / root; crumb i (1..folderStack.size) =
            // folderStack[i-1]; final crumb = currentFolder (no-op via
            // out-of-range guard in railNavigateUp).
            onAction(FileBrowserAction.RailNavigateUp(crumbIndex = idx))
        },
        modifier = Modifier.fillMaxSize(),
    )
}

// 280dp panel (per UPG-011-007 / ds-folder-tree spec) + 12dp outer breathing
// space the container Box adds via `padding(start = 8, end = 4)` (= 12dp total
// horizontal). The panel itself remains 280dp wide; this constant sizes the
// outer Box.
private val RailPanelOuterWidth = 292.dp
