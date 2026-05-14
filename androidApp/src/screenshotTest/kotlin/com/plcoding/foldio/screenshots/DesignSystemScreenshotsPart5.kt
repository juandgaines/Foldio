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
import com.plcoding.foldio.core.designsystem.components.FileTypeIcon
import com.plcoding.foldio.core.designsystem.components.FoldioDragOverlay
import com.plcoding.foldio.core.designsystem.components.FoldioDragOverlayContent
import com.plcoding.foldio.core.designsystem.components.FoldioSnackbar
import com.plcoding.foldio.core.designsystem.components.FoldioSnackbarKind
import com.plcoding.foldio.core.designsystem.components.SnackbarAction
import com.plcoding.foldio.core.designsystem.theme.FoldioTheme

// =============================================================================
// DS preview goldens — part 5: FoldioDragOverlay (Phase E PR-6).
//
// Split out from Part4 (~865 LOC after PR-3) per the kmp-compose-screenshot
// file-size convention (800-LOC soft cap). Dark-only per
// [[feedback_dark_only_this_iteration]].
//
// FIGMA GAP. The drag-overlay chip is NOT drawn at DS-atom level in Figma
// (see docs/design-cache/files-browsing.md § "Pending Figma gaps" #1). State
// 35 (`1167:4549`) shows the in-place row's semi-transparent Pickup state;
// state 38 (`1167:4832`) shows the post-drop "Moved to Archive" snackbar.
// Neither shows the floating chip. The atom is invented per Material drag
// conventions until the design lead adds a frame.
//
// Content-match per Phase D F1 ([[feedback_root_column_not_scaffold]] sibling
// finding): every text string a preview renders matches the Figma drag-state
// row content VERBATIM where applicable, and uses content consistent with the
// states 35–38 narrative. Strings used:
//   - Single file chip name : "banner_final.png"  (matches state 35 row, also
//                                                  Part4 FileItemRow drag previews)
//   - Single folder chip    : "Design Assets"     (matches state 35 folder rows)
//   - Bulk chip label       : "3 items"           (matches state 4 multi-select
//                                                  3-of-5 narrative; a drag
//                                                  initiated from multi-select)
// =============================================================================

private const val PREVIEW_WIDTH_PHONE_PART5 = 411
private const val SINGLE_FILE_NAME = "banner_final.png"
private const val SINGLE_FOLDER_NAME = "Design Assets"
private const val BULK_DRAG_COUNT = 3

@Composable
private fun DarkSurfacePart5(content: @Composable () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.background) {
        Box(modifier = Modifier.padding(24.dp)) {
            content()
        }
    }
}

// ---------------------------------------------------------------------------
// FoldioDragOverlay · Single content (file). Floating chip during the drag
// of `banner_final.png`. Phase E PR-6, Figma drag-axis states 35–38 (no
// frame; invented).
// ---------------------------------------------------------------------------

@PreviewTest
@Preview(
    name = "Drag overlay - Single file - Dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = PREVIEW_WIDTH_PHONE_PART5,
)
@Composable
fun FoldioDragOverlaySingleDarkPreview() {
    FoldioTheme(darkTheme = true) {
        DarkSurfacePart5 {
            FoldioDragOverlay(
                content = FoldioDragOverlayContent.Single(
                    name = SINGLE_FILE_NAME,
                    icon = {
                        FileTypeIcon(isFolder = false, extension = "png")
                    },
                ),
            )
        }
    }
}

// ---------------------------------------------------------------------------
// FoldioDragOverlay · Single content (folder). Folder-being-dragged variant.
// ---------------------------------------------------------------------------

@PreviewTest
@Preview(
    name = "Drag overlay - Single folder - Dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = PREVIEW_WIDTH_PHONE_PART5,
)
@Composable
fun FoldioDragOverlaySingleFolderDarkPreview() {
    FoldioTheme(darkTheme = true) {
        DarkSurfacePart5 {
            FoldioDragOverlay(
                content = FoldioDragOverlayContent.Single(
                    name = SINGLE_FOLDER_NAME,
                    icon = {
                        FileTypeIcon(isFolder = true, extension = null)
                    },
                ),
            )
        }
    }
}

// ---------------------------------------------------------------------------
// FoldioDragOverlay · Bulk content. N=3 — matches state 4 multi-select
// (3-of-5) narrative when the user kicks off a drag from a multi-selection.
// ---------------------------------------------------------------------------

@PreviewTest
@Preview(
    name = "Drag overlay - Bulk 3 items - Dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = PREVIEW_WIDTH_PHONE_PART5,
)
@Composable
fun FoldioDragOverlayBulkDarkPreview() {
    FoldioTheme(darkTheme = true) {
        DarkSurfacePart5 {
            FoldioDragOverlay(
                content = FoldioDragOverlayContent.Bulk(
                    itemCount = BULK_DRAG_COUNT,
                ),
            )
        }
    }
}

// =============================================================================
// Phase E PR-7 — FoldioSnackbar per-Figma-state goldens.
//
// FoldioSnackbar already ships all 6 kinds (SUCCESS / RECONNECT / ERROR / INFO /
// MOVE / BULK_PARTIAL) and the existing composite preview in Part1
// (FoldioSnackbarKindsPreview) proves they render. These previews lock in the
// individual Figma-state CONTENT TEMPLATES — the message-string variety that
// the composite doesn't cover — so future audits can diff one variant at a
// time. Content-match per Phase D F1.
//
// Mapping to Figma states (1139:1595):
//   31  1166:4289  Flow · Undo snackbar           -> MOVE         + Undo
//   34  1167:4451  Flow · Kept both · snackbar    -> INFO         + Dismiss
//   40  1173:4930  Bulk partial · outcome         -> BULK_PARTIAL + Retry
//   43  1173:5218  Copy · Pasted · snackbar       -> SUCCESS
//   46  1177:5517  Move · Outcome snackbar        -> MOVE         + Undo
//   49  1180:5761  Download · Complete · snackbar -> SUCCESS
//
// T4 (Tablet Move outcome) and L4 (Landscape Download complete) use the same
// content template as 46 / 49 respectively — the snackbar atom itself is
// positionless, so tablet / landscape variants are a host-layout concern, not
// a separate atom variant. Skipped here; flow-integration PRs own positioning.
// =============================================================================

@PreviewTest
@Preview(
    name = "Snackbar - Move Undo - Dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = PREVIEW_WIDTH_PHONE_PART5,
)
@Composable
fun FoldioSnackbarMoveUndoDarkPreview() {
    FoldioTheme(darkTheme = true) {
        DarkSurfacePart5 {
            FoldioSnackbar(
                message = "Moved to Archive",
                kind = FoldioSnackbarKind.MOVE,
                action = SnackbarAction(label = "Undo", onClick = {}),
            )
        }
    }
}

@PreviewTest
@Preview(
    name = "Snackbar - Kept both - Dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = PREVIEW_WIDTH_PHONE_PART5,
)
@Composable
fun FoldioSnackbarKeptBothDarkPreview() {
    FoldioTheme(darkTheme = true) {
        DarkSurfacePart5 {
            FoldioSnackbar(
                message = "Kept both — saving as interview-copy.mp3",
                kind = FoldioSnackbarKind.INFO,
                action = SnackbarAction(label = "Dismiss", onClick = {}),
            )
        }
    }
}

@PreviewTest
@Preview(
    name = "Snackbar - Bulk partial - Dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = PREVIEW_WIDTH_PHONE_PART5,
)
@Composable
fun FoldioSnackbarBulkPartialDarkPreview() {
    FoldioTheme(darkTheme = true) {
        DarkSurfacePart5 {
            FoldioSnackbar(
                message = "2 of 3 deleted · 1 failed",
                kind = FoldioSnackbarKind.BULK_PARTIAL,
                action = SnackbarAction(label = "Retry", onClick = {}),
            )
        }
    }
}

@PreviewTest
@Preview(
    name = "Snackbar - Copy success - Dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = PREVIEW_WIDTH_PHONE_PART5,
)
@Composable
fun FoldioSnackbarCopySuccessDarkPreview() {
    FoldioTheme(darkTheme = true) {
        DarkSurfacePart5 {
            FoldioSnackbar(
                message = "Copied to Assets",
                kind = FoldioSnackbarKind.SUCCESS,
            )
        }
    }
}

@PreviewTest
@Preview(
    name = "Snackbar - Move bulk Undo - Dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = PREVIEW_WIDTH_PHONE_PART5,
)
@Composable
fun FoldioSnackbarMoveBulkUndoDarkPreview() {
    FoldioTheme(darkTheme = true) {
        DarkSurfacePart5 {
            FoldioSnackbar(
                message = "Moved 3 items to Archive",
                kind = FoldioSnackbarKind.MOVE,
                action = SnackbarAction(label = "Undo", onClick = {}),
            )
        }
    }
}

@PreviewTest
@Preview(
    name = "Snackbar - Download complete - Dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = PREVIEW_WIDTH_PHONE_PART5,
)
@Composable
fun FoldioSnackbarDownloadCompleteDarkPreview() {
    FoldioTheme(darkTheme = true) {
        DarkSurfacePart5 {
            FoldioSnackbar(
                message = "3 files downloaded · Available offline",
                kind = FoldioSnackbarKind.SUCCESS,
            )
        }
    }
}
