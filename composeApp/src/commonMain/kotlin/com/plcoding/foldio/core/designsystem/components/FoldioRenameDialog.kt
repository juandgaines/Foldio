package com.plcoding.foldio.core.designsystem.components

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/**
 * Rename dialog promoted to DS per Figma `rename-dialog` (1151:2608). Built
 * on [FoldioDialog] + [FoldioTextField].
 *
 * Stateless per project rule (`feedback_no_remember_in_ds_components.md`):
 * the caller owns the edit buffer (typically a `rememberSaveable` in the
 * Screen composable, mirrored into the ViewModel state). Pass the current
 * draft as [name] and forward keystrokes via [onNameChange]. Confirm
 * forwards [name] verbatim through [onConfirm] — the dialog never reads its
 * own state.
 *
 * - State=Default -> error == null && !isSaving
 * - State=Error   -> error != null
 * - State=Saving  -> isSaving == true (button shows spinner; field stays
 *   editable so the user can correct typos if save retries fail)
 *
 * [originalName] is only used to drive the confirm button's enabled state
 * (rename is enabled only when the draft is non-blank and differs from the
 * original). It is not displayed.
 */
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
) {
    FoldioDialog(
        title = title,
        confirmText = confirmText,
        cancelText = cancelText,
        onConfirm = { onConfirm(name) },
        onCancel = onCancel,
        modifier = modifier.fillMaxWidth(),
        isConfirmLoading = isSaving,
        isConfirmEnabled = name.isNotBlank() && name != originalName,
        content = {
            FoldioTextField(
                value = name,
                onValueChange = onNameChange,
                label = label,
                error = error,
            )
        },
    )
}
