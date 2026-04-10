package com.plcoding.foldio.auth.presentation.passwordreset

sealed interface ResetPasswordAction {
    data class OnPasswordChange(val password: String) : ResetPasswordAction
    data class OnConfirmPasswordChange(val confirmPassword: String) : ResetPasswordAction
    data object OnTogglePasswordVisibility : ResetPasswordAction
    data object OnToggleConfirmPasswordVisibility : ResetPasswordAction
    data object OnSubmitClick : ResetPasswordAction
    data object OnBackToLoginClick : ResetPasswordAction
    data object OnRequestNewLinkClick : ResetPasswordAction
}
