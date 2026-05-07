package com.plcoding.foldio.core.designsystem.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import foldio.composeapp.generated.resources.Res
import foldio.composeapp.generated.resources.ds_operations_pill_failed
import foldio.composeapp.generated.resources.ds_operations_pill_in_progress
import org.jetbrains.compose.resources.stringResource

/**
 * Per-operation queue indicator pill per Figma `ongoing-operations-pill`
 * (1357:8177).
 *
 * Distinct from [FoldioSyncStatusPill], which surfaces the SSE/sync engine
 * connection state. This pill counts in-flight uploads/downloads and flags
 * partial failures.
 *
 * - ACTIVE       -> primary tint, Sync icon, "<n> in progress" copy.
 * - HAS_FAILURES -> error tint, ErrorOutline icon, "<n> failed" copy.
 *
 * Will be wired in the Wave 4 uploads queue; ships now so Wave 4 doesn't
 * churn the DS layer.
 */
enum class OperationsPillState {
    ACTIVE,
    HAS_FAILURES,
}

@Composable
fun FoldioOperationsPill(
    state: OperationsPillState,
    activeCount: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val (icon, tint, label) = when (state) {
        OperationsPillState.ACTIVE ->
            Triple(
                Icons.Default.Sync,
                MaterialTheme.colorScheme.primary,
                stringResource(Res.string.ds_operations_pill_in_progress, activeCount),
            )
        OperationsPillState.HAS_FAILURES ->
            Triple(
                Icons.Default.ErrorOutline,
                MaterialTheme.colorScheme.error,
                stringResource(Res.string.ds_operations_pill_failed, activeCount),
            )
    }

    Row(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(tint.copy(alpha = 0.12f))
            .clickable(onClick = onClick)
            .heightIn(min = 28.dp)
            .padding(horizontal = 12.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(16.dp),
        )
        HorizontalSpacer(width = 6.dp)
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = tint,
        )
    }
}
