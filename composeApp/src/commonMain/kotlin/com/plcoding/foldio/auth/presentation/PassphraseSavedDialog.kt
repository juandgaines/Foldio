package com.plcoding.foldio.auth.presentation

import androidx.compose.runtime.Composable
import com.plcoding.foldio.core.designsystem.components.FoldioDialog
import com.plcoding.foldio.core.designsystem.components.FoldioDialogKind
import com.plcoding.foldio.core.designsystem.components.FoldioDialogLayout
import foldio.composeapp.generated.resources.Res
import foldio.composeapp.generated.resources.passphrase_save_check_body
import foldio.composeapp.generated.resources.passphrase_save_check_confirm
import foldio.composeapp.generated.resources.passphrase_save_check_dismiss
import foldio.composeapp.generated.resources.passphrase_save_check_title
import org.jetbrains.compose.resources.stringResource

/**
 * Confirmation gate shown before the user actually submits a new passphrase
 * (registration, password change). Reminds the user that the master key is
 * derived from this passphrase and the server cannot recover it. Figma
 * `passphrase-saved-check` (`530:74` register / `547:78` password change) —
 * an amber save-icon plate. CTAs are stacked (column) so the long labels
 * ("Yes, I've saved it" / "I haven't saved it") aren't truncated as they were
 * in the 141dp horizontal pills.
 *
 * Stateless: caller decides when to render based on its own state flag, and
 * routes the user's choice via [onConfirm] (Yes, I've saved it → proceeds with
 * the original submit) and [onDismiss] (I haven't saved it → just closes the
 * dialog and lets the user write the passphrase down).
 */
@Composable
fun PassphraseSavedDialog(
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    FoldioDialog(
        title = stringResource(Res.string.passphrase_save_check_title),
        body = stringResource(Res.string.passphrase_save_check_body),
        confirmText = stringResource(Res.string.passphrase_save_check_confirm),
        cancelText = stringResource(Res.string.passphrase_save_check_dismiss),
        onConfirm = onConfirm,
        onCancel = onDismiss,
        kind = FoldioDialogKind.WARNING,
        layout = FoldioDialogLayout.STACKED,
    )
}
