package com.plcoding.foldio.auth.presentation.login

import com.plcoding.foldio.auth.domain.EmailVerifyOutcome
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
    // Email-verification banner (the dedicated verify screen was removed): success/
    // failure from the deep link, or pending after register. Mapped to UI in the screen.
    val emailVerifyOutcome: EmailVerifyOutcome? = null,
    // FIX-LOOP-4 #28: showBiometricEnrolmentPrompt removed. The enrolment
    // prompt is now a root-level overlay driven by BiometricEnrolmentSignal;
    // see App.kt + LoginViewModel.handleLoginSuccess.
)
