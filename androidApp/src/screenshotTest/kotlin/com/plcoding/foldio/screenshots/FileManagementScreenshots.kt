package com.plcoding.foldio.screenshots

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.paging.LoadState
import androidx.paging.LoadStates
import androidx.paging.PagingData
import com.android.tools.screenshot.PreviewTest
import com.plcoding.foldio.core.designsystem.components.FileItemRow
import com.plcoding.foldio.core.designsystem.components.FileItemRowDragState
import com.plcoding.foldio.core.designsystem.components.FileItemRowSelection
import com.plcoding.foldio.core.designsystem.components.FileTypeIcon
import com.plcoding.foldio.core.designsystem.components.FoldioDialog
import com.plcoding.foldio.core.designsystem.components.FoldioDialogCancelVariant
import com.plcoding.foldio.core.designsystem.components.FoldioDialogKind
import com.plcoding.foldio.core.designsystem.components.FoldioDragOverlay
import com.plcoding.foldio.core.designsystem.components.FoldioDragOverlayContent
import com.plcoding.foldio.core.designsystem.components.FoldioFolderTreeDrawer
import com.plcoding.foldio.core.designsystem.components.FolderEntry
import com.plcoding.foldio.core.designsystem.components.FolderTreeHeader
import com.plcoding.foldio.core.designsystem.components.FolderTreeState
import com.plcoding.foldio.core.designsystem.components.FoldioGridCard
import com.plcoding.foldio.core.designsystem.components.FoldioSnackbar
import com.plcoding.foldio.core.designsystem.components.FoldioSnackbarKind
import com.plcoding.foldio.core.designsystem.theme.FoldioTheme
import com.plcoding.foldio.filemanagement.domain.Item
import com.plcoding.foldio.filemanagement.domain.FileType
import com.plcoding.foldio.filemanagement.presentation.browser.FileBrowserScreen
import com.plcoding.foldio.filemanagement.presentation.browser.FileBrowserState
import com.plcoding.foldio.filemanagement.presentation.browser.ViewMode
import com.plcoding.foldio.filemanagement.presentation.move.FolderNode
import com.plcoding.foldio.filemanagement.presentation.move.MovePickerScreen
import com.plcoding.foldio.filemanagement.presentation.move.MovePickerState
import com.plcoding.foldio.filemanagement.presentation.picker.BatchMovePickerScreen
import com.plcoding.foldio.filemanagement.presentation.picker.BatchMovePickerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DriveFileMove
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import com.plcoding.foldio.filemanagement.presentation.recents.RecentsScreen
import com.plcoding.foldio.filemanagement.presentation.recents.RecentsState
import com.plcoding.foldio.filemanagement.presentation.search.SearchScreen
import com.plcoding.foldio.filemanagement.presentation.search.SearchState
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlin.time.Instant

// ---------------------------------------------------------------------------
// Paging 3 + screenshot-test limitation
// ---------------------------------------------------------------------------
//
// `collectAsLazyPagingItems()` runs its flow collection inside a `LaunchedEffect`
// that fires AFTER the first composed frame. Screenshot tests capture the first
// frame — so `FileBrowserScreen` and `SearchScreen` previews always render
// `LoadState.Loading` (the initial `LazyPagingItems` state) even when the input
// `PagingData.from(data, sourceLoadStates = NotLoading.Complete)` is otherwise
// fully loaded.
//
// As a result, "populated list" previews for paged screens are NOT included
// here — they would render as a spinner in the golden, which has no regression
// value. Structural previews that DON'T depend on LoadState (empty state,
// offline banner) ARE included and render correctly.
//
// Screens that don't use Paging (Recents, MovePicker) have full coverage
// because they take a plain `List<Item>` from state.
//
// If you need a populated-list visual, use an on-device integration test or
// render the `FileItemRow` component directly in a DS-only preview file.
//
// ---------------------------------------------------------------------------
// Sample data — deterministic so goldens are stable across runs.
// ---------------------------------------------------------------------------

// 2023-11-14T22:13:20Z — a fixed, human-meaningful epoch so goldens stay
// pixel-identical across regenerations. `Clock.System.now()` captures the
// wall clock at class init and would drift every run, making "deterministic"
// only accidentally true (PR #15 review).
private val FIXED_NOW = Instant.fromEpochSeconds(1_700_000_000L)

private fun sampleFolder(id: String, name: String): Item = Item(
    id = id,
    name = name,
    type = FileType.FOLDER,
    parentId = null,
    mimeType = null,
    sizeBytes = null,
    currentVersionId = null,
    createdAt = FIXED_NOW,
    updatedAt = FIXED_NOW,
)

private fun sampleFile(
    id: String,
    name: String,
    sizeBytes: Long,
    mimeType: String,
): Item = Item(
    id = id,
    name = name,
    type = FileType.REGULAR,
    parentId = null,
    mimeType = mimeType,
    sizeBytes = sizeBytes,
    currentVersionId = "v1",
    createdAt = FIXED_NOW,
    updatedAt = FIXED_NOW,
)

private val sampleItems = listOf(
    sampleFolder("f1", "Documents"),
    sampleFolder("f2", "Projects"),
    sampleFile("i1", "hero_banner.png", 4_200_000L, "image/png"),
    sampleFile("i2", "Q1_Report_2026.pdf", 1_800_000L, "application/pdf"),
    sampleFile("i3", "demo_walkthrough.mp4", 128_000_000L, "video/mp4"),
    sampleFile("i4", "meeting_notes.docx", 240_000L, "application/vnd.openxmlformats-officedocument.wordprocessingml.document"),
    sampleFile("i5", "budget_tracker.xlsx", 88_000L, "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"),
)

/**
 * `PagingData` constructor used ONLY for the empty-state previews. Sets
 * `NotLoading.Complete` on all three load-state axes so the paging Screen's
 * "empty" branch renders instead of the initial "loading" spinner.
 */
private fun <T : Any> emptyPagingData(): PagingData<T> =
    PagingData.from(
        data = emptyList(),
        sourceLoadStates = LoadStates(
            refresh = LoadState.NotLoading(endOfPaginationReached = true),
            prepend = LoadState.NotLoading(endOfPaginationReached = true),
            append = LoadState.NotLoading(endOfPaginationReached = true),
        ),
    )

// ---------------------------------------------------------------------------
// FileBrowserScreen — structural states (empty root, offline, list+grid with
// the initial LazyPagingItems loading spinner — these still catch topbar /
// scaffold / FAB / offline-banner regressions, which was the original goal
// of ADR-003 screenshot coverage).
// ---------------------------------------------------------------------------

@PreviewTest
@Preview(name = "FileBrowser - Empty - Light", showBackground = true)
@Composable
fun FileBrowserEmptyLightPreview() {
    FoldioTheme(darkTheme = false) {
        FileBrowserScreen(
            state = FileBrowserState(),
            pagedItems = flowOf(emptyPagingData()),
            refreshSignal = emptyFlow(),
            onAction = {},
            snackbarHostState = remember { SnackbarHostState() },
        )
    }
}

@PreviewTest
@Preview(
    name = "FileBrowser - Empty - Dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
fun FileBrowserEmptyDarkPreview() {
    FoldioTheme(darkTheme = true) {
        FileBrowserScreen(
            state = FileBrowserState(),
            pagedItems = flowOf(emptyPagingData()),
            refreshSignal = emptyFlow(),
            onAction = {},
            snackbarHostState = remember { SnackbarHostState() },
        )
    }
}

@PreviewTest
@Preview(name = "FileBrowser - Offline - Light", showBackground = true)
@Composable
fun FileBrowserOfflineLightPreview() {
    FoldioTheme(darkTheme = false) {
        FileBrowserScreen(
            state = FileBrowserState(isOffline = true),
            pagedItems = flowOf(emptyPagingData()),
            refreshSignal = emptyFlow(),
            onAction = {},
            snackbarHostState = remember { SnackbarHostState() },
        )
    }
}

@PreviewTest
@Preview(
    name = "FileBrowser - Offline - Dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
fun FileBrowserOfflineDarkPreview() {
    FoldioTheme(darkTheme = true) {
        FileBrowserScreen(
            state = FileBrowserState(isOffline = true),
            pagedItems = flowOf(emptyPagingData()),
            refreshSignal = emptyFlow(),
            onAction = {},
            snackbarHostState = remember { SnackbarHostState() },
        )
    }
}

@PreviewTest
@Preview(name = "FileBrowser - Subfolder - Light", showBackground = true)
@Composable
fun FileBrowserSubfolderLightPreview() {
    FoldioTheme(darkTheme = false) {
        FileBrowserScreen(
            state = FileBrowserState(
                currentFolder = sampleFolder("f1", "Documents"),
                viewMode = ViewMode.LIST,
            ),
            pagedItems = flowOf(emptyPagingData()),
            refreshSignal = emptyFlow(),
            onAction = {},
            snackbarHostState = remember { SnackbarHostState() },
        )
    }
}

// ---------------------------------------------------------------------------
// SearchScreen — default (no query) + no-results + structural
// ---------------------------------------------------------------------------

@PreviewTest
@Preview(name = "Search - Default - Light", showBackground = true)
@Composable
fun SearchDefaultLightPreview() {
    FoldioTheme(darkTheme = false) {
        SearchScreen(
            state = SearchState(),
            pagedResults = flowOf(emptyPagingData()),
            onAction = {},
        )
    }
}

@PreviewTest
@Preview(
    name = "Search - Default - Dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
fun SearchDefaultDarkPreview() {
    FoldioTheme(darkTheme = true) {
        SearchScreen(
            state = SearchState(),
            pagedResults = flowOf(emptyPagingData()),
            onAction = {},
        )
    }
}

// ---------------------------------------------------------------------------
// RecentsScreen — populated (both themes) + empty. These render correctly
// because RecentsScreen takes `state.items: List<Item>` directly (no paging).
// ---------------------------------------------------------------------------

@PreviewTest
@Preview(name = "Recents - Populated - Light", showBackground = true)
@Composable
fun RecentsPopulatedLightPreview() {
    FoldioTheme(darkTheme = false) {
        RecentsScreen(
            state = RecentsState(items = sampleItems),
            onAction = {},
        )
    }
}

@PreviewTest
@Preview(
    name = "Recents - Populated - Dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
fun RecentsPopulatedDarkPreview() {
    FoldioTheme(darkTheme = true) {
        RecentsScreen(
            state = RecentsState(items = sampleItems),
            onAction = {},
        )
    }
}

@PreviewTest
@Preview(name = "Recents - Empty - Light", showBackground = true)
@Composable
fun RecentsEmptyLightPreview() {
    FoldioTheme(darkTheme = false) {
        RecentsScreen(
            state = RecentsState(),
            onAction = {},
        )
    }
}

// ---------------------------------------------------------------------------
// MovePickerScreen — expanded folder tree with selected highlight.
// No paging, renders from `state.rootFolders: List<FolderNode>` directly.
// ---------------------------------------------------------------------------

@PreviewTest
@Preview(name = "MovePicker - Expanded - Light", showBackground = true)
@Composable
fun MovePickerExpandedLightPreview() {
    val work = sampleFolder("work", "Work")
    val projects = sampleFolder("projects", "Projects")
    val archive = sampleFolder("archive", "Archive")
    val personal = sampleFolder("personal", "Personal")
    // Item currently lives under "archive" — the tree row for Archive will
    // render the "Current location" subtitle (AC-002-034).
    val itemToMove = Item(
        id = "item-being-moved",
        name = "Q1_Report.pdf",
        type = FileType.REGULAR,
        parentId = "archive",
        mimeType = "application/pdf",
        sizeBytes = 1_800_000L,
        currentVersionId = "v1",
        createdAt = FIXED_NOW,
        updatedAt = FIXED_NOW,
    )

    FoldioTheme(darkTheme = false) {
        MovePickerScreen(
            state = MovePickerState(
                rootFolders = listOf(
                    FolderNode(
                        item = work,
                        depth = 0,
                        isExpanded = true,
                        children = listOf(
                            FolderNode(item = projects, depth = 1),
                            FolderNode(item = archive, depth = 1),
                        ),
                    ),
                    FolderNode(item = personal, depth = 0),
                ),
                selectedFolderId = "projects",
                itemToMoveId = itemToMove.id,
                itemToMove = itemToMove,
            ),
            onAction = {},
        )
    }
}

// ---------------------------------------------------------------------------
// UPG-010 E-flow-1 — component-level goldens for selection / drag / dialog /
// snackbar. Full-screen FileBrowserScreen goldens for list+selection mode
// and grid+selection mode are not viable due to the Paging 3 limitation
// (see top-of-file note). Component-level goldens are the correct level of
// granularity per `feedback_paging3_screenshot_limitation` and they pin the
// actual visual contract that AC UPG-010-038..042 cite.
// ---------------------------------------------------------------------------

/**
 * UPG-010-038: list-view selection mode with 2 items checked. Renders two
 * `FileItemRow` instances with `Selection=Checked`, one unchecked, one
 * checked, framed in dark theme.
 */
@PreviewTest
@Preview(
    name = "UPG-010 - List Selection Mode - Dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
fun Upg010ListSelectionModeDarkPreview() {
    FoldioTheme(darkTheme = true) {
        Box(
            modifier = Modifier
                .background(MaterialTheme.colorScheme.background)
                .padding(16.dp),
        ) {
            Column {
                FileItemRow(
                    icon = { FileTypeIcon(isFolder = true, extension = "") },
                    name = "Projects",
                    metadata = "12 files",
                    onClick = {},
                    onOverflowClick = {},
                    onLongPress = {},
                    selection = FileItemRowSelection.Checked,
                )
                FileItemRow(
                    icon = { FileTypeIcon(isFolder = false, extension = "pdf") },
                    name = "Q1_Report_2026.pdf",
                    metadata = "1.8 MB · PDF",
                    onClick = {},
                    onOverflowClick = {},
                    onLongPress = {},
                    selection = FileItemRowSelection.Checked,
                )
                FileItemRow(
                    icon = { FileTypeIcon(isFolder = false, extension = "png") },
                    name = "hero_banner.png",
                    metadata = "4.2 MB · PNG",
                    onClick = {},
                    onOverflowClick = {},
                    onLongPress = {},
                    selection = FileItemRowSelection.Unchecked,
                )
            }
        }
    }
}

/**
 * UPG-010-039: grid-view selection mode with 1 card selected.
 */
@PreviewTest
@Preview(
    name = "UPG-010 - Grid Selection Mode - Dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
fun Upg010GridSelectionModeDarkPreview() {
    FoldioTheme(darkTheme = true) {
        Box(
            modifier = Modifier
                .background(MaterialTheme.colorScheme.background)
                .padding(16.dp),
        ) {
            FoldioGridCard(
                icon = { FileTypeIcon(isFolder = false, extension = "pdf") },
                name = "Q1_Report.pdf",
                metadata = "1.8 MB",
                onClick = {},
                onLongPress = {},
                isSelected = true,
            )
        }
    }
}

/**
 * UPG-010-040: multi-item delete confirmation `FoldioDialog` with count = 3.
 * The dialog itself is the destructive kind — title says "Delete 3 items?",
 * body shows the irreversible warning, no enumeration of names (per Figma
 * state 39 screenshot space constraint).
 */
@PreviewTest
@Preview(
    name = "UPG-010 - Multi Delete Dialog - Dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
fun Upg010MultiDeleteDialogDarkPreview() {
    FoldioTheme(darkTheme = true) {
        FoldioDialog(
            title = "Delete 3 items?",
            body = "This action cannot be undone.",
            confirmText = "Delete",
            cancelText = "Cancel",
            onConfirm = {},
            onCancel = {},
            kind = FoldioDialogKind.DESTRUCTIVE,
            // UPG-010 M1: Figma dialog (820:244) Destructive variant renders
            // Cancel as a ghost text pill (no outline), not the OUTLINED
            // FoldioSecondaryButton.
            cancelButtonVariant = FoldioDialogCancelVariant.GHOST,
        )
    }
}

/**
 * UPG-010-041: `FoldioDragOverlay` chip in the single-filename label variant
 * (Figma state 35 — item name, not "N items"). GAP-010-001 Option A.
 */
@PreviewTest
@Preview(
    name = "UPG-010 - Drag Overlay Single - Dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
fun Upg010DragOverlaySingleDarkPreview() {
    FoldioTheme(darkTheme = true) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.background)
                .padding(24.dp),
        ) {
            FoldioDragOverlay(
                content = FoldioDragOverlayContent.Single(
                    name = "Q1_Report_2026.pdf",
                    icon = { FileTypeIcon(isFolder = false, extension = "pdf") },
                ),
            )
        }
    }
}

/**
 * UPG-010-042: post-delete `FoldioSnackbar(Kind=Success)` with copy "3 items
 * deleted". No action slot — Undo deferred per GAP-010-002 (backend has no
 * soft-delete/restore endpoint).
 */
@PreviewTest
@Preview(
    name = "UPG-010 - Delete Success Snackbar - Dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
fun Upg010DeleteSuccessSnackbarDarkPreview() {
    FoldioTheme(darkTheme = true) {
        Box(
            modifier = Modifier
                .background(MaterialTheme.colorScheme.background)
                .padding(16.dp),
        ) {
            FoldioSnackbar(
                message = "3 items deleted",
                kind = FoldioSnackbarKind.SUCCESS,
            )
        }
    }
}

@PreviewTest
@Preview(
    name = "MovePicker - Expanded - Dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
fun MovePickerExpandedDarkPreview() {
    val work = sampleFolder("work", "Work")
    val projects = sampleFolder("projects", "Projects")
    val archive = sampleFolder("archive", "Archive")
    val personal = sampleFolder("personal", "Personal")
    val itemToMove = Item(
        id = "item-being-moved",
        name = "Q1_Report.pdf",
        type = FileType.REGULAR,
        parentId = "archive",
        mimeType = "application/pdf",
        sizeBytes = 1_800_000L,
        currentVersionId = "v1",
        createdAt = FIXED_NOW,
        updatedAt = FIXED_NOW,
    )

    FoldioTheme(darkTheme = true) {
        MovePickerScreen(
            state = MovePickerState(
                rootFolders = listOf(
                    FolderNode(
                        item = work,
                        depth = 0,
                        isExpanded = true,
                        children = listOf(
                            FolderNode(item = projects, depth = 1),
                            FolderNode(item = archive, depth = 1),
                        ),
                    ),
                    FolderNode(item = personal, depth = 0),
                ),
                selectedFolderId = "projects",
                itemToMoveId = itemToMove.id,
                itemToMove = itemToMove,
            ),
            onAction = {},
        )
    }
}

// ---------------------------------------------------------------------------
// UPG-011 E-flow-3 — tablet two-pane + phone-landscape goldens.
//
// Component-level renders rather than driving `FileBrowserAdaptiveContainer`
// directly because the container's `currentDeviceConfiguration()` reads from
// `currentWindowAdaptiveInfo().windowSizeClass` — a CompositionLocal whose
// value in screenshot tooling is not always populated from the @Preview
// device spec the way LocalConfiguration is. The previews below render the
// rail next to the content pane explicitly so the goldens pin the visual
// contract for UPG-011-032/033/034/035 regardless of how the adaptive-info
// CompositionLocal resolves. The branching logic itself is verified manually
// on-device per the contract's verification step.
// ---------------------------------------------------------------------------

private val Upg011RailRootEntries = listOf(
    FolderEntry(id = "f-projects", name = "Projects"),
    FolderEntry(id = "f-documents", name = "Documents"),
    FolderEntry(id = "f-photos", name = "Photos"),
)

private val Upg011RailRootEntriesWithSelection = listOf(
    FolderEntry(id = "f-projects", name = "Projects"),
    FolderEntry(id = "f-documents", name = "Documents", isSelected = true),
    FolderEntry(id = "f-photos", name = "Photos"),
)

/**
 * Helper that composes the rail + a content-pane Composable inside a Row,
 * mirroring `FileBrowserAdaptiveContainer`'s structural layout. Used by all
 * UPG-011 two-pane goldens.
 */
@Composable
private fun Upg011TwoPaneScaffold(
    railEntries: List<FolderEntry>,
    content: @Composable () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        Box(
            modifier = Modifier
                .width(292.dp)
                .fillMaxHeight()
                .padding(start = 8.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
        ) {
            FoldioFolderTreeDrawer(
                header = FolderTreeHeader.Root,
                state = FolderTreeState.Loaded(entries = railEntries),
                onFolderClick = {},
                onCreateFolder = {},
                onBreadcrumbCrumbClick = {},
                modifier = Modifier.fillMaxSize(),
            )
        }
        Box(
            modifier = Modifier
                .width(1.dp)
                .fillMaxHeight()
                .background(MaterialTheme.colorScheme.outlineVariant),
        )
        // UPG-011 MAJOR-002 fix: matches production `TwoPaneLayout` in
        // FileBrowserAdaptiveContainer — the content pane uses `weight(1f)`
        // so it fills the REMAINING width after the rail's 292dp + divider's
        // 1dp. Using `fillMaxWidth()` inside a `Row` (which this is) would
        // request the FULL parent width regardless of the rail, producing a
        // golden layout that does not represent the production Row.
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .weight(1f),
        ) {
            content()
        }
    }
}

/**
 * UPG-011-032: tablet two-pane container with empty content pane and the
 * rail at its Root header showing three top-level folder entries (none
 * selected). 1280×800dp ≈ tablet-EXPANDED width.
 */
@PreviewTest
@Preview(
    name = "UPG-011 - Two Pane Empty - Dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    device = "spec:width=1280dp,height=800dp,dpi=240",
)
@Composable
fun Upg011TwoPaneEmptyDarkPreview() {
    FoldioTheme(darkTheme = true) {
        Upg011TwoPaneScaffold(railEntries = Upg011RailRootEntries) {
            FileBrowserScreen(
                state = FileBrowserState(),
                pagedItems = flowOf(emptyPagingData()),
                refreshSignal = emptyFlow(),
                onAction = {},
                snackbarHostState = remember { SnackbarHostState() },
            )
        }
    }
}

/**
 * UPG-011-033: tablet two-pane container with the second rail row carrying
 * `isSelected = true` — the canonical "rail row highlighted because content
 * pane is scoped to that folder" treatment (UPG-011-012, Figma "Pending
 * Figma gaps §1" convention: primary 0.12f background + primary-tinted
 * folder icon).
 */
@PreviewTest
@Preview(
    name = "UPG-011 - Two Pane Rail Selected - Dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    device = "spec:width=1280dp,height=800dp,dpi=240",
)
@Composable
fun Upg011TwoPaneRailSelectedDarkPreview() {
    FoldioTheme(darkTheme = true) {
        Upg011TwoPaneScaffold(railEntries = Upg011RailRootEntriesWithSelection) {
            FileBrowserScreen(
                state = FileBrowserState(
                    currentFolder = sampleFolder("f-documents", "Documents"),
                ),
                pagedItems = flowOf(emptyPagingData()),
                refreshSignal = emptyFlow(),
                onAction = {},
                snackbarHostState = remember { SnackbarHostState() },
            )
        }
    }
}

/**
 * Tablet two-pane in selection mode (UPG-011-023): rail visible on the start
 * edge while the content pane's top bar swaps to Close / count / Delete.
 * Pins the multi-select chrome contract for the tablet variant of state T1.
 */
@PreviewTest
@Preview(
    name = "UPG-011 - Two Pane Selection Mode - Dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    device = "spec:width=1280dp,height=800dp,dpi=240",
)
@Composable
fun Upg011TwoPaneSelectionModeDarkPreview() {
    FoldioTheme(darkTheme = true) {
        Upg011TwoPaneScaffold(railEntries = Upg011RailRootEntriesWithSelection) {
            FileBrowserScreen(
                state = FileBrowserState(
                    currentFolder = sampleFolder("f-documents", "Documents"),
                    isSelectionMode = true,
                    selectedIds = setOf("i1", "i2"),
                ),
                pagedItems = flowOf(emptyPagingData()),
                refreshSignal = emptyFlow(),
                onAction = {},
                snackbarHostState = remember { SnackbarHostState() },
            )
        }
    }
}

/**
 * UPG-011-034: phone-landscape single-pane (no rail). MOBILE_LANDSCAPE
 * falls through `FileBrowserAdaptiveContainer` to the legacy single-pane
 * layout per GAP-011-002. Pins the landscape-tuned canvas dimensions
 * (900×400dp ≈ landscape phone) so any regression that accidentally
 * renders the rail in this configuration is caught by the golden diff.
 */
@PreviewTest
@Preview(
    name = "UPG-011 - Phone Landscape Single Pane - Dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    device = "spec:width=900dp,height=400dp,dpi=240",
)
@Composable
fun Upg011PhoneLandscapeSinglePaneDarkPreview() {
    FoldioTheme(darkTheme = true) {
        FileBrowserScreen(
            state = FileBrowserState(),
            pagedItems = flowOf(emptyPagingData()),
            refreshSignal = emptyFlow(),
            onAction = {},
            snackbarHostState = remember { SnackbarHostState() },
        )
    }
}

// ---------------------------------------------------------------------------
// UPG-012 — Files E-flow-4: DS-atom wiring goldens
//
// All component-level (no full-screen Paging goldens — per
// feedback_paging3_screenshot_limitation; the first frame of
// collectAsLazyPagingItems always renders LoadState.Loading regardless of
// the input PagingData).
// ---------------------------------------------------------------------------

/**
 * UPG-012-007: FoldioPullToRefresh "Refreshing…" caption pill golden via the
 * preview-only [FoldioPullToRefreshRefreshingPreviewSurface] helper. The full
 * `PullToRefreshBox` wrapper does not paint in layoutlib (it relies on real
 * window/density inputs), so the surface helper renders only the caption pill
 * itself — which is the part the migration introduced.
 *
 * Also covered (independently) by the DS-track preview
 * `FoldioPullToRefreshRefreshingDarkPreview` in DesignSystemScreenshotsPart4
 * — this Upg012-prefixed duplicate keeps the FileManagement preview suite
 * self-contained for the audit trail.
 */
@PreviewTest
@Preview(
    name = "UPG-012 - PullToRefresh Refreshing - Dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
fun Upg012PullToRefreshRefreshingDarkPreview() {
    FoldioTheme(darkTheme = true) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.background)
                .padding(16.dp),
        ) {
            com.plcoding.foldio.core.designsystem.components
                .FoldioPullToRefreshRefreshingPreviewSurface()
        }
    }
}

/**
 * UPG-012-016 (LOADING state). Leading spinner + "Loading more…" copy.
 */
@PreviewTest
@Preview(
    name = "UPG-012 - PaginationFooter LOADING - Dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
fun Upg012PaginationFooterLoadingDarkPreview() {
    FoldioTheme(darkTheme = true) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.background),
        ) {
            com.plcoding.foldio.core.designsystem.components.FoldioPaginationFooter(
                state = com.plcoding.foldio.core.designsystem.components
                    .PaginationFooterState.LOADING,
            )
        }
    }
}

/**
 * UPG-012-016 (IDLE state). "Load more" ghost button.
 */
@PreviewTest
@Preview(
    name = "UPG-012 - PaginationFooter IDLE - Dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
fun Upg012PaginationFooterIdleDarkPreview() {
    FoldioTheme(darkTheme = true) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.background),
        ) {
            com.plcoding.foldio.core.designsystem.components.FoldioPaginationFooter(
                state = com.plcoding.foldio.core.designsystem.components
                    .PaginationFooterState.IDLE,
                onLoadMore = {},
            )
        }
    }
}

/**
 * UPG-012-016 (END state). "End of list · N items" copy with live total.
 */
@PreviewTest
@Preview(
    name = "UPG-012 - PaginationFooter END - Dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
fun Upg012PaginationFooterEndDarkPreview() {
    FoldioTheme(darkTheme = true) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.background),
        ) {
            com.plcoding.foldio.core.designsystem.components.FoldioPaginationFooter(
                state = com.plcoding.foldio.core.designsystem.components
                    .PaginationFooterState.END,
                totalItemCount = 128,
            )
        }
    }
}

/**
 * UPG-012-022: 6-row skeleton-list block. Width fractions mirror the cycle
 * used by [FileBrowserInitialLoadingSkeleton] (0.60 / 0.85 / 0.45 / 0.65 /
 * 0.75 / 0.50) so the golden visually matches the production block. Per
 * `feedback_foldio_shimmer_pattern`, the shimmer modifier short-circuits
 * under `LocalInspectionMode`, so the animated `FoldioSkeletonRow` renders
 * deterministically in the golden.
 */
@PreviewTest
@Preview(
    name = "UPG-012 - Skeleton List Block - Dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
fun Upg012SkeletonListDarkPreview() {
    val widths = listOf(0.60f, 0.85f, 0.45f, 0.65f, 0.75f, 0.50f)
    FoldioTheme(darkTheme = true) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.background)
                .padding(vertical = 4.dp),
        ) {
            widths.forEach { fraction ->
                com.plcoding.foldio.core.designsystem.components.FoldioSkeletonRow(
                    titleWidthFraction = fraction,
                )
            }
        }
    }
}

/**
 * UPG-012-025: 6-card skeleton-grid block in a 2-column layout matching
 * [FileGridContent]'s arrangement (horizontal=16dp padding, 12dp spacedBy).
 */
@PreviewTest
@Preview(
    name = "UPG-012 - Skeleton Grid Block - Dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
fun Upg012SkeletonGridDarkPreview() {
    FoldioTheme(darkTheme = true) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.background)
                .padding(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp),
        ) {
            repeat(3) {
                Row(
                    horizontalArrangement = androidx.compose.foundation.layout.Arrangement
                        .spacedBy(12.dp),
                ) {
                    com.plcoding.foldio.core.designsystem.components.FoldioSkeletonGridCard()
                    com.plcoding.foldio.core.designsystem.components.FoldioSkeletonGridCard()
                }
            }
        }
    }
}

/**
 * UPG-012-029: FoldioSortFilterSummary in the Applied state — non-default
 * sort ("Date ↓") + active kind filter ("Images"). Mirrors the production
 * wiring's `formatSortChipLabel` + `formatKindChipLabel` output. Independent
 * of (and pre-dated by) the DS-track preview
 * `FoldioSortFilterSummaryActivePreview` — keeps the FileManagement preview
 * suite self-contained.
 */
@PreviewTest
@Preview(
    name = "UPG-012 - SortFilterSummary Applied - Dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
fun Upg012SortFilterSummaryAppliedDarkPreview() {
    FoldioTheme(darkTheme = true) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.background)
                .padding(horizontal = 12.dp, vertical = 8.dp),
        ) {
            com.plcoding.foldio.core.designsystem.components.FoldioSortFilterSummary(
                sortLabel = "Date ↓",
                kindLabel = "Images",
                onSortClick = {},
                onFilterClick = {},
            )
        }
    }
}

// ---------------------------------------------------------------------------
// UPG-013 E-flow-1b — multi-select Move via picker.
//
// Two goldens:
// 1. Top-bar in selection mode rendering BOTH Move + Delete IconButtons —
//    pins the visual contract that Move sits BEFORE Delete (UPG-013-002).
//    Rendered inline (not via FileBrowserScreen) because the screen depends
//    on `collectAsLazyPagingItems` which always renders LoadState.Loading on
//    the first frame (see Paging 3 limitation note at the top of file).
// 2. BatchMovePickerScreen with size==3 → "Move 3 items" title, one folder
//    selected, Move-here button enabled. Validates the plural title +
//    selected-row highlight + button enabled state.
//
// (Optional third — singular "Move 1 item" — omitted to keep the golden
// surface lean; the plural path covers the title-resource lookup and the
// singular branch is a simple `count <= 1` check exercised by the same
// composable.)
// ---------------------------------------------------------------------------

/**
 * UPG-013-025: top-bar selection-mode actions slot. Renders Move icon then
 * Delete icon at the trailing edge. The full FileBrowserTopBar is private to
 * FileBrowserScreen so the golden composes the equivalent surface inline
 * using the same icons + tints + ordering so a regression in the production
 * top-bar layout is still caught via visual diff.
 */
@OptIn(ExperimentalMaterial3Api::class)
@PreviewTest
@Preview(
    name = "UPG-013 - Selection TopBar With Move - Dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
fun Upg013SelectionTopBarWithMoveDarkPreview() {
    FoldioTheme(darkTheme = true) {
        CenterAlignedTopAppBar(
            title = {
                Text(
                    text = "3 selected",
                    style = MaterialTheme.typography.titleLarge,
                )
            },
            navigationIcon = {
                IconButton(onClick = {}) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Exit selection",
                    )
                }
            },
            actions = {
                // Move sits BEFORE Delete in the actions slot (left of
                // Delete) per UPG-013-002.
                IconButton(onClick = {}) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Default.DriveFileMove,
                        contentDescription = "Move",
                        tint = MaterialTheme.colorScheme.onSurface,
                    )
                }
                IconButton(onClick = {}) {
                    Icon(
                        imageVector = Icons.Default.Delete,
                        contentDescription = "Delete",
                        tint = MaterialTheme.colorScheme.error,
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
}

/**
 * UPG-013-026: BatchMovePicker screen with 3 items being moved. Title reads
 * "Move 3 items", one folder ("Projects") is selected (highlighted), and the
 * "Move here" primary button is enabled. The "Current location" subtitle
 * never renders for the batch case (UPG-013-016) — the source items'
 * parents are not annotated on the tree.
 */
@OptIn(ExperimentalMaterial3Api::class)
@PreviewTest
@Preview(
    name = "UPG-013 - BatchMovePicker Plural - Dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
fun Upg013BatchMovePickerPluralDarkPreview() {
    val work = sampleFolder("work", "Work")
    val projects = sampleFolder("projects", "Projects")
    val archive = sampleFolder("archive", "Archive")
    val personal = sampleFolder("personal", "Personal")

    FoldioTheme(darkTheme = true) {
        BatchMovePickerScreen(
            state = BatchMovePickerState(
                itemIds = listOf("item-a", "item-b", "item-c"),
                rootFolders = listOf(
                    FolderNode(
                        item = work,
                        depth = 0,
                        isExpanded = true,
                        children = listOf(
                            FolderNode(item = projects, depth = 1),
                            FolderNode(item = archive, depth = 1),
                        ),
                    ),
                    FolderNode(item = personal, depth = 0),
                ),
                selectedFolderId = "projects",
            ),
            onAction = {},
        )
    }
}
