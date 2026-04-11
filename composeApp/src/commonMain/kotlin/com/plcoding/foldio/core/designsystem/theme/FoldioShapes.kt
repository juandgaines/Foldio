package com.plcoding.foldio.core.designsystem.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp

// Central shape tokens — promoted here so that components do not define
// RoundedCornerShape(Xdp) inline. Access via FoldioTheme.shapes.
// Source: docs/design-cache/auth-pixel-delta.md "Required new design system tokens".
@Immutable
data class FoldioShapes(
    // Filled text field container — 12dp radius per Figma auth fields.
    val fieldShape: Shape = RoundedCornerShape(12.dp),
    // Primary / secondary / destructive button container — 12dp radius.
    val buttonShape: Shape = RoundedCornerShape(12.dp),
    // Active tab inside FoldioSegmentedToggle — 9dp radius per Figma.
    val tabPill: Shape = RoundedCornerShape(9.dp),
    // Inline error banner, segmented-toggle outer container — 12dp radius.
    val bannerShape: Shape = RoundedCornerShape(12.dp)
)

val LocalFoldioShapes = staticCompositionLocalOf { FoldioShapes() }
