package com.plcoding.foldio.auth.presentation.login

sealed interface LoginAction {
    data class OnEmailChange(val email: String) : LoginAction
    data class OnPasswordChange(val password: String) : LoginAction
    data object OnTogglePasswordVisibility : LoginAction
    data object OnLoginClick : LoginAction
    data object OnRegisterClick : LoginAction
    data object OnDismissInlineError : LoginAction
    /** UPG-001-027 — user accepted the biometric enrolment prompt. */
    data object OnEnrolBiometric : LoginAction
    /** UPG-001-027 — user dismissed the biometric enrolment prompt. */
    data object OnDismissBiometricPrompt : LoginAction
}
