package com.plcoding.foldio.auth.presentation.register

sealed interface RegisterAction {
    data class OnEmailChange(val email: String) : RegisterAction
    data class OnPasswordChange(val password: String) : RegisterAction
    data object OnTogglePasswordVisibility : RegisterAction
    data class OnConfirmPasswordChange(val confirmPassword: String) : RegisterAction
    data object OnToggleConfirmPasswordVisibility : RegisterAction
    data object OnRegisterClick : RegisterAction
    data object OnLoginClick : RegisterAction

    // FIX-LOOP-5 — passphrase-saved gate.
    data object OnPassphraseSavedConfirm : RegisterAction
    data object OnPassphraseSavedDismiss : RegisterAction
}
