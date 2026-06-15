package com.plcoding.foldio.core.designsystem.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.plcoding.foldio.core.designsystem.theme.extended

/**
 * Thin DS progress bar per Figma `progress-bar` (1546:8774). 200dp wide x
 * 6dp tall, primary indicator on surfaceVariant track. Renders as a clean
 * rounded-end pill — explicitly NOT [LinearProgressIndicator] because that
 * paints a "stop" dot at the end of the bar (Material 3 default) which
 * Figma's `progress-bar` does not include.
 *
 * Critical kind switches the indicator to `error`; Warning to amber
 * (`extended.warning`, #F5A623); track stays the same. Callers can override
 * the width via `modifier.fillMaxWidth()` or pass an explicit width.
 */
enum class ProgressBarKind {
    DEFAULT,
    WARNING,
    CRITICAL,
}

@Composable
fun FoldioProgressBar(
    progress: Float,
    modifier: Modifier = Modifier,
    kind: ProgressBarKind = ProgressBarKind.DEFAULT,
) {
    ProgressBarPill(
        progress = progress,
        kind = kind,
        modifier = modifier.widthIn(min = 200.dp),
    )
}

@Composable
fun FoldioProgressBarFullWidth(
    progress: Float,
    modifier: Modifier = Modifier,
    kind: ProgressBarKind = ProgressBarKind.DEFAULT,
) {
    ProgressBarPill(
        progress = progress,
        kind = kind,
        modifier = modifier.fillMaxWidth(),
    )
}

@Composable
private fun ProgressBarPill(
    progress: Float,
    kind: ProgressBarKind,
    modifier: Modifier = Modifier,
) {
    val indicatorColor = when (kind) {
        ProgressBarKind.DEFAULT -> MaterialTheme.colorScheme.primary
        ProgressBarKind.WARNING -> MaterialTheme.colorScheme.extended.warning
        ProgressBarKind.CRITICAL -> MaterialTheme.colorScheme.error
    }
    val trackColor = MaterialTheme.colorScheme.surfaceVariant
    val clamped = progress.coerceIn(0f, 1f)
    val pillShape = RoundedCornerShape(50)
    Box(
        modifier = modifier
            .height(6.dp)
            .clip(pillShape)
            .background(trackColor),
    ) {
        // Inner fill is also rounded — at small fractions the fill collapses
        // to a small rounded segment, never a square nubbin.
        Box(
            modifier = Modifier
                .fillMaxWidth(clamped)
                .height(6.dp)
                .clip(pillShape)
                .background(indicatorColor),
        )
    }
}
