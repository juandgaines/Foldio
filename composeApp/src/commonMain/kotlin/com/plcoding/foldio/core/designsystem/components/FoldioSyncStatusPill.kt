package com.plcoding.foldio.core.designsystem.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PauseCircle
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.plcoding.foldio.core.designsystem.theme.extended
import com.plcoding.foldio.sync.domain.SyncStatus
import foldio.composeapp.generated.resources.Res
import foldio.composeapp.generated.resources.sync_status_connecting
import foldio.composeapp.generated.resources.sync_status_paused
import foldio.composeapp.generated.resources.sync_status_paused_wifi
import foldio.composeapp.generated.resources.sync_status_pill_a11y
import foldio.composeapp.generated.resources.sync_status_synced
import org.jetbrains.compose.resources.stringResource

/**
 * Ambient sync-status pill for CONNECTING / SYNCED / PAUSED states per AC-006-100..103,
 * AC-006-106. Stays stateless — the 3-second SYNCED auto-hide lives in the
 * FileBrowserViewModel (per `feedback_no_remember_in_ds_components`).
 *
 * The ERROR state is rendered by [FoldioSyncErrorBanner] (full-width banner with retry),
 * and the OFFLINE state is deferred to the existing offline banner in FileBrowserScreen
 * so the two never overlap (see wave-3-sync design cache §Interaction with OfflineBanner).
 * The [SyncStatus.OFFLINE] and [SyncStatus.ERROR] branches here render nothing so callers
 * don't have to pre-filter — simpler call sites, same visual result.
 *
 * @param status the current sync state from `SyncRepository.status`
 * @param wifiOnly when true and status is [SyncStatus.PAUSED], uses the Wi-Fi-only copy
 *                 + PauseCircle icon (AC-006-103). Ignored for other states.
 */
@Composable
fun FoldioSyncStatusPill(
    status: SyncStatus,
    modifier: Modifier = Modifier,
    wifiOnly: Boolean = false,
) {
    // ERROR and OFFLINE are rendered elsewhere (banner / device-level offline banner).
    // Keep the component tolerant so callers can pass the raw SyncStatus without a when.
    if (status == SyncStatus.ERROR || status == SyncStatus.OFFLINE) return

    val label = when (status) {
        SyncStatus.CONNECTING -> stringResource(Res.string.sync_status_connecting)
        SyncStatus.SYNCED -> stringResource(Res.string.sync_status_synced)
        SyncStatus.PAUSED -> if (wifiOnly) {
            stringResource(Res.string.sync_status_paused_wifi)
        } else {
            stringResource(Res.string.sync_status_paused)
        }
        // Already early-returned above; the compiler can't narrow across the if-return.
        SyncStatus.ERROR, SyncStatus.OFFLINE -> return
    }

    val pillA11y = stringResource(Res.string.sync_status_pill_a11y, label)
    Row(
        modifier = modifier
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .semantics { contentDescription = pillA11y },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        when (status) {
            SyncStatus.CONNECTING -> CircularProgressIndicator(
                modifier = Modifier.size(14.dp),
                color = MaterialTheme.colorScheme.primary,
                strokeWidth = 1.5.dp,
            )
            SyncStatus.SYNCED -> Icon(
                imageVector = Icons.Default.CheckCircle,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.extended.success,
                modifier = Modifier.size(14.dp),
            )
            SyncStatus.PAUSED -> Icon(
                imageVector = if (wifiOnly) Icons.Default.PauseCircle else Icons.Default.Pause,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.extended.offline,
                modifier = Modifier.size(14.dp),
            )
            SyncStatus.ERROR, SyncStatus.OFFLINE -> Unit // unreachable (early return above)
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(start = 6.dp),
        )
    }
}
