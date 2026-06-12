package com.plcoding.foldio.screenshots

import android.content.res.Configuration
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.android.tools.screenshot.PreviewTest
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import com.plcoding.foldio.core.designsystem.components.BottomSheetAction
import com.plcoding.foldio.core.designsystem.components.BreadcrumbItem
import com.plcoding.foldio.core.designsystem.components.FileTypeIcon
import com.plcoding.foldio.core.designsystem.components.FoldioCheckboxRow
import com.plcoding.foldio.core.designsystem.components.FoldioFolderPickerCard
import com.plcoding.foldio.core.designsystem.components.FoldioGhostButton
import com.plcoding.foldio.core.designsystem.components.FoldioPrimaryButton
import com.plcoding.foldio.core.designsystem.components.FoldioRadioRow
import com.plcoding.foldio.core.designsystem.components.FoldioSortChipsRow
import com.plcoding.foldio.core.designsystem.components.FoldioSortDirectionToggle
import com.plcoding.foldio.core.designsystem.components.FolderEntry
import com.plcoding.foldio.core.designsystem.components.FolderPickerMode
import com.plcoding.foldio.core.designsystem.components.FolderPickerState
import com.plcoding.foldio.core.designsystem.components.FolderTreeHeader
import com.plcoding.foldio.core.designsystem.components.FolderTreeState
import com.plcoding.foldio.core.designsystem.components.SortDirection
import com.plcoding.foldio.core.designsystem.theme.FoldioTheme

// ---------------------------------------------------------------------------
// DS preview goldens — part 3: FoldioFolderPickerDialog modes × states.
//
// Split out from Part2 (829 LOC, getting crowded) per the kmp-compose-screenshot
// file-size convention. Same constraints apply: dark-only this iteration per
// [[feedback_dark_only_this_iteration]]; no ViewModels / no DI; preview width
// kept wide enough for the 340dp picker card plus surrounding 16dp padding.
//
// The Dialog wrapper itself does not render in a layoutlib preview — the
// Compose `Dialog` only paints into a real window. To capture the picker's
// visual structure we render the inner card directly via a sibling preview
// composable that mirrors the wrapped Surface, NOT the wrapping `Dialog`.
// This is the same pattern used in Part2 for FoldioBottomSheetContentPreview.
// ---------------------------------------------------------------------------

private const val PREVIEW_WIDTH_PICKER = 380

@Composable
private fun PickerSurfacePart3(content: @Composable () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.background) {
        Box(modifier = Modifier.padding(16.dp)) {
            content()
        }
    }
}

// Placeholder 24×24 glyph used in action-row previews. `material-icons-extended`
// is not on the screenshot-test classpath; the Figma uses bespoke outline
// icons that don't map 1:1 to material-icons-core. A solid square keeps the
// layout golden honest (column alignment + icon-text gap) without coupling
// the test to glyph drift. Same pattern as `PlaceholderIconPart2` in
// DesignSystemScreenshotsPart2.kt.
private val PlaceholderActionIconPart3: ImageVector = ImageVector.Builder(
    name = "PlaceholderPart3",
    defaultWidth = 24.dp,
    defaultHeight = 24.dp,
    viewportWidth = 24f,
    viewportHeight = 24f,
).apply {
    path(
        fill = SolidColor(androidx.compose.ui.graphics.Color.White),
        pathFillType = PathFillType.NonZero,
    ) {
        moveTo(4f, 4f)
        lineTo(20f, 4f)
        lineTo(20f, 20f)
        lineTo(4f, 20f)
        close()
    }
}.build()

// Shared fixtures.
private val PickerCrumbs = listOf(
    BreadcrumbItem(id = null, name = "Work"),
    BreadcrumbItem(id = "p1", name = "Projects"),
)

private val PickerEntries = listOf(
    FolderEntry(id = "f1", name = "Design"),
    FolderEntry(id = "f2", name = "Engineering"),
    FolderEntry(id = "f3", name = "Marketing"),
)

private val PickerInvalidEntries = listOf(
    FolderEntry(id = "i1", name = "Source folder", isDisabled = true),
    FolderEntry(id = "i2", name = "Assets"),
    FolderEntry(id = "i3", name = "Archive"),
)

// ---------------------------------------------------------------------------
// Read · Default — "Upload to" + default tree + create-folder link + Upload here.
// Figma node 2019:13250.
// ---------------------------------------------------------------------------

@PreviewTest
@Preview(
    name = "FolderPickerDialog - Read - Default - Dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = PREVIEW_WIDTH_PICKER,
    heightDp = 620,
)
@Composable
fun FoldioFolderPickerDialogReadDefaultDarkPreview() {
    FoldioTheme(darkTheme = true) {
        PickerSurfacePart3 {
            FoldioFolderPickerCard(
                onFolderClick = {},
                onBreadcrumbCrumbClick = {},
                onCreateFolder = {},
                onPrimaryAction = {},
                onUploadToRoot = {},
                onCancel = {},
                mode = FolderPickerMode.Read,
                state = FolderPickerState.Default,
                treeHeader = FolderTreeHeader.Nested(crumbs = PickerCrumbs),
                treeState = FolderTreeState.Loaded(entries = PickerEntries),
            )
        }
    }
}

// ---------------------------------------------------------------------------
// Move · Default — "Move 3 items" + tree + create-folder link + Move.
// Figma node 2019:13264.
// ---------------------------------------------------------------------------

@PreviewTest
@Preview(
    name = "FolderPickerDialog - Move - Default - Dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = PREVIEW_WIDTH_PICKER,
    heightDp = 620,
)
@Composable
fun FoldioFolderPickerDialogMoveDefaultDarkPreview() {
    FoldioTheme(darkTheme = true) {
        PickerSurfacePart3 {
            FoldioFolderPickerCard(
                onFolderClick = {},
                onBreadcrumbCrumbClick = {},
                onCreateFolder = {},
                onPrimaryAction = {},
                onUploadToRoot = {},
                onCancel = {},
                mode = FolderPickerMode.Move(itemCount = 3),
                state = FolderPickerState.Default,
                treeHeader = FolderTreeHeader.Nested(crumbs = PickerCrumbs),
                treeState = FolderTreeState.Loaded(entries = PickerEntries),
            )
        }
    }
}

// ---------------------------------------------------------------------------
// Read · Empty — no-folders empty card + Upload to Root + Create folder.
// Figma node 2019:13277.
// ---------------------------------------------------------------------------

@PreviewTest
@Preview(
    name = "FolderPickerDialog - Read - Empty - Dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = PREVIEW_WIDTH_PICKER,
    heightDp = 480,
)
@Composable
fun FoldioFolderPickerDialogReadEmptyDarkPreview() {
    FoldioTheme(darkTheme = true) {
        PickerSurfacePart3 {
            FoldioFolderPickerCard(
                onFolderClick = {},
                onBreadcrumbCrumbClick = {},
                onCreateFolder = {},
                onPrimaryAction = {},
                onUploadToRoot = {},
                onCancel = {},
                mode = FolderPickerMode.Read,
                state = FolderPickerState.Empty,
                treeHeader = FolderTreeHeader.Root,
                treeState = FolderTreeState.Loaded(entries = emptyList()),
            )
        }
    }
}

// ---------------------------------------------------------------------------
// Read · Loading — skeleton rows + disabled Upload here + reduced-emphasis link.
// Figma node 2019:13337.
// ---------------------------------------------------------------------------

@PreviewTest
@Preview(
    name = "FolderPickerDialog - Read - Loading - Dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = PREVIEW_WIDTH_PICKER,
    heightDp = 520,
)
@Composable
fun FoldioFolderPickerDialogReadLoadingDarkPreview() {
    FoldioTheme(darkTheme = true) {
        PickerSurfacePart3 {
            FoldioFolderPickerCard(
                onFolderClick = {},
                onBreadcrumbCrumbClick = {},
                onCreateFolder = {},
                onPrimaryAction = {},
                onUploadToRoot = {},
                onCancel = {},
                mode = FolderPickerMode.Read,
                state = FolderPickerState.Loading,
                treeHeader = FolderTreeHeader.Nested(crumbs = PickerCrumbs),
                treeState = FolderTreeState.Loading,
            )
        }
    }
}

// ---------------------------------------------------------------------------
// Move · Invalid — warning banner + disabled lock row + disabled Move CTA.
// Figma node 2019:13294.
// ---------------------------------------------------------------------------

@PreviewTest
@Preview(
    name = "FolderPickerDialog - Move - Invalid - Dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = PREVIEW_WIDTH_PICKER,
    heightDp = 720,
)
@Composable
fun FoldioFolderPickerDialogMoveInvalidDarkPreview() {
    FoldioTheme(darkTheme = true) {
        PickerSurfacePart3 {
            FoldioFolderPickerCard(
                onFolderClick = {},
                onBreadcrumbCrumbClick = {},
                onCreateFolder = {},
                onPrimaryAction = {},
                onUploadToRoot = {},
                onCancel = {},
                mode = FolderPickerMode.Move(itemCount = 1, singleItemName = "Design"),
                state = FolderPickerState.Invalid(
                    message = "You can't move a folder into itself or its subfolders.",
                ),
                treeHeader = FolderTreeHeader.Nested(crumbs = PickerCrumbs),
                treeState = FolderTreeState.Loaded(entries = PickerInvalidEntries),
            )
        }
    }
}

// ===========================================================================
// Phase E PR-1 — FoldioSortFilterSheet + FoldioItemActionsSheet + sub-atoms
//
// Eight @PreviewTest goldens covering the SortFilterSheet family
// (Figma 1152:2587) and the ItemActionsSheet family (Figma 1150:2627).
//
// Why content-only stand-ins for the *Sheet composables: ModalBottomSheet
// only renders into a real window; layoutlib Compose Preview can't host one.
// We mirror the inner Column / action-list content directly so the goldens
// capture spacing, typography, and color tokens. Same pattern used in
// DesignSystemScreenshots.kt::FoldioSortFilterSheetContentPreview and
// DesignSystemScreenshotsPart2.kt::FoldioBottomSheetContentPreview.
//
// All content text is verbatim from Figma per Phase D F1 (content-match
// guarantee — `docs/reviews/phase-d-folder-tree-shakedown.md`):
//   - SortFilterSheet (state 15, 1157:2867): title "Sort & filter",
//     sections SORT BY / ORDER / FILTER BY TYPE, sort options
//     "Name / Date modified / Size / Type" (radio rows per Figma), order
//     toggle "Ascending / Descending" (chips), filter chips
//     "All / Folders / Images / Docs", buttons "Reset / Apply".
//   - ItemActionsSheet File (state 3, 1139:1847): header
//     "Q1_Report_2026.pdf" + "1.8 MB · PDF Document", actions
//     Rename / Move / Copy / Download / Share / Delete (red), footer
//     "Modified Mar 13, 2026 · Syncing…".
//   - ItemActionsSheet Folder (state 12, 1157:2590): header
//     "Design Assets" + "12 files · Yesterday", actions
//     Rename / Move / Copy / Delete (red), footer
//     "Modified Mar 13, 2026 · 12 files".
//
// NOTE: Figma's folder context-menu omits Open / Download / Share. The DS
// component reflects this — folder kinds only render the four-row variant.
// (The orchestrator briefing claimed Open + Share + Move + Copy + Rename +
// Delete for folders; Figma state 12 supersedes per `feedback_figma_over_kdoc`.)
// ===========================================================================

private const val PREVIEW_WIDTH_SHEET = 390

// ---------------------------------------------------------------------------
// 1. FoldioSortFilterSheet — default state (Name + Ascending + All)
// ---------------------------------------------------------------------------

@PreviewTest
@Preview(
    name = "FoldioSortFilterSheet - Default - Dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = PREVIEW_WIDTH_SHEET,
    heightDp = 560,
)
@Composable
fun FoldioSortFilterSheetDefaultDarkPreview() {
    FoldioTheme(darkTheme = true) {
        PickerSurfacePart3 {
            SortFilterSheetContent(
                selectedSort = "Name",
                direction = SortDirection.ASC,
                selectedFilter = "All",
            )
        }
    }
}

// ---------------------------------------------------------------------------
// 2. FoldioSortFilterSheet — active filters (Size + Descending + Images)
// ---------------------------------------------------------------------------

@PreviewTest
@Preview(
    name = "FoldioSortFilterSheet - Active filters - Dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = PREVIEW_WIDTH_SHEET,
    heightDp = 560,
)
@Composable
fun FoldioSortFilterSheetActiveFiltersDarkPreview() {
    FoldioTheme(darkTheme = true) {
        PickerSurfacePart3 {
            SortFilterSheetContent(
                selectedSort = "Size",
                direction = SortDirection.DESC,
                selectedFilter = "Images",
            )
        }
    }
}

// ---------------------------------------------------------------------------
// 3. FoldioItemActionsSheet — Kind=File
// ---------------------------------------------------------------------------

@PreviewTest
@Preview(
    name = "FoldioItemActionsSheet - File - Dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = PREVIEW_WIDTH_SHEET,
    heightDp = 528,
)
@Composable
fun FoldioItemActionsSheetFileDarkPreview() {
    FoldioTheme(darkTheme = true) {
        PickerSurfacePart3 {
            ItemActionsSheetContent(
                name = "Q1_Report_2026.pdf",
                subtitle = "1.8 MB · PDF Document",
                isFolder = false,
                extension = "pdf",
                // #262 removed Share; #196 added Edit (file-only) + Versions row.
                actions = listOf(
                    Action("Rename", PlaceholderActionIconPart3, false),
                    Action("Move", PlaceholderActionIconPart3, false),
                    Action("Copy", PlaceholderActionIconPart3, false),
                    Action("Download", PlaceholderActionIconPart3, false),
                    Action("Available offline", PlaceholderActionIconPart3, false),
                    Action("Edit", PlaceholderActionIconPart3, false),
                    Action("Versions", PlaceholderActionIconPart3, false),
                    Action("Delete", PlaceholderActionIconPart3, true),
                ),
                footer = "Modified Mar 13, 2026 · Syncing…",
            )
        }
    }
}

// ---------------------------------------------------------------------------
// 4. FoldioItemActionsSheet — Kind=Folder
// ---------------------------------------------------------------------------

@PreviewTest
@Preview(
    name = "FoldioItemActionsSheet - Folder - Dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = PREVIEW_WIDTH_SHEET,
    heightDp = 380,
)
@Composable
fun FoldioItemActionsSheetFolderDarkPreview() {
    FoldioTheme(darkTheme = true) {
        PickerSurfacePart3 {
            ItemActionsSheetContent(
                name = "Design Assets",
                subtitle = "12 files · Yesterday",
                isFolder = true,
                extension = null,
                actions = listOf(
                    Action("Rename", PlaceholderActionIconPart3, false),
                    Action("Move", PlaceholderActionIconPart3, false),
                    Action("Copy", PlaceholderActionIconPart3, false),
                    Action("Delete", PlaceholderActionIconPart3, true),
                ),
                footer = "Modified Mar 13, 2026 · 12 files",
            )
        }
    }
}

// ---------------------------------------------------------------------------
// 5. FoldioSortChips — Name selected (canonical Figma labels)
// ---------------------------------------------------------------------------

@PreviewTest
@Preview(
    name = "FoldioSortChips - Name selected - Dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = PREVIEW_WIDTH_SHEET,
)
@Composable
fun FoldioSortChipsDarkPreview() {
    FoldioTheme(darkTheme = true) {
        PickerSurfacePart3 {
            FoldioSortChipsRow(
                options = listOf("Name", "Date modified", "Size", "Type"),
                selected = "Name",
                onSelect = {},
                label = { it },
            )
        }
    }
}

// ---------------------------------------------------------------------------
// 6. FoldioSortDirectionToggle — Ascending selected
// ---------------------------------------------------------------------------

@PreviewTest
@Preview(
    name = "FoldioSortDirectionToggle - Ascending - Dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = PREVIEW_WIDTH_SHEET,
)
@Composable
fun FoldioSortDirectionToggleDarkPreview() {
    FoldioTheme(darkTheme = true) {
        PickerSurfacePart3 {
            FoldioSortDirectionToggle(
                direction = SortDirection.ASC,
                onDirectionChange = {},
            )
        }
    }
}

// ---------------------------------------------------------------------------
// 7. FoldioFilterCheckboxRow — "Images" unchecked (Figma 825:271 single-row)
// ---------------------------------------------------------------------------

@PreviewTest
@Preview(
    name = "FoldioFilterCheckboxRow - Images unchecked - Dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = PREVIEW_WIDTH_SHEET,
)
@Composable
fun FoldioFilterCheckboxRowDarkPreview() {
    FoldioTheme(darkTheme = true) {
        PickerSurfacePart3 {
            FoldioCheckboxRow(
                checked = false,
                onCheckedChange = {},
                label = "Images",
            )
        }
    }
}

// ---------------------------------------------------------------------------
// 8. FoldioRadioOptionRow — "Name" selected (Figma 825:281 single-row)
//    Sort options in FoldioSortFilterSheet are rendered as radios per Figma
//    state 15 (1157:2867), not chips. This preview locks the visual.
// ---------------------------------------------------------------------------

@PreviewTest
@Preview(
    name = "FoldioRadioOptionRow - Name selected - Dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = PREVIEW_WIDTH_SHEET,
)
@Composable
fun FoldioRadioOptionRowDarkPreview() {
    FoldioTheme(darkTheme = true) {
        PickerSurfacePart3 {
            FoldioRadioRow(
                selected = true,
                onSelect = {},
                label = "Name",
            )
        }
    }
}

// ---------------------------------------------------------------------------
// Content stand-ins (ModalBottomSheet doesn't render in layoutlib previews).
// ---------------------------------------------------------------------------

private data class Action(
    val label: String,
    val icon: ImageVector,
    val destructive: Boolean,
)

/**
 * Mirrors the inner content of [FoldioSortFilterSheet]. Layout matches the
 * sheet's Column verbatim: title, SORT BY (radios), ORDER (toggle),
 * FILTER BY TYPE (chips), Reset / Apply button row.
 */
@Composable
private fun SortFilterSheetContent(
    selectedSort: String,
    direction: SortDirection,
    selectedFilter: String,
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            text = "Sort & filter",
            style = androidx.compose.material3.MaterialTheme.typography.titleMedium,
            color = androidx.compose.material3.MaterialTheme.colorScheme.onSurface,
        )

        Text(
            text = "SORT BY",
            style = androidx.compose.material3.MaterialTheme.typography.labelSmall,
            color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant,
        )
        listOf("Name", "Date modified", "Size", "Type").forEach { option ->
            FoldioRadioRow(
                selected = option == selectedSort,
                onSelect = {},
                label = option,
            )
        }

        Text(
            text = "ORDER",
            style = androidx.compose.material3.MaterialTheme.typography.labelSmall,
            color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FoldioSortDirectionToggle(
            direction = direction,
            onDirectionChange = {},
        )

        Text(
            text = "FILTER BY TYPE",
            style = androidx.compose.material3.MaterialTheme.typography.labelSmall,
            color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FoldioSortChipsRow(
            options = listOf("All", "Folders", "Images", "Docs"),
            selected = selectedFilter,
            onSelect = {},
            label = { it },
        )

        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            FoldioGhostButton(text = "Reset", onClick = {})
            FoldioPrimaryButton(text = "Apply", onClick = {})
        }
    }
}

/**
 * Mirrors the inner content of [FoldioItemActionsSheet]. Header (file-type
 * icon + name + subtitle), divider, action rows (icon + label, destructive
 * tint when flagged), footer.
 */
@Composable
private fun ItemActionsSheetContent(
    name: String,
    subtitle: String,
    isFolder: Boolean,
    extension: String?,
    actions: List<Action>,
    footer: String,
) {
    Column {
        // Header.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp),
            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            FileTypeIcon(isFolder = isFolder, extension = extension)
            Column {
                Text(
                    text = name,
                    style = androidx.compose.material3.MaterialTheme.typography.titleMedium,
                    color = androidx.compose.material3.MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = subtitle,
                    style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                    color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        // Action rows.
        actions.forEach { action ->
            val tint = if (action.destructive) {
                androidx.compose.material3.MaterialTheme.colorScheme.error
            } else {
                androidx.compose.material3.MaterialTheme.colorScheme.onSurface
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 12.dp),
                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(
                    imageVector = action.icon,
                    contentDescription = action.label,
                    tint = tint,
                )
                Text(
                    text = action.label,
                    color = tint,
                    style = androidx.compose.material3.MaterialTheme.typography.bodyLarge,
                )
            }
        }

        // Footer.
        Text(
            text = footer,
            style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
            color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 8.dp),
        )
    }
}
