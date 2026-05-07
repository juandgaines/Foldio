package com.plcoding.foldio.core.designsystem.components

import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.CloudQueue
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.plcoding.foldio.core.designsystem.theme.extended
import foldio.composeapp.generated.resources.Res
import foldio.composeapp.generated.resources.sync_status_available
import foldio.composeapp.generated.resources.sync_status_conflict
import foldio.composeapp.generated.resources.sync_status_download_failed
import foldio.composeapp.generated.resources.sync_status_download_queued
import foldio.composeapp.generated.resources.sync_status_downloading
import foldio.composeapp.generated.resources.sync_status_item_error
import foldio.composeapp.generated.resources.sync_status_partially_offline
import foldio.composeapp.generated.resources.sync_status_synced
import foldio.composeapp.generated.resources.sync_status_syncing
import foldio.composeapp.generated.resources.sync_status_unavailable
import foldio.composeapp.generated.resources.sync_status_upload_queued
import foldio.composeapp.generated.resources.sync_status_uploading
import org.jetbrains.compose.resources.stringResource

/**
 * Renders the per-item sync badge for the file row. Twelve states mapped to
 * (icon, tint, content-description) per Figma sync-badge `1001:472`.
 *
 * Tints lean on `MaterialTheme.colorScheme.extended.*` for success / warning /
 * offline; transient transfer states use `primary`; failure states use `error`.
 */
@Composable
fun SyncStatusIndicator(
    syncStatus: ItemSyncStatus,
    modifier: Modifier = Modifier,
) {
    // 12 distinct (icon, tint) pairs per Figma `sync-badge` (1001:472).
    // Disambiguation rules:
    //  - UPLOADING/DOWNLOADING use directional Upload/Download glyphs vs the
    //    bidirectional generic Sync used by SYNCING.
    //  - UPLOAD_QUEUED/DOWNLOAD_QUEUED use ArrowUpward/ArrowDownward at the
    //    offline tint so the queued direction is still legible.
    //  - PARTIALLY_OFFLINE uses Cloud (warning tint) — the "some content
    //    available, some not" semantic — distinct from UNAVAILABLE (CloudOff)
    //    and DOWNLOAD_FAILED (Refresh + error).
    val icon = when (syncStatus) {
        ItemSyncStatus.SYNCED -> Icons.Default.Check
        ItemSyncStatus.AVAILABLE -> Icons.Default.CloudQueue
        ItemSyncStatus.UNAVAILABLE -> Icons.Default.CloudOff
        ItemSyncStatus.SYNCING -> Icons.Default.Sync
        ItemSyncStatus.UPLOADING -> Icons.Default.Upload
        ItemSyncStatus.UPLOAD_QUEUED -> Icons.Default.ArrowUpward
        ItemSyncStatus.ERROR -> Icons.Default.ErrorOutline
        ItemSyncStatus.CONFLICT -> Icons.Default.Warning
        ItemSyncStatus.DOWNLOADING -> Icons.Default.Download
        ItemSyncStatus.DOWNLOAD_FAILED -> Icons.Default.Refresh
        ItemSyncStatus.DOWNLOAD_QUEUED -> Icons.Default.ArrowDownward
        ItemSyncStatus.PARTIALLY_OFFLINE -> Icons.Default.Cloud
    }

    val tint = when (syncStatus) {
        ItemSyncStatus.SYNCED,
        ItemSyncStatus.AVAILABLE -> MaterialTheme.colorScheme.extended.success

        ItemSyncStatus.UNAVAILABLE,
        ItemSyncStatus.UPLOAD_QUEUED,
        ItemSyncStatus.DOWNLOAD_QUEUED -> MaterialTheme.colorScheme.extended.offline

        ItemSyncStatus.SYNCING,
        ItemSyncStatus.UPLOADING,
        ItemSyncStatus.DOWNLOADING -> MaterialTheme.colorScheme.primary

        ItemSyncStatus.ERROR,
        ItemSyncStatus.DOWNLOAD_FAILED -> MaterialTheme.colorScheme.error

        ItemSyncStatus.CONFLICT,
        ItemSyncStatus.PARTIALLY_OFFLINE -> MaterialTheme.colorScheme.extended.warning
    }

    val descriptionRes = when (syncStatus) {
        ItemSyncStatus.SYNCED -> Res.string.sync_status_synced
        ItemSyncStatus.AVAILABLE -> Res.string.sync_status_available
        ItemSyncStatus.UNAVAILABLE -> Res.string.sync_status_unavailable
        ItemSyncStatus.SYNCING -> Res.string.sync_status_syncing
        ItemSyncStatus.UPLOADING -> Res.string.sync_status_uploading
        ItemSyncStatus.UPLOAD_QUEUED -> Res.string.sync_status_upload_queued
        ItemSyncStatus.ERROR -> Res.string.sync_status_item_error
        ItemSyncStatus.CONFLICT -> Res.string.sync_status_conflict
        ItemSyncStatus.DOWNLOADING -> Res.string.sync_status_downloading
        ItemSyncStatus.DOWNLOAD_FAILED -> Res.string.sync_status_download_failed
        ItemSyncStatus.DOWNLOAD_QUEUED -> Res.string.sync_status_download_queued
        ItemSyncStatus.PARTIALLY_OFFLINE -> Res.string.sync_status_partially_offline
    }

    Icon(
        imageVector = icon,
        contentDescription = stringResource(descriptionRes),
        tint = tint,
        modifier = modifier.size(16.dp),
    )
}
