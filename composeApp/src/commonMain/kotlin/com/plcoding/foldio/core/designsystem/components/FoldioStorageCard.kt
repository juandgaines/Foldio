package com.plcoding.foldio.core.designsystem.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.plcoding.foldio.core.designsystem.theme.extended
import foldio.composeapp.generated.resources.Res
import foldio.composeapp.generated.resources.ds_storage_card_sync_offline
import foldio.composeapp.generated.resources.ds_storage_card_sync_synced
import foldio.composeapp.generated.resources.ds_storage_card_sync_syncing
import foldio.composeapp.generated.resources.storage_label
import foldio.composeapp.generated.resources.storage_used_of
import org.jetbrains.compose.resources.stringResource
import kotlin.math.roundToInt

/**
 * Per Figma `storage-card` (828:294).
 *
 * Two layouts:
 * - [StorageCardLayout.ROW] = 362x105 — circular percentage donut on the
 *   left + label/bytes in the middle + sync state pill on the right.
 * - [StorageCardLayout.COLUMN] = 260x262 — large central donut with
 *   percentage in the middle, label below, sync state row at the bottom.
 *
 * Three sync states (independent of fraction-based threshold colouring):
 * SYNCED / SYNCING / OFFLINE.
 */
enum class StorageCardLayout {
    ROW,
    COLUMN,
}

enum class SyncCardState {
    SYNCED,
    SYNCING,
    OFFLINE,
}

@Composable
fun FoldioStorageCard(
    usedBytes: Long,
    totalBytes: Long,
    syncState: SyncCardState,
    modifier: Modifier = Modifier,
    layout: StorageCardLayout = StorageCardLayout.ROW,
) {
    val container = MaterialTheme.colorScheme.surfaceVariant
    val (icon, tint, label) = when (syncState) {
        SyncCardState.SYNCED -> Triple(
            Icons.Default.Check,
            MaterialTheme.colorScheme.extended.success,
            stringResource(Res.string.ds_storage_card_sync_synced),
        )
        SyncCardState.SYNCING -> Triple(
            Icons.Default.Sync,
            MaterialTheme.colorScheme.primary,
            stringResource(Res.string.ds_storage_card_sync_syncing),
        )
        SyncCardState.OFFLINE -> Triple(
            Icons.Default.CloudOff,
            MaterialTheme.colorScheme.extended.offline,
            stringResource(Res.string.ds_storage_card_sync_offline),
        )
    }

    val fraction = if (totalBytes > 0L) {
        (usedBytes.coerceAtLeast(0L).toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }

    when (layout) {
        StorageCardLayout.ROW -> StorageCardRow(
            container = container,
            icon = icon,
            tint = tint,
            label = label,
            fraction = fraction,
            usedBytes = usedBytes,
            totalBytes = totalBytes,
            modifier = modifier,
        )
        StorageCardLayout.COLUMN -> StorageCardColumn(
            container = container,
            icon = icon,
            tint = tint,
            label = label,
            fraction = fraction,
            usedBytes = usedBytes,
            totalBytes = totalBytes,
            modifier = modifier,
        )
    }
}

@Composable
private fun StorageCardRow(
    container: Color,
    icon: ImageVector,
    tint: Color,
    label: String,
    fraction: Float,
    usedBytes: Long,
    totalBytes: Long,
    modifier: Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(container)
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        StorageDonut(
            fraction = fraction,
            diameter = 72.dp,
            stroke = 8.dp,
            indicatorColor = tint,
            trackColor = MaterialTheme.colorScheme.surface,
        )
        HorizontalSpacer(width = 16.dp)
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(Res.string.storage_label),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            VerticalSpacer(height = 4.dp)
            Text(
                text = stringResource(
                    Res.string.storage_used_of,
                    formatStorageBytes(usedBytes),
                    formatStorageBytes(totalBytes),
                ),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
        HorizontalSpacer(width = 12.dp)
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(20.dp),
            )
            VerticalSpacer(height = 4.dp)
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = tint,
            )
        }
    }
}

@Composable
private fun StorageCardColumn(
    container: Color,
    icon: ImageVector,
    tint: Color,
    label: String,
    fraction: Float,
    usedBytes: Long,
    totalBytes: Long,
    modifier: Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(container)
            .padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(contentAlignment = Alignment.Center) {
            StorageDonut(
                fraction = fraction,
                diameter = 140.dp,
                stroke = 12.dp,
                indicatorColor = tint,
                trackColor = MaterialTheme.colorScheme.surface,
            )
            Text(
                text = "${(fraction * 100).roundToInt()}%",
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
        VerticalSpacer(height = 16.dp)
        Text(
            text = stringResource(Res.string.storage_label),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        VerticalSpacer(height = 4.dp)
        Text(
            text = stringResource(
                Res.string.storage_used_of,
                formatStorageBytes(usedBytes),
                formatStorageBytes(totalBytes),
            ),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        VerticalSpacer(height = 12.dp)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = tint,
            )
        }
    }
}

/**
 * Circular percentage gauge per Figma `storage-card`. Track is rendered at
 * full circle in [trackColor]; fill is a foreground arc starting at 12 o'clock
 * (-90°) and sweeping clockwise to [fraction] · 360°. Stroke uses ROUND caps
 * to match the rounded-end pill in `progress-bar`.
 */
@Composable
private fun StorageDonut(
    fraction: Float,
    diameter: Dp,
    stroke: Dp,
    indicatorColor: Color,
    trackColor: Color,
) {
    val safeFraction = fraction.coerceIn(0f, 1f)
    Canvas(modifier = Modifier.size(diameter)) {
        val strokePx = stroke.toPx()
        val arcSize = Size(size.width - strokePx, size.height - strokePx)
        val topLeft = Offset(strokePx / 2f, strokePx / 2f)

        drawArc(
            color = trackColor,
            startAngle = 0f,
            sweepAngle = 360f,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = Stroke(width = strokePx, cap = androidx.compose.ui.graphics.StrokeCap.Round),
        )
        if (safeFraction > 0f) {
            drawArc(
                color = indicatorColor,
                startAngle = -90f,
                sweepAngle = 360f * safeFraction,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokePx, cap = androidx.compose.ui.graphics.StrokeCap.Round),
            )
        }
    }
}
