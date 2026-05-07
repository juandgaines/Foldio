package com.plcoding.foldio.core.designsystem.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.plcoding.foldio.core.designsystem.theme.extended
import foldio.composeapp.generated.resources.Res
import foldio.composeapp.generated.resources.ds_storage_indicator_offline_suffix
import foldio.composeapp.generated.resources.storage_label
import foldio.composeapp.generated.resources.storage_used_of
import org.jetbrains.compose.resources.stringResource

/**
 * Explicit storage state for callers that need to override the auto-derived
 * fraction-based colour. Per Figma `storage-indicator` (838:316):
 * Normal -> primary, Warning -> warning (>=0.9), Critical -> error (>=0.95),
 * Offline -> offline tint with "Offline" suffix.
 */
enum class StorageState {
    NORMAL,
    WARNING,
    CRITICAL,
    OFFLINE,
}

enum class StorageIndicatorSize {
    /** 200x40 with label + bytes + horizontal progress bar. */
    FULL,

    /** 40x40 circular progress with sync icon overlay (drops the label). */
    COMPACT,
}

/**
 * Compact "X GB of Y GB used" indicator. Per Figma `storage-indicator`
 * (838:316). The full Home-screen storage card lives in
 * [FoldioStorageCard].
 *
 * [usedBytes] / [totalBytes] are formatted via [formatStorageBytes]. Pass an
 * explicit [state] to override the auto-derived fraction-based colouring; pass
 * `null` to keep the legacy behaviour (Normal until 0.9, then Warning).
 */
@Composable
fun StorageIndicator(
    usedBytes: Long,
    totalBytes: Long,
    modifier: Modifier = Modifier,
    state: StorageState? = null,
    size: StorageIndicatorSize = StorageIndicatorSize.FULL,
) {
    val fraction = if (totalBytes > 0L) {
        (usedBytes.coerceAtLeast(0L).toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }

    val effectiveState = state ?: when {
        fraction >= 0.95f -> StorageState.CRITICAL
        fraction >= 0.9f -> StorageState.WARNING
        else -> StorageState.NORMAL
    }

    val indicatorColor = when (effectiveState) {
        StorageState.NORMAL -> MaterialTheme.colorScheme.primary
        StorageState.WARNING -> MaterialTheme.colorScheme.extended.warning
        StorageState.CRITICAL -> MaterialTheme.colorScheme.error
        StorageState.OFFLINE -> MaterialTheme.colorScheme.extended.offline
    }
    val trackColor = MaterialTheme.colorScheme.surfaceVariant

    when (size) {
        StorageIndicatorSize.FULL -> StorageIndicatorFull(
            fraction = fraction,
            usedBytes = usedBytes,
            totalBytes = totalBytes,
            indicatorColor = indicatorColor,
            trackColor = trackColor,
            isOffline = effectiveState == StorageState.OFFLINE,
            modifier = modifier,
        )
        StorageIndicatorSize.COMPACT -> StorageIndicatorCompact(
            fraction = fraction,
            indicatorColor = indicatorColor,
            trackColor = trackColor,
            isOffline = effectiveState == StorageState.OFFLINE,
            modifier = modifier,
        )
    }
}

@Composable
private fun StorageIndicatorFull(
    fraction: Float,
    usedBytes: Long,
    totalBytes: Long,
    indicatorColor: androidx.compose.ui.graphics.Color,
    trackColor: androidx.compose.ui.graphics.Color,
    isOffline: Boolean,
    modifier: Modifier = Modifier,
) {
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
                text = if (isOffline) {
                    stringResource(
                        Res.string.ds_storage_indicator_offline_suffix,
                        stringResource(Res.string.storage_label),
                    )
                } else {
                    stringResource(Res.string.storage_label)
                },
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

@Composable
private fun StorageIndicatorCompact(
    fraction: Float,
    indicatorColor: androidx.compose.ui.graphics.Color,
    trackColor: androidx.compose.ui.graphics.Color,
    isOffline: Boolean,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier.size(40.dp),
        contentAlignment = Alignment.Center,
    ) {
        CircularProgressIndicator(
            progress = { fraction },
            modifier = Modifier.size(40.dp),
            color = indicatorColor,
            trackColor = trackColor,
        )
        Icon(
            imageVector = if (isOffline) Icons.Default.CloudOff else Icons.Default.Sync,
            contentDescription = null,
            tint = indicatorColor,
            modifier = Modifier.size(18.dp),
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
