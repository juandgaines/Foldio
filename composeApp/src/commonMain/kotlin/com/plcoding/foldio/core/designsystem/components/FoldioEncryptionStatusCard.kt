package com.plcoding.foldio.core.designsystem.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.LockReset
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.plcoding.foldio.core.designsystem.theme.extended
import foldio.composeapp.generated.resources.Res
import foldio.composeapp.generated.resources.ds_encryption_status_needs_reencryption_action
import foldio.composeapp.generated.resources.ds_encryption_status_needs_reencryption_body
import foldio.composeapp.generated.resources.ds_encryption_status_needs_reencryption_title
import foldio.composeapp.generated.resources.ds_encryption_status_ok_body
import foldio.composeapp.generated.resources.ds_encryption_status_ok_title
import foldio.composeapp.generated.resources.ds_encryption_status_reencrypting_body
import foldio.composeapp.generated.resources.ds_encryption_status_reencrypting_title
import org.jetbrains.compose.resources.stringResource

/**
 * Settings-level encryption-status card per Figma `encryption-status`
 * (1625:9988). Horizontal 358dp × 58dp (OK / NEEDS) or 68dp (REENCRYPTING)
 * row.
 *
 * Layout: leading icon + 2-line text (title + subtitle) + optional right-side
 * action (Re-encrypt button) or inline progress bar (REENCRYPTING).
 *
 * Wave 6 (settings) consumer.
 */
enum class EncryptionStatusState {
    OK,
    NEEDS_REENCRYPTION,
    REENCRYPTING,
}

@Composable
fun FoldioEncryptionStatusCard(
    state: EncryptionStatusState,
    onAction: () -> Unit,
    modifier: Modifier = Modifier,
    progress: Float = 0f,
) {
    val spec = when (state) {
        EncryptionStatusState.OK -> EncryptionSpec(
            icon = Icons.Default.Lock,
            tint = MaterialTheme.colorScheme.extended.success,
            title = stringResource(Res.string.ds_encryption_status_ok_title),
            body = stringResource(Res.string.ds_encryption_status_ok_body),
            actionLabel = null,
        )
        EncryptionStatusState.NEEDS_REENCRYPTION -> EncryptionSpec(
            icon = Icons.Default.LockOpen,
            tint = MaterialTheme.colorScheme.extended.warning,
            title = stringResource(Res.string.ds_encryption_status_needs_reencryption_title),
            body = stringResource(Res.string.ds_encryption_status_needs_reencryption_body),
            actionLabel = stringResource(Res.string.ds_encryption_status_needs_reencryption_action),
        )
        EncryptionStatusState.REENCRYPTING -> EncryptionSpec(
            icon = Icons.Default.LockReset,
            tint = MaterialTheme.colorScheme.primary,
            title = stringResource(Res.string.ds_encryption_status_reencrypting_title),
            body = stringResource(Res.string.ds_encryption_status_reencrypting_body),
            actionLabel = null,
        )
    }

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 36.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = spec.icon,
                contentDescription = null,
                tint = spec.tint,
                modifier = Modifier.size(24.dp),
            )
            HorizontalSpacer(width = 12.dp)
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = spec.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = spec.body,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (spec.actionLabel != null) {
                HorizontalSpacer(width = 12.dp)
                FoldioPrimaryButton(
                    text = spec.actionLabel,
                    onClick = onAction,
                    size = FoldioButtonSize.XS,
                )
            }
        }
        if (state == EncryptionStatusState.REENCRYPTING) {
            VerticalSpacer(height = 8.dp)
            FoldioProgressBarFullWidth(progress = progress)
        }
    }
}

private data class EncryptionSpec(
    val icon: androidx.compose.ui.graphics.vector.ImageVector,
    val tint: androidx.compose.ui.graphics.Color,
    val title: String,
    val body: String,
    val actionLabel: String?,
)
