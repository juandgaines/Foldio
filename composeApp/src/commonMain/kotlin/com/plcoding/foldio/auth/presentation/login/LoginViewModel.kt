package com.plcoding.foldio.auth.presentation.login

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.plcoding.foldio.auth.domain.AuthError
import com.plcoding.foldio.auth.domain.AuthRepository
import com.plcoding.foldio.auth.domain.AuthValidator
import com.plcoding.foldio.auth.presentation.toAuthUiText
import com.plcoding.foldio.core.data.network.NetworkObserver
import com.plcoding.foldio.core.domain.crypto.BiometricUnwrapException
import com.plcoding.foldio.core.domain.crypto.MasterKeyStore
import com.plcoding.foldio.core.domain.crypto.MasterKeyVault
import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.Result
import com.plcoding.foldio.core.presentation.util.UiText
import com.plcoding.foldio.core.presentation.util.isRetryable
import foldio.composeapp.generated.resources.Res
import foldio.composeapp.generated.resources.error_invalid_credentials
import foldio.composeapp.generated.resources.error_invalid_email
import foldio.composeapp.generated.resources.error_password_requirements
import kotlinx.coroutines.CancellationException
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
    private val masterKeyStore: MasterKeyStore,
    private val masterKeyVault: MasterKeyVault,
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

            LoginAction.OnDismissInlineError -> {
                _state.update { it.copy(inlineError = null) }
            }

            LoginAction.OnEnrolBiometric -> enrolBiometric()

            LoginAction.OnDismissBiometricPrompt -> {
                _state.update { it.copy(showBiometricEnrolmentPrompt = false) }
                viewModelScope.launch { eventChannel.send(LoginEvent.LoginSuccess) }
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
            // UPG-001-021: surface the KDF-deriving label whenever a login is in
            // flight so the ~500ms-2s Argon2id derivation isn't perceived as a freeze.
            _state.update {
                it.copy(
                    isLoading = true,
                    showKdfProgressLabel = true,
                    emailError = null,
                    passwordError = null,
                    inlineError = null,
                )
            }

            val result = authRepository.login(
                email = currentState.email.trim(),
                password = currentState.password
            )

            _state.update {
                it.copy(isLoading = false, showKdfProgressLabel = false)
            }

            when (result) {
                is Result.Success -> handleLoginSuccess()
                is Result.Failure -> handleLoginFailure(result.error)
            }
        }
    }

    private suspend fun handleLoginSuccess() {
        // UPG-001-027 / -034: prompt the user to enrol biometrics on first login,
        // but only if the platform has biometrics enrolled and the user hasn't
        // already opted in. Falling out of either branch routes to LoginSuccess.
        val canEnrol = try {
            masterKeyStore.isBiometricAvailable() && !masterKeyStore.hasEnrolledKey()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            false
        }

        if (canEnrol) {
            _state.update { it.copy(showBiometricEnrolmentPrompt = true) }
        } else {
            eventChannel.send(LoginEvent.LoginSuccess)
        }
    }

    private suspend fun handleLoginFailure(error: DataError) {
        when {
            // Anti-enumeration (AC-001-015): same generic message for 401 + 404
            // (or AuthError.InvalidCredentials, which the new ZK flow returns).
            error is AuthError.InvalidCredentials ||
                error == DataError.Remote.UNAUTHORIZED ||
                error == DataError.Remote.NOT_FOUND -> {
                _state.update {
                    it.copy(
                        inlineError = UiText.Resource(Res.string.error_invalid_credentials),
                        passwordError = UiText.Resource(Res.string.error_invalid_credentials),
                    )
                }
            }

            else -> {
                eventChannel.send(
                    LoginEvent.ShowError(
                        error = error.toAuthUiText(),
                        isRetryable = error.isRetryable(),
                    )
                )
            }
        }
    }

    private fun enrolBiometric() {
        viewModelScope.launch {
            val masterKey = masterKeyVault.get()
            // Vault-empty defense: shouldn't happen between login success and this
            // dialog, but if the user backgrounded long enough for SESSION_REVOKED
            // to fire, just route to Home and let the root gate re-enter Login.
            if (masterKey == null) {
                _state.update { it.copy(showBiometricEnrolmentPrompt = false) }
                eventChannel.send(LoginEvent.LoginSuccess)
                return@launch
            }
            try {
                masterKeyStore.enroll(masterKey)
            } catch (e: CancellationException) {
                throw e
            } catch (_: BiometricUnwrapException) {
                // User cancelled the platform prompt — silently fall through to
                // LoginSuccess (they can opt in later from Settings).
            } catch (_: Throwable) {
                // Any other enrolment failure is non-fatal; same fallthrough.
            } finally {
                _state.update { it.copy(showBiometricEnrolmentPrompt = false) }
            }
            eventChannel.send(LoginEvent.LoginSuccess)
        }
    }
}
