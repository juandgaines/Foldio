package com.plcoding.foldio.auth.presentation.passwordreset

import com.plcoding.foldio.core.presentation.util.UiText

data class ForgotPasswordState(
    val email: String = "",
    val emailError: UiText? = null,
    val isLoading: Boolean = false,
    val isOffline: Boolean = false,
    val isEmailSent: Boolean = false,
)
