package com.plcoding.foldio.core.designsystem.util

import androidx.compose.foundation.layout.BoxWithConstraintsScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Canonical 5-bucket device categorisation, sourced from Material 3's
 * `WindowSizeClass` breakpoints (compact width < 600dp, medium 600..839dp,
 * expanded ≥ 840dp; compact height < 480dp, medium 480..899dp, expanded
 * ≥ 900dp). Folds orientation and tablet/phone class into a single axis so
 * responsive decisions read as `when (config) { MOBILE_PORTRAIT -> ... }`.
 *
 * FIX-LOOP-6 — supersedes inline width/height-class branching across
 * adaptive composables. The companion's [fromDp] is the canonical mapping;
 * use it from a `BoxWithConstraintsScope` to react to actual viewport size.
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

    /** Wide canvas where two-pane / multi-column compositions make sense. */
    val isWideScreen: Boolean
        get() = this == TABLET_LANDSCAPE || this == DESKTOP

    companion object {
        // Material 3 WindowSizeClass canonical breakpoints. Mirrored here so
        // we don't need to pull in `material3-adaptive` (which lacks a stable
        // KMP coordinate at the Compose Multiplatform version in use).
        const val WIDTH_DP_MEDIUM_LOWER_BOUND = 600
        const val WIDTH_DP_EXPANDED_LOWER_BOUND = 840
        const val HEIGHT_DP_MEDIUM_LOWER_BOUND = 480
        const val HEIGHT_DP_EXPANDED_LOWER_BOUND = 900

        fun fromDp(widthDp: Dp, heightDp: Dp): DeviceConfiguration {
            val w = widthDp.value.toInt()
            val h = heightDp.value.toInt()
            return when {
                w < WIDTH_DP_MEDIUM_LOWER_BOUND &&
                    h >= HEIGHT_DP_MEDIUM_LOWER_BOUND -> MOBILE_PORTRAIT
                w >= WIDTH_DP_EXPANDED_LOWER_BOUND &&
                    h < HEIGHT_DP_MEDIUM_LOWER_BOUND -> MOBILE_LANDSCAPE
                w in WIDTH_DP_MEDIUM_LOWER_BOUND..WIDTH_DP_EXPANDED_LOWER_BOUND &&
                    h >= HEIGHT_DP_EXPANDED_LOWER_BOUND -> TABLET_PORTRAIT
                w >= WIDTH_DP_EXPANDED_LOWER_BOUND &&
                    h in HEIGHT_DP_MEDIUM_LOWER_BOUND..HEIGHT_DP_EXPANDED_LOWER_BOUND -> TABLET_LANDSCAPE
                else -> DESKTOP
            }
        }
    }
}

/**
 * Reads the current `BoxWithConstraints` viewport dimensions and returns the
 * matching [DeviceConfiguration]. Caller must invoke from within a
 * `BoxWithConstraints { }` so the value reactively updates as the viewport
 * changes (rotation, foldable, multi-window).
 *
 * Example:
 *
 *     BoxWithConstraints {
 *         val config = currentDeviceConfiguration()
 *         when (config) {
 *             DeviceConfiguration.MOBILE_PORTRAIT -> ...
 *             DeviceConfiguration.TABLET_LANDSCAPE -> ...
 *             ...
 *         }
 *     }
 */
@Composable
@ReadOnlyComposable
fun BoxWithConstraintsScope.currentDeviceConfiguration(): DeviceConfiguration =
    DeviceConfiguration.fromDp(maxWidth, maxHeight)

/**
 * Standalone helper for cases that don't already sit inside a
 * `BoxWithConstraints` — pass the explicit viewport size.
 */
@Composable
@ReadOnlyComposable
fun rememberDeviceConfigurationFor(widthDp: Dp, heightDp: Dp): DeviceConfiguration =
    DeviceConfiguration.fromDp(widthDp, heightDp)
