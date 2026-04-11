package com.plcoding.foldio.auth.presentation.passwordreset

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.plcoding.foldio.auth.domain.AuthRepository
import com.plcoding.foldio.auth.domain.AuthValidator
import com.plcoding.foldio.core.data.network.NetworkObserver
import com.plcoding.foldio.core.domain.util.Result
import com.plcoding.foldio.core.presentation.util.UiText
import com.plcoding.foldio.core.presentation.util.isRetryable
import com.plcoding.foldio.core.presentation.util.toUiText
import foldio.composeapp.generated.resources.Res
import foldio.composeapp.generated.resources.error_invalid_email
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Handles the "request password reset email" flow (AC-001-032 through AC-001-035).
 *
 * Anti-enumeration: the backend returns 204 regardless of whether the email exists,
 * so on Success we always show the same "check your email" confirmation, never
 * surfacing whether the address is registered.
 */
class ForgotPasswordViewModel(
    private val authRepository: AuthRepository,
    networkObserver: NetworkObserver,
) : ViewModel() {

    private val _state = MutableStateFlow(ForgotPasswordState())
    val state = _state.asStateFlow()

    private val eventChannel = Channel<ForgotPasswordEvent>()
    val events = eventChannel.receiveAsFlow()

    init {
        // AC-001-054: block password-reset submissions when offline.
        networkObserver.isConnected
            .onEach { connected ->
                _state.update { it.copy(isOffline = !connected) }
            }
            .launchIn(viewModelScope)
    }

    fun onAction(action: ForgotPasswordAction) {
        when (action) {
            is ForgotPasswordAction.OnEmailChange -> {
                _state.update {
                    it.copy(
                        email = action.email,
                        emailError = null,
                    )
                }
            }

            ForgotPasswordAction.OnSubmitClick -> submit()

            ForgotPasswordAction.OnBackClick -> {
                viewModelScope.launch {
                    eventChannel.send(ForgotPasswordEvent.NavigateBack)
                }
            }

            ForgotPasswordAction.OnBackToLoginClick -> {
                viewModelScope.launch {
                    eventChannel.send(ForgotPasswordEvent.NavigateToLogin)
                }
            }
        }
    }

    private fun submit() {
        val currentState = _state.value

        // AC-001-054: defense-in-depth — button is already disabled by state.isOffline.
        if (currentState.isOffline || currentState.isLoading) return

        if (!AuthValidator.validateEmail(currentState.email)) {
            _state.update {
                it.copy(emailError = UiText.Resource(Res.string.error_invalid_email))
            }
            return
        }

        viewModelScope.launch {
            _state.update { it.copy(isLoading = true, emailError = null) }

            val result = authRepository.requestPasswordReset(currentState.email.trim())

            _state.update { it.copy(isLoading = false) }

            when (result) {
                is Result.Success -> {
                    // Anti-enumeration: success shown regardless of whether the email
                    // exists on the backend (spec AC-001-033).
                    _state.update { it.copy(isEmailSent = true) }
                }

                is Result.Failure -> {
                    eventChannel.send(
                        ForgotPasswordEvent.ShowError(
                            error = result.error.toUiText(),
                            isRetryable = result.error.isRetryable(),
                        )
                    )
                }
            }
        }
    }
}
