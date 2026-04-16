package com.plcoding.foldio.core.designsystem.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.plcoding.foldio.core.designsystem.theme.extended
import foldio.composeapp.generated.resources.Res
import foldio.composeapp.generated.resources.storage_label
import foldio.composeapp.generated.resources.storage_used_of
import org.jetbrains.compose.resources.stringResource

/**
 * Compact "X GB of Y GB used" indicator for screens that need storage visibility
 * (FileBrowser, per AC-002-070/071). For the richer Home-screen storage card,
 * use the frame specced in `design-cache/file-management.md §15` instead.
 *
 * [usedBytes] and [totalBytes] are pre-formatted via [formatStorageBytes] by
 * the caller, matching whatever feature-level formatter already owns that
 * logic. This keeps the DS component free of domain formatting rules.
 */
@Composable
fun StorageIndicator(
    usedBytes: Long,
    totalBytes: Long,
    modifier: Modifier = Modifier,
) {
    val fraction = if (totalBytes > 0L) {
        (usedBytes.coerceAtLeast(0L).toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }

    val warning = fraction >= 0.9f
    val trackColor = MaterialTheme.colorScheme.surfaceVariant
    val indicatorColor = if (warning) {
        MaterialTheme.colorScheme.extended.warning
    } else {
        MaterialTheme.colorScheme.primary
    }

    androidx.compose.foundation.layout.Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(Res.string.storage_label),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = stringResource(
                    Res.string.storage_used_of,
                    formatStorageBytes(usedBytes),
                    formatStorageBytes(totalBytes),
                ),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
        VerticalSpacer(height = 4.dp)
        LinearProgressIndicator(
            progress = { fraction },
            modifier = Modifier.fillMaxWidth(),
            color = indicatorColor,
            trackColor = trackColor,
        )
    }
}

/**
 * Formats a byte count into a short human-readable string (e.g. `"5.2 GB"`).
 * Lives here so the DS component + file-management screens can share one
 * implementation without pulling a feature util into core.
 */
fun formatStorageBytes(bytes: Long): String {
    val safe = bytes.coerceAtLeast(0L)
    return when {
        safe < 1024L -> "$safe B"
        safe < 1024L * 1024 -> "${safe / 1024L} KB"
        safe < 1024L * 1024 * 1024 -> {
            val mb = safe / (1024.0 * 1024.0)
            "${(mb * 10).toLong() / 10.0} MB"
        }
        else -> {
            val gb = safe / (1024.0 * 1024.0 * 1024.0)
            "${(gb * 10).toLong() / 10.0} GB"
        }
    }
}
