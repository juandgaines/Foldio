package com.plcoding.foldio.auth.presentation.emailverify

import com.plcoding.foldio.core.presentation.util.UiText

/**
 * State machine for [EmailVerifyScreen].
 *
 * Three primary states:
 * - [Stage.Pending]   — user landed here after register's 202 PENDING_VERIFICATION;
 *                       no token yet, just "check your email" copy + Resend.
 * - [Stage.Verifying] — deep link delivered a token; we're calling
 *                       `authRepository.verifyEmail(token)`.
 * - [Stage.Success]   — verifyEmail returned 204; offer Sign-In CTA.
 * - [Stage.Error]     — verifyEmail returned AUTH_VERIFICATION_TOKEN_INVALID;
 *                       offer Resend recovery affordance (UPG-001-011).
 */
data class EmailVerifyState(
    val email: String = "",
    val stage: Stage = Stage.Pending,
    val isResending: Boolean = false,
    val isResendOnCooldown: Boolean = false,
    val resendError: UiText? = null,
) {
    enum class Stage { Pending, Verifying, Success, Error }
}
