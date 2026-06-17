package com.plcoding.foldio.core.designsystem.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.plcoding.foldio.core.designsystem.theme.extended
import foldio.composeapp.generated.resources.Res
import foldio.composeapp.generated.resources.ds_operations_pill_active_syncing
import foldio.composeapp.generated.resources.ds_operations_pill_complete
import foldio.composeapp.generated.resources.ds_operations_pill_dismiss_a11y
import foldio.composeapp.generated.resources.ds_operations_pill_in_progress
import foldio.composeapp.generated.resources.ds_operations_pill_partial
import foldio.composeapp.generated.resources.ds_operations_pill_some_failed
import org.jetbrains.compose.resources.stringResource

/**
 * Per-operation queue indicator pill per Figma `ongoing-operations-pill`
 * (1357:8177). A single 320×44 pill with leading state icon + status copy +
 * trailing chevron-right affordance — taps drill into the operations queue.
 *
 * Distinct from [FoldioSyncStatusPill], which surfaces the SSE/sync engine
 * connection state. This pill counts in-flight uploads/downloads/etc. and
 * surfaces partial failures inline.
 *
 * State semantics:
 *   - ACTIVE         -> primary tint, Sync icon. "Syncing <active> of <total>
 *                       items" when a `totalCount` is supplied (Sync) — the first
 *                       number is the IN-PROGRESS/transferring count, not done —
 *                       else the count-only "<n> in progress" (Home).
 *   - HAS_FAILURES   -> error tint, ErrorOutline icon, "<done> of <total> done ·
 *                       <failed> failed" copy.
 *   - PARTIAL_FAILURE -> primary tint, Sync icon, "<done> of <total> done · <failed> failed" copy.
 *
 * Wave 4 / W5a consumer.
 */
enum class OperationsPillState {
    ACTIVE,
    HAS_FAILURES,
    PARTIAL_FAILURE,
    // Sync-UI corrections: the batch finished with zero failures and persists
    // (green check, "Upload complete") until the user dismisses it via the X.
    COMPLETE,
}

@Composable
fun FoldioOperationsPill(
    state: OperationsPillState,
    activeCount: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    doneCount: Int = 0,
    totalCount: Int = 0,
    failedCount: Int = 0,
    // Sync-UI corrections: when non-null a trailing close (×) is rendered after
    // the chevron and the pill persists until the caller dismisses it. Stateless
    // — the persistence flag lives in the caller (the aggregator), not here.
    onDismiss: (() -> Unit)? = null,
) {
    val (icon, tint, label) = when (state) {
        OperationsPillState.ACTIVE ->
            Triple(
                Icons.Default.Sync,
                MaterialTheme.colorScheme.primary,
                // Two ACTIVE copies: when a total is supplied (Sync, sync-rows-spec
                // §9) render "Syncing {active} of {total} items" — the first number
                // is the in-progress/transferring count, NOT done (the phone-A proof
                // frame reads "Syncing 2 of 5" with 0 done, 2 transferring). Otherwise
                // the count-only "{n} in progress" (Home tracks only an active count).
                if (totalCount > 0) {
                    stringResource(Res.string.ds_operations_pill_active_syncing, activeCount, totalCount)
                } else {
                    stringResource(Res.string.ds_operations_pill_in_progress, activeCount)
                },
            )
        OperationsPillState.HAS_FAILURES ->
            Triple(
                Icons.Default.ErrorOutline,
                MaterialTheme.colorScheme.error,
                stringResource(Res.string.ds_operations_pill_some_failed),
            )
        OperationsPillState.PARTIAL_FAILURE ->
            Triple(
                Icons.Default.Sync,
                MaterialTheme.colorScheme.primary,
                // Active + failed (no "done" under the durable model).
                stringResource(Res.string.ds_operations_pill_partial, activeCount, totalCount, failedCount),
            )
        OperationsPillState.COMPLETE ->
            Triple(
                Icons.Default.CheckCircle,
                MaterialTheme.colorScheme.extended.success,
                stringResource(Res.string.ds_operations_pill_complete),
            )
    }

    Row(
        modifier = modifier
            .clip(RoundedCornerShape(22.dp))
            .background(tint.copy(alpha = 0.12f))
            .clickable(onClick = onClick)
            .heightIn(min = 44.dp)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(18.dp),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = tint,
            modifier = Modifier.weight(1f, fill = false),
        )
        // The Row content + chevron sit at the start; if the caller stretches
        // the pill (e.g. .fillMaxWidth()) the trailing chevron pins right.
        Icon(
            imageVector = Icons.Default.ChevronRight,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(20.dp),
        )
        // Sync-UI corrections: trailing close (×) — dismisses the persistent pill
        // without affecting in-flight work. Rendered only when the caller opts in.
        if (onDismiss != null) {
            IconButton(
                onClick = onDismiss,
                modifier = Modifier.size(20.dp),
            ) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = stringResource(Res.string.ds_operations_pill_dismiss_a11y),
                    tint = tint,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}
