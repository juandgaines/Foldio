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
)
