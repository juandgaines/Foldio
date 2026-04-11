package com.plcoding.foldio.auth.presentation.passwordreset

sealed interface ForgotPasswordAction {
    data class OnEmailChange(val email: String) : ForgotPasswordAction
    data object OnSubmitClick : ForgotPasswordAction
    data object OnBackClick : ForgotPasswordAction
    data object OnBackToLoginClick : ForgotPasswordAction
}
