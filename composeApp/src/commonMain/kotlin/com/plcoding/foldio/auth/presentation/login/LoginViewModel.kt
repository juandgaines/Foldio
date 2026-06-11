package com.plcoding.foldio.auth.presentation.login

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.plcoding.foldio.auth.domain.AuthError
import com.plcoding.foldio.auth.domain.AuthRepository
import com.plcoding.foldio.auth.domain.AuthValidator
import com.plcoding.foldio.auth.domain.BiometricEnrolmentSignal
import com.plcoding.foldio.auth.domain.EmailVerificationSignal
import com.plcoding.foldio.auth.presentation.toAuthUiText
import com.plcoding.foldio.core.data.network.NetworkObserver
import com.plcoding.foldio.core.domain.crypto.EnrolmentKind
import com.plcoding.foldio.core.domain.crypto.MasterKeyStore
import com.plcoding.foldio.core.domain.crypto.MasterKeyVault
import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.onFailure
import com.plcoding.foldio.core.domain.util.onSuccess
import com.plcoding.foldio.core.presentation.util.UiText
import com.plcoding.foldio.core.presentation.util.isRetryable
import com.plcoding.foldio.settings.domain.SettingsPreferences
import foldio.composeapp.generated.resources.Res
import foldio.composeapp.generated.resources.error_invalid_credentials
import foldio.composeapp.generated.resources.error_invalid_email
import foldio.composeapp.generated.resources.error_password_requirements
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class LoginViewModel(
    private val authRepository: AuthRepository,
    private val masterKeyStore: MasterKeyStore,
    private val masterKeyVault: MasterKeyVault,
    private val biometricEnrolmentSignal: BiometricEnrolmentSignal,
    private val emailVerificationSignal: EmailVerificationSignal,
    private val settingsPreferences: SettingsPreferences,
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

        // Email-verification banner: the deep-link handler / register flow write the
        // outcome here (the dedicated verify screen was removed); mirror it into state.
        emailVerificationSignal.outcome
            .onEach { outcome -> _state.update { it.copy(emailVerifyOutcome = outcome) } }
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

            LoginAction.OnDismissVerifyBanner -> {
                _state.update { it.copy(emailVerifyOutcome = null) }
                emailVerificationSignal.consume()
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

            _state.update {
                it.copy(isLoading = false)
            }

            result
                .onSuccess { handleLoginSuccess() }
                .onFailure { error -> handleLoginFailure(error) }
        }
    }

    private suspend fun handleLoginSuccess() {
        // FIX-LOOP-7 (4): DEVICE_CREDENTIAL enrolment moved into
        // AuthRepositoryImpl.login() so "successful login" has a single
        // canonical post-condition at the data boundary. This VM now only
        // handles the optional BIOMETRIC upgrade offer.
        //
        // UPG-001-027 / -034: offer the BIOMETRIC upgrade prompt when available.
        // FIX-LOOP-4 #28: the dialog now lives at the root composition (App.kt)
        // — by the time we reach this code, AuthRepositoryImpl has already
        // populated the vault + flipped isLoggedIn=true, and MainViewModel is
        // about to navigate the user to HomeGraph. Setting a flag on this
        // VM's state would never reach the user because LoginScreen is being
        // popped. Instead we flip the global signal that App.kt observes;
        // the dialog overlays whatever screen the user lands on.
        val canOfferBiometric = try {
            masterKeyStore.isBiometricAvailable() &&
                masterKeyStore.enrolledKind() != EnrolmentKind.BIOMETRIC &&
                // Phase 6c device triage (issue #1): respect the user's explicit
                // "no biometric" choice from Settings. Without this check the
                // offer fires on every login for users who said no, because
                // disabling biometric in Settings re-enrols as DEVICE_CREDENTIAL
                // and the `enrolledKind != BIOMETRIC` check above is no longer
                // sufficient to distinguish "user never chose" from "user opted out".
                !settingsPreferences.userOptedOutOfBiometric.first()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            false
        }
        if (canOfferBiometric) {
            biometricEnrolmentSignal.requestOffer()
        }

        // Clear any verify banner so a stale Success/Failure never replays the
        // next time a LoginViewModel re-subscribes (logout, account switch).
        emailVerificationSignal.consume()

        // Always emit LoginSuccess — App.kt's session collector handles the
        // navigation regardless of whether the biometric offer is showing.
        eventChannel.send(LoginEvent.LoginSuccess)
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

}
