package com.plcoding.foldio.core.designsystem.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.plcoding.foldio.core.designsystem.theme.FoldioTheme

/**
 * Compact 320×220 rename dialog per Figma `rename-dialog` (1151:2608). Unlike
 * the generic [FoldioDialog], this one renders an inline title (no icon plate
 * pre-amble) and a single helper line below the field.
 *
 * Stateless per project rule (`feedback_no_remember_in_ds_components.md`):
 * the caller owns the edit buffer. Pass the current draft as [name] and
 * forward keystrokes via [onNameChange]. Confirm forwards [name] verbatim
 * through [onConfirm] — the dialog never reads its own state.
 *
 * Helper line precedence (top-down, single line):
 *   1. [error] (red)
 *   2. "Saving…" when [isSaving] (subdued)
 *   3. [helperText] (subdued) — typically "File extension will be preserved."
 *
 * [originalName] is only used to drive the confirm button's enabled state
 * (rename is enabled only when the draft is non-blank and differs from the
 * original). It is not displayed.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FoldioRenameDialog(
    name: String,
    originalName: String,
    onNameChange: (String) -> Unit,
    onConfirm: (String) -> Unit,
    onCancel: () -> Unit,
    title: String,
    confirmText: String,
    cancelText: String,
    label: String,
    modifier: Modifier = Modifier,
    isSaving: Boolean = false,
    error: String? = null,
    helperText: String? = null,
    savingText: String = "Saving…",
) {
    BasicAlertDialog(
        onDismissRequest = onCancel,
        modifier = modifier,
    ) {
        Surface(
            shape = FoldioTheme.shapes.dialogShape,
            color = MaterialTheme.colorScheme.surfaceVariant,
        ) {
            Column(
                modifier = Modifier
                    .width(320.dp)
                    .padding(20.dp),
            ) {
                // Inline title — no icon plate. Per Figma the title sits flush
                // with the dialog edge and reads at titleMedium.
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
                VerticalSpacer(height = 12.dp)

                // The text field already renders its own external label.
                FoldioTextField(
                    value = name,
                    onValueChange = onNameChange,
                    label = label,
                    enabled = !isSaving,
                )

                // Single helper line. error wins over saving wins over helperText;
                // we render exactly one to keep the dialog at 220dp.
                val (helperLine, helperColor) = when {
                    error != null -> error to MaterialTheme.colorScheme.error
                    isSaving -> savingText to MaterialTheme.colorScheme.onSurfaceVariant
                    helperText != null -> helperText to MaterialTheme.colorScheme.onSurfaceVariant
                    else -> null to MaterialTheme.colorScheme.onSurfaceVariant
                }
                if (helperLine != null) {
                    VerticalSpacer(height = 6.dp)
                    Text(
                        text = helperLine,
                        style = MaterialTheme.typography.bodySmall,
                        color = helperColor,
                    )
                }

                VerticalSpacer(height = 20.dp)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    FoldioGhostButton(
                        text = cancelText,
                        onClick = onCancel,
                        size = FoldioButtonSize.XS,
                    )
                    FoldioPrimaryButton(
                        text = confirmText,
                        onClick = { onConfirm(name) },
                        enabled = name.isNotBlank() && name != originalName,
                        isLoading = isSaving,
                        size = FoldioButtonSize.XS,
                    )
                }
            }
        }
    }
}
