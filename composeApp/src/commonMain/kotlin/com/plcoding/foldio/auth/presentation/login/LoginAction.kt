package com.plcoding.foldio.auth.presentation.login

sealed interface LoginAction {
    data class OnEmailChange(val email: String) : LoginAction
    data class OnPasswordChange(val password: String) : LoginAction
    data object OnTogglePasswordVisibility : LoginAction
    data object OnLoginClick : LoginAction
    data object OnRegisterClick : LoginAction
    data object OnDismissInlineError : LoginAction
    data object OnDismissVerifyBanner : LoginAction
    // FIX-LOOP-4 #28: OnEnrolBiometric / OnDismissBiometricPrompt removed.
    // The biometric enrolment prompt is now a root overlay driven by
    // BiometricEnrolmentSignal — App.kt owns the dialog and forwards the
    // user's choice straight to the signal.
}
