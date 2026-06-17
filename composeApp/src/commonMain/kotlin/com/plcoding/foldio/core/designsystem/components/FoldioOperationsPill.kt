package com.plcoding.foldio.core.designsystem.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
 * Ongoing-operations / sync pill per Figma `upload-bar` (2790:14909).
 *
 * A dark rounded bar (56dp tall, 14dp corner, 1dp border, up to 358dp wide /
 * fill-capped) holding a leading icon PLATE, the status copy, and the trailing
 * chevron + close affordances. Distinct from [FoldioSyncStatusPill] (SSE/sync
 * engine connection dot): this bar summarises in-flight transfers and surfaces
 * failures inline.
 *
 * Design tokens (dark-theme values from the Figma frame):
 *  - bar: `extended.surfaceElevated` fill + `extended.outlineSubtle` 1dp border.
 *  - leading 28dp / 8dp-corner plate, 18sp glyph centred:
 *      ACTIVE   → `primary` @ 18% plate + `primary` glyph (CloudSync).
 *      COMPLETE → `success` @ 18% plate + `success` glyph (CheckCircle).
 *      FAILED   → `error`   @ 18% plate + `error`   glyph (ErrorOutline).
 *  - text (14sp medium): `onSurface`, except FAILED → a lighter `error` tone.
 *  - trailing (`onSurfaceVariant`): chevron 22sp (ACTIVE + FAILED, NOT complete),
 *    then close 18sp in a 28dp tappable box (ALL states).
 *
 * Stateless: every count + the dismiss intent comes from the caller.
 *
 * State semantics:
 *   - ACTIVE          -> blue plate; "Syncing N items" (SYNC) / "Syncing N of M
 *                        items" or "N in progress" (UPLOAD).
 *   - HAS_FAILURES    -> red plate; "Some items/uploads failed".
 *   - PARTIAL_FAILURE -> red-text active row; "{done} of {total} done · {failed}
 *                        failed" (SYNC) / upload-scoped partial copy.
 *   - COMPLETE        -> green plate; "Sync/Upload complete"; no chevron.
 */
enum class OperationsPillState {
    ACTIVE,
    HAS_FAILURES,
    PARTIAL_FAILURE,
    // Finished with zero failures — green check, "complete"; persists until the
    // caller dismisses it. No chevron (nothing left to drill into).
    COMPLETE,
}

/**
 * Which copy set the pill renders. The pill is used by two surfaces:
 *  - [UPLOAD] — the upload-only copy ("Syncing N of M items", "Upload complete",
 *    "Some uploads failed"); kept for any remaining upload-scoped consumer.
 *  - [SYNC] — the app-global sync pill that summarises ALL transfer activity
 *    (uploads single + batch, downloads, pinned refreshes). Generic "Syncing N
 *    items" / "Sync complete" / "Some items failed" copy.
 *
 * Only the strings differ across variants — the visual is identical. The DS atom
 * stays stateless: the variant is a caller-supplied parameter.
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
    // When non-null a trailing close (×) is rendered. Stateless — the persistence
    // flag lives in the caller (the aggregator / VM), not here.
    onDismiss: (() -> Unit)? = null,
) {
    val isFailure =
        state == OperationsPillState.HAS_FAILURES || state == OperationsPillState.PARTIAL_FAILURE
    val isComplete = state == OperationsPillState.COMPLETE

    // Leading-plate accent: blue (active), green (complete), red (failure).
    val plateAccent = when {
        isComplete -> MaterialTheme.colorScheme.extended.success
        isFailure -> MaterialTheme.colorScheme.error
        else -> MaterialTheme.colorScheme.primary
    }
    val plateGlyph: ImageVector = when {
        isComplete -> Icons.Default.CheckCircle
        isFailure -> Icons.Default.ErrorOutline
        else -> Icons.Default.CloudSync
    }
    // FAILED text is a lighter red than the plate's saturated error so it reads as
    // copy, not an alarm fill; ACTIVE/COMPLETE text is plain onSurface.
    val textColor =
        if (isFailure) lighten(MaterialTheme.colorScheme.error) else MaterialTheme.colorScheme.onSurface

    val label = pillLabel(
        state = state,
        copy = copy,
        activeCount = activeCount,
        doneCount = doneCount,
        totalCount = totalCount,
        failedCount = failedCount,
    )

    Row(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.extended.surfaceElevated)
            .border(
                width = 1.dp,
                color = MaterialTheme.colorScheme.extended.outlineSubtle,
                shape = RoundedCornerShape(14.dp),
            )
            // Body/chevron tap drills into the transfers surface.
            .clickable(onClick = onClick)
            .height(56.dp)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Leading 28dp plate, 8dp corner, accent @ 18%, centred 18sp glyph.
        Box(
            modifier = Modifier
                .size(28.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(plateAccent.copy(alpha = 0.18f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = plateGlyph,
                contentDescription = null,
                tint = plateAccent,
                modifier = Modifier.size(18.dp),
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium.copy(
                fontWeight = FontWeight.Medium,
                fontSize = 14.sp,
            ),
            color = textColor,
            modifier = Modifier.weight(1f, fill = false),
        )
        // The trailing affordances pin to the end when the caller stretches the bar.
        // Chevron: ACTIVE + FAILED only (complete has nothing to drill into).
        if (!isComplete) {
            Icon(
                imageVector = Icons.Default.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(22.dp),
            )
        }
        // Close (×) in a 28dp tappable box — present in ALL states.
        if (onDismiss != null) {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onDismiss),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = stringResource(Res.string.ds_operations_pill_dismiss_a11y),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

/** Resolve the status copy for the current [state] + [copy] variant. */
@Composable
private fun pillLabel(
    state: OperationsPillState,
    copy: OperationsPillCopy,
    activeCount: Int,
    doneCount: Int,
    totalCount: Int,
    failedCount: Int,
): String = when (state) {
    OperationsPillState.ACTIVE -> when (copy) {
        // SYNC: generic count-only copy ("Syncing N items" / "Syncing 1 item").
        OperationsPillCopy.SYNC ->
            if (activeCount == 1) {
                stringResource(Res.string.ds_sync_pill_one)
            } else {
                stringResource(Res.string.ds_sync_pill_active, activeCount)
            }
        // UPLOAD: with a total render "Syncing {active} of {total} items" (first
        // number is the in-progress count, NOT done); otherwise count-only.
        OperationsPillCopy.UPLOAD ->
            if (totalCount > 0) {
                stringResource(Res.string.ds_operations_pill_active_syncing, activeCount, totalCount)
            } else {
                stringResource(Res.string.ds_operations_pill_in_progress, activeCount)
            }
    }
    OperationsPillState.HAS_FAILURES -> when (copy) {
        OperationsPillCopy.SYNC -> stringResource(Res.string.ds_sync_pill_some_failed)
        OperationsPillCopy.UPLOAD -> stringResource(Res.string.ds_operations_pill_some_failed)
    }
    OperationsPillState.PARTIAL_FAILURE -> when (copy) {
        OperationsPillCopy.SYNC ->
            stringResource(Res.string.ds_sync_pill_partial, doneCount, totalCount, failedCount)
        OperationsPillCopy.UPLOAD ->
            stringResource(Res.string.ds_operations_pill_partial, activeCount, totalCount, failedCount)
    }
    OperationsPillState.COMPLETE -> when (copy) {
        OperationsPillCopy.SYNC -> stringResource(Res.string.ds_sync_pill_complete)
        OperationsPillCopy.UPLOAD -> stringResource(Res.string.ds_operations_pill_complete)
    }
}

/**
 * Lighten a colour toward white by [fraction] so the FAILED text (`#ff7a7a` in
 * Figma) reads as a softer tone than the saturated error plate, without adding a
 * new theme token. A pure-Compose lerp toward white — no platform deps.
 */
private fun lighten(color: Color, fraction: Float = 0.4f): Color = Color(
    red = color.red + (1f - color.red) * fraction,
    green = color.green + (1f - color.green) * fraction,
    blue = color.blue + (1f - color.blue) * fraction,
    alpha = color.alpha,
)
