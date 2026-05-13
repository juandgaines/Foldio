package com.plcoding.foldio.core.designsystem.util

import androidx.compose.material3.adaptive.currentWindowAdaptiveInfo
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.window.core.layout.WindowSizeClass

/**
 * Canonical 5-bucket device categorisation, sourced from Material 3's
 * `WindowSizeClass` breakpoints (compact width < 600dp, medium 600..839dp,
 * expanded ≥ 840dp; compact height < 480dp, medium 480..899dp, expanded
 * ≥ 900dp). Folds orientation and tablet/phone class into a single axis so
 * responsive decisions read as `when (config) { MOBILE_PORTRAIT -> ... }`.
 *
 * Backed by M3 adaptive's [currentWindowAdaptiveInfo] / [WindowSizeClass] —
 * reads the **whole window** size, not the post-rail body width. This avoids
 * the trap where a wide-landscape phone loses horizontal space to the
 * NavigationRail and the inner content sees MEDIUM width + short height,
 * falling into the wrong bucket. The window size class is computed once per
 * activity-window change and stays stable across the composition tree.
 */
enum class DeviceConfiguration {
    MOBILE_PORTRAIT,
    MOBILE_LANDSCAPE,
    TABLET_PORTRAIT,
    TABLET_LANDSCAPE,
    DESKTOP;

    /** Phone in either orientation. */
    val isMobile: Boolean
        get() = this == MOBILE_PORTRAIT || this == MOBILE_LANDSCAPE

    /**
     * Wide canvas where the side nav-rail replaces the bottom bar and
     * two-pane / multi-column compositions make sense.
     *
     * PR #63 fix-loop-2b — extended to include [TABLET_PORTRAIT] per the
     * W4.5 brief ("Tablet NavigationRail on MEDIUM+ widths").
     *
     * PR #63 fix-loop-3 — also includes [MOBILE_LANDSCAPE]. With phones in
     * landscape the bottom bar eats too much of the limited vertical canvas,
     * and the two-pane Row layout already assumes the side edge is a
     * sensible anchor for navigation chrome.
     */
    val isWideScreen: Boolean
        get() = this == MOBILE_LANDSCAPE ||
            this == TABLET_PORTRAIT ||
            this == TABLET_LANDSCAPE ||
            this == DESKTOP

    companion object {
        // Material 3 WindowSizeClass canonical breakpoints. We mirror them
        // here because we still apply them to the [WindowSizeClass.minWidthDp]
        // / [minHeightDp] integers ourselves (the M3 enum's bucket names are
        // 3×3, ours are 5 oriented buckets).
        const val WIDTH_DP_MEDIUM_LOWER_BOUND = 600
        const val WIDTH_DP_EXPANDED_LOWER_BOUND = 840
        const val HEIGHT_DP_MEDIUM_LOWER_BOUND = 480
        const val HEIGHT_DP_EXPANDED_LOWER_BOUND = 900

        fun fromWindowSizeClass(windowSizeClass: WindowSizeClass): DeviceConfiguration {
            return with(windowSizeClass) {
                when {
                    minWidthDp < WIDTH_DP_MEDIUM_LOWER_BOUND &&
                        minHeightDp >= HEIGHT_DP_MEDIUM_LOWER_BOUND -> MOBILE_PORTRAIT
                    minWidthDp >= WIDTH_DP_EXPANDED_LOWER_BOUND &&
                        minHeightDp < HEIGHT_DP_MEDIUM_LOWER_BOUND -> MOBILE_LANDSCAPE
                    minWidthDp in WIDTH_DP_MEDIUM_LOWER_BOUND..WIDTH_DP_EXPANDED_LOWER_BOUND &&
                        minHeightDp >= HEIGHT_DP_EXPANDED_LOWER_BOUND -> TABLET_PORTRAIT
                    minWidthDp >= WIDTH_DP_EXPANDED_LOWER_BOUND &&
                        minHeightDp in HEIGHT_DP_MEDIUM_LOWER_BOUND..HEIGHT_DP_EXPANDED_LOWER_BOUND -> TABLET_LANDSCAPE
                    else -> DESKTOP
                }
            }
        }
    }
}

/**
 * Reads the active window's [WindowSizeClass] via M3 adaptive's
 * [currentWindowAdaptiveInfo] and returns the matching [DeviceConfiguration].
 * Composables can call this from anywhere inside their tree — it does NOT
 * require a [androidx.compose.foundation.layout.BoxWithConstraints] wrapper
 * (intentional: reading post-rail body dimensions misclassifies wide-landscape
 * phones as DESKTOP — see class doc).
 *
 * Example:
 *
 *     val config = currentDeviceConfiguration()
 *     when (config) {
 *         DeviceConfiguration.MOBILE_PORTRAIT -> ...
 *         DeviceConfiguration.MOBILE_LANDSCAPE -> ...
 *         ...
 *     }
 */
@Composable
fun currentDeviceConfiguration(): DeviceConfiguration {
    val windowSizeClass = currentWindowAdaptiveInfo().windowSizeClass
    return DeviceConfiguration.fromWindowSizeClass(windowSizeClass)
}

/**
 * Recommended `FoldioNavigationRail` width per device bucket. Material's
 * NavigationRail spec uses a single 80dp default; for tablet / desktop
 * widths we ramp up so the rail occupies a comfortable proportion of the
 * canvas without crowding the body. Values chosen from the Material 3
 * adaptive navigation guidance:
 *
 *  - mobile-landscape: 112dp — bumped from 96dp in PR #63 fix-loop-5 after a
 *    user-reported live-device screenshot showed "Recents" / "Settings"
 *    wrapping mid-word at 96dp (the 8-char "Settings" label at labelMedium
 *    didn't fit). 112dp matches tablet-landscape / desktop and gives the
 *    labels enough horizontal space; FoldioNavigationRail also caps labels
 *    to a single line with ellipsis as defence-in-depth.
 *  - tablet-portrait: 96dp — medium widths, all labels fit at this size
 *  - tablet-landscape / desktop: 112dp — wider rail balances the larger body
 *
 * PR #63 fix-loop-3 — extracted so `App.kt` can pass the right width per
 * configuration without hard-coding the rail's geometry.
 */
fun DeviceConfiguration.navigationRailWidth(): Dp = when (this) {
    // fix-loop-5: 96dp → 112dp; "Settings" / "Recents" wrapped on a Pixel 8 Pro
    // mobile-landscape live capture. Matches tablet-landscape / desktop width.
    DeviceConfiguration.MOBILE_LANDSCAPE -> 112.dp
    DeviceConfiguration.TABLET_PORTRAIT -> 96.dp
    DeviceConfiguration.TABLET_LANDSCAPE,
    DeviceConfiguration.DESKTOP -> 112.dp
    // Phone portrait never shows the rail; return the compact default so
    // callers that read this without gating still get a sensible value.
    DeviceConfiguration.MOBILE_PORTRAIT -> 80.dp
}
