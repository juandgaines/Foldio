package com.plcoding.foldio.auth.presentation.passwordchangeconfirm

import com.plcoding.foldio.core.presentation.util.UiText

sealed interface PasswordChangeConfirmEvent {
    data object NavigateToLogin : PasswordChangeConfirmEvent

    data class ShowError(
        val error: UiText,
        val isRetryable: Boolean = false,
    ) : PasswordChangeConfirmEvent
}
