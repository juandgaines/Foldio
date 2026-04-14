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

@Composable
fun SyncStatusIndicator(
    syncStatus: SyncStatus,
    modifier: Modifier = Modifier,
) {
    val (icon, tint) = when (syncStatus) {
        SyncStatus.SYNCED -> Icons.Default.Check to MaterialTheme.colorScheme.extended.success
        SyncStatus.SYNCING -> Icons.Default.Sync to MaterialTheme.colorScheme.primary
        SyncStatus.CONFLICT -> Icons.Default.Warning to MaterialTheme.colorScheme.extended.warning
    }

    Icon(
        imageVector = icon,
        contentDescription = syncStatus.name,
        tint = tint,
        modifier = modifier.size(16.dp),
    )
}
