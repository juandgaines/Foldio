package com.plcoding.foldio.home.presentation.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.plcoding.foldio.core.designsystem.components.FoldioSkeletonRow
import com.plcoding.foldio.core.designsystem.modifier.foldioShimmer
import com.plcoding.foldio.core.designsystem.theme.extended
import com.plcoding.foldio.core.designsystem.util.DeviceConfiguration
import foldio.composeapp.generated.resources.Res
import foldio.composeapp.generated.resources.ds_skeleton_loading_a11y
import org.jetbrains.compose.resources.stringResource

// =============================================================================
// HomeSkeleton — first-load shimmer skeletons for the Home body (PR3, Item 7).
//
// Replaces the bare centered `FoldioLoadingIndicator` that previously rendered
// for `state.isInitialLoading`. The skeleton mirrors the real `HomeBody`
// layout so the skeleton-to-data swap does not shift the page: it branches on
// the SAME `DeviceConfiguration` input the body reads from
// `currentDeviceConfiguration()`.
//
// Variant map (matches HomeBody's `when (deviceConfig)`):
//   MOBILE_LANDSCAPE                          -> two-pane (left storage card +
//                                                right scrolling list, ~3 rows)
//   TABLET_LANDSCAPE / DESKTOP                -> full-width storage card + header,
//                                                then a 2-column row grid (~6 rows)
//   TABLET_PORTRAIT / MOBILE_PORTRAIT         -> single column, ~6 rows
//                                                (matches HomeBody's HomeSinglePane)
//
// All placeholder rectangles draw a flat `surfaceVariant` fill with
// `Modifier.foldioShimmer()` overlaid (the shimmer modifier short-circuits in
// `LocalInspectionMode`, so goldens capture the stable flat base). Card
// surfaces reuse the established Home-card tokens (`extended.surfaceElevated` +
// 1dp `extended.outlineSubtle` border at the shared 14dp radius) so the
// skeleton reads as the same surface family as `FoldioStorageCard`.
//
// Accessibility: the root of each variant carries `contentDescription =
// "Loading"` + `liveRegion = Polite`, matching `FoldioSkeleton.kt`, so
// TalkBack announces the loading state once. Per-rectangle descriptions are
// intentionally absent to avoid flooding the screen reader.
// =============================================================================

/** Shared card-surface radius — matches FoldioStorageCard / Home cards. */
private val HomeCardRadius: Dp = 14.dp

/** Left-pane width on mobile landscape — mirrors HomeScreen.LandscapeLeftPaneWidth. */
private val LandscapeLeftPaneWidth: Dp = 360.dp

/**
 * Entry point. Renders the shimmer skeleton variant that matches the layout
 * [HomeBody] is about to paint for the same [deviceConfig].
 */
@Composable
fun HomeSkeleton(
    deviceConfig: DeviceConfiguration,
    modifier: Modifier = Modifier,
) {
    val loadingLabel = stringResource(Res.string.ds_skeleton_loading_a11y)
    Box(
        modifier = modifier
            .fillMaxSize()
            .semantics {
                contentDescription = loadingLabel
                liveRegion = LiveRegionMode.Polite
            },
    ) {
        when (deviceConfig) {
            DeviceConfiguration.MOBILE_LANDSCAPE -> MobileLandscapeSkeleton()
            // Item #4 — TABLET_LANDSCAPE / DESKTOP render a full-width storage
            // card + header then a 2-column grid of row skeletons, mirroring
            // HomeBody's [HomeTabletLandscape] so the skeleton-to-data swap
            // doesn't shift the page. TABLET_PORTRAIT stays single-pane (its
            // body is single-column).
            DeviceConfiguration.TABLET_LANDSCAPE,
            DeviceConfiguration.DESKTOP -> TabletLandscapeSkeleton(rowCount = 6)
            DeviceConfiguration.TABLET_PORTRAIT -> SinglePaneSkeleton(rowCount = 6)
            DeviceConfiguration.MOBILE_PORTRAIT -> SinglePaneSkeleton(rowCount = 6)
        }
    }
}

/**
 * Phone-portrait / tablet-portrait / desktop variant: a row storage card,
 * a section-header bar, then [rowCount] single-column list-row skeletons.
 */
@Composable
private fun SinglePaneSkeleton(rowCount: Int) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 16.dp),
    ) {
        item(key = "skeleton-storage") {
            StorageCardSkeleton(
                layout = StorageCardSkeletonLayout.ROW,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }
        item(key = "skeleton-header") {
            SectionHeaderSkeleton(
                showTrailing = true,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }
        items(rowCount) { index ->
            RowCardSkeleton(
                titleWidthFraction = rowTitleFraction(index),
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
            )
        }
    }
}

/**
 * Tablet-landscape / desktop variant (Item #4): a full-width ROW storage card
 * and section header span both columns (`maxLineSpan`), then [rowCount] row
 * skeletons flow as a 2-column grid. Mirrors [HomeTabletLandscape].
 */
@Composable
private fun TabletLandscapeSkeleton(rowCount: Int) {
    LazyVerticalGrid(
        columns = GridCells.Fixed(2),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "skeleton-storage", span = { GridItemSpan(maxLineSpan) }) {
            StorageCardSkeleton(
                layout = StorageCardSkeletonLayout.ROW,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
        item(key = "skeleton-header", span = { GridItemSpan(maxLineSpan) }) {
            SectionHeaderSkeleton(
                showTrailing = true,
                modifier = Modifier.padding(vertical = 4.dp),
            )
        }
        items(rowCount) { index ->
            RowCardSkeleton(
                titleWidthFraction = rowTitleFraction(index),
            )
        }
    }
}

/**
 * Mobile-landscape two-pane variant: a tall COLUMN storage card on the left
 * (big centered circle + bars beneath), a scrolling right pane with a small
 * header bar then ~3 list-row skeletons. Mirrors [HomeMobileLandscape].
 */
@Composable
private fun MobileLandscapeSkeleton() {
    Row(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .width(LandscapeLeftPaneWidth)
                .fillMaxHeight()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            StorageCardSkeleton(layout = StorageCardSkeletonLayout.COLUMN)
        }
        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight(),
            contentPadding = PaddingValues(bottom = 16.dp),
        ) {
            item(key = "skeleton-landscape-header") {
                SectionHeaderSkeleton(
                    showTrailing = false,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
            items(3) { index ->
                RowCardSkeleton(
                    titleWidthFraction = rowTitleFraction(index),
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                )
            }
        }
    }
}

private enum class StorageCardSkeletonLayout { ROW, COLUMN }

/**
 * Storage-card skeleton. The ROW layout (phone/tablet portrait + tablet
 * landscape) renders a left ~56dp circle chart placeholder + two stacked text
 * bars, and on the right two short bars + a small trailing circle. The COLUMN
 * layout (mobile landscape left pane) renders a tall card with a big centered
 * circle and bars beneath.
 */
@Composable
private fun StorageCardSkeleton(
    layout: StorageCardSkeletonLayout,
    modifier: Modifier = Modifier,
) {
    HomeCardSurface(modifier = modifier) {
        when (layout) {
            StorageCardSkeletonLayout.ROW -> Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ShimmerCircle(size = 56.dp)
                Spacer(Modifier.width(16.dp))
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ShimmerBar(widthFraction = 0.4f, height = 12.dp)
                    ShimmerBar(widthFraction = 0.7f, height = 14.dp)
                }
                Spacer(Modifier.width(16.dp))
                Column(
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ShimmerBar(width = 64.dp, height = 12.dp)
                    ShimmerBar(width = 48.dp, height = 12.dp)
                }
                Spacer(Modifier.width(12.dp))
                ShimmerCircle(size = 20.dp)
            }

            StorageCardSkeletonLayout.COLUMN -> Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                ShimmerCircle(size = 120.dp)
                ShimmerBar(width = 80.dp, height = 12.dp)
                ShimmerBar(widthFraction = 0.7f, height = 12.dp)
                Spacer(Modifier.height(8.dp))
                ShimmerBar(width = 80.dp, height = 12.dp)
            }
        }
    }
}

/**
 * Section-header skeleton — a short bar approximating the "Recent" header, with
 * an optional tiny trailing bar (the "See all" affordance, shown on phone
 * portrait / tablet portrait).
 */
@Composable
private fun SectionHeaderSkeleton(
    showTrailing: Boolean,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        ShimmerBar(width = 96.dp, height = 16.dp)
        if (showTrailing) {
            ShimmerBar(width = 48.dp, height = 14.dp)
        }
    }
}

/**
 * Row-card skeleton — a Home-card surface containing a [FoldioSkeletonRow]
 * (40dp icon tile + title/subtitle bars) plus a trailing small circle to
 * mirror the per-row overflow affordance.
 */
@Composable
private fun RowCardSkeleton(
    titleWidthFraction: Float,
    modifier: Modifier = Modifier,
) {
    HomeCardSurface(modifier = modifier) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FoldioSkeletonRow(
                modifier = Modifier.weight(1f),
                titleWidthFraction = titleWidthFraction,
                subtitleWidthFraction = 0.4f,
            )
            ShimmerCircle(size = 16.dp)
            Spacer(Modifier.width(16.dp))
        }
    }
}

/** Card surface matching the established Home cards (surfaceElevated + subtle border). */
@Composable
private fun HomeCardSurface(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(HomeCardRadius))
            .background(MaterialTheme.colorScheme.extended.surfaceElevated)
            .border(
                width = 1.dp,
                color = MaterialTheme.colorScheme.extended.outlineSubtle,
                shape = RoundedCornerShape(HomeCardRadius),
            ),
    ) {
        content()
    }
}

// ---- Shimmer primitives (flat surfaceVariant fill + shimmer overlay) ----

@Composable
private fun ShimmerCircle(size: Dp, modifier: Modifier = Modifier) {
    val base: Color = MaterialTheme.colorScheme.surfaceVariant
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(base)
            .foldioShimmer(),
    )
}

@Composable
private fun ShimmerBar(
    height: Dp,
    modifier: Modifier = Modifier,
    width: Dp? = null,
    widthFraction: Float? = null,
) {
    val base: Color = MaterialTheme.colorScheme.surfaceVariant
    val sizedModifier = when {
        width != null -> modifier.width(width)
        widthFraction != null -> modifier.fillMaxWidth(widthFraction)
        else -> modifier.fillMaxWidth()
    }
    Box(
        modifier = sizedModifier
            .height(height)
            .clip(RoundedCornerShape(4.dp))
            .background(base)
            .foldioShimmer(),
    )
}

/** Pseudo-varies the title-bar width across rows for a natural placeholder list. */
private fun rowTitleFraction(index: Int): Float = when (index % 4) {
    0 -> 0.6f
    1 -> 0.5f
    2 -> 0.45f
    else -> 0.55f
}
