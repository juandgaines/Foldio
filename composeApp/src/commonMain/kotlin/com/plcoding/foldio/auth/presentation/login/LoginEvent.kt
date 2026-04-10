package com.plcoding.foldio.auth.presentation.login

import com.plcoding.foldio.core.presentation.util.UiText

sealed interface LoginEvent {
    data object LoginSuccess : LoginEvent
    data object NavigateToRegister : LoginEvent
    data object NavigateToForgotPassword : LoginEvent

    /**
     * Emitted when an auth API call fails. When [isRetryable] is true (5xx / network
     * errors) the host screen should offer a "Retry" snackbar action that re-dispatches
     * the original login attempt (AC-001-046 / REL-002).
     */
    data class ShowError(
        val error: UiText,
        val isRetryable: Boolean = false,
    ) : LoginEvent
}
