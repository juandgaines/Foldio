package com.plcoding.foldio.auth.presentation.emailverify

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.plcoding.foldio.auth.domain.AuthError
import com.plcoding.foldio.auth.domain.AuthRepository
import com.plcoding.foldio.auth.presentation.toAuthUiText
import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.Result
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
 * UPG-001 — email verification screen.
 *
 * Lifecycle:
 *  - Constructed with [email] and optional deep-link [token]. When [token] is
 *    present we auto-fire `verifyEmail` on [onStart]; the screen renders
 *    Stage.Verifying then transitions to Success or Error.
 *  - When [token] is null (post-register entry) we render Stage.Pending with
 *    a Resend button. UPG-001-013: rapid double-tap dedupe via [isResending]
 *    + a 30-second cooldown.
 */
class EmailVerifyViewModel(
    private val email: String?,
    private val token: String?,
    private val authRepository: AuthRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(
        EmailVerifyState(
            email = email.orEmpty(),
            stage = if (!token.isNullOrBlank()) {
                EmailVerifyState.Stage.Verifying
            } else {
                EmailVerifyState.Stage.Pending
            },
        ),
    )
    val state = _state.asStateFlow()

    private val eventChannel = Channel<EmailVerifyEvent>()
    val events = eventChannel.receiveAsFlow()

    private var hasStarted = false
    private var cooldownJob: Job? = null

    fun onStart() {
        if (hasStarted) return
        hasStarted = true

        val safeToken = token?.takeIf { it.isNotBlank() } ?: return
        viewModelScope.launch {
            val result = authRepository.verifyEmail(safeToken)
            when (result) {
                is Result.Success -> {
                    _state.update { it.copy(stage = EmailVerifyState.Stage.Success) }
                }
                is Result.Failure -> {
                    val isInvalid = result.error is AuthError.VerificationTokenInvalid ||
                        result.error == DataError.Remote.UNAUTHORIZED ||
                        result.error == DataError.Remote.BAD_REQUEST
                    if (isInvalid) {
                        _state.update { it.copy(stage = EmailVerifyState.Stage.Error) }
                    } else {
                        _state.update { it.copy(stage = EmailVerifyState.Stage.Error) }
                        eventChannel.send(
                            EmailVerifyEvent.ShowError(
                                error = result.error.toAuthUiText(),
                                isRetryable = result.error.isRetryable(),
                            )
                        )
                    }
                }
            }
        }
    }

    fun onAction(action: EmailVerifyAction) {
        when (action) {
            EmailVerifyAction.OnResendClick -> resend()
            EmailVerifyAction.OnSignInClick,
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

            when (result) {
                is Result.Success -> {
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
                is Result.Failure -> {
                    eventChannel.send(
                        EmailVerifyEvent.ShowError(
                            error = result.error.toAuthUiText(),
                            isRetryable = result.error.isRetryable(),
                        )
                    )
                }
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
