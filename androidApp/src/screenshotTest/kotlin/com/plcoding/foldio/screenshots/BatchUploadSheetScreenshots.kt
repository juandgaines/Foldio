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
import com.plcoding.foldio.core.designsystem.components.BatchUploadSheetContent
import com.plcoding.foldio.core.designsystem.theme.FoldioTheme
import com.plcoding.foldio.filemanagement.presentation.browser.BatchUploadState
import com.plcoding.foldio.filemanagement.presentation.browser.UploadRowState
import com.plcoding.foldio.filemanagement.presentation.browser.UploadRowStatus

// ---------------------------------------------------------------------------
// R5.2d — BatchUploadProgressSheet preview goldens
//
// 4 states per `docs/design-cache/r5-2d-batch-upload.md` §3 / AC-R5-2d-037 → 040:
//   1. All queued
//   2. Mid-progress (Done / Uploading 50% / Queued)
//   3. Mixed with failure (Done / Failed + Retry / Uploading)
//   4. All done (Cancel All absent; only Dismiss remains)
//
// We render `BatchUploadSheetContent` (the inner Column) directly rather
// than `BatchUploadProgressSheet` itself — the `ModalBottomSheet` wrapper
// paints a scrim + slide-up animation that confuses pixel diffs. This is
// the same pattern as `DesignSystemScreenshotsPart3.kt`'s sheet previews.
//
// Per `feedback_dark_only_this_iteration`, dark-mode-only this iteration.
// ---------------------------------------------------------------------------

private const val PREVIEW_WIDTH_SHEET = 390

@Composable
private fun SheetSurface(content: @Composable () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surfaceVariant) {
        Box(modifier = Modifier.padding(top = 12.dp)) {
            content()
        }
    }
}

/** Helper: build a BatchUploadState directly from a list of rows. */
private fun stateFrom(
    rows: List<UploadRowState>,
    isVisible: Boolean = true,
): BatchUploadState {
    val map = rows.associateBy { it.uploadId }
    return BatchUploadState.fromRows(rows = map, isVisible = isVisible)
}

// ---------------------------------------------------------------------------
// 1 — All queued (AC-R5-2d-037)
// ---------------------------------------------------------------------------

@PreviewTest
@Preview(
    name = "BatchUploadSheet - All queued - Dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = PREVIEW_WIDTH_SHEET,
    heightDp = 480,
)
@Composable
fun BatchUploadSheetAllQueuedDarkPreview() {
    FoldioTheme(darkTheme = true) {
        SheetSurface {
            BatchUploadSheetContent(
                state = stateFrom(
                    listOf(
                        UploadRowState("u-0", "banner_final.png", 0f, UploadRowStatus.Queued),
                        UploadRowState("u-1", "q1-report.pdf", 0f, UploadRowStatus.Queued),
                        UploadRowState("u-2", "voice-memo.m4a", 0f, UploadRowStatus.Queued),
                    ),
                ),
                onCancelAll = {},
                onCancelRow = {},
                onRetry = {},
                onDismiss = {},
            )
        }
    }
}

// ---------------------------------------------------------------------------
// 2 — Mid-progress (AC-R5-2d-038)
// ---------------------------------------------------------------------------

@PreviewTest
@Preview(
    name = "BatchUploadSheet - Mid-progress - Dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = PREVIEW_WIDTH_SHEET,
    heightDp = 480,
)
@Composable
fun BatchUploadSheetMidProgressDarkPreview() {
    FoldioTheme(darkTheme = true) {
        SheetSurface {
            BatchUploadSheetContent(
                state = stateFrom(
                    listOf(
                        UploadRowState("u-0", "banner_final.png", 1f, UploadRowStatus.Done),
                        UploadRowState("u-1", "q1-report.pdf", 0.5f, UploadRowStatus.Uploading),
                        UploadRowState("u-2", "voice-memo.m4a", 0f, UploadRowStatus.Queued),
                    ),
                ),
                onCancelAll = {},
                onCancelRow = {},
                onRetry = {},
                onDismiss = {},
            )
        }
    }
}

// ---------------------------------------------------------------------------
// 3 — Mixed with failure (AC-R5-2d-039)
// ---------------------------------------------------------------------------

@PreviewTest
@Preview(
    name = "BatchUploadSheet - Mixed with failure - Dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = PREVIEW_WIDTH_SHEET,
    heightDp = 520,
)
@Composable
fun BatchUploadSheetMixedFailureDarkPreview() {
    FoldioTheme(darkTheme = true) {
        SheetSurface {
            BatchUploadSheetContent(
                state = stateFrom(
                    listOf(
                        UploadRowState("u-0", "banner_final.png", 1f, UploadRowStatus.Done),
                        UploadRowState("u-1", "q1-report.pdf", 0.7f, UploadRowStatus.Failed),
                        UploadRowState("u-2", "voice-memo.m4a", 0.35f, UploadRowStatus.Uploading),
                    ),
                ),
                onCancelAll = {},
                onCancelRow = {},
                onRetry = {},
                onDismiss = {},
            )
        }
    }
}

// ---------------------------------------------------------------------------
// 4 — All done (AC-R5-2d-040)
//
// Verify: header reads "3 of 3 uploaded · 0 in progress"; Cancel All is
// ABSENT (no active rows); only Dismiss remains.
// ---------------------------------------------------------------------------

@PreviewTest
@Preview(
    name = "BatchUploadSheet - All done - Dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = PREVIEW_WIDTH_SHEET,
    heightDp = 480,
)
@Composable
fun BatchUploadSheetAllDoneDarkPreview() {
    FoldioTheme(darkTheme = true) {
        SheetSurface {
            BatchUploadSheetContent(
                state = stateFrom(
                    listOf(
                        UploadRowState("u-0", "banner_final.png", 1f, UploadRowStatus.Done),
                        UploadRowState("u-1", "q1-report.pdf", 1f, UploadRowStatus.Done),
                        UploadRowState("u-2", "voice-memo.m4a", 1f, UploadRowStatus.Done),
                    ),
                ),
                onCancelAll = {},
                onCancelRow = {},
                onRetry = {},
                onDismiss = {},
            )
        }
    }
}
