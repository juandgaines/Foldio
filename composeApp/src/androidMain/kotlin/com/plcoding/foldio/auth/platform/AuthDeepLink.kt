package com.plcoding.foldio.auth.platform

sealed interface AuthDeepLink {
    val token: String

    data class EmailVerify(override val token: String) : AuthDeepLink
    data class PasswordChangeConfirm(override val token: String) : AuthDeepLink
}
