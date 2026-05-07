package com.plcoding.foldio.core.designsystem.components

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * Thin DS wrapper around Material 3 [LinearProgressIndicator] per Figma
 * `progress-bar` (1546:8774).
 *
 * Default: 200dp wide x 6dp tall, primary indicator on surfaceVariant track.
 * Critical: same shape, error indicator. Callers can override the width via
 * `modifier.fillMaxWidth()` or pass an explicit width.
 */
enum class ProgressBarKind {
    DEFAULT,
    CRITICAL,
}

@Composable
fun FoldioProgressBar(
    progress: Float,
    modifier: Modifier = Modifier,
    kind: ProgressBarKind = ProgressBarKind.DEFAULT,
) {
    val indicatorColor = when (kind) {
        ProgressBarKind.DEFAULT -> MaterialTheme.colorScheme.primary
        ProgressBarKind.CRITICAL -> MaterialTheme.colorScheme.error
    }
    LinearProgressIndicator(
        progress = { progress.coerceIn(0f, 1f) },
        modifier = modifier
            .widthIn(min = 200.dp)
            .height(6.dp),
        color = indicatorColor,
        trackColor = MaterialTheme.colorScheme.surfaceVariant,
    )
}

@Composable
fun FoldioProgressBarFullWidth(
    progress: Float,
    modifier: Modifier = Modifier,
    kind: ProgressBarKind = ProgressBarKind.DEFAULT,
) {
    val indicatorColor = when (kind) {
        ProgressBarKind.DEFAULT -> MaterialTheme.colorScheme.primary
        ProgressBarKind.CRITICAL -> MaterialTheme.colorScheme.error
    }
    LinearProgressIndicator(
        progress = { progress.coerceIn(0f, 1f) },
        modifier = modifier
            .fillMaxWidth()
            .height(6.dp),
        color = indicatorColor,
        trackColor = MaterialTheme.colorScheme.surfaceVariant,
    )
}
