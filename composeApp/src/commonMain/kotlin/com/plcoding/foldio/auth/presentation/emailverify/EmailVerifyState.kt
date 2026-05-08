package com.plcoding.foldio.auth.presentation.emailverify

import com.plcoding.foldio.core.presentation.util.UiText
import kotlin.time.Duration

/**
 * State machine for [EmailVerifyScreen].
 *
 * Four stages:
 * - [Stage.Pending]   — user landed here after register's 202 PENDING_VERIFICATION;
 *                       no token yet, just "check your email" copy + Resend.
 * - [Stage.Verifying] — deep link delivered a token; we're calling
 *                       `authRepository.verifyEmail(token)`.
 * - [Stage.Success]   — verifyEmail returned 204; offer Sign-In CTA.
 * - [Stage.Error]     — verifyEmail returned AUTH_VERIFICATION_TOKEN_INVALID;
 *                       offer Resend recovery affordance (UPG-001-011).
 *
 * FIX-LOOP-2 #2 fields:
 * - [showResendBanner] — when true, render an inline "Verification email sent."
 *   success banner above the resend button (Figma `Verify Email — Resent`
 *   458:14). Persists for the duration of the cooldown so it doesn't fade like
 *   a snackbar.
 * - [cooldownRemaining] — non-null while the resend cooldown is active. Drives
 *   the "Resend email in M:SS" CTA copy on the disabled button (Figma
 *   `Verify Email — Pending (Cooldown 2:00)` 455:41).
 */
data class EmailVerifyState(
    val email: String = "",
    val stage: Stage = Stage.Pending,
    val isResending: Boolean = false,
    val isResendOnCooldown: Boolean = false,
    val showResendBanner: Boolean = false,
    val cooldownRemaining: Duration? = null,
    val resendError: UiText? = null,
) {
    enum class Stage { Pending, Verifying, Success, Error }
}
