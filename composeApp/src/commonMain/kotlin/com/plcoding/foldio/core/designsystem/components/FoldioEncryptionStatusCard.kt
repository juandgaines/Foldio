package com.plcoding.foldio.core.designsystem.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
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
 * (1625:9988). 358dp wide. Wave 6 (settings) consumer.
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
    val icon = spec.icon
    val tint = spec.tint
    val title = spec.title
    val body = spec.body
    val actionLabel = spec.actionLabel

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(24.dp),
            )
            HorizontalSpacer(width = 12.dp)
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
        VerticalSpacer(height = 8.dp)
        Text(
            text = body,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (actionLabel != null) {
            VerticalSpacer(height = 12.dp)
            FoldioPrimaryButton(
                text = actionLabel,
                onClick = onAction,
                modifier = Modifier.fillMaxWidth(),
            )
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
