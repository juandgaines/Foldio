package com.plcoding.foldio.core.designsystem.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.Laptop
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Tablet
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.plcoding.foldio.core.designsystem.theme.FoldioTheme
import foldio.composeapp.generated.resources.Res
import foldio.composeapp.generated.resources.quota_session_row_cancel_a11y
import org.jetbrains.compose.resources.stringResource

/**
 * Per-device active-upload row inside [FoldioActiveUploadsSheet], per Figma
 * `2660:14753` (358×74dp, 12dp radius, surface bg). Device-kind tile + name +
 * subtitle + optional mini progress bar + trailing ✕ (per-device cancel).
 *
 * Stateless per `feedback_no_remember_in_ds_components`; every input is a
 * primitive or callback — the atom imports no upload/sync domain types. The
 * caller groups uploads by device and pre-formats the subtitle
 * ("12 files · 340 MB · 60%" or "… · Queued").
 *
 * @param deviceName Device label (e.g. "MacBook Pro"), 1-line ellipsis.
 * @param subtitle Pre-formatted aggregate line.
 * @param deviceKind Drives the leading tile glyph (reuses [VersionDeviceKind]).
 * @param progress Group progress 0f..1f, or `null` when queued / not started —
 *   null omits the progress bar (the subtitle conveys the "Queued" status).
 * @param onCancel Trailing ✕ tap — opens the per-device cancel confirm.
 * @param cancelEnabled When false the ✕ greys out and its click is suppressed
 *   (e.g. a cancel is already in flight against this device).
 */
@Composable
fun FoldioActiveUploadSessionRow(
    deviceName: String,
    subtitle: String,
    deviceKind: VersionDeviceKind,
    progress: Float?,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
    cancelEnabled: Boolean = true,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 74.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surface)
            .padding(start = 16.dp, end = 12.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        DeviceTile(deviceKind = deviceKind)
        HorizontalSpacer(width = 12.dp)
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = deviceName,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                // Mono caption in Figma → Inter labelSmall (theme is Inter-only).
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (progress != null) {
                FoldioProgressBar(
                    progress = progress,
                    kind = ProgressBarKind.DEFAULT,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        HorizontalSpacer(width = 12.dp)
        IconButton(
            onClick = onCancel,
            enabled = cancelEnabled,
            modifier = Modifier.size(32.dp),
        ) {
            Icon(
                imageVector = Icons.Filled.Close,
                contentDescription = stringResource(
                    Res.string.quota_session_row_cancel_a11y,
                    deviceName,
                ),
                tint = if (cancelEnabled) {
                    MaterialTheme.colorScheme.onSurfaceVariant
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
                },
                modifier = Modifier.size(22.dp),
            )
        }
    }
}

@Composable
private fun DeviceTile(deviceKind: VersionDeviceKind) {
    val glyph: ImageVector = when (deviceKind) {
        VersionDeviceKind.LAPTOP -> Icons.Filled.Laptop
        VersionDeviceKind.PHONE -> Icons.Filled.PhoneAndroid
        VersionDeviceKind.TABLET -> Icons.Filled.Tablet
        VersionDeviceKind.OTHER -> Icons.Filled.Devices
    }
    // Figma plate `#1d2a44` / glyph `#7fb0ff` → primary-blue-tinted plate per
    // design cache F5 (single consumer; not promoted to a token).
    Box(
        modifier = Modifier
            .size(44.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = glyph,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(24.dp),
        )
    }
}

@Preview
@Composable
private fun FoldioActiveUploadSessionRowPreview() {
    FoldioTheme {
        Column(
            modifier = Modifier
                .width(358.dp)
                .padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FoldioActiveUploadSessionRow(
                deviceName = "MacBook Pro",
                subtitle = "12 files · 340 MB · 60%",
                deviceKind = VersionDeviceKind.LAPTOP,
                progress = 0.6f,
                onCancel = {},
                modifier = Modifier.testTag("quota-session-row-mac"),
            )
            FoldioActiveUploadSessionRow(
                deviceName = "Pixel 8",
                subtitle = "3 files · 88 MB · Queued",
                deviceKind = VersionDeviceKind.PHONE,
                progress = null,
                onCancel = {},
            )
        }
    }
}
