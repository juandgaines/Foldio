package com.plcoding.foldio.screenshots

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.android.tools.screenshot.PreviewTest
import com.plcoding.foldio.core.designsystem.components.FileItemRow
import com.plcoding.foldio.core.designsystem.components.FileItemRowDragState
import com.plcoding.foldio.core.designsystem.components.FileItemRowSelection
import com.plcoding.foldio.core.designsystem.components.FileTypeIcon
import com.plcoding.foldio.core.designsystem.components.FoldioGridCard
import com.plcoding.foldio.core.designsystem.components.FoldioPaginationFooter
import com.plcoding.foldio.core.designsystem.components.FoldioProgressBar
import com.plcoding.foldio.core.designsystem.components.FoldioPullToRefreshRefreshingPreviewSurface
import com.plcoding.foldio.core.designsystem.components.FoldioSkeletonGridCardStatic
import com.plcoding.foldio.core.designsystem.components.FoldioSkeletonRowStatic
import com.plcoding.foldio.core.designsystem.components.ItemSyncStatus
import com.plcoding.foldio.core.designsystem.components.PaginationFooterState
import com.plcoding.foldio.core.designsystem.components.ProgressBarKind
import com.plcoding.foldio.core.designsystem.components.SyncStatusIndicator
import com.plcoding.foldio.core.designsystem.theme.FoldioTheme

// =============================================================================
// DS preview goldens — part 4: pagination footer (full state matrix),
// skeleton grid card, varied-width skeleton row block, pull-to-refresh
// caption.
//
// Split out from Part3 (~676 LOC) per the kmp-compose-screenshot file-size
// convention (Part3 + this part stays well under the 800-LOC cap). Dark-only
// per [[feedback_dark_only_this_iteration]]; static skeleton variants used so
// goldens are byte-stable — see FoldioSkeleton.kt header for the static-vs-
// animated rationale.
//
// Content-match per Phase D F1 ([[feedback_root_column_not_scaffold]] sibling
// finding): every text string a preview renders matches its Figma counterpart
// VERBATIM. Strings used:
//   - Pagination Loading footer: "Loading more…"            (Figma state 16)
//   - Pagination End footer:     "End of list · 128 items"  (Figma state 19)
//   - Pull-to-refresh caption:   "Refreshing…"              (Figma state 17)
//   - Skeleton variants:         no text content; n/a.
// =============================================================================

private const val PREVIEW_WIDTH_PHONE_PART4 = 411

@Composable
private fun DarkSurfacePart4(content: @Composable () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.background) {
        Box(modifier = Modifier.padding(16.dp)) {
            content()
        }
    }
}

// ---------------------------------------------------------------------------
// Skeleton row — 4-row block with varied width fractions, matching Figma
// `skeleton` (1165:3766) Kind=ListRow and Files browsing state 25
// (Skeleton · List, `1166:3747`). Varying width fractions across rows is the
// point of the new `titleWidthFraction` / `subtitleWidthFraction` parameters.
// ---------------------------------------------------------------------------

@PreviewTest
@Preview(
    name = "Skeleton row - 4-row varied block - Dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = PREVIEW_WIDTH_PHONE_PART4,
)
@Composable
fun FoldioSkeletonRowDarkPreview() {
    FoldioTheme(darkTheme = true) {
        DarkSurfacePart4 {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FoldioSkeletonRowStatic(
                    titleWidthFraction = 0.60f,
                    subtitleWidthFraction = 0.35f,
                )
                FoldioSkeletonRowStatic(
                    titleWidthFraction = 0.85f,
                    subtitleWidthFraction = 0.45f,
                )
                FoldioSkeletonRowStatic(
                    titleWidthFraction = 0.45f,
                    subtitleWidthFraction = 0.30f,
                )
                FoldioSkeletonRowStatic(
                    titleWidthFraction = 0.65f,
                    subtitleWidthFraction = 0.40f,
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Skeleton grid card — 2×2 grid matching Figma `skeleton` (1165:3766)
// Kind=GridTile and Files browsing state 26 (Skeleton · Grid, `1166:3841`).
// Each card mirrors `FoldioGridCard` shape: outer rounded fill + inner
// icon-tile placeholder + bottom caption-line placeholder.
// ---------------------------------------------------------------------------

@PreviewTest
@Preview(
    name = "Skeleton grid card - 2x2 - Dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = PREVIEW_WIDTH_PHONE_PART4,
)
@Composable
fun FoldioSkeletonGridCardDarkPreview() {
    FoldioTheme(darkTheme = true) {
        DarkSurfacePart4 {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    FoldioSkeletonGridCardStatic()
                    FoldioSkeletonGridCardStatic()
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    FoldioSkeletonGridCardStatic()
                    FoldioSkeletonGridCardStatic()
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Pagination footer · Idle — Figma `pagination-footer` (1154:2592) state Idle
// + Files browsing state 18 (`1160:3112`). Renders the "Load more" ghost
// button (the existing IDLE behaviour). The shared preview in
// DesignSystemScreenshots.kt covers all three states stacked; this preview
// isolates Idle for a per-state golden surface.
// ---------------------------------------------------------------------------

@PreviewTest
@Preview(
    name = "Pagination footer - Idle - Dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = PREVIEW_WIDTH_PHONE_PART4,
)
@Composable
fun FoldioPaginationFooterIdleDarkPreview() {
    FoldioTheme(darkTheme = true) {
        DarkSurfacePart4 {
            FoldioPaginationFooter(
                state = PaginationFooterState.IDLE,
                onLoadMore = {},
            )
        }
    }
}

// ---------------------------------------------------------------------------
// Pagination footer · Loading — Figma `pagination-footer` (1154:2592) state
// Loading + Files browsing state 16 (`1157:2977`). Spinner + "Loading more…"
// text, verbatim per Figma (F1).
// ---------------------------------------------------------------------------

@PreviewTest
@Preview(
    name = "Pagination footer - Loading - Dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = PREVIEW_WIDTH_PHONE_PART4,
)
@Composable
fun FoldioPaginationFooterLoadingDarkPreview() {
    FoldioTheme(darkTheme = true) {
        DarkSurfacePart4 {
            FoldioPaginationFooter(state = PaginationFooterState.LOADING)
        }
    }
}

// ---------------------------------------------------------------------------
// Pagination footer · End — Figma `pagination-footer` (1154:2592) state End
// + Files browsing state 19 (`1160:3233`). "End of list · 128 items" verbatim
// per Figma (F1).
// ---------------------------------------------------------------------------

@PreviewTest
@Preview(
    name = "Pagination footer - End - Dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = PREVIEW_WIDTH_PHONE_PART4,
)
@Composable
fun FoldioPaginationFooterEndDarkPreview() {
    FoldioTheme(darkTheme = true) {
        DarkSurfacePart4 {
            FoldioPaginationFooter(
                state = PaginationFooterState.END,
                totalItemCount = 128,
            )
        }
    }
}

// ---------------------------------------------------------------------------
// Pull-to-refresh · Refreshing — Figma `pull-to-refresh` (1155:2596) state
// Refreshing + Files browsing state 17 (`1164:4859`).
//
// `PullToRefreshBox` does not paint into a layoutlib preview window — it
// requires a real Compose window for the gesture and indicator. The
// preview-only surface [FoldioPullToRefreshRefreshingPreviewSurface] renders
// the caption-pill portion of the Refreshing state so the golden captures
// the brand color + caption text. "Refreshing…" verbatim per Figma (F1).
// ---------------------------------------------------------------------------

@PreviewTest
@Preview(
    name = "Pull-to-refresh - Refreshing - Dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = PREVIEW_WIDTH_PHONE_PART4,
    heightDp = 200,
)
@Composable
fun FoldioPullToRefreshRefreshingDarkPreview() {
    FoldioTheme(darkTheme = true) {
        DarkSurfacePart4 {
            FoldioPullToRefreshRefreshingPreviewSurface()
        }
    }
}

// =============================================================================
// Phase E PR-3 — FileItemRow + FoldioGridCard variant expansion.
//
// Covers the Kind × Selection × ContextMenu × Drag subset of Figma
// `file-list-item · v2` (1375:8169) and `grid-card` (1120:1608) declared
// variants. Sync axis is PR-4's domain and intentionally absent.
//
// Content per Phase D F1 — verbatim from Files browsing state screenshots:
//   - File row name      : "banner_final.png"          (states 1, 4, 35, 36)
//   - File row metadata  : "Design · 2.1 MB · Today"   (states 1, 4)
//   - Folder row name    : "Design Assets"             (states 1, 4, 36)
//   - Folder row metadata: "12 files · Yesterday"      (states 1, 4)
//   - Drop-valid override: "Drop to move here"         (state 36)
//   - Drop-invalid over. : "Can't move here"           (state 37)
//   - Grid file name     : "hero_banner.png"           (state 21)
//   - Grid file metadata : "Design · 2.1 MB · Today"   (mirrors list)
//   - Grid folder name   : "Documents"                 (state 21)
//   - Grid folder meta.  : "12 files · Yesterday"      (mirrors list)
// =============================================================================

private const val FILE_ROW_NAME = "banner_final.png"
private const val FILE_ROW_METADATA = "Design · 2.1 MB · Today"
private const val FOLDER_ROW_NAME = "Design Assets"
private const val FOLDER_ROW_METADATA = "12 files · Yesterday"
private const val GRID_FILE_NAME = "hero_banner.png"
private const val GRID_FOLDER_NAME = "Documents"

@Composable
private fun FileRowIcon(isFolder: Boolean) {
    FileTypeIcon(
        isFolder = isFolder,
        extension = if (isFolder) null else "png",
    )
}

// ---------------------------------------------------------------------------
// FileItemRow · Selection=Unchecked (File) — selection mode active, this row
// not chosen. Matches state 4 `1139:1954` (Multi-select) row variant.
// ---------------------------------------------------------------------------

@PreviewTest
@Preview(
    name = "FileItemRow - File - Selection Unchecked - Dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = PREVIEW_WIDTH_PHONE_PART4,
)
@Composable
fun FileItemRowFileSelectionUncheckedDarkPreview() {
    FoldioTheme(darkTheme = true) {
        DarkSurfacePart4 {
            FileItemRow(
                icon = { FileRowIcon(isFolder = false) },
                name = FILE_ROW_NAME,
                metadata = FILE_ROW_METADATA,
                onClick = {},
                onOverflowClick = {},
                onLongPress = {},
                selection = FileItemRowSelection.Unchecked,
                onSelectionToggle = {},
            )
        }
    }
}

// ---------------------------------------------------------------------------
// FileItemRow · Selection=Unchecked (Folder) — selection mode active, folder
// not chosen. Matches state 4 folder-row variant.
// ---------------------------------------------------------------------------

@PreviewTest
@Preview(
    name = "FileItemRow - Folder - Selection Unchecked - Dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = PREVIEW_WIDTH_PHONE_PART4,
)
@Composable
fun FileItemRowFolderSelectionUncheckedDarkPreview() {
    FoldioTheme(darkTheme = true) {
        DarkSurfacePart4 {
            FileItemRow(
                icon = { FileRowIcon(isFolder = true) },
                name = FOLDER_ROW_NAME,
                metadata = FOLDER_ROW_METADATA,
                onClick = {},
                onOverflowClick = {},
                onLongPress = {},
                selection = FileItemRowSelection.Unchecked,
                onSelectionToggle = {},
            )
        }
    }
}

// ---------------------------------------------------------------------------
// FileItemRow · ContextMenu=Active (File) — row tinted with surfaceVariant
// while the kebab popup is open. Matches state 3 `1139:1810` background row
// styling.
// ---------------------------------------------------------------------------

@PreviewTest
@Preview(
    name = "FileItemRow - ContextMenu Active - Dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = PREVIEW_WIDTH_PHONE_PART4,
)
@Composable
fun FileItemRowContextMenuActiveDarkPreview() {
    FoldioTheme(darkTheme = true) {
        DarkSurfacePart4 {
            FileItemRow(
                icon = { FileRowIcon(isFolder = false) },
                name = FILE_ROW_NAME,
                metadata = FILE_ROW_METADATA,
                onClick = {},
                onOverflowClick = {},
                onLongPress = {},
                isContextMenuOpen = true,
            )
        }
    }
}

// ---------------------------------------------------------------------------
// FileItemRow · Drag=Pickup — this row is being dragged. Matches state 35
// `1167:4549` (Drag · Pickup). Reduced alpha + neutral outline.
// ---------------------------------------------------------------------------

@PreviewTest
@Preview(
    name = "FileItemRow - Drag Pickup - Dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = PREVIEW_WIDTH_PHONE_PART4,
)
@Composable
fun FileItemRowDragPickupDarkPreview() {
    FoldioTheme(darkTheme = true) {
        DarkSurfacePart4 {
            FileItemRow(
                icon = { FileRowIcon(isFolder = false) },
                name = FILE_ROW_NAME,
                metadata = FILE_ROW_METADATA,
                onClick = {},
                onOverflowClick = {},
                onLongPress = {},
                dragState = FileItemRowDragState.Pickup,
            )
        }
    }
}

// ---------------------------------------------------------------------------
// FileItemRow · Drag=DropValid — this row is a valid drop target. Matches
// state 36 `1167:4648` (Drag · Valid target hover). Primary-tinted border
// + "Drop to move here" metadata override per Figma copy.
// ---------------------------------------------------------------------------

@PreviewTest
@Preview(
    name = "FileItemRow - Drag DropValid - Dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = PREVIEW_WIDTH_PHONE_PART4,
)
@Composable
fun FileItemRowDragDropValidDarkPreview() {
    FoldioTheme(darkTheme = true) {
        DarkSurfacePart4 {
            FileItemRow(
                icon = { FileRowIcon(isFolder = true) },
                name = FOLDER_ROW_NAME,
                metadata = FOLDER_ROW_METADATA,
                onClick = {},
                onOverflowClick = {},
                onLongPress = {},
                dragState = FileItemRowDragState.DropValid,
                dragOverrideMetadata = "Drop to move here",
            )
        }
    }
}

// ---------------------------------------------------------------------------
// FileItemRow · Drag=DropInvalid — this row is NOT a valid drop target.
// Matches state 37 `1167:4740` (Drag · Invalid target). Error-tinted border
// + "Can't move here" metadata override per Figma copy.
// ---------------------------------------------------------------------------

@PreviewTest
@Preview(
    name = "FileItemRow - Drag DropInvalid - Dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = PREVIEW_WIDTH_PHONE_PART4,
)
@Composable
fun FileItemRowDragDropInvalidDarkPreview() {
    FoldioTheme(darkTheme = true) {
        DarkSurfacePart4 {
            FileItemRow(
                icon = { FileRowIcon(isFolder = true) },
                name = FOLDER_ROW_NAME,
                metadata = FOLDER_ROW_METADATA,
                onClick = {},
                onOverflowClick = {},
                onLongPress = {},
                dragState = FileItemRowDragState.DropInvalid,
                dragOverrideMetadata = "Can't move here",
            )
        }
    }
}

// ---------------------------------------------------------------------------
// FileItemRow · Multi-select composite — one Checked + one Unchecked row
// side-by-side mirroring state 4 `1139:1954`. Locks the visual contrast
// between the two Selection states in a single golden.
// ---------------------------------------------------------------------------

@PreviewTest
@Preview(
    name = "FileItemRow - Multi-select composite - Dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = PREVIEW_WIDTH_PHONE_PART4,
)
@Composable
fun FileItemRowMultiSelectCompositeDarkPreview() {
    FoldioTheme(darkTheme = true) {
        DarkSurfacePart4 {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FileItemRow(
                    icon = { FileRowIcon(isFolder = true) },
                    name = FOLDER_ROW_NAME,
                    metadata = FOLDER_ROW_METADATA,
                    onClick = {},
                    onOverflowClick = {},
                    onLongPress = {},
                    selection = FileItemRowSelection.Checked,
                    onSelectionToggle = {},
                )
                FileItemRow(
                    icon = { FileRowIcon(isFolder = false) },
                    name = FILE_ROW_NAME,
                    metadata = FILE_ROW_METADATA,
                    onClick = {},
                    onOverflowClick = {},
                    onLongPress = {},
                    selection = FileItemRowSelection.Unchecked,
                    onSelectionToggle = {},
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------
// FoldioGridCard · Kind=File, State=Default — baseline grid tile. Matches
// state 2 `1139:1727` (Grid View) + state 21 `1160:3452` unselected tiles.
// ---------------------------------------------------------------------------

@PreviewTest
@Preview(
    name = "FoldioGridCard - File Default - Dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = PREVIEW_WIDTH_PHONE_PART4,
)
@Composable
fun FoldioGridCardFileDefaultDarkPreview() {
    FoldioTheme(darkTheme = true) {
        DarkSurfacePart4 {
            FoldioGridCard(
                icon = { FileRowIcon(isFolder = false) },
                name = GRID_FILE_NAME,
                metadata = FILE_ROW_METADATA,
                onClick = {},
                onLongPress = {},
                onOverflowClick = {},
            )
        }
    }
}

// ---------------------------------------------------------------------------
// FoldioGridCard · Kind=File, State=Selected — primary-tinted border + check
// pill anchored top-left. Matches state 21 `1160:3452` selected tiles.
// ---------------------------------------------------------------------------

@PreviewTest
@Preview(
    name = "FoldioGridCard - File Selected - Dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = PREVIEW_WIDTH_PHONE_PART4,
)
@Composable
fun FoldioGridCardFileSelectedDarkPreview() {
    FoldioTheme(darkTheme = true) {
        DarkSurfacePart4 {
            FoldioGridCard(
                icon = { FileRowIcon(isFolder = false) },
                name = GRID_FILE_NAME,
                metadata = FILE_ROW_METADATA,
                onClick = {},
                onLongPress = {},
                isSelected = true,
                onOverflowClick = {},
            )
        }
    }
}

// ---------------------------------------------------------------------------
// FoldioGridCard · Kind=Folder, State=Default — baseline folder tile. Matches
// state 21 unselected folder tile (Documents).
// ---------------------------------------------------------------------------

@PreviewTest
@Preview(
    name = "FoldioGridCard - Folder Default - Dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = PREVIEW_WIDTH_PHONE_PART4,
)
@Composable
fun FoldioGridCardFolderDefaultDarkPreview() {
    FoldioTheme(darkTheme = true) {
        DarkSurfacePart4 {
            FoldioGridCard(
                icon = { FileRowIcon(isFolder = true) },
                name = GRID_FOLDER_NAME,
                metadata = FOLDER_ROW_METADATA,
                onClick = {},
                onLongPress = {},
                onOverflowClick = {},
            )
        }
    }
}

// ---------------------------------------------------------------------------
// FoldioGridCard · Kind=Folder, State=Selected — selected folder tile.
// Matches state 21 selected folder tile.
// ---------------------------------------------------------------------------

@PreviewTest
@Preview(
    name = "FoldioGridCard - Folder Selected - Dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = PREVIEW_WIDTH_PHONE_PART4,
)
@Composable
fun FoldioGridCardFolderSelectedDarkPreview() {
    FoldioTheme(darkTheme = true) {
        DarkSurfacePart4 {
            FoldioGridCard(
                icon = { FileRowIcon(isFolder = true) },
                name = GRID_FOLDER_NAME,
                metadata = FOLDER_ROW_METADATA,
                onClick = {},
                onLongPress = {},
                isSelected = true,
                onOverflowClick = {},
            )
        }
    }
}

// ---------------------------------------------------------------------------
// FoldioSyncBadge — Figma `sync-badge` (1001:472). 12 states at 20dp; tints
// from MaterialTheme.colorScheme + extended.* per [[feedback_extended_colors_pattern]].
// One golden per state so the designer audit can pixel-compare each variant
// against the Figma atom (ds-sync-badge.png) in isolation. Content-match
// (Phase D F1) is N/A for these atoms — they carry no text, only an
// accessibility contentDescription that is invisible to the pixel diff.
// ---------------------------------------------------------------------------

@PreviewTest
@Preview(
    name = "FoldioSyncBadge - Synced - Dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = PREVIEW_WIDTH_PHONE_PART4,
)
@Composable
fun FoldioSyncBadgeSyncedDarkPreview() {
    FoldioTheme(darkTheme = true) {
        DarkSurfacePart4 {
            SyncStatusIndicator(syncStatus = ItemSyncStatus.SYNCED)
        }
    }
}

@PreviewTest
@Preview(
    name = "FoldioSyncBadge - Available - Dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = PREVIEW_WIDTH_PHONE_PART4,
)
@Composable
fun FoldioSyncBadgeAvailableDarkPreview() {
    FoldioTheme(darkTheme = true) {
        DarkSurfacePart4 {
            SyncStatusIndicator(syncStatus = ItemSyncStatus.AVAILABLE)
        }
    }
}

@PreviewTest
@Preview(
    name = "FoldioSyncBadge - Unavailable - Dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = PREVIEW_WIDTH_PHONE_PART4,
)
@Composable
fun FoldioSyncBadgeUnavailableDarkPreview() {
    FoldioTheme(darkTheme = true) {
        DarkSurfacePart4 {
            SyncStatusIndicator(syncStatus = ItemSyncStatus.UNAVAILABLE)
        }
    }
}

@PreviewTest
@Preview(
    name = "FoldioSyncBadge - Syncing - Dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = PREVIEW_WIDTH_PHONE_PART4,
)
@Composable
fun FoldioSyncBadgeSyncingDarkPreview() {
    FoldioTheme(darkTheme = true) {
        DarkSurfacePart4 {
            SyncStatusIndicator(syncStatus = ItemSyncStatus.SYNCING)
        }
    }
}

@PreviewTest
@Preview(
    name = "FoldioSyncBadge - Uploading - Dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = PREVIEW_WIDTH_PHONE_PART4,
)
@Composable
fun FoldioSyncBadgeUploadingDarkPreview() {
    FoldioTheme(darkTheme = true) {
        DarkSurfacePart4 {
            SyncStatusIndicator(syncStatus = ItemSyncStatus.UPLOADING)
        }
    }
}

@PreviewTest
@Preview(
    name = "FoldioSyncBadge - UploadQueued - Dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = PREVIEW_WIDTH_PHONE_PART4,
)
@Composable
fun FoldioSyncBadgeUploadQueuedDarkPreview() {
    FoldioTheme(darkTheme = true) {
        DarkSurfacePart4 {
            SyncStatusIndicator(syncStatus = ItemSyncStatus.UPLOAD_QUEUED)
        }
    }
}

@PreviewTest
@Preview(
    name = "FoldioSyncBadge - Error - Dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = PREVIEW_WIDTH_PHONE_PART4,
)
@Composable
fun FoldioSyncBadgeErrorDarkPreview() {
    FoldioTheme(darkTheme = true) {
        DarkSurfacePart4 {
            SyncStatusIndicator(syncStatus = ItemSyncStatus.ERROR)
        }
    }
}

@PreviewTest
@Preview(
    name = "FoldioSyncBadge - Conflict - Dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = PREVIEW_WIDTH_PHONE_PART4,
)
@Composable
fun FoldioSyncBadgeConflictDarkPreview() {
    FoldioTheme(darkTheme = true) {
        DarkSurfacePart4 {
            SyncStatusIndicator(syncStatus = ItemSyncStatus.CONFLICT)
        }
    }
}

@PreviewTest
@Preview(
    name = "FoldioSyncBadge - Downloading - Dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = PREVIEW_WIDTH_PHONE_PART4,
)
@Composable
fun FoldioSyncBadgeDownloadingDarkPreview() {
    FoldioTheme(darkTheme = true) {
        DarkSurfacePart4 {
            SyncStatusIndicator(syncStatus = ItemSyncStatus.DOWNLOADING)
        }
    }
}

@PreviewTest
@Preview(
    name = "FoldioSyncBadge - DownloadFailed - Dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = PREVIEW_WIDTH_PHONE_PART4,
)
@Composable
fun FoldioSyncBadgeDownloadFailedDarkPreview() {
    FoldioTheme(darkTheme = true) {
        DarkSurfacePart4 {
            SyncStatusIndicator(syncStatus = ItemSyncStatus.DOWNLOAD_FAILED)
        }
    }
}

@PreviewTest
@Preview(
    name = "FoldioSyncBadge - DownloadQueued - Dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = PREVIEW_WIDTH_PHONE_PART4,
)
@Composable
fun FoldioSyncBadgeDownloadQueuedDarkPreview() {
    FoldioTheme(darkTheme = true) {
        DarkSurfacePart4 {
            SyncStatusIndicator(syncStatus = ItemSyncStatus.DOWNLOAD_QUEUED)
        }
    }
}

@PreviewTest
@Preview(
    name = "FoldioSyncBadge - Stale - Dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = PREVIEW_WIDTH_PHONE_PART4,
)
@Composable
fun FoldioSyncBadgeStaleDarkPreview() {
    FoldioTheme(darkTheme = true) {
        DarkSurfacePart4 {
            // #197 — STALE renders an `outline` plate with a `?` glyph (forward-
            // compat: the mapper never emits it until a freshness signal lands).
            SyncStatusIndicator(syncStatus = ItemSyncStatus.STALE)
        }
    }
}

// ---------------------------------------------------------------------------
// FoldioProgressBar — Figma `progress-bar` (1546:8774). 2 kinds: Default
// (primary indicator) and Critical (error indicator). Content-match
// (Phase D F1): captions surrounding the bar mirror Files-browsing state 48
// "Download · In flight" — the in-flight row metadata
//   title    = "banner_final.png"
//   subtitle = "Design · 2.1 MB · 42%"
// The Critical preview reuses the same metadata string verbatim — the only
// pixel-level difference is the bar's tint (primary vs error).
// ---------------------------------------------------------------------------

private const val PROGRESS_TITLE = "banner_final.png"
private const val PROGRESS_SUBTITLE = "Design · 2.1 MB · 42%"
private const val PROGRESS_VALUE = 0.42f

@PreviewTest
@Preview(
    name = "FoldioProgressBar - Default - Dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = PREVIEW_WIDTH_PHONE_PART4,
)
@Composable
fun FoldioProgressBarDefaultDarkPreview() {
    FoldioTheme(darkTheme = true) {
        DarkSurfacePart4 {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(text = PROGRESS_TITLE, style = MaterialTheme.typography.bodyMedium)
                Text(text = PROGRESS_SUBTITLE, style = MaterialTheme.typography.bodySmall)
                FoldioProgressBar(progress = PROGRESS_VALUE)
            }
        }
    }
}

@PreviewTest
@Preview(
    name = "FoldioProgressBar - Critical - Dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = PREVIEW_WIDTH_PHONE_PART4,
)
@Composable
fun FoldioProgressBarCriticalDarkPreview() {
    FoldioTheme(darkTheme = true) {
        DarkSurfacePart4 {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(text = PROGRESS_TITLE, style = MaterialTheme.typography.bodyMedium)
                Text(text = PROGRESS_SUBTITLE, style = MaterialTheme.typography.bodySmall)
                FoldioProgressBar(progress = PROGRESS_VALUE, kind = ProgressBarKind.CRITICAL)
            }
        }
    }
}
