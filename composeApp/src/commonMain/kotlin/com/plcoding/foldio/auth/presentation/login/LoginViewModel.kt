package com.plcoding.foldio.auth.presentation.login

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.plcoding.foldio.auth.domain.AuthRepository
import com.plcoding.foldio.auth.domain.AuthValidator
import com.plcoding.foldio.core.data.network.NetworkObserver
import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.Result
import com.plcoding.foldio.core.presentation.util.UiText
import com.plcoding.foldio.core.presentation.util.isRetryable
import com.plcoding.foldio.core.presentation.util.toUiText
import foldio.composeapp.generated.resources.Res
import foldio.composeapp.generated.resources.error_invalid_credentials
import foldio.composeapp.generated.resources.error_invalid_email
import foldio.composeapp.generated.resources.error_password_requirements
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class LoginViewModel(
    private val authRepository: AuthRepository,
    networkObserver: NetworkObserver,
) : ViewModel() {

    private val _state = MutableStateFlow(LoginState())
    val state = _state.asStateFlow()

    private val eventChannel = Channel<LoginEvent>()
    val events = eventChannel.receiveAsFlow()

    init {
        // AC-001-053: block submissions when the device is offline and reflect the
        // state in the UI so the user knows why the button is disabled.
        networkObserver.isConnected
            .onEach { connected ->
                _state.update { it.copy(isOffline = !connected) }
            }
            .launchIn(viewModelScope)
    }

    fun onAction(action: LoginAction) {
        when (action) {
            is LoginAction.OnEmailChange -> {
                _state.update {
                    it.copy(
                        email = action.email,
                        emailError = null,
                        inlineError = null,
                    )
                }
            }

            is LoginAction.OnPasswordChange -> {
                _state.update {
                    it.copy(
                        password = action.password,
                        passwordError = null,
                        inlineError = null,
                    )
                }
            }

            LoginAction.OnTogglePasswordVisibility -> {
                _state.update { it.copy(isPasswordVisible = !it.isPasswordVisible) }
            }

            LoginAction.OnLoginClick -> login()

            LoginAction.OnRegisterClick -> {
                viewModelScope.launch {
                    eventChannel.send(LoginEvent.NavigateToRegister)
                }
            }

            // UPG-001: OnForgotPasswordClick removed — forgot-password flow is gone in
            // the new spec. Users with an authenticated session can change their
            // password via PasswordChangeScreen (Settings entry); users locked out
            // have no in-app self-recovery in this iteration.

            LoginAction.OnDismissInlineError -> {
                _state.update { it.copy(inlineError = null) }
            }
        }
    }

    private fun login() {
        val currentState = _state.value

        // AC-001-053: never fire the HTTP call when offline; the UI already disables
        // the button, but this is a defense-in-depth guard.
        if (currentState.isOffline || currentState.isLoading) return

        val emailValid = AuthValidator.validateEmail(currentState.email)
        val passwordValid = AuthValidator.validatePassword(currentState.password)

        if (!emailValid || !passwordValid) {
            _state.update {
                it.copy(
                    emailError = if (!emailValid) {
                        UiText.Resource(Res.string.error_invalid_email)
                    } else null,
                    passwordError = if (!passwordValid) {
                        UiText.Resource(Res.string.error_password_requirements)
                    } else null
                )
            }
            return
        }

        viewModelScope.launch {
            _state.update {
                it.copy(
                    isLoading = true,
                    emailError = null,
                    passwordError = null,
                    inlineError = null,
                )
            }

            val result = authRepository.login(
                email = currentState.email.trim(),
                password = currentState.password
            )

            _state.update { it.copy(isLoading = false) }

            when (result) {
                is Result.Success -> {
                    eventChannel.send(LoginEvent.LoginSuccess)
                }

                is Result.Failure -> {
                    when (result.error) {
                        // Anti-enumeration (AC-001-015): same generic message for
                        // 401 AND 404. Surfaced as an inline banner (not a snackbar)
                        // per delta LOGIN-ERR-1 so the error stays visible while
                        // the user corrects the form. Password field border also
                        // flips to red via [passwordError] (LOGIN-ERR-2).
                        DataError.Remote.UNAUTHORIZED,
                        DataError.Remote.NOT_FOUND -> {
                            _state.update {
                                it.copy(
                                    inlineError = UiText.Resource(
                                        Res.string.error_invalid_credentials
                                    ),
                                    passwordError = UiText.Resource(
                                        Res.string.error_invalid_credentials
                                    ),
                                )
                            }
                        }

                        else -> {
                            eventChannel.send(
                                LoginEvent.ShowError(
                                    error = result.error.toUiText(),
                                    isRetryable = result.error.isRetryable(),
                                )
                            )
                        }
                    }
                }
            }
        }
    }
}
