package com.plcoding.foldio.core.designsystem.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import foldio.composeapp.generated.resources.Res
import foldio.composeapp.generated.resources.cancel_button
import org.jetbrains.compose.resources.stringResource

/**
 * Canonical rename dialog shared by the Files section, Home, and Recents so the
 * three surfaces stay identical. Owns the editable draft (seeded from
 * [currentName], reset when the target name changes); the caller receives only
 * the confirmed value via [onConfirm]. Confirm is enabled once the name is
 * non-blank and actually changed — matching the Files behaviour exactly.
 */
@Composable
fun FoldioItemRenameDialog(
    currentName: String,
    isLoading: Boolean,
    error: String?,
    onConfirm: (String) -> Unit,
    onCancel: () -> Unit,
) {
    var name by rememberSaveable(currentName) { mutableStateOf(currentName) }

    FoldioDialog(
        title = "Rename",
        confirmText = "Rename",
        cancelText = stringResource(Res.string.cancel_button),
        onConfirm = { onConfirm(name) },
        onCancel = onCancel,
        isConfirmLoading = isLoading,
        isConfirmEnabled = name.isNotBlank() && name != currentName,
        content = {
            FoldioTextField(
                value = name,
                onValueChange = { name = it },
                label = "NAME",
                error = error,
            )
        },
    )
}
