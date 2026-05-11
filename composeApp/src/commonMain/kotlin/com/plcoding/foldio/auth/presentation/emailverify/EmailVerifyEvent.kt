package com.plcoding.foldio.auth.presentation.emailverify

import com.plcoding.foldio.core.presentation.util.UiText

sealed interface EmailVerifyEvent {
    data object NavigateToLogin : EmailVerifyEvent

    /** Snackbar acknowledging "Verification email sent" — UPG-001-012, -062. */
    data object ResendConfirmed : EmailVerifyEvent

    data class ShowError(
        val error: UiText,
        val isRetryable: Boolean = false,
    ) : EmailVerifyEvent
}
