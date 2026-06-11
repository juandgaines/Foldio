package com.plcoding.foldio.auth.domain

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Outcome surfaced as a banner on the Login screen (the dedicated email-verify screen was removed). */
sealed interface EmailVerifyOutcome {
    /** Deep-link verify succeeded (204). */
    data object Success : EmailVerifyOutcome

    /** Deep-link verify failed (invalid / expired / consumed token, or network). */
    data object Failure : EmailVerifyOutcome

    /** Just registered; account awaits verification. Carries the email for the banner copy. */
    data class Pending(val email: String) : EmailVerifyOutcome
}

/**
 * Process-wide channel for the email-verification outcome, observed by the Login
 * screen which renders it as a banner. Mirrors [BiometricEnrolmentSignal]: a
 * single source the deep-link handler / register flow write to and Login reads.
 */
class EmailVerificationSignal {
    private val _outcome = MutableStateFlow<EmailVerifyOutcome?>(null)
    val outcome: StateFlow<EmailVerifyOutcome?> = _outcome.asStateFlow()

    fun set(outcome: EmailVerifyOutcome) {
        _outcome.value = outcome
    }

    /** Cleared once the banner is shown / dismissed so it doesn't re-appear on re-subscribe. */
    fun consume() {
        _outcome.value = null
    }
}
