package com.plcoding.foldio.auth.presentation.register

import com.plcoding.foldio.core.presentation.util.UiText

sealed interface RegisterEvent {
    /**
     * Retained for source compatibility with the legacy auto-login path. The new
     * ZK flow always returns 202 PENDING_VERIFICATION, so this is effectively
     * unused — callers wire [Registered] instead.
     */
    data object RegisterSuccess : RegisterEvent

    /**
     * UPG-001-006 / -007 — server returned 202 PENDING_VERIFICATION. The VM has
     * already pushed a Pending banner to the EmailVerificationSignal; the screen
     * just returns to Login where the banner is rendered (the dedicated
     * email-verify screen was removed).
     */
    data object Registered : RegisterEvent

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
