package com.plcoding.foldio.core.designsystem.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshState
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import foldio.composeapp.generated.resources.Res
import foldio.composeapp.generated.resources.ds_pull_to_refresh_refreshing
import org.jetbrains.compose.resources.stringResource

// =============================================================================
// FoldioPullToRefresh — DS wrapper for Material 3's PullToRefreshBox per Figma
// `pull-to-refresh` (1155:2596). Two visual states are implicit in Material's
// gesture handling:
//
//  - Pulling     — user is dragging the indicator (state 20 `1160:3353`)
//  - Refreshing  — indicator spinning, content offset down (state 17 `1164:4859`)
//
// Material owns the gesture math, threshold, and offset. This wrapper only
// standardises:
//   1. Indicator tint = `colorScheme.primary` (locked so feature screens cannot
//      drift).
//   2. A `refreshingCaption` pill overlaid above the indicator while
//      `isRefreshing` is true, matching the Figma state 17 treatment. Defaults
//      to "Refreshing…" per Figma verbatim (F1 content-match rule).
//
// The "Pull to refresh" caption (Figma state 20) is shown by Material's own
// indicator as a gesture-driven affordance; the Figma frame's caption pill at
// state 20 is the indicator pill itself. Replicating it as a separate overlay
// would require reading [PullToRefreshState.distanceFraction] and rendering at
// the gesture's vertical offset, which couples this wrapper to Material's
// internal layout. Out of scope; only the `Refreshing…` caption overlay is
// shipped here.
//
// `rememberPullToRefreshState()` is Material's own state holder. It is
// allowed inside this DS atom because the DS does not track its own state —
// it is passing Material's through. Callers can override the `state`
// parameter to drive the indicator programmatically (tests, debug toggles).
// =============================================================================

/**
 * DS wrapper around Material 3 [PullToRefreshBox] with the Foldio brand colour
 * on the indicator and a "Refreshing…" caption pill overlaid above the
 * indicator while [isRefreshing] is true.
 *
 * @param isRefreshing true while a refresh operation is in flight. The
 *   indicator stays visible and spins; the gesture is locked while true.
 * @param onRefresh invoked once when the user releases past the threshold.
 *   Owner is responsible for setting [isRefreshing] = true and flipping it
 *   back to false when the refresh completes.
 * @param state Material's [PullToRefreshState]. Hoisted so callers can drive
 *   the indicator programmatically; the default `rememberPullToRefreshState()`
 *   covers the standard gesture-driven case.
 * @param refreshingCaption caption shown in a pill above the indicator while
 *   refreshing. Defaults to the Figma copy "Refreshing…" verbatim.
 * @param content the scrollable content the indicator is attached to. Must
 *   itself be vertically scrollable (LazyColumn, LazyGrid, scrollable Column)
 *   for the gesture to fire.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FoldioPullToRefresh(
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    state: PullToRefreshState = rememberPullToRefreshState(),
    refreshingCaption: String? = null,
    content: @Composable () -> Unit,
) {
    val caption = refreshingCaption ?: stringResource(Res.string.ds_pull_to_refresh_refreshing)
    Box(modifier = modifier) {
        PullToRefreshBox(
            isRefreshing = isRefreshing,
            onRefresh = onRefresh,
            state = state,
            contentAlignment = Alignment.TopCenter,
            indicator = {
                // Phase 6c device triage (issue #8): pre-fix, the M3 indicator
                // rendered alongside the DS caption pill during refresh and the
                // user saw TWO spinners. The fix gates Material's indicator on
                // `!isRefreshing` — M3 still owns the PULL affordance (gesture
                // arrow + threshold animation while the user drags) but yields
                // to the DS caption pill once the refresh actually fires, so
                // only ONE spinner is visible at any moment.
                if (!isRefreshing) {
                    PullToRefreshDefaults.Indicator(
                        state = state,
                        isRefreshing = isRefreshing,
                        modifier = Modifier.align(Alignment.TopCenter),
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            },
            content = { content() },
        )
        if (isRefreshing) {
            FoldioPullToRefreshCaption(
                caption = caption,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 56.dp),
            )
        }
    }
}

/**
 * Caption pill overlaid above the refresh indicator. Exposed for screenshot
 * goldens — `PullToRefreshBox` only paints into a real window so a preview
 * cannot capture the full wrapper, but the pill itself renders correctly in
 * layoutlib.
 */
@Composable
fun FoldioPullToRefreshCaption(
    caption: String,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(20.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            CircularProgressIndicator(
                modifier = Modifier.size(16.dp),
                color = MaterialTheme.colorScheme.primary,
                strokeWidth = 2.dp,
            )
            Text(
                text = caption,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

/**
 * Reserved as a no-op preview helper: a static rendering of the indicator
 * area to keep the layout golden honest without invoking the real
 * `PullToRefreshBox` (which does not paint in a layoutlib preview window).
 */
@Composable
fun FoldioPullToRefreshRefreshingPreviewSurface(
    refreshingCaption: String? = null,
    modifier: Modifier = Modifier,
) {
    val caption = refreshingCaption ?: stringResource(Res.string.ds_pull_to_refresh_refreshing)
    Box(modifier = modifier.fillMaxWidth()) {
        FoldioPullToRefreshCaption(
            caption = caption,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 24.dp),
        )
    }
}
