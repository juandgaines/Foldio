package com.plcoding.foldio.conflicts.presentation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.plcoding.foldio.conflicts.domain.ConflictRecord
import com.plcoding.foldio.core.designsystem.components.FoldioPrimaryButton
import com.plcoding.foldio.core.designsystem.components.FoldioSecondaryButton
import com.plcoding.foldio.core.designsystem.components.FoldioVersionCell
import com.plcoding.foldio.core.designsystem.components.VersionCellKind
import com.plcoding.foldio.core.designsystem.theme.FoldioTheme
import foldio.composeapp.generated.resources.Res
import foldio.composeapp.generated.resources.conflict_dialog_close_a11y
import foldio.composeapp.generated.resources.conflict_dialog_d1_subtitle
import foldio.composeapp.generated.resources.conflict_dialog_d1_title
import foldio.composeapp.generated.resources.conflict_dialog_d2_subtitle
import foldio.composeapp.generated.resources.conflict_dialog_d2_title
import foldio.composeapp.generated.resources.conflict_dialog_filename_fallback
import foldio.composeapp.generated.resources.conflict_discard
import foldio.composeapp.generated.resources.conflict_keep_mine
import foldio.composeapp.generated.resources.conflict_save_as_new
import foldio.composeapp.generated.resources.conflict_use_server
import org.jetbrains.compose.resources.stringResource

/**
 * W5' conflict-resolution modal — renders either D1 (EditEdit) or D2
 * (DeletedElsewhere) per [ConflictResolutionState.detection]. Built directly on
 * [BasicAlertDialog] + [Surface] rather than [com.plcoding.foldio.core.designsystem.components.FoldioDialog]
 * because the design cache flags FoldioDialog's icon-plate + centered-title
 * shape as a poor fit — these dialogs need a left-aligned title row + × close
 * + 3-button (D1) / 2-button (D2) row with flex-1 weights.
 *
 * Stateless per [[feedback_no_remember_in_ds_components]] — the host owns the
 * ViewModel and forwards state + actions. Loading state disables every CTA and
 * the × close, and locks scrim/back dismissal so the user can't dismiss
 * mid-call.
 *
 * ADR-025 — D1 row is always three fixed buttons (Keep Mine / Save as new /
 * Use Server). The previous `canResolveAsMine` gate is gone: the repository
 * keeps the preserved temp ciphertext available for all three actions. The
 * in-dialog offline banner was also removed — CTAs disable on offline + the
 * VM emits an error_no_internet snackbar as defense-in-depth.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConflictResolutionDialog(
    state: ConflictResolutionState,
    onAction: (ConflictResolutionAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    BasicAlertDialog(
        onDismissRequest = {
            if (!state.isLoading) onAction(ConflictResolutionAction.OnDismiss)
        },
        modifier = modifier,
        properties = DialogProperties(
            dismissOnBackPress = !state.isLoading,
            dismissOnClickOutside = !state.isLoading,
        ),
    ) {
        Surface(
            shape = FoldioTheme.shapes.dialogShape,
            color = MaterialTheme.colorScheme.surfaceVariant,
        ) {
            Column(
                modifier = Modifier
                    .width(340.dp)
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                when (val detection = state.detection) {
                    is ConflictRecord.Detection.EditEdit -> EditEditBody(state, onAction)
                    ConflictRecord.Detection.DeletedElsewhere -> DeletedElsewhereBody(state, onAction)
                    null -> LoadingShellBody(state, onAction)
                }
                // Visual hint while a resolution call is in flight — sits below the
                // CTA row so its presence doesn't shift any other element.
                if (state.isLoading) {
                    Spacer(modifier = Modifier.height(0.dp))
                    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            color = MaterialTheme.colorScheme.primary,
                            strokeWidth = 2.dp,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ColumnScopeTitleRow(
    title: String,
    onCloseClick: () -> Unit,
    closeEnabled: Boolean,
) {
    // Title centered across the full width; the close ✕ stays pinned top-right.
    Box(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.Center),
        )
        IconButton(
            onClick = onCloseClick,
            enabled = closeEnabled,
            modifier = Modifier.align(Alignment.CenterEnd),
        ) {
            Icon(
                imageVector = Icons.Filled.Close,
                contentDescription = stringResource(Res.string.conflict_dialog_close_a11y),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun EditEditBody(
    state: ConflictResolutionState,
    onAction: (ConflictResolutionAction) -> Unit,
) {
    ColumnScopeTitleRow(
        title = stringResource(Res.string.conflict_dialog_d1_title),
        onCloseClick = { onAction(ConflictResolutionAction.OnDismiss) },
        closeEnabled = !state.isLoading,
    )
    // EXT-016 — empty fileName falls through to a localized resource rather
    // than a hardcoded English literal. Both D1 / D2 subtitles place %1$s at
    // sentence start, so the shared fallback is title-case ("This file").
    val fileNameOrFallback = state.fileName.ifEmpty {
        stringResource(Res.string.conflict_dialog_filename_fallback)
    }
    Text(
        text = stringResource(Res.string.conflict_dialog_d1_subtitle, fileNameOrFallback),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        modifier = Modifier.fillMaxWidth(),
    )

    val mine = state.mineCell
    val theirs = state.theirsCell
    if (mine != null && theirs != null) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FoldioVersionCell(
                kind = VersionCellKind.YOURS,
                deviceName = mine.deviceName.asString(),
                deviceKind = mine.deviceKind,
                timestamp = mine.timestamp.asString(),
                sizeLabel = mine.sizeLabel.asString(),
                isSelected = false,
                modifier = Modifier.weight(1f),
            )
            FoldioVersionCell(
                kind = VersionCellKind.THEIRS,
                deviceName = theirs.deviceName.asString(),
                deviceKind = theirs.deviceKind,
                timestamp = theirs.timestamp.asString(),
                sizeLabel = theirs.sizeLabel.asString(),
                isSelected = false,
                modifier = Modifier.weight(1f),
            )
        }
    }

    // ADR-025 + fix-loop 1l — three fixed CTAs, stacked vertically, full-width
    // at FoldioButtonSize.Default (15sp / 48dp). The previous weight(1f) row at
    // size=S clipped "Save as new" to "Save as ne" on a 340dp dialog because
    // Material3 Button surface-clips its content padding regardless of
    // softWrap/overflow on the inner Text. Vertical stack reads cleaner, gives
    // each CTA full readable width, and matches the M3 dialog convention for
    // 3+ equivalent actions.
    //
    // Order: Keep Mine (user's likely intent) → Save as new (preserves both)
    // → Use Server (accepts loss). Primary blue sits at the bottom per
    // canonical M3 dialog affirmative-action placement.
    //
    // EXT-001 — disable CTAs while offline so the user can't dispatch a write
    // that would 0-RTT fail. The VM rejects programmatic calls via the same
    // flag in launchResolution as defense-in-depth (emits an
    // error_no_internet snackbar).
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        FoldioSecondaryButton(
            text = stringResource(Res.string.conflict_keep_mine),
            onClick = { onAction(ConflictResolutionAction.OnKeepMine) },
            enabled = !state.isLoading && !state.isOffline,
            modifier = Modifier.fillMaxWidth(),
        )
        FoldioSecondaryButton(
            text = stringResource(Res.string.conflict_save_as_new),
            onClick = { onAction(ConflictResolutionAction.OnSaveAsNew) },
            enabled = !state.isLoading && !state.isOffline,
            modifier = Modifier.fillMaxWidth(),
        )
        FoldioPrimaryButton(
            text = stringResource(Res.string.conflict_use_server),
            onClick = { onAction(ConflictResolutionAction.OnKeepTheirs) },
            enabled = !state.isLoading && !state.isOffline,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun DeletedElsewhereBody(
    state: ConflictResolutionState,
    onAction: (ConflictResolutionAction) -> Unit,
) {
    ColumnScopeTitleRow(
        title = stringResource(Res.string.conflict_dialog_d2_title),
        onCloseClick = { onAction(ConflictResolutionAction.OnDismiss) },
        closeEnabled = !state.isLoading,
    )
    // EXT-016 — same fallback contract as D1 (see EditEditBody comment).
    val fileNameOrFallback = state.fileName.ifEmpty {
        stringResource(Res.string.conflict_dialog_filename_fallback)
    }
    Text(
        text = stringResource(Res.string.conflict_dialog_d2_subtitle, fileNameOrFallback),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        modifier = Modifier.fillMaxWidth(),
    )

    state.mineCell?.let { mine ->
        FoldioVersionCell(
            kind = VersionCellKind.YOURS_LOCAL,
            deviceName = mine.deviceName.asString(),
            deviceKind = mine.deviceKind,
            timestamp = mine.timestamp.asString(),
            sizeLabel = mine.sizeLabel.asString(),
            isSelected = true,
            modifier = Modifier.fillMaxWidth(),
        )
    }

    // Fix-loop 1l — Vertical stack at Default size for visual consistency with
    // the D1 dialog (whose 3-CTA row had to stack due to "Save as new" clipping).
    // Mirroring the stack on D2 means both detection variants read at the same
    // typographic weight + spatial rhythm regardless of CTA count.
    //
    // Order: Discard (drop local) → Save as new (preserves bytes). Primary
    // blue on the recommended action (Save as new — no data loss) at bottom.
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        FoldioSecondaryButton(
            text = stringResource(Res.string.conflict_discard),
            onClick = { onAction(ConflictResolutionAction.OnDiscard) },
            // EXT-001 — disable CTAs while offline so the user can't dispatch
            // a write that would 0-RTT fail. The VM rejects programmatic calls
            // via the same flag in launchResolution as defense-in-depth.
            enabled = !state.isLoading && !state.isOffline,
            modifier = Modifier.fillMaxWidth(),
        )
        FoldioPrimaryButton(
            text = stringResource(Res.string.conflict_save_as_new),
            onClick = { onAction(ConflictResolutionAction.OnSaveAsNew) },
            enabled = !state.isLoading && !state.isOffline,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/**
 * Inert loading shell rendered while the ViewModel does its first Room read.
 * Per design cache there is no Figma frame for this state — we render the D1
 * frame skeleton (title row + spinner) at the same width so the dialog doesn't
 * jump dimensions once the variant resolves.
 */
@Composable
private fun LoadingShellBody(
    state: ConflictResolutionState,
    onAction: (ConflictResolutionAction) -> Unit,
) {
    ColumnScopeTitleRow(
        title = stringResource(Res.string.conflict_dialog_d1_title),
        onCloseClick = { onAction(ConflictResolutionAction.OnDismiss) },
        closeEnabled = true,
    )
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(120.dp),
        contentAlignment = Alignment.Center,
    ) {
        CircularProgressIndicator(
            modifier = Modifier.size(24.dp),
            color = MaterialTheme.colorScheme.primary,
            strokeWidth = 2.dp,
        )
    }
}
