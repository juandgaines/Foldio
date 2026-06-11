package com.plcoding.foldio.auth.domain

import com.plcoding.foldio.core.domain.util.onFailure
import com.plcoding.foldio.core.domain.util.onSuccess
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
 * screen which renders it as a banner. Mirrors [BiometricEnrolmentSignal]: it
 * owns the side-effectful domain call ([verify]) internally so the deep-link
 * handler in App.kt stays a pure delegator, while the register flow pushes a
 * [Pending] outcome via [set]. Login reads [outcome].
 */
class EmailVerificationSignal(
    private val authRepository: AuthRepository,
) {
    private val _outcome = MutableStateFlow<EmailVerifyOutcome?>(null)
    val outcome: StateFlow<EmailVerifyOutcome?> = _outcome.asStateFlow()

    /**
     * Runs the deep-link verification call and publishes the result as a banner
     * outcome. Encapsulated here (not in the composable) so App.kt never touches
     * [AuthRepository] directly — see [BiometricEnrolmentSignal.confirm].
     */
    suspend fun verify(token: String) {
        authRepository.verifyEmail(token)
            .onSuccess { _outcome.value = EmailVerifyOutcome.Success }
            .onFailure { _outcome.value = EmailVerifyOutcome.Failure }
    }

    /** Used by the register flow to surface a [Pending] banner after 202 PENDING_VERIFICATION. */
    fun set(outcome: EmailVerifyOutcome) {
        _outcome.value = outcome
    }

    /** Cleared once the banner is shown / dismissed so it doesn't re-appear on re-subscribe. */
    fun consume() {
        _outcome.value = null
    }
}
