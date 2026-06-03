package com.plcoding.foldio.screenshots

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.DriveFileMove
import androidx.compose.material.icons.filled.DriveFileRenameOutline
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.android.tools.screenshot.PreviewTest
import com.plcoding.foldio.core.designsystem.components.BottomSheetAction
import com.plcoding.foldio.core.designsystem.components.BreadcrumbItem
import com.plcoding.foldio.core.designsystem.components.FileItemRow
import com.plcoding.foldio.core.designsystem.components.FileTypeIcon
import com.plcoding.foldio.core.designsystem.components.FoldioDialog
import com.plcoding.foldio.core.designsystem.components.FoldioDialogKind
import com.plcoding.foldio.core.designsystem.components.FoldioDialogLayout
import com.plcoding.foldio.core.designsystem.components.FoldioFolderTreeDrawer
import com.plcoding.foldio.core.designsystem.components.FoldioGridCard
import com.plcoding.foldio.core.designsystem.components.FoldioNameCollisionDialog
import com.plcoding.foldio.core.designsystem.components.FoldioRecentSearchesList
import com.plcoding.foldio.core.designsystem.components.FoldioRenameDialog
import com.plcoding.foldio.core.designsystem.components.FoldioSearchListItem
import com.plcoding.foldio.core.designsystem.components.FoldioVersionActionsSheet
import com.plcoding.foldio.core.designsystem.components.FoldioVersionCell
import com.plcoding.foldio.core.designsystem.components.FoldioVersionRow
import com.plcoding.foldio.core.designsystem.components.FoldioVersionState
import com.plcoding.foldio.core.designsystem.components.VersionCellKind
import com.plcoding.foldio.core.designsystem.components.VersionDeviceKind
import com.plcoding.foldio.core.designsystem.components.FolderEntry
import com.plcoding.foldio.core.designsystem.components.FolderTreeHeader
import com.plcoding.foldio.core.designsystem.components.FolderTreeState
import com.plcoding.foldio.core.designsystem.components.ItemSyncStatus
import com.plcoding.foldio.core.designsystem.theme.FoldioTheme

// ---------------------------------------------------------------------------
// DS preview goldens — part 2: lists, sheets, dialogs, versions.
// Continuation of `DesignSystemScreenshots.kt` — split here so neither file
// tops ~1200 lines. Same constraints apply: dark-only, no real ViewModels,
// no DI, no extended icons. See part 1 header for the full rule set.
// ---------------------------------------------------------------------------

private const val PREVIEW_WIDTH_PHONE_PART2 = 411

@Composable
private fun DarkSurfacePart2(content: @Composable () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.background) {
        Box(modifier = Modifier.padding(16.dp)) {
            content()
        }
    }
}

private val PlaceholderIconPart2: ImageVector = ImageVector.Builder(
    name = "PlaceholderPart2",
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

// ---------------------------------------------------------------------------
// File item row (FileItemRow) — variants: default, selected, contextMenuOpen,
// selectionMode, with sync-status badge.
// ---------------------------------------------------------------------------

@PreviewTest
@Preview(
    name = "FileItemRow - default",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = PREVIEW_WIDTH_PHONE_PART2,
)
@Composable
fun FileItemRowDefaultPreview() {
    FoldioTheme(darkTheme = true) {
        DarkSurfacePart2 {
            FileItemRow(
                icon = { FileTypeIcon(isFolder = false, extension = "pdf") },
                name = "Q4 Report.pdf",
                metadata = "1.2 MB · Yesterday",
                onClick = {},
                onOverflowClick = {},
                onLongPress = {},
                syncStatus = ItemSyncStatus.SYNCED,
            )
        }
    }
}

@PreviewTest
@Preview(
    name = "FileItemRow - selected",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = PREVIEW_WIDTH_PHONE_PART2,
)
@Composable
fun FileItemRowSelectedPreview() {
    FoldioTheme(darkTheme = true) {
        DarkSurfacePart2 {
            FileItemRow(
                icon = { FileTypeIcon(isFolder = false, extension = "pdf") },
                name = "Q4 Report.pdf",
                metadata = "1.2 MB · Yesterday",
                onClick = {},
                onOverflowClick = {},
                onLongPress = {},
                syncStatus = ItemSyncStatus.SYNCED,
                isSelected = true,
                selectionMode = true,
                onSelectionToggle = {},
            )
        }
    }
}

@PreviewTest
@Preview(
    name = "FileItemRow - selection mode unselected",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = PREVIEW_WIDTH_PHONE_PART2,
)
@Composable
fun FileItemRowSelectionModePreview() {
    FoldioTheme(darkTheme = true) {
        DarkSurfacePart2 {
            FileItemRow(
                icon = { FileTypeIcon(isFolder = true, extension = null) },
                name = "Documents",
                metadata = "12 items",
                onClick = {},
                onOverflowClick = {},
                onLongPress = {},
                isSelected = false,
                selectionMode = true,
                onSelectionToggle = {},
            )
        }
    }
}

@PreviewTest
@Preview(
    name = "FileItemRow - context menu open",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = PREVIEW_WIDTH_PHONE_PART2,
)
@Composable
fun FileItemRowContextMenuPreview() {
    FoldioTheme(darkTheme = true) {
        DarkSurfacePart2 {
            FileItemRow(
                icon = { FileTypeIcon(isFolder = false, extension = "png") },
                name = "Diagram.png",
                metadata = "320 KB · Today",
                onClick = {},
                onOverflowClick = {},
                onLongPress = {},
                syncStatus = ItemSyncStatus.UPLOADING,
                isContextMenuOpen = true,
            )
        }
    }
}

// ---------------------------------------------------------------------------
// Grid card (FoldioGridCard)
// ---------------------------------------------------------------------------

@PreviewTest
@Preview(
    name = "Grid card",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
fun FoldioGridCardPreview() {
    FoldioTheme(darkTheme = true) {
        DarkSurfacePart2 {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    FoldioGridCard(
                        icon = { FileTypeIcon(isFolder = false, extension = "pdf") },
                        name = "Report.pdf",
                        metadata = "1.2 MB",
                        onClick = {},
                        onLongPress = {},
                        onOverflowClick = {},
                        syncStatus = ItemSyncStatus.SYNCED,
                    )
                    FoldioGridCard(
                        icon = { FileTypeIcon(isFolder = true, extension = null) },
                        name = "Photos",
                        metadata = "32 items",
                        onClick = {},
                        onLongPress = {},
                        onOverflowClick = {},
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    FoldioGridCard(
                        icon = { FileTypeIcon(isFolder = false, extension = "pdf") },
                        name = "Q4 Report.pdf",
                        metadata = "1.2 MB",
                        onClick = {},
                        onLongPress = {},
                        onOverflowClick = {},
                        isSelected = true,
                        syncStatus = ItemSyncStatus.SYNCED,
                    )
                    FoldioGridCard(
                        icon = { FileTypeIcon(isFolder = true, extension = null) },
                        name = "Shared",
                        metadata = "5 items",
                        onClick = {},
                        onLongPress = {},
                        onOverflowClick = {},
                        isSelected = true,
                    )
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Search list item / Recent searches (FoldioSearchListItem,
// FoldioRecentSearchesList)
// ---------------------------------------------------------------------------

@PreviewTest
@Preview(
    name = "Search list item",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = PREVIEW_WIDTH_PHONE_PART2,
)
@Composable
fun FoldioSearchListItemPreview() {
    FoldioTheme(darkTheme = true) {
        DarkSurfacePart2 {
            FoldioSearchListItem(
                icon = { FileTypeIcon(isFolder = false, extension = "pdf") },
                name = "Annual Report.pdf",
                parentPath = "Documents / 2026",
                onClick = {},
                onOverflowClick = {},
                syncStatus = ItemSyncStatus.SYNCED,
            )
        }
    }
}

@PreviewTest
@Preview(
    name = "Recent searches",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = PREVIEW_WIDTH_PHONE_PART2,
)
@Composable
fun FoldioRecentSearchesListPreview() {
    FoldioTheme(darkTheme = true) {
        DarkSurfacePart2 {
            FoldioRecentSearchesList(
                queries = listOf("budget", "design specs", "screenshots", "invoices"),
                onQueryClick = {},
                onClearAll = {},
            )
        }
    }
}

// ---------------------------------------------------------------------------
// Folder tree drawer (FoldioFolderTreeDrawer) — by-level drill-down model.
// Four states per design cache `ds-folder-tree.md`:
//   Root    — initial level, "Folders" header
//   Nested  — level >= 1, breadcrumb header
//   Loading — 4 skeleton rows + create-folder icon at 0.4 alpha
//   Invalid — first row lock-disabled, others enabled
// ---------------------------------------------------------------------------

private val RootEntries = listOf(
    FolderEntry(id = "f1", name = "Documents"),
    FolderEntry(id = "f2", name = "Photos"),
    FolderEntry(id = "f3", name = "Design assets"),
    FolderEntry(id = "f4", name = "Archive 2025"),
)

private val NestedEntries = listOf(
    FolderEntry(id = "n1", name = "Q1"),
    FolderEntry(id = "n2", name = "Q2"),
    FolderEntry(id = "n3", name = "Q3"),
    FolderEntry(id = "n4", name = "Q4"),
)

private val NestedCrumbs = listOf(
    BreadcrumbItem(id = null, name = "Documents"),
    BreadcrumbItem(id = "f1-2026", name = "2026"),
)

private val InvalidEntries = listOf(
    FolderEntry(id = "i1", name = "Self folder", isDisabled = true),
    FolderEntry(id = "i2", name = "Sibling A"),
    FolderEntry(id = "i3", name = "Sibling B"),
)

@PreviewTest
@Preview(
    name = "Folder tree drawer - Root - Dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = PREVIEW_WIDTH_PHONE_PART2,
    heightDp = 320,
)
@Composable
fun FoldioFolderTreeDrawerRootDarkPreview() {
    FoldioTheme(darkTheme = true) {
        DarkSurfacePart2 {
            // UPG-016 E3 — DS atom no longer hardcodes 280dp width; standalone
            // callers (this preview, tablet rail) must pass an explicit width.
            FoldioFolderTreeDrawer(
                header = FolderTreeHeader.Root,
                state = FolderTreeState.Loaded(entries = RootEntries),
                onFolderClick = {},
                onCreateFolder = {},
                onBreadcrumbCrumbClick = {},
                modifier = Modifier.width(280.dp),
            )
        }
    }
}

@PreviewTest
@Preview(
    name = "Folder tree drawer - Nested - Dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = PREVIEW_WIDTH_PHONE_PART2,
    heightDp = 320,
)
@Composable
fun FoldioFolderTreeDrawerNestedDarkPreview() {
    FoldioTheme(darkTheme = true) {
        DarkSurfacePart2 {
            FoldioFolderTreeDrawer(
                header = FolderTreeHeader.Nested(crumbs = NestedCrumbs),
                state = FolderTreeState.Loaded(entries = NestedEntries),
                onFolderClick = {},
                onCreateFolder = {},
                onBreadcrumbCrumbClick = {},
                modifier = Modifier.width(280.dp),
            )
        }
    }
}

@PreviewTest
@Preview(
    name = "Folder tree drawer - Loading - Dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = PREVIEW_WIDTH_PHONE_PART2,
    heightDp = 320,
)
@Composable
fun FoldioFolderTreeDrawerLoadingDarkPreview() {
    FoldioTheme(darkTheme = true) {
        DarkSurfacePart2 {
            FoldioFolderTreeDrawer(
                header = FolderTreeHeader.Nested(crumbs = NestedCrumbs),
                state = FolderTreeState.Loading,
                onFolderClick = {},
                onCreateFolder = {},
                onBreadcrumbCrumbClick = {},
                modifier = Modifier.width(280.dp),
            )
        }
    }
}

@PreviewTest
@Preview(
    name = "Folder tree drawer - Invalid - Dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = PREVIEW_WIDTH_PHONE_PART2,
    heightDp = 320,
)
@Composable
fun FoldioFolderTreeDrawerInvalidDarkPreview() {
    FoldioTheme(darkTheme = true) {
        DarkSurfacePart2 {
            FoldioFolderTreeDrawer(
                header = FolderTreeHeader.Nested(crumbs = NestedCrumbs),
                state = FolderTreeState.Loaded(entries = InvalidEntries),
                onFolderClick = {},
                onCreateFolder = {},
                onBreadcrumbCrumbClick = {},
                modifier = Modifier.width(280.dp),
            )
        }
    }
}

// ---------------------------------------------------------------------------
// Bottom sheet (FoldioBottomSheet) — render the ACTION LIST CONTENT directly.
// `ModalBottomSheet` requires an Activity host and can't be captured in
// Compose Preview, so we mirror the action-list layout here. The actual
// component is exercised through downstream screen previews (FileBrowser
// context-menu sheet) when those run on-device.
// ---------------------------------------------------------------------------

@PreviewTest
@Preview(
    name = "Item actions sheet content - File",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = PREVIEW_WIDTH_PHONE_PART2,
)
@Composable
fun FoldioBottomSheetContentPreview() {
    // ItemActionsSheet structure mirrored as content-only since the
    // ModalBottomSheet host can't run in Compose Preview. Header (file icon
    // + name + subtitle) + 7 actions (Rename / Move / Copy / Download /
    // Share / Versions / Delete-red) + footer line. The Versions row is the
    // AC-005 entry-point extension to the File variant. Real icons rendered
    // per Phase 6b Visual-Blocker #4.
    val actions = listOf(
        BottomSheetAction(label = "Rename", icon = Icons.Filled.DriveFileRenameOutline, onClick = {}),
        BottomSheetAction(label = "Move", icon = Icons.Filled.DriveFileMove, onClick = {}),
        BottomSheetAction(label = "Copy", icon = Icons.Filled.ContentCopy, onClick = {}),
        BottomSheetAction(label = "Download", icon = Icons.Filled.Download, onClick = {}),
        BottomSheetAction(label = "Share", icon = Icons.Filled.Share, onClick = {}),
        BottomSheetAction(label = "Versions", icon = Icons.Filled.History, onClick = {}),
        BottomSheetAction(label = "Delete", icon = Icons.Filled.Delete, isDestructive = true, onClick = {}),
    )
    FoldioTheme(darkTheme = true) {
        DarkSurfacePart2 {
            Column {
                // Header row (mirrors FoldioItemActionsSheet header).
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 12.dp),
                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    com.plcoding.foldio.core.designsystem.components.FileTypeIcon(
                        isFolder = false,
                        extension = "pdf",
                    )
                    Column {
                        androidx.compose.material3.Text(
                            // Figma state 3 (1139:1847) — verbatim content
                            // per Phase D F1 (content-match guarantee).
                            text = "Q1_Report_2026.pdf",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        androidx.compose.material3.Text(
                            // Figma state 3 subtitle.
                            text = "1.8 MB · PDF Document",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                // Action rows.
                actions.forEach { action ->
                    val tint = if (action.isDestructive) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 12.dp),
                        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        androidx.compose.material3.Icon(
                            imageVector = action.icon,
                            contentDescription = null,
                            tint = tint,
                        )
                        androidx.compose.material3.Text(
                            text = action.label,
                            color = tint,
                            style = MaterialTheme.typography.bodyLarge,
                        )
                    }
                }

                // Footer — Figma state 3 footer line.
                androidx.compose.material3.Text(
                    text = "Modified Mar 13, 2026 · Syncing…",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Dialogs (FoldioDialog, FoldioRenameDialog, FoldioNameCollisionDialog)
//
// FoldioDialog wraps content in `AlertDialog` (which targets a Window). The
// dialog body still renders inside Compose Preview, so we keep these.
// ---------------------------------------------------------------------------

@PreviewTest
@Preview(
    name = "FoldioDialog - INFO horizontal",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = PREVIEW_WIDTH_PHONE_PART2,
)
@Composable
fun FoldioDialogInfoHorizontalPreview() {
    FoldioTheme(darkTheme = true) {
        DarkSurfacePart2 {
            FoldioDialog(
                title = "Updated",
                body = "Your file has been moved.",
                confirmText = "OK",
                cancelText = "Cancel",
                onConfirm = {},
                onCancel = {},
                kind = FoldioDialogKind.INFO,
                layout = FoldioDialogLayout.HORIZONTAL,
            )
        }
    }
}

@PreviewTest
@Preview(
    name = "FoldioDialog - WARNING horizontal",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = PREVIEW_WIDTH_PHONE_PART2,
)
@Composable
fun FoldioDialogWarningHorizontalPreview() {
    FoldioTheme(darkTheme = true) {
        DarkSurfacePart2 {
            FoldioDialog(
                title = "Unsaved changes",
                body = "Discard your edits and continue?",
                confirmText = "Discard",
                cancelText = "Cancel",
                onConfirm = {},
                onCancel = {},
                kind = FoldioDialogKind.WARNING,
                layout = FoldioDialogLayout.HORIZONTAL,
            )
        }
    }
}

@PreviewTest
@Preview(
    name = "FoldioDialog - DESTRUCTIVE horizontal",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = PREVIEW_WIDTH_PHONE_PART2,
)
@Composable
fun FoldioDialogDestructiveHorizontalPreview() {
    FoldioTheme(darkTheme = true) {
        DarkSurfacePart2 {
            FoldioDialog(
                title = "Delete file?",
                body = "This action cannot be undone.",
                confirmText = "Delete",
                cancelText = "Cancel",
                onConfirm = {},
                onCancel = {},
                kind = FoldioDialogKind.DESTRUCTIVE,
                layout = FoldioDialogLayout.HORIZONTAL,
            )
        }
    }
}

@PreviewTest
@Preview(
    name = "FoldioDialog - INFO stacked",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = PREVIEW_WIDTH_PHONE_PART2,
)
@Composable
fun FoldioDialogInfoStackedPreview() {
    FoldioTheme(darkTheme = true) {
        DarkSurfacePart2 {
            FoldioDialog(
                title = "Sync paused",
                body = "Reconnect to Wi-Fi to resume syncing.",
                confirmText = "Reconnect now",
                cancelText = "Stay paused",
                onConfirm = {},
                onCancel = {},
                kind = FoldioDialogKind.INFO,
                layout = FoldioDialogLayout.STACKED,
            )
        }
    }
}

@PreviewTest
@Preview(
    name = "FoldioDialog - DESTRUCTIVE stacked",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = PREVIEW_WIDTH_PHONE_PART2,
)
@Composable
fun FoldioDialogDestructiveStackedPreview() {
    FoldioTheme(darkTheme = true) {
        DarkSurfacePart2 {
            FoldioDialog(
                title = "Delete 14 items?",
                body = "All selected files and their version history will be permanently removed.",
                confirmText = "Delete forever",
                cancelText = "Keep",
                onConfirm = {},
                onCancel = {},
                kind = FoldioDialogKind.DESTRUCTIVE,
                layout = FoldioDialogLayout.STACKED,
            )
        }
    }
}

@PreviewTest
@Preview(
    name = "FoldioDialog - confirm loading",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = PREVIEW_WIDTH_PHONE_PART2,
)
@Composable
fun FoldioDialogConfirmLoadingPreview() {
    FoldioTheme(darkTheme = true) {
        DarkSurfacePart2 {
            FoldioDialog(
                title = "Saving",
                body = "Hang tight while we update the server.",
                confirmText = "Save",
                cancelText = "Cancel",
                onConfirm = {},
                onCancel = {},
                kind = FoldioDialogKind.INFO,
                layout = FoldioDialogLayout.HORIZONTAL,
                isConfirmLoading = true,
            )
        }
    }
}

@PreviewTest
@Preview(
    name = "Rename dialog",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = PREVIEW_WIDTH_PHONE_PART2,
)
@Composable
fun FoldioRenameDialogPreview() {
    FoldioTheme(darkTheme = true) {
        DarkSurfacePart2 {
            FoldioRenameDialog(
                name = "Annual Report",
                originalName = "Annual Report",
                onNameChange = {},
                onConfirm = {},
                onCancel = {},
                title = "Rename",
                confirmText = "Save",
                cancelText = "Cancel",
                label = "Name",
            )
        }
    }
}

@PreviewTest
@Preview(
    name = "Rename dialog - error",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = PREVIEW_WIDTH_PHONE_PART2,
)
@Composable
fun FoldioRenameDialogErrorPreview() {
    FoldioTheme(darkTheme = true) {
        DarkSurfacePart2 {
            FoldioRenameDialog(
                name = "Annual / Report",
                originalName = "Annual Report",
                onNameChange = {},
                onConfirm = {},
                onCancel = {},
                title = "Rename",
                confirmText = "Save",
                cancelText = "Cancel",
                label = "Name",
                error = "Name can't contain '/'.",
            )
        }
    }
}

// Rename dialog · Saving — Figma state 14 (1157:2773). Helper line shows
// "Saving…" subdued; text field disabled.
@PreviewTest
@Preview(
    name = "Rename dialog - saving",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = PREVIEW_WIDTH_PHONE_PART2,
)
@Composable
fun FoldioRenameDialogSavingPreview() {
    FoldioTheme(darkTheme = true) {
        DarkSurfacePart2 {
            FoldioRenameDialog(
                name = "Q1_Report_2026",
                originalName = "Q1_Report_2026 (old)",
                onNameChange = {},
                onConfirm = {},
                onCancel = {},
                title = "Rename",
                confirmText = "Save",
                cancelText = "Cancel",
                label = "Name",
                isSaving = true,
            )
        }
    }
}

@PreviewTest
@Preview(
    name = "Name collision dialog",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = PREVIEW_WIDTH_PHONE_PART2,
)
@Composable
fun FoldioNameCollisionDialogPreview() {
    FoldioTheme(darkTheme = true) {
        DarkSurfacePart2 {
            FoldioNameCollisionDialog(
                existingName = "Q4 Report.pdf",
                existingExtension = "pdf",
                sizeLabel = "1.2 MB",
                onReplace = {},
                onKeepBoth = {},
                onSkip = {},
                onCancel = {},
            )
        }
    }
}

// ---------------------------------------------------------------------------
// Version components (FoldioVersionRow, FoldioVersionCell)
// ---------------------------------------------------------------------------

@PreviewTest
@Preview(
    name = "Version row - states",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = PREVIEW_WIDTH_PHONE_PART2,
)
@Composable
fun FoldioVersionRowPreview() {
    FoldioTheme(darkTheme = true) {
        DarkSurfacePart2 {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FoldioVersionRow(
                    versionLabel = "v5",
                    timestamp = "Tue, 6:08 PM",
                    deviceName = "MacBook Pro",
                    sizeLabel = "4.5 MB",
                    deviceKind = VersionDeviceKind.LAPTOP,
                    state = FoldioVersionState.CURRENT,
                    isPinned = false,
                    onClick = {},
                    onTogglePin = {},
                    onOpenActions = {},
                )
                FoldioVersionRow(
                    versionLabel = "v4",
                    timestamp = "Tue, 5:42 PM",
                    deviceName = "Pixel 7 Pro",
                    sizeLabel = "4.4 MB",
                    deviceKind = VersionDeviceKind.PHONE,
                    state = FoldioVersionState.PINNED,
                    isPinned = true,
                    onClick = {},
                    onTogglePin = {},
                    onOpenActions = {},
                )
                FoldioVersionRow(
                    versionLabel = "v3",
                    timestamp = "Tue, 4:18 PM",
                    deviceName = "MacBook Pro",
                    sizeLabel = "4.3 MB",
                    deviceKind = VersionDeviceKind.LAPTOP,
                    state = FoldioVersionState.CONFLICT,
                    isPinned = false,
                    onClick = {},
                    onTogglePin = {},
                    onOpenActions = {},
                )
                FoldioVersionRow(
                    versionLabel = "v2",
                    timestamp = "Mon, 9:15 AM",
                    deviceName = "iPad Pro",
                    sizeLabel = "4.2 MB",
                    deviceKind = VersionDeviceKind.TABLET,
                    state = FoldioVersionState.DEFAULT,
                    isPinned = false,
                    onClick = {},
                    onTogglePin = {},
                    onOpenActions = {},
                )
            }
        }
    }
}

@PreviewTest
@Preview(
    name = "Version cell — D1 pair",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
fun FoldioVersionCellPreview() {
    FoldioTheme(darkTheme = true) {
        DarkSurfacePart2 {
            // W5' D1 layout: two fluid-width cells split via Modifier.weight(1f),
            // non-interactive (onClick = null per design cache §1 DESIGN INTENT).
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FoldioVersionCell(
                    kind = VersionCellKind.YOURS,
                    deviceName = "Pixel 7 Pro",
                    deviceKind = VersionDeviceKind.PHONE,
                    timestamp = "Mar 15, 2:34 PM",
                    sizeLabel = "2.1 MB",
                    isSelected = false,
                    modifier = Modifier.weight(1f),
                )
                FoldioVersionCell(
                    kind = VersionCellKind.THEIRS,
                    deviceName = "MacBook Pro",
                    deviceKind = VersionDeviceKind.LAPTOP,
                    timestamp = "Mar 15, 3:12 PM",
                    sizeLabel = "2.3 MB",
                    isSelected = true,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

/**
 * W5' D2 single-cell preview — YOURS_LOCAL kind, fills available width, the
 * cell-side of the deleted-elsewhere flow. Mirrors Figma `1536:8742`.
 */
@PreviewTest
@Preview(
    name = "Version cell — D2 yours-local",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
fun FoldioVersionCellYoursLocalPreview() {
    FoldioTheme(darkTheme = true) {
        DarkSurfacePart2 {
            FoldioVersionCell(
                kind = VersionCellKind.YOURS_LOCAL,
                deviceName = "iPhone 15",
                deviceKind = VersionDeviceKind.PHONE,
                timestamp = "Mar 15, 4:18 PM",
                sizeLabel = "2.3 MB",
                isSelected = true,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

// ---------------------------------------------------------------------------
// W5' ConflictResolutionDialog goldens (Figma 1537:8727 / 1537:8754).
//
// Per EXT-011: the preview state fixtures previously lived as public top-level
// vals in production `ConflictResolutionDialog.kt`. They now live next door in
// `ConflictResolutionPreviewFixtures.kt` (same screenshotTest source set), and
// the goldens drive the production `ConflictResolutionDialog` composable
// directly — same pattern as the `FoldioDialog` goldens above, whose
// BasicAlertDialog wrapper renders inside the Compose Preview surface.
// ---------------------------------------------------------------------------

@PreviewTest
@Preview(
    name = "Conflict resolution — D1 EditEdit",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
fun ConflictResolutionDialogD1Preview() {
    FoldioTheme(darkTheme = true) {
        DarkSurfacePart2 {
            com.plcoding.foldio.conflicts.presentation.ConflictResolutionDialog(
                state = previewStateEditEdit,
                onAction = {},
            )
        }
    }
}

@PreviewTest
@Preview(
    name = "Conflict resolution — D2 DeletedElsewhere",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
fun ConflictResolutionDialogD2Preview() {
    FoldioTheme(darkTheme = true) {
        DarkSurfacePart2 {
            com.plcoding.foldio.conflicts.presentation.ConflictResolutionDialog(
                state = previewStateDeletedElsewhere,
                onAction = {},
            )
        }
    }
}

@PreviewTest
@Preview(
    name = "Conflict resolution — D1 loading",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
fun ConflictResolutionDialogD1LoadingPreview() {
    FoldioTheme(darkTheme = true) {
        DarkSurfacePart2 {
            com.plcoding.foldio.conflicts.presentation.ConflictResolutionDialog(
                state = previewStateLoadingD1,
                onAction = {},
            )
        }
    }
}

// fix-loop-2 — OFF-001: D1 + D2 offline goldens. The dialog renders an inline
// Warning banner between the subtitle and the version-cells when isOffline=true.

@PreviewTest
@Preview(
    name = "Conflict resolution — D1 EditEdit offline",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
fun ConflictResolutionDialogD1OfflinePreview() {
    FoldioTheme(darkTheme = true) {
        DarkSurfacePart2 {
            com.plcoding.foldio.conflicts.presentation.ConflictResolutionDialog(
                state = previewStateEditEditOffline,
                onAction = {},
            )
        }
    }
}

@PreviewTest
@Preview(
    name = "Conflict resolution — D2 DeletedElsewhere offline",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
fun ConflictResolutionDialogD2OfflinePreview() {
    FoldioTheme(darkTheme = true) {
        DarkSurfacePart2 {
            com.plcoding.foldio.conflicts.presentation.ConflictResolutionDialog(
                state = previewStateDeletedElsewhereOffline,
                onAction = {},
            )
        }
    }
}
