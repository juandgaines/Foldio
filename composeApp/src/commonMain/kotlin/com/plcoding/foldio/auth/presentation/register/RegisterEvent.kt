package com.plcoding.foldio.auth.presentation.register

import com.plcoding.foldio.core.presentation.util.UiText

sealed interface RegisterEvent {
    data object RegisterSuccess : RegisterEvent
    data object NavigateToLogin : RegisterEvent

    /**
     * When [isRetryable] is true, the host screen offers a "Retry" snackbar action that
     * re-dispatches the register submission (AC-001-046 / REL-002).
     */
    data class ShowError(
        val error: UiText,
        val isRetryable: Boolean = false,
    ) : RegisterEvent
}
