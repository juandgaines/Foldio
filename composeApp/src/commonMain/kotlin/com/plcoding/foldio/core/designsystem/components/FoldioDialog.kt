package com.plcoding.foldio.core.designsystem.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.SettingsBackupRestore
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.plcoding.foldio.core.designsystem.theme.FoldioTheme
import com.plcoding.foldio.core.designsystem.theme.extended

/**
 * Visual kind of the dialog (icon-plate tint + confirm-button kind) per Figma
 * `dialog` (820:244).
 *
 * `RESOLVE_EDIT_EDIT` and `RESOLVE_DELETED_ELSEWHERE` are stub kinds added so
 * Wave 5 conflict-resolution wiring can target this API without changing it
 * later. They currently resolve to the WARNING icon-plate styling — Wave 5
 * will replace the body slot with the version-cell layout from
 * `dialog.png` rows 4–5.
 */
enum class FoldioDialogKind {
    INFO,
    WARNING,
    DESTRUCTIVE,
    // Non-destructive "restore from history" confirm — primary-blue plate with a
    // backup-restore glyph (Figma 1870:12669 / DS 813:158). Reuses the primary
    // confirm button (not destructive).
    RESTORE,
    RESOLVE_EDIT_EDIT,
    RESOLVE_DELETED_ELSEWHERE,
}

/**
 * Action-button layout. `STACKED` (default) places cancel + confirm in a Column
 * with cancel on top, confirm on bottom, both `fillMaxWidth()` — avoids truncated
 * labels and matches the DS `dialog` stacked order (813:158). `HORIZONTAL` places
 * them in a Row aligned end (opt in for short two-word dialogs).
 */
enum class FoldioDialogLayout {
    HORIZONTAL,
    STACKED,
}

/**
 * Cancel-button rendering variant for [FoldioDialog]. `OUTLINED` (default)
 * keeps the historical [FoldioSecondaryButton] outline — preserved as the
 * default for source-compatibility with pre-UPG-010 callers. `GHOST` renders
 * via [FoldioGhostButton] — text-only, no border, no fill — matching the
 * Figma `dialog` (820:244) Destructive variant where the Cancel pill is a
 * text-only ghost button alongside the red Confirm pill.
 */
enum class FoldioDialogCancelVariant {
    OUTLINED,
    GHOST,
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FoldioDialog(
    title: String,
    confirmText: String,
    cancelText: String,
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
    body: String? = null,
    kind: FoldioDialogKind = FoldioDialogKind.INFO,
    layout: FoldioDialogLayout = FoldioDialogLayout.STACKED,
    isConfirmLoading: Boolean = false,
    isConfirmEnabled: Boolean = true,
    content: @Composable (() -> Unit)? = null,
    // UPG-010 M1: cancel-button rendering. Defaults to OUTLINED so existing
    // callers (Info / Warning dialogs) keep their historical look. Destructive
    // callers should pass GHOST to match Figma `dialog` (820:244) — a ghost
    // text Cancel next to the red Confirm pill, no blue outline.
    cancelButtonVariant: FoldioDialogCancelVariant = FoldioDialogCancelVariant.OUTLINED,
    // DEPRECATED — pass `kind = FoldioDialogKind.DESTRUCTIVE` instead. Retained
    // for source-compatibility with pre-DSM-003 callers; will be removed in a
    // follow-up once all consumers migrate to `kind`.
    isDestructive: Boolean = false,
) {
    val effectiveKind = if (isDestructive) FoldioDialogKind.DESTRUCTIVE else kind

    BasicAlertDialog(
        onDismissRequest = onCancel,
        modifier = modifier,
    ) {
        Surface(
            shape = FoldioTheme.shapes.dialogShape,
            color = MaterialTheme.colorScheme.surfaceVariant,
        ) {
            // Figma `dialog` (820:244): the icon plate is centered for BOTH
            // layouts. Text + CTAs follow layout (centered for Horizontal,
            // start-aligned for Stacked). Override the column's start
            // alignment for the icon via `Modifier.align(CenterHorizontally)`.
            // Title + body are ALWAYS centered (per design feedback) — the layout
            // flavour no longer changes their alignment, only the button row does.
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                DialogIconPlate(
                    kind = effectiveKind,
                    modifier = Modifier.align(Alignment.CenterHorizontally),
                )
                VerticalSpacer(height = 16.dp)

                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                )

                if (body != null) {
                    VerticalSpacer(height = 8.dp)
                    Text(
                        text = body,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    )
                }

                if (content != null) {
                    VerticalSpacer(height = 16.dp)
                    content()
                }

                VerticalSpacer(height = 24.dp)

                DialogActions(
                    layout = layout,
                    kind = effectiveKind,
                    confirmText = confirmText,
                    cancelText = cancelText,
                    onConfirm = onConfirm,
                    onCancel = onCancel,
                    isConfirmLoading = isConfirmLoading,
                    isConfirmEnabled = isConfirmEnabled,
                    cancelButtonVariant = cancelButtonVariant,
                )
            }
        }
    }
}

@Composable
private fun DialogIconPlate(
    kind: FoldioDialogKind,
    modifier: Modifier = Modifier,
) {
    val (icon, tint) = kindIconAndTint(kind)
    Box(
        modifier = modifier
            .size(52.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(tint.copy(alpha = 0.12f)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(28.dp),
        )
    }
}

@Composable
private fun kindIconAndTint(kind: FoldioDialogKind): Pair<ImageVector, Color> {
    return when (kind) {
        FoldioDialogKind.INFO -> Icons.Default.Info to MaterialTheme.colorScheme.primary
        FoldioDialogKind.RESTORE -> Icons.Default.SettingsBackupRestore to MaterialTheme.colorScheme.primary
        FoldioDialogKind.WARNING,
        FoldioDialogKind.RESOLVE_EDIT_EDIT,
        FoldioDialogKind.RESOLVE_DELETED_ELSEWHERE -> Icons.Default.Warning to MaterialTheme.colorScheme.extended.warning
        FoldioDialogKind.DESTRUCTIVE -> Icons.Default.DeleteOutline to MaterialTheme.colorScheme.error
    }
}

@Composable
private fun DialogActions(
    layout: FoldioDialogLayout,
    kind: FoldioDialogKind,
    confirmText: String,
    cancelText: String,
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
    isConfirmLoading: Boolean,
    isConfirmEnabled: Boolean,
    cancelButtonVariant: FoldioDialogCancelVariant,
) {
    @Composable
    fun ConfirmButton(modifier: Modifier = Modifier) {
        when (kind) {
            FoldioDialogKind.DESTRUCTIVE -> FoldioDestructiveButton(
                text = confirmText,
                onClick = onConfirm,
                enabled = isConfirmEnabled,
                isLoading = isConfirmLoading,
                modifier = modifier,
            )
            // Per delta open-question #2 default: warning + info both use the
            // primary button until Figma binding distinguishes a tinted variant.
            // Wave-5 stubs (resolve-edit-edit, resolve-deleted-elsewhere) reuse
            // primary too — Wave 5 will replace the actions row with custom
            // Keep-Mine / Keep-Both / Use-Server / Discard / Save-as-new buttons.
            FoldioDialogKind.WARNING,
            FoldioDialogKind.INFO,
            FoldioDialogKind.RESTORE,
            FoldioDialogKind.RESOLVE_EDIT_EDIT,
            FoldioDialogKind.RESOLVE_DELETED_ELSEWHERE -> FoldioPrimaryButton(
                text = confirmText,
                onClick = onConfirm,
                enabled = isConfirmEnabled,
                isLoading = isConfirmLoading,
                modifier = modifier,
            )
        }
    }

    @Composable
    fun CancelButton(modifier: Modifier = Modifier) {
        when (cancelButtonVariant) {
            FoldioDialogCancelVariant.OUTLINED -> FoldioSecondaryButton(
                text = cancelText,
                onClick = onCancel,
                modifier = modifier,
            )
            FoldioDialogCancelVariant.GHOST -> FoldioGhostButton(
                text = cancelText,
                onClick = onCancel,
                modifier = modifier,
            )
        }
    }

    when (layout) {
        // Figma `dialog` Horizontal: cancel + confirm centered as two equal
        // 141dp pills with 12dp gap. The buttons no longer fill width — the
        // surrounding Column already centers the row horizontally.
        FoldioDialogLayout.HORIZONTAL -> Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CancelButton(modifier = Modifier.width(141.dp))
            ConfirmButton(modifier = Modifier.width(141.dp))
        }
        // Figma DS `dialog` Stacked (813:158 / 1551:8802): Cancel on TOP,
        // Confirm (primary/destructive) on BOTTOM — for all stacked variants
        // (Info / Warning / Destructive / Restore). The prior code rendered the
        // reverse; corrected here to match the DS source of truth.
        FoldioDialogLayout.STACKED -> Column(
            modifier = Modifier.fillMaxWidth(),
        ) {
            CancelButton(modifier = Modifier.fillMaxWidth())
            VerticalSpacer(height = 8.dp)
            ConfirmButton(modifier = Modifier.fillMaxWidth())
        }
    }
}
