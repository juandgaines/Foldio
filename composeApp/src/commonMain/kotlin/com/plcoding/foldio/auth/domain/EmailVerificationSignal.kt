package com.plcoding.foldio.auth.domain

import com.plcoding.foldio.core.domain.util.onFailure
import com.plcoding.foldio.core.domain.util.onSuccess
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Result of a deep-link email verification, surfaced as a banner on the Login
 * screen. (The post-register Pending state has its own screen, so it is not an
 * outcome here.)
 */
sealed interface EmailVerifyOutcome {
    /** Deep-link verify succeeded (204). */
    data object Success : EmailVerifyOutcome

    /** Deep-link verify failed (invalid / expired / consumed token, or network). */
    data object Failure : EmailVerifyOutcome
}

/**
 * Process-wide channel for the deep-link email-verification result, observed by
 * the Login screen which renders it as a banner. Mirrors [BiometricEnrolmentSignal]:
 * it owns the side-effectful domain call ([verify]) internally so the deep-link
 * handler in App.kt stays a pure delegator. Cleared on any terminal Login path
 * (banner dismiss + login success) so a stale result never replays.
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

    /** Cleared once the banner is shown / dismissed so it doesn't re-appear on re-subscribe. */
    fun consume() {
        _outcome.value = null
    }
}
