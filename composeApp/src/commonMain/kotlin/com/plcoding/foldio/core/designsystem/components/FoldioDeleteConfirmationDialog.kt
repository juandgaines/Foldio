package com.plcoding.foldio.core.designsystem.components

import androidx.compose.runtime.Composable
import foldio.composeapp.generated.resources.Res
import foldio.composeapp.generated.resources.cancel_button
import foldio.composeapp.generated.resources.delete_file_body
import foldio.composeapp.generated.resources.delete_folder_body
import foldio.composeapp.generated.resources.delete_folder_empty_body
import org.jetbrains.compose.resources.stringResource

/**
 * Canonical delete-confirmation dialog shared by the Files section, Home, and
 * Recents so the three surfaces stay identical. Mirrors the Files behaviour:
 *
 * - File → "permanently deleted" body.
 * - Empty folder ([childCount] == 0) → no "contents" language.
 * - Folder with contents (or [childCount] still `null` / loading) → warns about
 *   contents — the conservative default (safer to over-warn than under-warn).
 *
 * @param itemName Display name shown in the title ("Delete <name>?").
 * @param isFolder Whether the target is a folder (drives the body variant).
 * @param childCount Locally-known child count for folders; `null` = file or
 *   "count still loading".
 */
@Composable
fun FoldioDeleteConfirmationDialog(
    itemName: String,
    isFolder: Boolean,
    childCount: Int?,
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
) {
    val body = when {
        !isFolder -> stringResource(Res.string.delete_file_body)
        childCount == 0 -> stringResource(Res.string.delete_folder_empty_body)
        else -> stringResource(Res.string.delete_folder_body)
    }
    FoldioDialog(
        title = "Delete $itemName?",
        body = body,
        confirmText = "Delete",
        cancelText = stringResource(Res.string.cancel_button),
        onConfirm = onConfirm,
        onCancel = onCancel,
        isDestructive = true,
    )
}
