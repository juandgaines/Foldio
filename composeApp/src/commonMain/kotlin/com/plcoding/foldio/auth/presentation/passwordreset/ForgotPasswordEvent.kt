package com.plcoding.foldio.auth.presentation.passwordreset

import com.plcoding.foldio.core.presentation.util.UiText

sealed interface ForgotPasswordEvent {
    data object NavigateBack : ForgotPasswordEvent
    data object NavigateToLogin : ForgotPasswordEvent

    /**
     * When [isRetryable] is true, the host screen offers a "Retry" snackbar action that
     * re-dispatches the password-reset request (AC-001-046 / REL-002).
     */
    data class ShowError(
        val error: UiText,
        val isRetryable: Boolean = false,
    ) : ForgotPasswordEvent
}
