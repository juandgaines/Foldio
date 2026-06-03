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
import com.plcoding.foldio.core.designsystem.components.FoldioButtonSize
import com.plcoding.foldio.core.designsystem.components.FoldioInlineCard
import com.plcoding.foldio.core.designsystem.components.FoldioPrimaryButton
import com.plcoding.foldio.core.designsystem.components.FoldioSecondaryButton
import com.plcoding.foldio.core.designsystem.components.FoldioVersionCell
import com.plcoding.foldio.core.designsystem.components.InlineCardKind
import com.plcoding.foldio.core.designsystem.components.VersionCellKind
import com.plcoding.foldio.core.designsystem.components.VersionDeviceKind
import com.plcoding.foldio.core.designsystem.theme.FoldioTheme
import foldio.composeapp.generated.resources.Res
import foldio.composeapp.generated.resources.conflict_dialog_close_a11y
import foldio.composeapp.generated.resources.conflict_dialog_d1_subtitle
import foldio.composeapp.generated.resources.conflict_dialog_d1_title
import foldio.composeapp.generated.resources.conflict_dialog_d2_subtitle
import foldio.composeapp.generated.resources.conflict_dialog_d2_title
import foldio.composeapp.generated.resources.conflict_discard
import foldio.composeapp.generated.resources.conflict_keep_both
import foldio.composeapp.generated.resources.conflict_keep_mine
import foldio.composeapp.generated.resources.conflict_resolution_offline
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
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ConflictResolutionDialog(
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
    Row(
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        IconButton(onClick = onCloseClick, enabled = closeEnabled) {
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
    Text(
        text = stringResource(
            Res.string.conflict_dialog_d1_subtitle,
            state.fileName.ifEmpty { "this file" },
        ),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    // OFF-001: while offline render an explanatory Warning inline-card ABOVE
    // the version cells. CTAs are already disabled (EXT-001) — this banner
    // tells the user WHY. Same DS atom the Sync screen uses (kind=WARNING).
    if (state.isOffline) {
        FoldioInlineCard(
            text = stringResource(Res.string.conflict_resolution_offline),
            kind = InlineCardKind.WARNING,
            modifier = Modifier.fillMaxWidth(),
        )
    }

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

    // DES-001 — three weight(1f) buttons in a 340dp dialog wrap labels at the
    // Default 15sp / 48dp size. FoldioButtonSize.S drops the label to
    // labelMedium (12sp) + 36dp min-height so each CTA renders single-line.
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FoldioSecondaryButton(
            text = stringResource(Res.string.conflict_keep_mine),
            onClick = { onAction(ConflictResolutionAction.OnKeepMine) },
            // EXT-001 — disable CTAs while offline so the user can't dispatch
            // a write that would 0-RTT fail. The VM rejects programmatic calls
            // via the same flag in launchResolution as defense-in-depth.
            enabled = !state.isLoading && !state.isOffline,
            size = FoldioButtonSize.S,
            modifier = Modifier.weight(1f),
        )
        FoldioSecondaryButton(
            text = stringResource(Res.string.conflict_keep_both),
            onClick = { onAction(ConflictResolutionAction.OnKeepBoth) },
            // EXT-001 — disable CTAs while offline so the user can't dispatch
            // a write that would 0-RTT fail. The VM rejects programmatic calls
            // via the same flag in launchResolution as defense-in-depth.
            enabled = !state.isLoading && !state.isOffline,
            size = FoldioButtonSize.S,
            modifier = Modifier.weight(1f),
        )
        FoldioPrimaryButton(
            text = stringResource(Res.string.conflict_use_server),
            onClick = { onAction(ConflictResolutionAction.OnKeepTheirs) },
            // EXT-001 — disable CTAs while offline so the user can't dispatch
            // a write that would 0-RTT fail. The VM rejects programmatic calls
            // via the same flag in launchResolution as defense-in-depth.
            enabled = !state.isLoading && !state.isOffline,
            size = FoldioButtonSize.S,
            modifier = Modifier.weight(1f),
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
    Text(
        text = stringResource(
            Res.string.conflict_dialog_d2_subtitle,
            state.fileName.ifEmpty { "This file" },
        ),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    // OFF-001: see D1 — same offline banner so D2 (Discard / Save-as-new) is
    // explained when both CTAs are disabled by [state.isOffline].
    if (state.isOffline) {
        FoldioInlineCard(
            text = stringResource(Res.string.conflict_resolution_offline),
            kind = InlineCardKind.WARNING,
            modifier = Modifier.fillMaxWidth(),
        )
    }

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

    // DES-001 — D2 keeps the same compact button size as D1 for visual
    // consistency (two weight(1f) buttons fit fine at 15sp, but matching D1
    // here means the two dialogs read at the same typographic weight).
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FoldioSecondaryButton(
            text = stringResource(Res.string.conflict_discard),
            onClick = { onAction(ConflictResolutionAction.OnDiscard) },
            // EXT-001 — disable CTAs while offline so the user can't dispatch
            // a write that would 0-RTT fail. The VM rejects programmatic calls
            // via the same flag in launchResolution as defense-in-depth.
            enabled = !state.isLoading && !state.isOffline,
            size = FoldioButtonSize.S,
            modifier = Modifier.weight(1f),
        )
        FoldioPrimaryButton(
            text = stringResource(Res.string.conflict_save_as_new),
            onClick = { onAction(ConflictResolutionAction.OnSaveAsNew) },
            // EXT-001 — disable CTAs while offline so the user can't dispatch
            // a write that would 0-RTT fail. The VM rejects programmatic calls
            // via the same flag in launchResolution as defense-in-depth.
            enabled = !state.isLoading && !state.isOffline,
            size = FoldioButtonSize.S,
            modifier = Modifier.weight(1f),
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

// ---------------------------------------------------------------------------
// Preview helpers (renderable goldens — D1 + D2 + loading).
// ---------------------------------------------------------------------------

/**
 * Sample state for the D1 EditEdit preview / golden. Exposed as `public` so
 * the `androidApp` screenshot test module can drive the dialog without
 * instantiating the VM. NOT for production use — `previewState*` is a
 * presentation-test affordance only.
 */
@Suppress("VisibilityChange")
val previewStateEditEdit = ConflictResolutionState(
    fileId = "preview-d1",
    fileName = "banner_final.png",
    detection = ConflictRecord.Detection.EditEdit(theirsVersionId = "v-server-1"),
    mineCell = VersionCellData(
        deviceName = com.plcoding.foldio.core.presentation.util.UiText.DynamicString("Pixel 7 Pro"),
        deviceKind = VersionDeviceKind.PHONE,
        timestamp = com.plcoding.foldio.core.presentation.util.UiText.DynamicString("Mar 15, 2:34 PM"),
        sizeLabel = com.plcoding.foldio.core.presentation.util.UiText.DynamicString("2.1 MB"),
    ),
    theirsCell = VersionCellData(
        deviceName = com.plcoding.foldio.core.presentation.util.UiText.DynamicString("MacBook Pro"),
        deviceKind = VersionDeviceKind.LAPTOP,
        timestamp = com.plcoding.foldio.core.presentation.util.UiText.DynamicString("Mar 15, 3:12 PM"),
        sizeLabel = com.plcoding.foldio.core.presentation.util.UiText.DynamicString("2.3 MB"),
    ),
)

val previewStateDeletedElsewhere = ConflictResolutionState(
    fileId = "preview-d2",
    fileName = "banner_final.png",
    detection = ConflictRecord.Detection.DeletedElsewhere,
    mineCell = VersionCellData(
        deviceName = com.plcoding.foldio.core.presentation.util.UiText.DynamicString("iPhone 15"),
        deviceKind = VersionDeviceKind.PHONE,
        timestamp = com.plcoding.foldio.core.presentation.util.UiText.DynamicString("Mar 15, 4:18 PM"),
        sizeLabel = com.plcoding.foldio.core.presentation.util.UiText.DynamicString("2.3 MB"),
    ),
    theirsCell = null,
)

val previewStateLoadingD1 = previewStateEditEdit.copy(isLoading = true)

/**
 * OFF-001 / fix-loop-2 — D1 + offline inline-card golden state. Same content as
 * [previewStateEditEdit], with [ConflictResolutionState.isOffline] true so the
 * Warning explainer renders between the subtitle and the version-cell row.
 * CTAs are disabled at this isLoading=false / isOffline=true cross.
 */
val previewStateEditEditOffline = previewStateEditEdit.copy(isOffline = true)

/** D2 offline variant — twin of [previewStateEditEditOffline] for D2. */
val previewStateDeletedElsewhereOffline = previewStateDeletedElsewhere.copy(isOffline = true)

/**
 * Preview-only render of the dialog's INNER content (Surface + Column body),
 * without the [BasicAlertDialog] window wrapper. Used by the @PreviewTest
 * goldens — the dialog window is rendered by the OS at runtime and isn't a
 * meaningful golden surface; the inner content is the entire visual contract.
 *
 * `internal` because it is purely a preview affordance. Production code never
 * calls this directly — it uses [ConflictResolutionDialog].
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConflictResolutionDialogPreviewBody(
    state: ConflictResolutionState,
    onAction: (ConflictResolutionAction) -> Unit = {},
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
            when (state.detection) {
                is ConflictRecord.Detection.EditEdit -> EditEditBody(state, onAction)
                ConflictRecord.Detection.DeletedElsewhere -> DeletedElsewhereBody(state, onAction)
                null -> LoadingShellBody(state, onAction)
            }
            if (state.isLoading) {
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
