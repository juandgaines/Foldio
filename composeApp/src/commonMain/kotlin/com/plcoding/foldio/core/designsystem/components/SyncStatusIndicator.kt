package com.plcoding.foldio.core.designsystem.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.plcoding.foldio.core.designsystem.theme.extended
import foldio.composeapp.generated.resources.Res
import foldio.composeapp.generated.resources.sync_status_available
import foldio.composeapp.generated.resources.sync_status_conflict
import foldio.composeapp.generated.resources.sync_status_download_failed
import foldio.composeapp.generated.resources.sync_status_download_queued
import foldio.composeapp.generated.resources.sync_status_downloading
import foldio.composeapp.generated.resources.sync_status_item_error
import foldio.composeapp.generated.resources.sync_status_stale
import foldio.composeapp.generated.resources.sync_status_synced
import foldio.composeapp.generated.resources.sync_status_syncing
import foldio.composeapp.generated.resources.sync_status_unavailable
import foldio.composeapp.generated.resources.sync_status_upload_queued
import foldio.composeapp.generated.resources.sync_status_uploading
import org.jetbrains.compose.resources.stringResource

/**
 * Renders the per-item sync badge for the file row, matching Figma `sync-badge`
 * (`1001:472`) / `file-list-item · v2` (`1375:8169`).
 *
 * Each state maps to a **20 dp filled rounded plate** (10 dp corner) carrying a
 * **12 dp contrast glyph** centred inside — NOT the bare flat 16 dp glyph the
 * pre-#197 code drew. Plate fill = the state's semantic token; glyph tint = the
 * matching `on*` contrast color (white-ish on the colored plate).
 *
 * Icon + token map (per design-cache `offline-sync-badges.md` §Required icon+token):
 *  - SYNCED → `check_circle` on `extended.success`
 *  - AVAILABLE → `cloud_done` on `extended.success`
 *  - UNAVAILABLE → `cloud_off` on `extended.offline` (+ row name dims, in FileItemRow)
 *  - SYNCING → `sync` on `primary`
 *  - UPLOADING / UPLOAD_QUEUED → `upload` on `primary`
 *  - DOWNLOADING / DOWNLOAD_QUEUED → `download` on `primary`
 *  - ERROR → `error` on `error`
 *  - DOWNLOAD_FAILED → `download` on `error` (red plate)
 *  - CONFLICT → `error` on `warning`
 *  - STALE → an `outline` plate with a `?` Text (Inter SemiBold 11sp), NOT an Icon
 *
 * Tints lean on `MaterialTheme.colorScheme.extended.*` for success / warning /
 * offline; transient transfer states use `primary`; failure states use `error`.
 */
@Composable
fun SyncStatusIndicator(
    syncStatus: ItemSyncStatus,
    modifier: Modifier = Modifier,
) {
    val plateColor = when (syncStatus) {
        ItemSyncStatus.SYNCED,
        ItemSyncStatus.AVAILABLE -> MaterialTheme.colorScheme.extended.success

        ItemSyncStatus.UNAVAILABLE -> MaterialTheme.colorScheme.extended.offline

        ItemSyncStatus.SYNCING,
        ItemSyncStatus.UPLOADING,
        ItemSyncStatus.UPLOAD_QUEUED,
        ItemSyncStatus.DOWNLOADING,
        ItemSyncStatus.DOWNLOAD_QUEUED -> MaterialTheme.colorScheme.primary

        ItemSyncStatus.ERROR,
        ItemSyncStatus.DOWNLOAD_FAILED -> MaterialTheme.colorScheme.error

        ItemSyncStatus.CONFLICT -> MaterialTheme.colorScheme.extended.warning

        // Stale uses a neutral outline plate, not a semantic fill — the glyph is
        // a `?` rather than an icon (Figma renders an inline `?` on an outline plate).
        ItemSyncStatus.STALE -> MaterialTheme.colorScheme.outline
    }

    val glyphColor: Color = when (syncStatus) {
        ItemSyncStatus.SYNCED,
        ItemSyncStatus.AVAILABLE -> MaterialTheme.colorScheme.extended.onSuccess

        ItemSyncStatus.UNAVAILABLE -> MaterialTheme.colorScheme.extended.onOffline

        ItemSyncStatus.SYNCING,
        ItemSyncStatus.UPLOADING,
        ItemSyncStatus.UPLOAD_QUEUED,
        ItemSyncStatus.DOWNLOADING,
        ItemSyncStatus.DOWNLOAD_QUEUED -> MaterialTheme.colorScheme.onPrimary

        ItemSyncStatus.ERROR,
        ItemSyncStatus.DOWNLOAD_FAILED -> MaterialTheme.colorScheme.onError

        ItemSyncStatus.CONFLICT -> MaterialTheme.colorScheme.extended.onWarning

        // `?` glyph rendered at onSurfaceVariant on the outline plate per Figma.
        ItemSyncStatus.STALE -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    // STALE is the only non-icon state: a `?` character, not a Material glyph.
    val glyph: ImageVector? = when (syncStatus) {
        ItemSyncStatus.SYNCED -> Icons.Filled.CheckCircle
        ItemSyncStatus.AVAILABLE -> Icons.Filled.CloudDone
        ItemSyncStatus.UNAVAILABLE -> Icons.Filled.CloudOff
        ItemSyncStatus.SYNCING -> Icons.Filled.Sync
        ItemSyncStatus.UPLOADING,
        ItemSyncStatus.UPLOAD_QUEUED -> Icons.Filled.Upload
        ItemSyncStatus.DOWNLOADING,
        ItemSyncStatus.DOWNLOAD_QUEUED,
        ItemSyncStatus.DOWNLOAD_FAILED -> Icons.Filled.Download
        ItemSyncStatus.ERROR,
        ItemSyncStatus.CONFLICT -> Icons.Filled.Error
        ItemSyncStatus.STALE -> null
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
        ItemSyncStatus.STALE -> Res.string.sync_status_stale
        ItemSyncStatus.DOWNLOADING -> Res.string.sync_status_downloading
        ItemSyncStatus.DOWNLOAD_FAILED -> Res.string.sync_status_download_failed
        ItemSyncStatus.DOWNLOAD_QUEUED -> Res.string.sync_status_download_queued
    }
    val description = stringResource(descriptionRes)

    Box(
        modifier = modifier
            .size(20.dp)
            .background(plateColor, RoundedCornerShape(10.dp))
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        if (glyph != null) {
            Icon(
                imageVector = glyph,
                // Description lives on the plate's semantics; the glyph itself is decorative.
                contentDescription = null,
                tint = glyphColor,
                modifier = Modifier.size(12.dp),
            )
        } else {
            // STALE — inline `?`, Inter SemiBold 11sp (per Figma, no Material glyph).
            Text(
                text = "?",
                color = glyphColor,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}
