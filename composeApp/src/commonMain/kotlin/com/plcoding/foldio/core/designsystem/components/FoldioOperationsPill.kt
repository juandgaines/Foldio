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
import foldio.composeapp.generated.resources.ds_sync_pill_active
import foldio.composeapp.generated.resources.ds_sync_pill_complete
import foldio.composeapp.generated.resources.ds_sync_pill_one
import foldio.composeapp.generated.resources.ds_sync_pill_partial
import foldio.composeapp.generated.resources.ds_sync_pill_some_failed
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
    // Finished with zero failures — green check, "Upload complete"; persists
    // until the caller dismisses it.
    COMPLETE,
}

/**
 * Which copy set the pill renders. The pill is used by two surfaces:
 *  - [UPLOAD] — the upload-only copy ("Syncing N of M items", "Upload complete",
 *    "Some uploads failed"); kept for any remaining upload-scoped consumer.
 *  - [SYNC] — the app-global sync pill that summarises ALL transfer activity
 *    (uploads single + batch, downloads, pinned refreshes). Generic "Syncing N
 *    items" / "Sync complete" / "Some items failed" copy (the product decision —
 *    the pill no longer says "Upload").
 *
 * The icons / tints / states are identical across variants — only the strings
 * differ. The DS atom stays stateless: the variant is a caller-supplied parameter.
 */
enum class OperationsPillCopy {
    UPLOAD,
    SYNC,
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
    copy: OperationsPillCopy = OperationsPillCopy.UPLOAD,
    // When non-null a trailing close (×) is rendered after the chevron. Stateless
    // — the persistence flag lives in the caller (the aggregator), not here.
    onDismiss: (() -> Unit)? = null,
) {
    val (icon, tint, label) = when (state) {
        OperationsPillState.ACTIVE ->
            Triple(
                Icons.Default.Sync,
                MaterialTheme.colorScheme.primary,
                when (copy) {
                    // SYNC: generic count-only copy ("Syncing N items" / "Syncing 1
                    // item") — the global pill counts everything in flight, so there
                    // is no upload-style "of total" denominator to read.
                    OperationsPillCopy.SYNC ->
                        if (activeCount == 1) {
                            stringResource(Res.string.ds_sync_pill_one)
                        } else {
                            stringResource(Res.string.ds_sync_pill_active, activeCount)
                        }
                    // UPLOAD: two copies — with a total (Sync, sync-rows-spec §9)
                    // render "Syncing {active} of {total} items" (first number is
                    // the in-progress count, NOT done); otherwise count-only.
                    OperationsPillCopy.UPLOAD ->
                        if (totalCount > 0) {
                            stringResource(Res.string.ds_operations_pill_active_syncing, activeCount, totalCount)
                        } else {
                            stringResource(Res.string.ds_operations_pill_in_progress, activeCount)
                        }
                },
            )
        OperationsPillState.HAS_FAILURES ->
            Triple(
                Icons.Default.ErrorOutline,
                MaterialTheme.colorScheme.error,
                when (copy) {
                    OperationsPillCopy.SYNC -> stringResource(Res.string.ds_sync_pill_some_failed)
                    OperationsPillCopy.UPLOAD -> stringResource(Res.string.ds_operations_pill_some_failed)
                },
            )
        OperationsPillState.PARTIAL_FAILURE ->
            Triple(
                Icons.Default.Sync,
                MaterialTheme.colorScheme.primary,
                when (copy) {
                    // SYNC partial: "{done} of {total} done · {failed} failed".
                    OperationsPillCopy.SYNC ->
                        stringResource(Res.string.ds_sync_pill_partial, doneCount, totalCount, failedCount)
                    // UPLOAD: active + failed (no "done" under the durable model).
                    OperationsPillCopy.UPLOAD ->
                        stringResource(Res.string.ds_operations_pill_partial, activeCount, totalCount, failedCount)
                },
            )
        OperationsPillState.COMPLETE ->
            Triple(
                Icons.Default.CheckCircle,
                MaterialTheme.colorScheme.extended.success,
                when (copy) {
                    OperationsPillCopy.SYNC -> stringResource(Res.string.ds_sync_pill_complete)
                    OperationsPillCopy.UPLOAD -> stringResource(Res.string.ds_operations_pill_complete)
                },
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
        // Trailing close (×) — dismisses the pill without affecting in-flight work.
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
