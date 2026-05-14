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
import com.plcoding.foldio.core.designsystem.components.BreadcrumbItem
import com.plcoding.foldio.core.designsystem.components.FoldioFolderPickerCard
import com.plcoding.foldio.core.designsystem.components.FolderEntry
import com.plcoding.foldio.core.designsystem.components.FolderPickerMode
import com.plcoding.foldio.core.designsystem.components.FolderPickerState
import com.plcoding.foldio.core.designsystem.components.FolderTreeHeader
import com.plcoding.foldio.core.designsystem.components.FolderTreeState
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
    heightDp = 560,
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
    heightDp = 560,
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
    heightDp = 560,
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
    heightDp = 620,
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
