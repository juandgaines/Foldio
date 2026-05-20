package com.plcoding.foldio.auth.presentation.biometric

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.plcoding.foldio.auth.domain.AuthError
import com.plcoding.foldio.auth.domain.AuthRepository
import com.plcoding.foldio.auth.domain.SessionManager
import com.plcoding.foldio.auth.presentation.toAuthUiText
import com.plcoding.foldio.core.domain.crypto.BiometricUnwrapException
import com.plcoding.foldio.core.domain.crypto.EnrolmentKind
import com.plcoding.foldio.core.domain.crypto.MasterKey
import com.plcoding.foldio.core.domain.crypto.MasterKeyStore
import com.plcoding.foldio.core.domain.crypto.MasterKeyVault
import com.plcoding.foldio.core.domain.util.onFailure
import com.plcoding.foldio.core.domain.util.onSuccess
import com.plcoding.foldio.core.presentation.util.UiText
import foldio.composeapp.generated.resources.Res
import foldio.composeapp.generated.resources.biometric_unlock_failed
import foldio.composeapp.generated.resources.error_invalid_credentials
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Re-lock gate ViewModel (Figma `Re-lock — Phone` 1949:13004).
 *
 * Two unlock paths:
 *  - **Password**: re-derives the wrapping key from the user's typed
 *    passphrase + cached KDF params, unwraps the cached `wrappedMasterKey`,
 *    and populates [MasterKeyVault]. Offline; no network call.
 *  - **Biometric**: only available when [MasterKeyStore.enrolledKind]
 *    is BIOMETRIC. Triggers the system biometric prompt and unwraps the
 *    Keystore-protected blob.
 *
 * The screen also offers a "Sign in to a different account" path that wipes
 * the vault + cached params + tokens and routes back to LoginRoute.
 */
class BiometricUnlockViewModel(
    private val authRepository: AuthRepository,
    private val sessionManager: SessionManager,
    private val masterKeyStore: MasterKeyStore,
    private val masterKeyVault: MasterKeyVault,
) : ViewModel() {

    private val _state = MutableStateFlow(BiometricUnlockState())
    val state = _state.asStateFlow()

    private val eventChannel = Channel<BiometricUnlockEvent>()
    val events = eventChannel.receiveAsFlow()

    init {
        viewModelScope.launch { hydrate() }
    }

    fun onAction(action: BiometricUnlockAction) {
        when (action) {
            is BiometricUnlockAction.OnPasswordChange -> {
                _state.update { it.copy(password = action.value, errorBanner = null) }
            }
            BiometricUnlockAction.OnTogglePasswordVisibility -> {
                _state.update { it.copy(isPasswordVisible = !it.isPasswordVisible) }
            }
            BiometricUnlockAction.OnUnlockClick -> unlockWithPassword()
            BiometricUnlockAction.OnUseBiometricClick -> unlockWithBiometric()
            BiometricUnlockAction.OnSignInDifferentAccountClick -> {
                viewModelScope.launch {
                    // Switching account: drop everything tied to the current
                    // session so LoginScreen starts clean.
                    masterKeyVault.clear()
                    runCatching { masterKeyStore.clear() }
                    // R5.2b: account switch is logout — Worker slot MUST be wiped
                    // alongside [clear] to avoid a background upload scheduled under
                    // the prior session decrypting content after the switch. ADR-011.
                    runCatching { masterKeyStore.clearWorkerKey() }
                    runCatching { sessionManager.clearSession() }
                    eventChannel.send(BiometricUnlockEvent.NavigateToLogin)
                }
            }
        }
    }

    private suspend fun hydrate() {
        val email = runCatching { sessionManager.getEmail() }.getOrNull().orEmpty()
        val hasBiometric = runCatching {
            masterKeyStore.enrolledKind() == EnrolmentKind.BIOMETRIC
        }.getOrDefault(false)
        _state.update { it.copy(email = email, hasBiometric = hasBiometric) }
    }

    private fun unlockWithPassword() {
        val current = _state.value
        if (current.stage == BiometricUnlockState.Stage.Authenticating) return
        if (current.password.isBlank()) return

        viewModelScope.launch {
            _state.update {
                it.copy(
                    stage = BiometricUnlockState.Stage.Authenticating,
                    errorBanner = null,
                )
            }
            authRepository.unlockWithPassword(current.password)
                .onSuccess {
                    _state.update { it.copy(stage = BiometricUnlockState.Stage.Unlocked) }
                    eventChannel.send(BiometricUnlockEvent.Unlocked)
                }.onFailure { error ->
                    val text = if (error is AuthError.InvalidCredentials) {
                        UiText.Resource(Res.string.error_invalid_credentials)
                    } else {
                        error.toAuthUiText()
                    }
                    _state.update {
                        it.copy(
                            stage = BiometricUnlockState.Stage.Cancelled,
                            errorBanner = text,
                        )
                    }
                }

        }
    }

    private fun unlockWithBiometric() {
        if (_state.value.stage == BiometricUnlockState.Stage.Authenticating) return

        viewModelScope.launch {
            _state.update {
                it.copy(
                    stage = BiometricUnlockState.Stage.Authenticating,
                    errorBanner = null,
                )
            }
            val masterKey: MasterKey = try {
                val unwrapped = masterKeyStore.unwrap()
                masterKeyVault.set(unwrapped)
                unwrapped
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: BiometricUnwrapException) {
                _state.update {
                    it.copy(
                        stage = BiometricUnlockState.Stage.Cancelled,
                        errorBanner = UiText.Resource(Res.string.biometric_unlock_failed),
                    )
                }
                return@launch
            } catch (_: Throwable) {
                _state.update {
                    it.copy(
                        stage = BiometricUnlockState.Stage.Cancelled,
                        errorBanner = UiText.Resource(Res.string.biometric_unlock_failed),
                    )
                }
                return@launch
            }

            // R5.2b: Worker slot refresh is best-effort. The foreground unlock already
            // succeeded — populated MasterKeyVault, navigating to Home — so a hardware
            // transient here must NOT lie about failure. R5.2c Worker reads the slot
            // lazily, so worst case the next background upload re-derives via the
            // foreground path. Matches the pattern at AuthRepositoryImpl.login and
            // unlockWithPassword. ADR-011 §Lifecycle.
            try {
                masterKeyStore.enrollWorkerKey(masterKey)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Throwable) {
                // Intentionally swallowed — see comment above.
            }

            _state.update { it.copy(stage = BiometricUnlockState.Stage.Unlocked) }
            eventChannel.send(BiometricUnlockEvent.Unlocked)
        }
    }
}
