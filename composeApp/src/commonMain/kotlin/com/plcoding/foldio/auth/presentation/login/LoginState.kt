package com.plcoding.foldio.auth.presentation.login

import com.plcoding.foldio.core.presentation.util.UiText

data class LoginState(
    val email: String = "",
    val password: String = "",
    val isPasswordVisible: Boolean = false,
    val isLoading: Boolean = false,
    val isOffline: Boolean = false,
    val emailError: UiText? = null,
    val passwordError: UiText? = null,
    // Inline error banner shown above the form for credential failures
    // (UNAUTHORIZED, NOT_FOUND — anti-enumeration) per delta LOGIN-ERR-1.
    val inlineError: UiText? = null,
    /**
     * UPG-001-021 — when [isLoading] is true, swap the bare progress indicator
     * for "Securing your session…" so the user understands the ~500ms-2s
     * Argon2id derivation isn't a freeze.
     */
    val showKdfProgressLabel: Boolean = false,
    /**
     * UPG-001-027 — after a successful login, if [MasterKeyStore.isBiometricAvailable]
     * is true and the user has not yet enrolled, prompt for enrolment as a
     * one-shot dialog. The screen routes to Home when this is dismissed.
     */
    val showBiometricEnrolmentPrompt: Boolean = false,
)
