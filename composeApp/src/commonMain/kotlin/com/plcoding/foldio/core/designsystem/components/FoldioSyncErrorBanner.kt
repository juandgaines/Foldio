package com.plcoding.foldio.core.designsystem.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.plcoding.foldio.core.designsystem.theme.extended
import foldio.composeapp.generated.resources.Res
import foldio.composeapp.generated.resources.sync_status_error_body
import foldio.composeapp.generated.resources.sync_status_retry
import foldio.composeapp.generated.resources.sync_status_retry_a11y
import org.jetbrains.compose.resources.stringResource

/**
 * Full-width banner shown when SSE reconnect backoff is exhausted (AC-006-104) and the
 * user must tap Retry to attempt a fresh connection (AC-006-105). Layout mirrors the
 * existing OfflineBanner (warning-tinted full-width Row) so the two banners share
 * visual language — they just never render simultaneously (see merge rule in
 * wave-3-sync design cache §Interaction with OfflineBanner).
 *
 * Stateless per DS rules; the VM owns the retry action and resets SyncRepository's
 * backoff counter on click.
 */
@Composable
fun FoldioSyncErrorBanner(
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val warningColor = MaterialTheme.colorScheme.extended.warning
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(warningColor.copy(alpha = 0.15f))
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = Icons.Default.ErrorOutline,
            contentDescription = null,
            tint = warningColor,
            modifier = Modifier.size(20.dp),
        )
        Text(
            text = stringResource(Res.string.sync_status_error_body),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier
                .padding(start = 8.dp)
                .weight(1f),
        )
        val retryA11y = stringResource(Res.string.sync_status_retry_a11y)
        TextButton(
            onClick = onRetry,
            modifier = Modifier.semantics {
                role = Role.Button
                contentDescription = retryA11y
            },
        ) {
            Text(
                text = stringResource(Res.string.sync_status_retry),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}
