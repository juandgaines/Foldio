package com.plcoding.foldio.screenshots

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.android.tools.screenshot.PreviewTest
import com.plcoding.foldio.core.designsystem.components.FoldioPaginationFooter
import com.plcoding.foldio.core.designsystem.components.FoldioPullToRefreshRefreshingPreviewSurface
import com.plcoding.foldio.core.designsystem.components.FoldioSkeletonGridCardStatic
import com.plcoding.foldio.core.designsystem.components.FoldioSkeletonRowStatic
import com.plcoding.foldio.core.designsystem.components.PaginationFooterState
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
