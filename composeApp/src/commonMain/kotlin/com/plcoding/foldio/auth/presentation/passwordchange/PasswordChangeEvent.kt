package com.plcoding.foldio.auth.presentation.passwordchange

import com.plcoding.foldio.core.presentation.util.UiText

sealed interface PasswordChangeEvent {
    data object NavigateBack : PasswordChangeEvent
    data object NavigateToSettings : PasswordChangeEvent

    data class ShowError(
        val error: UiText,
        val isRetryable: Boolean = false,
    ) : PasswordChangeEvent
}
