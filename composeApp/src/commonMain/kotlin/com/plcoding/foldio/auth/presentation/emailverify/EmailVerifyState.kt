package com.plcoding.foldio.auth.presentation.emailverify

import com.plcoding.foldio.core.presentation.util.UiText
import kotlin.time.Duration

/**
 * State for [EmailVerifyScreen] — the post-register "check your email" Pending
 * state with a Resend affordance. The deep-link verify *result* is no longer a
 * stage here; it surfaces as a banner on the Login screen.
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
    val isResending: Boolean = false,
    val isResendOnCooldown: Boolean = false,
    val showResendBanner: Boolean = false,
    val cooldownRemaining: Duration? = null,
    val resendError: UiText? = null,
)
