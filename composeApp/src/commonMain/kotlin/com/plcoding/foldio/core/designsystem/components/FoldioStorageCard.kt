package com.plcoding.foldio.core.designsystem.components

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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.plcoding.foldio.core.designsystem.theme.extended
import foldio.composeapp.generated.resources.Res
import foldio.composeapp.generated.resources.ds_storage_card_sync_offline
import foldio.composeapp.generated.resources.ds_storage_card_sync_synced
import foldio.composeapp.generated.resources.ds_storage_card_sync_syncing
import foldio.composeapp.generated.resources.storage_label
import foldio.composeapp.generated.resources.storage_used_of
import org.jetbrains.compose.resources.stringResource

/**
 * Per Figma `storage-card` (828:294).
 *
 * Two layouts:
 * - [StorageCardLayout.ROW] = 362x105 — left column (label + bytes), right
 *   column (sync icon + sync state copy).
 * - [StorageCardLayout.COLUMN] = 260x262 — vertical layout for Home dashboard.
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
            VerticalSpacer(height = 8.dp)
            FoldioProgressBarFullWidth(progress = fraction)
        }
        HorizontalSpacer(width = 16.dp)
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(28.dp),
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
        horizontalAlignment = Alignment.Start,
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(tint.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(24.dp),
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
        FoldioProgressBarFullWidth(progress = fraction)
        VerticalSpacer(height = 8.dp)
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = tint,
        )
    }
}
