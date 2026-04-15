package com.plcoding.foldio.core.designsystem.components

import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.plcoding.foldio.core.designsystem.theme.extended
import foldio.composeapp.generated.resources.Res
import foldio.composeapp.generated.resources.sync_status_conflict
import foldio.composeapp.generated.resources.sync_status_synced
import foldio.composeapp.generated.resources.sync_status_syncing
import org.jetbrains.compose.resources.stringResource

@Composable
fun SyncStatusIndicator(
    syncStatus: SyncStatus,
    modifier: Modifier = Modifier,
) {
    val (icon, tint, descriptionRes) = when (syncStatus) {
        SyncStatus.SYNCED -> Triple(
            Icons.Default.Check,
            MaterialTheme.colorScheme.extended.success,
            Res.string.sync_status_synced,
        )
        SyncStatus.SYNCING -> Triple(
            Icons.Default.Sync,
            MaterialTheme.colorScheme.primary,
            Res.string.sync_status_syncing,
        )
        SyncStatus.CONFLICT -> Triple(
            Icons.Default.Warning,
            MaterialTheme.colorScheme.extended.warning,
            Res.string.sync_status_conflict,
        )
    }

    Icon(
        imageVector = icon,
        contentDescription = stringResource(descriptionRes),
        tint = tint,
        modifier = modifier.size(16.dp),
    )
}
