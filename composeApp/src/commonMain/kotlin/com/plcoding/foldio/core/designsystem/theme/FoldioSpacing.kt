package com.plcoding.foldio.core.designsystem.theme

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

@androidx.compose.runtime.Immutable
data class FoldioSpacing(
    val xs: Dp = 4.dp,
    val sm: Dp = 8.dp,
    val smMd: Dp = 12.dp,
    val md: Dp = 16.dp,
    val lg: Dp = 24.dp,
    val xl: Dp = 32.dp,
    val xxl: Dp = 48.dp,
    val xxxl: Dp = 64.dp
)

val LocalFoldioSpacing = staticCompositionLocalOf { FoldioSpacing() }

/**
 * Aesthetic bottom contentPadding for scrollable lists on the shell tabs
 * (Home / Files / Recents). The bottom-nav-bar inset is handled at the layout
 * layer — App.kt's phone branch consumes WindowInsets.navigationBars on the
 * NavHost above the sibling FoldioBottomBar — so this is just breathing room
 * above the bar, not inset compensation.
 */
val ListBottomBarClearance: Dp = 16.dp
