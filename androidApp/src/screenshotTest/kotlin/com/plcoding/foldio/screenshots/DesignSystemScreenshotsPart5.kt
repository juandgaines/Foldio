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
