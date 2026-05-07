package com.plcoding.foldio.core.designsystem.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Info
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
 */
enum class FoldioDialogKind {
    INFO,
    WARNING,
    DESTRUCTIVE,
}

/**
 * Action-button layout. `HORIZONTAL` (default) places confirm + cancel in a
 * Row aligned end. `STACKED` places them in a Column with confirm on top,
 * both `fillMaxWidth()`.
 */
enum class FoldioDialogLayout {
    HORIZONTAL,
    STACKED,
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
    layout: FoldioDialogLayout = FoldioDialogLayout.HORIZONTAL,
    isConfirmLoading: Boolean = false,
    isConfirmEnabled: Boolean = true,
    content: @Composable (() -> Unit)? = null,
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
            Column(
                modifier = Modifier.padding(24.dp),
            ) {
                DialogIconPlate(kind = effectiveKind)
                VerticalSpacer(height = 16.dp)

                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )

                if (body != null) {
                    VerticalSpacer(height = 8.dp)
                    Text(
                        text = body,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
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
                )
            }
        }
    }
}

@Composable
private fun DialogIconPlate(kind: FoldioDialogKind) {
    val (icon, tint) = kindIconAndTint(kind)
    Box(
        modifier = Modifier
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
        FoldioDialogKind.WARNING -> Icons.Default.Warning to MaterialTheme.colorScheme.extended.warning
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
            FoldioDialogKind.WARNING,
            FoldioDialogKind.INFO -> FoldioPrimaryButton(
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
        FoldioSecondaryButton(
            text = cancelText,
            onClick = onCancel,
            modifier = modifier,
        )
    }

    when (layout) {
        FoldioDialogLayout.HORIZONTAL -> Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CancelButton()
            HorizontalSpacer(width = 12.dp)
            ConfirmButton()
        }
        FoldioDialogLayout.STACKED -> Column(
            modifier = Modifier.fillMaxWidth(),
        ) {
            ConfirmButton(modifier = Modifier.fillMaxWidth())
            VerticalSpacer(height = 8.dp)
            CancelButton(modifier = Modifier.fillMaxWidth())
        }
    }
}
