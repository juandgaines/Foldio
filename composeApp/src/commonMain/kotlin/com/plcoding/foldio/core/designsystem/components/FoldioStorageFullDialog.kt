package com.plcoding.foldio.core.designsystem.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.plcoding.foldio.core.designsystem.theme.FoldioTheme
import com.plcoding.foldio.core.designsystem.theme.extended
import foldio.composeapp.generated.resources.Res
import foldio.composeapp.generated.resources.quota_dialog_close_a11y
import foldio.composeapp.generated.resources.quota_storage_full_icon_a11y
import org.jetbrains.compose.resources.stringResource

/**
 * Storage-full recovery dialog per Figma `2661:14781` (340dp, 24dp radius,
 * surfaceVariant). Cloud-off (amber) icon plate, title, body, an amber WARNING
 * quota progress bar + "{used} of {total} used" caption, a primary CTA, a ghost
 * text CTA, and a top-right close ✕.
 *
 * Stateless per `feedback_no_remember_in_ds_components` — every input is hoisted.
 * All display strings (`title`, `body`, button labels, `usageCaption`) are
 * pre-resolved by the caller; the atom imports no upload/sync domain types. The
 * quota fraction is derived from the primitive byte counts so callers pass raw
 * `usedBytes` / `totalBytes` rather than a pre-computed float.
 *
 * @param usedBytes Bytes consumed; drives the quota-bar fill fraction.
 * @param totalBytes Quota ceiling; the fill = `usedBytes / totalBytes` clamped.
 * @param title Pre-resolved title (e.g. "Storage full").
 * @param body Pre-resolved body copy.
 * @param usageCaption Pre-formatted "9.8 GB of 10 GB used" caption.
 * @param primaryLabel Primary CTA label (e.g. "Review active uploads").
 * @param secondaryLabel Ghost CTA label (e.g. "Free up space").
 * @param onPrimary Primary CTA tap.
 * @param onSecondary Ghost CTA tap.
 * @param onDismiss Close ✕ / scrim tap.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FoldioStorageFullDialog(
    usedBytes: Long,
    totalBytes: Long,
    title: String,
    body: String,
    usageCaption: String,
    primaryLabel: String,
    secondaryLabel: String,
    onPrimary: () -> Unit,
    onSecondary: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val usedFraction = if (totalBytes > 0L) {
        (usedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
    } else {
        1f
    }

    BasicAlertDialog(
        onDismissRequest = onDismiss,
        modifier = modifier,
    ) {
        Surface(
            shape = FoldioTheme.shapes.dialogShape,
            color = MaterialTheme.colorScheme.surfaceVariant,
        ) {
            Box {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    StorageFullIconPlate()
                    VerticalSpacer(height = 12.dp)
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center,
                    )
                    VerticalSpacer(height = 8.dp)
                    Text(
                        text = body,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                    VerticalSpacer(height = 16.dp)
                    FoldioProgressBarFullWidth(
                        progress = usedFraction,
                        kind = ProgressBarKind.WARNING,
                    )
                    VerticalSpacer(height = 8.dp)
                    Text(
                        // Mono caption in Figma → Inter labelSmall (theme is
                        // Inter-only). Tinted `extended.offline` per design cache.
                        text = usageCaption,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.extended.offline,
                        textAlign = TextAlign.Center,
                    )
                    VerticalSpacer(height = 20.dp)
                    FoldioPrimaryButton(
                        text = primaryLabel,
                        onClick = onPrimary,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    VerticalSpacer(height = 8.dp)
                    FoldioGhostButton(
                        text = secondaryLabel,
                        onClick = onSecondary,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp)
                        .size(32.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = stringResource(Res.string.quota_dialog_close_a11y),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun StorageFullIconPlate() {
    val tint = MaterialTheme.colorScheme.extended.warning
    Box(
        modifier = Modifier
            .size(52.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(tint.copy(alpha = 0.12f)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.Filled.CloudOff,
            contentDescription = stringResource(Res.string.quota_storage_full_icon_a11y),
            tint = tint,
            modifier = Modifier.size(26.dp),
        )
    }
}

@Preview
@Composable
private fun FoldioStorageFullDialogPreview() {
    FoldioTheme {
        // Embed the dialog content directly (BasicAlertDialog needs a host in
        // preview); the surface + column mirror the runtime dialog body.
        Surface(
            shape = FoldioTheme.shapes.dialogShape,
            color = MaterialTheme.colorScheme.surfaceVariant,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Top,
            ) {
                StorageFullIconPlate()
                VerticalSpacer(height = 12.dp)
                Text(
                    text = "Storage full",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                VerticalSpacer(height = 8.dp)
                Text(
                    text = "You're out of space. Uploads still running on your " +
                        "other devices are holding it.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                VerticalSpacer(height = 16.dp)
                FoldioProgressBarFullWidth(progress = 0.98f, kind = ProgressBarKind.WARNING)
                VerticalSpacer(height = 8.dp)
                Text(
                    text = "9.8 GB of 10 GB used",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.extended.offline,
                )
                VerticalSpacer(height = 20.dp)
                FoldioPrimaryButton(
                    text = "Review active uploads",
                    onClick = {},
                    modifier = Modifier.fillMaxWidth(),
                )
                VerticalSpacer(height = 8.dp)
                FoldioGhostButton(
                    text = "Free up space",
                    onClick = {},
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}
