package com.plcoding.foldio.auth.presentation.register

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.plcoding.foldio.auth.domain.AuthError
import com.plcoding.foldio.auth.domain.AuthRepository
import com.plcoding.foldio.auth.domain.AuthValidator
import com.plcoding.foldio.auth.domain.EmailVerificationSignal
import com.plcoding.foldio.auth.domain.EmailVerifyOutcome
import com.plcoding.foldio.auth.domain.RegisterResult
import com.plcoding.foldio.auth.presentation.toAuthUiText
import com.plcoding.foldio.core.data.network.NetworkObserver
import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.onFailure
import com.plcoding.foldio.core.domain.util.onSuccess
import com.plcoding.foldio.core.presentation.util.UiText
import com.plcoding.foldio.core.presentation.util.isRetryable
import foldio.composeapp.generated.resources.Res
import foldio.composeapp.generated.resources.error_email_already_registered
import foldio.composeapp.generated.resources.error_invalid_email
import foldio.composeapp.generated.resources.error_password_requirements
import foldio.composeapp.generated.resources.error_passwords_dont_match
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class RegisterViewModel(
    private val authRepository: AuthRepository,
    private val emailVerificationSignal: EmailVerificationSignal,
    networkObserver: NetworkObserver,
) : ViewModel() {

    private val _state = MutableStateFlow(RegisterState())
    val state = _state.asStateFlow()

    private val eventChannel = Channel<RegisterEvent>()
    val events = eventChannel.receiveAsFlow()

    init {
        // AC-001-053: block submissions when offline.
        networkObserver.isConnected
            .onEach { connected ->
                _state.update { it.copy(isOffline = !connected) }
            }
            .launchIn(viewModelScope)
    }

    fun onAction(action: RegisterAction) {
        when (action) {
            is RegisterAction.OnEmailChange -> {
                _state.update {
                    it.copy(
                        email = action.email,
                        emailError = null,
                    )
                }
            }

            is RegisterAction.OnPasswordChange -> {
                // REG-RULES-1: recompute the 5-rule checklist on every keystroke
                // so the UI can re-render in place. The rules list is the single
                // source of truth for whether the CTA is enabled (REG-CTA-1).
                _state.update {
                    it.copy(
                        password = action.password,
                        passwordError = null,
                        passwordRules = AuthValidator.evaluatePasswordRules(action.password),
                    )
                }
            }

            RegisterAction.OnTogglePasswordVisibility -> {
                _state.update { it.copy(isPasswordVisible = !it.isPasswordVisible) }
            }

            is RegisterAction.OnConfirmPasswordChange -> {
                _state.update {
                    it.copy(
                        confirmPassword = action.confirmPassword,
                        confirmPasswordError = null,
                    )
                }
            }

            RegisterAction.OnToggleConfirmPasswordVisibility -> {
                _state.update {
                    it.copy(isConfirmPasswordVisible = !it.isConfirmPasswordVisible)
                }
            }

            RegisterAction.OnRegisterClick -> requestRegister()

            RegisterAction.OnLoginClick -> {
                viewModelScope.launch {
                    eventChannel.send(RegisterEvent.NavigateToLogin)
                }
            }

            // FIX-LOOP-5: passphrase-saved gate. The "Have you saved your
            // passphrase?" dialog confirms the user has written down the
            // passphrase before we hit the register endpoint — once the
            // server stores the wrappedMasterKey, only the user's own copy
            // can unwrap it.
            RegisterAction.OnPassphraseSavedConfirm -> {
                _state.update { it.copy(showPassphraseSavedDialog = false) }
                register()
            }
            RegisterAction.OnPassphraseSavedDismiss -> {
                _state.update { it.copy(showPassphraseSavedDialog = false) }
            }
        }
    }

    /**
     * First click on the Create Account CTA. Validates the form, then opens
     * the passphrase-saved confirmation dialog. The actual API call only
     * fires after the user confirms — see [register].
     */
    private fun requestRegister() {
        val currentState = _state.value

        // Defense-in-depth — the CTA is already disabled by isFormValid.
        if (!currentState.isFormValid) return

        val emailValid = AuthValidator.validateEmail(currentState.email)
        val passwordValid = currentState.passwordRules.all { it.passed }
        val confirmValid = currentState.confirmPassword == currentState.password &&
            currentState.confirmPassword.isNotBlank()

        if (!emailValid || !passwordValid || !confirmValid) {
            _state.update {
                it.copy(
                    emailError = if (!emailValid) {
                        UiText.Resource(Res.string.error_invalid_email)
                    } else null,
                    passwordError = if (!passwordValid) {
                        UiText.Resource(Res.string.error_password_requirements)
                    } else null,
                    confirmPasswordError = if (!confirmValid) {
                        UiText.Resource(Res.string.error_passwords_dont_match)
                    } else null,
                )
            }
            return
        }
        _state.update { it.copy(showPassphraseSavedDialog = true) }
    }

    private fun register() {
        val currentState = _state.value
        if (!currentState.isFormValid) return

        viewModelScope.launch {
            _state.update {
                it.copy(
                    isLoading = true,
                    emailError = null,
                    passwordError = null,
                    confirmPasswordError = null,
                )
            }

            val result = authRepository.register(
                email = currentState.email.trim(),
                password = currentState.password,
            )

            _state.update { it.copy(isLoading = false) }

            result
                .onSuccess { data ->
                    // UPG-001-006 / -007: register no longer auto-logs the user in.
                    // 202 PENDING_VERIFICATION → push a Pending banner to the signal
                    // and return to Login (the dedicated verify screen was removed).
                    when (data) {
                        is RegisterResult.PendingVerification -> {
                            emailVerificationSignal.set(
                                EmailVerifyOutcome.Pending(email = data.email)
                            )
                            eventChannel.send(RegisterEvent.Registered)
                        }
                    }
                }
                .onFailure { error ->
                    when {
                        error is AuthError.EmailConflict ||
                            error == DataError.Remote.CONFLICT -> {
                            // 409 — email field-level error (AC-001-009).
                            _state.update {
                                it.copy(
                                    emailError = UiText.Resource(
                                        Res.string.error_email_already_registered
                                    )
                                )
                            }
                        }
                        else -> {
                            eventChannel.send(
                                RegisterEvent.ShowError(
                                    error = error.toAuthUiText(),
                                    isRetryable = error.isRetryable(),
                                )
                            )
                        }
                    }
                }
        }
    }
}
