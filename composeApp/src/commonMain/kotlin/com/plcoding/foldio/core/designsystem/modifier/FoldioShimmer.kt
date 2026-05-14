package com.plcoding.foldio.core.designsystem.modifier

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalInspectionMode

// =============================================================================
// FoldioShimmer — sweeping linear-gradient overlay that signals "loading" on
// placeholder rectangles.
//
// Applied via [Modifier.foldioShimmer]. Each application owns its own
// `rememberInfiniteTransition`; when multiple shimmered rects compose together
// they appear synchronised because all transitions share the same 1.4s period
// starting from the same composition instant.
//
// Honours `LocalInspectionMode.current` — in `@Preview` / Compose Preview
// Screenshot tests we render the underlying placeholder rect unchanged so
// goldens stay byte-stable. Without this gate every screenshot would freeze a
// shimmer phase and the diff would oscillate.
//
// Stateless from the caller's perspective: no exposed knobs apart from an
// `enabled` switch. Shimmer is a purely visual concern, not application state,
// so the modifier owns its own remembered transition — this is the one
// permitted exception to the "no `remember` in DS components" rule.
// =============================================================================

private const val SHIMMER_PERIOD_MILLIS = 1_400

/**
 * Paints a sweeping linear-gradient shimmer overlay on top of whatever the
 * decorated composable has already drawn. Designed for skeleton placeholders.
 *
 * Apply AFTER `.background(color)` so the shimmer highlight blends over the
 * placeholder fill rather than replacing it:
 *
 * ```
 * Box(
 *     modifier = Modifier
 *         .size(40.dp)
 *         .clip(RoundedCornerShape(8.dp))
 *         .background(MaterialTheme.colorScheme.surfaceVariant)
 *         .foldioShimmer(),
 * )
 * ```
 *
 * In `LocalInspectionMode` (Compose Preview / screenshot tests) or when
 * [enabled] is false, the modifier is a no-op and the underlying rect renders
 * unchanged.
 *
 * @param enabled when false, skips drawing the shimmer. Use to disable
 *   animation conditionally (e.g. accessibility "reduce motion" toggles).
 */
@Composable
fun Modifier.foldioShimmer(
    enabled: Boolean = true,
): Modifier = composed {
    if (!enabled || LocalInspectionMode.current) {
        return@composed this
    }
    val highlight = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.12f)
    val transition = rememberInfiniteTransition(label = "foldio-shimmer")
    val progress by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = SHIMMER_PERIOD_MILLIS, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "foldio-shimmer-progress",
    )
    drawWithCache {
        val width = size.width
        // Sweep a soft-edged highlight band across the rect. Band width is
        // ~40% of the rect; start position runs from -width to +width so the
        // band fully enters and exits each cycle.
        val sweep = -width + progress * (2f * width)
        val band = width * 0.4f
        val brush = Brush.linearGradient(
            colors = listOf(
                highlight.copy(alpha = 0f),
                highlight,
                highlight.copy(alpha = 0f),
            ),
            start = Offset(sweep, 0f),
            end = Offset(sweep + band, 0f),
        )
        onDrawWithContent {
            drawContent()
            drawRect(brush = brush)
        }
    }
}
