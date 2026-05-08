package com.plcoding.foldio.auth.presentation.biometric

import androidx.compose.runtime.Composable
import com.plcoding.foldio.core.designsystem.components.FoldioDialog
import com.plcoding.foldio.core.designsystem.components.FoldioDialogKind
import com.plcoding.foldio.core.designsystem.components.FoldioDialogLayout
import foldio.composeapp.generated.resources.Res
import foldio.composeapp.generated.resources.biometric_enrol_body
import foldio.composeapp.generated.resources.biometric_enrol_decline
import foldio.composeapp.generated.resources.biometric_enrol_enable
import foldio.composeapp.generated.resources.biometric_enrol_title
import org.jetbrains.compose.resources.stringResource

/**
 * One-shot prompt shown after the user's first successful login when
 * [com.plcoding.foldio.core.domain.crypto.MasterKeyStore.isBiometricAvailable] is
 * true (UPG-001-027 / -028 / -034). Two CTAs:
 *  - Enable: triggers [onEnable], which routes through the platform biometric
 *    enrolment prompt and stores the wrapped master key.
 *  - Maybe later: dismisses the dialog and proceeds to Home; the user can opt in
 *    later from Settings.
 *
 * Stateless DS wrapper — caller controls visibility via a flag in their state.
 */
@Composable
fun BiometricEnrolmentDialog(
    onEnable: () -> Unit,
    onDismiss: () -> Unit,
) {
    FoldioDialog(
        title = stringResource(Res.string.biometric_enrol_title),
        body = stringResource(Res.string.biometric_enrol_body),
        confirmText = stringResource(Res.string.biometric_enrol_enable),
        cancelText = stringResource(Res.string.biometric_enrol_decline),
        onConfirm = onEnable,
        onCancel = onDismiss,
        kind = FoldioDialogKind.INFO,
        layout = FoldioDialogLayout.STACKED,
    )
}
