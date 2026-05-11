package com.plcoding.foldio.auth.presentation.biometric

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.plcoding.foldio.core.domain.crypto.BiometricUnwrapException
import com.plcoding.foldio.core.domain.crypto.MasterKeyStore
import com.plcoding.foldio.core.domain.crypto.MasterKeyVault
import com.plcoding.foldio.core.presentation.util.UiText
import foldio.composeapp.generated.resources.Res
import foldio.composeapp.generated.resources.biometric_unlock_failed
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Cold-start unlock gate (UPG-001-029 to -034).
 *
 * The screen renders the Idle state initially and waits for the user to tap
 * Unlock — we deliberately do NOT auto-trigger the prompt on enter so the user
 * is in control (matches iOS Wallet / 1Password unlock UX).
 */
class BiometricUnlockViewModel(
    private val masterKeyStore: MasterKeyStore,
    private val masterKeyVault: MasterKeyVault,
) : ViewModel() {

    private val _state = MutableStateFlow(BiometricUnlockState())
    val state = _state.asStateFlow()

    private val eventChannel = Channel<BiometricUnlockEvent>()
    val events = eventChannel.receiveAsFlow()

    fun onAction(action: BiometricUnlockAction) {
        when (action) {
            BiometricUnlockAction.OnUnlockClick -> unlock()
            BiometricUnlockAction.OnUsePasswordClick -> {
                viewModelScope.launch {
                    eventChannel.send(BiometricUnlockEvent.NavigateToLogin)
                }
            }
        }
    }

    private fun unlock() {
        if (_state.value.stage == BiometricUnlockState.Stage.Authenticating) return

        viewModelScope.launch {
            _state.update {
                it.copy(
                    stage = BiometricUnlockState.Stage.Authenticating,
                    errorBanner = null,
                )
            }

            try {
                // Populate the in-memory vault so the root session gate's
                // observer (MainViewModel) flips from LoggedInLocked to
                // LoggedInUnlocked and routes the user to HomeGraph. Without
                // this set() the unlock would succeed visually but the user
                // would stay stuck on the biometric screen.
                val masterKey = masterKeyStore.unwrap()
                masterKeyVault.set(masterKey)
                _state.update { it.copy(stage = BiometricUnlockState.Stage.Unlocked) }
                eventChannel.send(BiometricUnlockEvent.Unlocked)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (e: BiometricUnwrapException) {
                _state.update {
                    it.copy(
                        stage = BiometricUnlockState.Stage.Cancelled,
                        errorBanner = UiText.Resource(Res.string.biometric_unlock_failed),
                    )
                }
            } catch (_: Throwable) {
                _state.update {
                    it.copy(
                        stage = BiometricUnlockState.Stage.Cancelled,
                        errorBanner = UiText.Resource(Res.string.biometric_unlock_failed),
                    )
                }
            }
        }
    }
}
