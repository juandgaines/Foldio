package com.plcoding.foldio.auth.presentation.passwordreset

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.plcoding.foldio.auth.domain.AuthRepository
import com.plcoding.foldio.auth.domain.AuthValidator
import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.Result
import com.plcoding.foldio.core.presentation.util.toUiText
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Handles the deep-link reset-password flow (AC-001-036 through AC-001-039).
 *
 * The constructor accepts a nullable [token] because this screen is reached via a
 * deep link from the password reset email — if the link is missing or malformed the
 * token is null and the screen shows the invalid-token state immediately (AC-001-051).
 *
 * On 400 BAD_REQUEST we assume the token is expired/invalid and show the invalid-token
 * state. Other errors surface via [ResetPasswordEvent.ShowError].
 */
class ResetPasswordViewModel(
    token: String?,
    private val authRepository: AuthRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(
        ResetPasswordState(
            token = token.orEmpty(),
            isInvalidToken = token.isNullOrBlank(),
        )
    )
    val state = _state.asStateFlow()

    private val eventChannel = Channel<ResetPasswordEvent>()
    val events = eventChannel.receiveAsFlow()

    fun onAction(action: ResetPasswordAction) {
        when (action) {
            is ResetPasswordAction.OnPasswordChange -> {
                // RP-RULES-1: recompute live checklist on every keystroke. The
                // confirm-match indicator is a derived property of state and so
                // updates automatically with newPassword / confirmPassword.
                _state.update {
                    it.copy(
                        newPassword = action.password,
                        passwordError = null,
                        confirmPasswordError = null,
                        passwordRules = AuthValidator.evaluatePasswordRules(action.password),
                    )
                }
            }

            is ResetPasswordAction.OnConfirmPasswordChange -> {
                _state.update {
                    it.copy(
                        confirmPassword = action.confirmPassword,
                        confirmPasswordError = null,
                    )
                }
            }

            ResetPasswordAction.OnTogglePasswordVisibility -> {
                _state.update { it.copy(isPasswordVisible = !it.isPasswordVisible) }
            }

            ResetPasswordAction.OnToggleConfirmPasswordVisibility -> {
                _state.update {
                    it.copy(isConfirmPasswordVisible = !it.isConfirmPasswordVisible)
                }
            }

            ResetPasswordAction.OnSubmitClick -> submit()

            ResetPasswordAction.OnBackToLoginClick -> {
                viewModelScope.launch {
                    eventChannel.send(ResetPasswordEvent.NavigateToLogin)
                }
            }

            ResetPasswordAction.OnRequestNewLinkClick -> {
                viewModelScope.launch {
                    eventChannel.send(ResetPasswordEvent.NavigateToForgotPassword)
                }
            }
        }
    }

    private fun submit() {
        val currentState = _state.value

        // Defense-in-depth — isFormValid already requires a valid token + all
        // rules passing + confirmation matching. The CTA is disabled otherwise.
        if (!currentState.isFormValid || currentState.token.isBlank()) return

        viewModelScope.launch {
            _state.update { it.copy(isLoading = true) }

            val result = authRepository.confirmPasswordReset(
                token = currentState.token,
                newPassword = currentState.newPassword,
            )

            _state.update { it.copy(isLoading = false) }

            when (result) {
                is Result.Success -> {
                    // RP-SUCCESS-1: skip the in-screen success view and navigate
                    // straight to Login. Leaving [isSuccess] = true would cause
                    // the screen to briefly render SuccessContent on the way out;
                    // we bypass that by jumping directly to the NavigateToLogin
                    // event. Event observer in the nav graph handles the jump.
                    _state.update { it.copy(isSuccess = true) }
                    eventChannel.send(ResetPasswordEvent.ResetSuccess)
                    eventChannel.send(ResetPasswordEvent.NavigateToLogin)
                }

                is Result.Failure -> {
                    when (result.error) {
                        // Spec AC-001-038: expired or invalid token → dedicated state
                        // with "Request new link" affordance.
                        DataError.Remote.BAD_REQUEST -> {
                            _state.update { it.copy(isInvalidToken = true) }
                        }

                        else -> {
                            eventChannel.send(
                                ResetPasswordEvent.ShowError(result.error.toUiText())
                            )
                        }
                    }
                }
            }
        }
    }
}
