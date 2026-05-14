package com.plcoding.foldio.core.designsystem.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.plcoding.foldio.core.designsystem.modifier.foldioShimmer
import foldio.composeapp.generated.resources.Res
import foldio.composeapp.generated.resources.ds_skeleton_loading_a11y
import org.jetbrains.compose.resources.stringResource

// =============================================================================
// FoldioSkeleton — list-row + grid-card placeholders per Figma `skeleton`
// (1165:3766). Two render strategies live side by side:
//
//  - `FoldioSkeletonRow` / `FoldioSkeletonGridCard` / `FoldioSkeletonTile`
//    (animated): production placeholders. Each rect draws a flat
//    `surfaceVariant` fill and applies `Modifier.foldioShimmer()` on top so
//    a soft highlight sweeps across the rect on a 1.4s loop. The shimmer
//    modifier short-circuits in `LocalInspectionMode`, so screenshot
//    goldens capture the stable flat base — no animated phase to flake on.
//
//  - `FoldioSkeletonRowStatic` / `FoldioSkeletonGridCardStatic` (static):
//    explicit non-shimmering variant. Useful when a caller needs to render a
//    placeholder where animation would distract (e.g. a transient state
//    captured inside a larger screenshot scenario). Goldens for these
//    variants are byte-identical to the animated variants under inspection
//    mode, but the explicit API documents intent.
//
// Width fractions on the row are exposed so callers can pseudo-vary 4 rows in
// a skeleton block (e.g. 0.6 / 0.85 / 0.45 / 0.65 to mirror Figma state 25).
// All rectangles are sized to mirror `FoldioFileRow` (72dp tall, 40dp icon
// tile) and `FoldioGridCard` (170dp square, inner 56dp icon tile + bottom
// caption rect) so the skeleton-to-real-data swap does not cause layout shift.
//
// Accessibility: the root container of every skeleton variant carries
// `contentDescription = "Loading"` and `liveRegion = Polite` so TalkBack
// announces the loading state once when the skeleton appears. Per-rectangle
// descriptions would flood the screen reader and are intentionally absent.
// =============================================================================

/**
 * 390x72 list-row skeleton per Figma `skeleton` (1165:3766, Kind=ListRow).
 * Mirrors [FoldioFileRow]'s shape: 40dp icon block + name placeholder + metadata
 * placeholder. A shimmer sweep is overlaid on every rect via
 * [Modifier.foldioShimmer].
 *
 * @param titleWidthFraction width of the upper (title) line as a fraction of
 *   the available width. Defaults to 0.6f — vary across rows in a skeleton
 *   block to produce a natural-looking placeholder list.
 * @param subtitleWidthFraction width of the lower (subtitle / metadata) line.
 *   Defaults to 0.35f.
 */
@Composable
fun FoldioSkeletonRow(
    modifier: Modifier = Modifier,
    titleWidthFraction: Float = 0.6f,
    subtitleWidthFraction: Float = 0.35f,
) {
    val base: Color = MaterialTheme.colorScheme.surfaceVariant
    val loadingLabel = stringResource(Res.string.ds_skeleton_loading_a11y)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(72.dp)
            .padding(horizontal = 16.dp, vertical = 16.dp)
            .semantics {
                contentDescription = loadingLabel
                liveRegion = LiveRegionMode.Polite
            },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(base)
                .foldioShimmer(),
        )
        HorizontalSpacer(width = 12.dp)
        Column(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(titleWidthFraction)
                    .height(14.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(base)
                    .foldioShimmer(),
            )
            VerticalSpacer(height = 6.dp)
            Box(
                modifier = Modifier
                    .fillMaxWidth(subtitleWidthFraction)
                    .height(12.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(base)
                    .foldioShimmer(),
            )
        }
    }
}

/**
 * 170x170 grid-tile skeleton — flat solid rect with shimmer overlay.
 *
 * Retained for callers that want a minimal flat tile; new screens should
 * prefer [FoldioSkeletonGridCard], which mirrors the richer `FoldioGridCard`
 * shape (inner icon tile + bottom caption rect) shown in Figma state 26.
 */
@Composable
fun FoldioSkeletonTile(modifier: Modifier = Modifier) {
    val base: Color = MaterialTheme.colorScheme.surfaceVariant
    val loadingLabel = stringResource(Res.string.ds_skeleton_loading_a11y)
    Box(
        modifier = modifier
            .size(170.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(base)
            .foldioShimmer()
            .semantics {
                contentDescription = loadingLabel
                liveRegion = LiveRegionMode.Polite
            },
    )
}

/**
 * Grid-card skeleton per Figma `skeleton` (1165:3766, Kind=GridTile) and Files
 * browsing state 26 (`1166:3841`). Mirrors [FoldioGridCard]'s shape:
 *
 *  - 170x170 outer rounded card (surfaceVariant fill)
 *  - centered ~56dp inner icon-tile rect
 *  - bottom caption-line rect (~60% width)
 *
 * Sized to match a real grid card so the skeleton-then-real-data swap does
 * not cause layout shift. Inner rects shimmer via [Modifier.foldioShimmer];
 * the outer card stays static so the highlight band reads as moving across
 * its contents rather than across the card itself.
 */
@Composable
fun FoldioSkeletonGridCard(modifier: Modifier = Modifier) {
    val base: Color = MaterialTheme.colorScheme.surfaceVariant
    val loadingLabel = stringResource(Res.string.ds_skeleton_loading_a11y)
    Box(
        modifier = modifier
            .size(170.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(base.copy(alpha = 0.4f))
            .padding(16.dp)
            .semantics {
                contentDescription = loadingLabel
                liveRegion = LiveRegionMode.Polite
            },
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.SpaceBetween,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Inner icon-tile placeholder, centered horizontally inside the
            // upper region.
            Box(
                modifier = Modifier
                    .padding(top = 24.dp)
                    .size(56.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(base)
                    .foldioShimmer(),
            )
            // Bottom caption-line placeholder, mirrors the filename line in
            // FoldioGridCard.
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.6f)
                    .height(12.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(base)
                    .foldioShimmer(),
            )
        }
    }
}

/**
 * Static (non-shimmering) variant kept for callers that want an explicitly
 * non-animated placeholder. Mirrors the public API of [FoldioSkeletonRow].
 *
 * Under `LocalInspectionMode` the shimmer modifier is a no-op, so the animated
 * variants produce byte-identical goldens to this static variant — the
 * explicit static API is retained for documentation purposes and for cases
 * where the caller wants a guarantee of no animation regardless of context.
 */
@Composable
fun FoldioSkeletonRowStatic(
    modifier: Modifier = Modifier,
    titleWidthFraction: Float = 0.6f,
    subtitleWidthFraction: Float = 0.35f,
) {
    val color: Color = MaterialTheme.colorScheme.surfaceVariant
    val loadingLabel = stringResource(Res.string.ds_skeleton_loading_a11y)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(72.dp)
            .padding(horizontal = 16.dp, vertical = 16.dp)
            .semantics {
                contentDescription = loadingLabel
                liveRegion = LiveRegionMode.Polite
            },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(color),
        )
        HorizontalSpacer(width = 12.dp)
        Column(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(titleWidthFraction)
                    .height(14.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(color),
            )
            VerticalSpacer(height = 6.dp)
            Box(
                modifier = Modifier
                    .fillMaxWidth(subtitleWidthFraction)
                    .height(12.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(color),
            )
        }
    }
}

/**
 * Static (non-shimmering) grid-card placeholder. Mirrors
 * [FoldioSkeletonGridCard] structurally but draws flat surfaceVariant fills
 * with no shimmer overlay. See [FoldioSkeletonRowStatic] for rationale.
 */
@Composable
fun FoldioSkeletonGridCardStatic(modifier: Modifier = Modifier) {
    val color: Color = MaterialTheme.colorScheme.surfaceVariant
    val loadingLabel = stringResource(Res.string.ds_skeleton_loading_a11y)
    Box(
        modifier = modifier
            .size(170.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(color.copy(alpha = 0.4f))
            .padding(16.dp)
            .semantics {
                contentDescription = loadingLabel
                liveRegion = LiveRegionMode.Polite
            },
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.SpaceBetween,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                modifier = Modifier
                    .padding(top = 24.dp)
                    .size(56.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(color),
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.6f)
                    .height(12.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(color),
            )
        }
    }
}
