package com.plcoding.foldio.auth.presentation.passwordreset

import com.plcoding.foldio.core.presentation.util.UiText

sealed interface ResetPasswordEvent {
    data object ResetSuccess : ResetPasswordEvent
    data object NavigateToLogin : ResetPasswordEvent
    data object NavigateToForgotPassword : ResetPasswordEvent
    data class ShowError(val error: UiText) : ResetPasswordEvent
}
