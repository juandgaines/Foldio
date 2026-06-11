package com.plcoding.foldio.auth.presentation.emailverify

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.plcoding.foldio.auth.domain.AuthRepository
import com.plcoding.foldio.auth.presentation.toAuthUiText
import com.plcoding.foldio.core.domain.util.onFailure
import com.plcoding.foldio.core.domain.util.onSuccess
import com.plcoding.foldio.core.presentation.util.isRetryable
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/**
 * UPG-001 — email verification screen (post-register Pending state).
 *
 * Reached after register's 202 PENDING_VERIFICATION, carrying [email]. Renders
 * "check your email" copy + a Resend button. UPG-001-013: rapid double-tap
 * dedupe via [isResending] + a 2-minute cooldown.
 *
 * The deep-link verify *result* (success/error) is handled in App.kt and shown
 * as a banner on the Login screen — it is no longer a stage of this screen.
 */
class EmailVerifyViewModel(
    private val email: String?,
    private val authRepository: AuthRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(
        EmailVerifyState(email = email.orEmpty()),
    )
    val state = _state.asStateFlow()

    private val eventChannel = Channel<EmailVerifyEvent>()
    val events = eventChannel.receiveAsFlow()

    private var cooldownJob: Job? = null

    fun onAction(action: EmailVerifyAction) {
        when (action) {
            EmailVerifyAction.OnResendClick -> resend()
            EmailVerifyAction.OnBackToLoginClick -> {
                viewModelScope.launch {
                    eventChannel.send(EmailVerifyEvent.NavigateToLogin)
                }
            }
            EmailVerifyAction.OnDismissResendBanner -> {
                _state.update { it.copy(showResendBanner = false) }
            }
        }
    }

    private fun resend() {
        val current = _state.value
        // UPG-001-013: dedupe rapid double-taps + cooldown.
        if (current.isResending || current.isResendOnCooldown) return
        val targetEmail = email?.takeIf { it.isNotBlank() } ?: return

        viewModelScope.launch {
            _state.update { it.copy(isResending = true, resendError = null) }
            val result = authRepository.resendVerification(targetEmail)
            _state.update { it.copy(isResending = false) }

            result
                .onSuccess {
                    // FIX-LOOP-2 #2: surface the inline success banner ("Verification
                    // email sent.") and the per-second countdown ("Resend email in
                    // M:SS"). Banner is sticky for the full cooldown window so the
                    // user always sees confirmation that the resend went through.
                    _state.update {
                        it.copy(
                            isResendOnCooldown = true,
                            showResendBanner = true,
                            cooldownRemaining = RESEND_COOLDOWN,
                        )
                    }
                    eventChannel.send(EmailVerifyEvent.ResendConfirmed)
                    cooldownJob?.cancel()
                    cooldownJob = launch { runCooldown(RESEND_COOLDOWN) }
                }
                .onFailure { error ->
                    eventChannel.send(
                        EmailVerifyEvent.ShowError(
                            error = error.toAuthUiText(),
                            isRetryable = error.isRetryable(),
                        )
                    )
                }
        }
    }

    /**
     * Per-second countdown ticker. Mutates [_state]'s `cooldownRemaining` so the
     * screen can render "Resend email in M:SS"; flips `isResendOnCooldown` back
     * to false when the timer reaches zero.
     */
    private suspend fun runCooldown(total: Duration) {
        var remaining = total
        while (remaining > Duration.ZERO) {
            _state.update { it.copy(cooldownRemaining = remaining) }
            delay(TICK.inWholeMilliseconds)
            remaining -= TICK
        }
        _state.update {
            it.copy(
                isResendOnCooldown = false,
                cooldownRemaining = null,
            )
        }
    }

    private companion object {
        // FIX-LOOP-2 #2: cooldown lifted from 30s to 2 minutes to match the Figma
        // `Verify Email — Pending (Cooldown 2:00)` reference (455:41).
        val RESEND_COOLDOWN = 2.minutes
        val TICK = 1.seconds
    }
}
