# Biometric unlock screen (MVVM, commonMain)

Re-lock gate ViewModel. Two unlock paths:

- **Password** — re-derives the wrapping key from the user's typed passphrase + cached KDF params, unwraps the cached wrapped master key, populates the vault. Offline; no network call.
- **Biometric** — only available when `MasterKeyStore.enrolledKind() == BIOMETRIC`. Triggers the system biometric prompt and unwraps the Keystore/Keychain-protected blob.

The screen also offers "Sign in to a different account" — wipes vault + cached params + tokens and routes back to LoginRoute.

## State / Action / Event

```kotlin
data class BiometricUnlockState(
    val email: String = "",
    val password: String = "",
    val isPasswordVisible: Boolean = false,
    val hasBiometric: Boolean = false,
    val stage: Stage = Stage.Idle,
    val errorBanner: UiText? = null,
) {
    enum class Stage { Idle, Authenticating, Unlocked, Cancelled }
}

sealed interface BiometricUnlockAction {
    data class OnPasswordChange(val value: String) : BiometricUnlockAction
    data object OnTogglePasswordVisibility : BiometricUnlockAction
    data object OnUnlockClick : BiometricUnlockAction
    data object OnUseBiometricClick : BiometricUnlockAction
    data object OnSignInDifferentAccountClick : BiometricUnlockAction
}

sealed interface BiometricUnlockEvent {
    data object Unlocked : BiometricUnlockEvent
    data object NavigateToLogin : BiometricUnlockEvent
}
```

## ViewModel

```kotlin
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
            is BiometricUnlockAction.OnPasswordChange ->
                _state.update { it.copy(password = action.value, errorBanner = null) }
            BiometricUnlockAction.OnTogglePasswordVisibility ->
                _state.update { it.copy(isPasswordVisible = !it.isPasswordVisible) }
            BiometricUnlockAction.OnUnlockClick -> unlockWithPassword()
            BiometricUnlockAction.OnUseBiometricClick -> unlockWithBiometric()
            BiometricUnlockAction.OnSignInDifferentAccountClick -> {
                viewModelScope.launch {
                    // Switching account: drop everything tied to the current
                    // session so LoginScreen starts clean.
                    masterKeyVault.clear()
                    runCatching { masterKeyStore.clear() }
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
                it.copy(stage = BiometricUnlockState.Stage.Authenticating, errorBanner = null)
            }
            authRepository.unlockWithPassword(current.password)
                .onSuccess {
                    _state.update { it.copy(stage = BiometricUnlockState.Stage.Unlocked) }
                    eventChannel.send(BiometricUnlockEvent.Unlocked)
                }.onFailure { error ->
                    val text = if (error is AuthError.InvalidCredentials) {
                        UiText.Resource(R.string.error_invalid_credentials)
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
                it.copy(stage = BiometricUnlockState.Stage.Authenticating, errorBanner = null)
            }
            try {
                val masterKey = masterKeyStore.unwrap()
                masterKeyVault.set(masterKey)
                _state.update { it.copy(stage = BiometricUnlockState.Stage.Unlocked) }
                eventChannel.send(BiometricUnlockEvent.Unlocked)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: BiometricUnwrapException) {
                _state.update {
                    it.copy(
                        stage = BiometricUnlockState.Stage.Cancelled,
                        errorBanner = UiText.Resource(R.string.biometric_unlock_failed),
                    )
                }
            } catch (_: Throwable) {
                _state.update {
                    it.copy(
                        stage = BiometricUnlockState.Stage.Cancelled,
                        errorBanner = UiText.Resource(R.string.biometric_unlock_failed),
                    )
                }
            }
        }
    }
}
```

## Discipline points

- **Vault populated only after success.** `masterKeyVault.set()` runs inside the try block, after `unwrap()` returns. A cancelled prompt must leave the vault empty so the screen stays gated.
- **`CancellationException` re-throw.** Both catch blocks for biometric and unknown failures must let `CancellationException` propagate. The platform error mappers in `MasterKeyStore` never throw `CancellationException`, but the suspend chain itself can.
- **No biometric button when `!hasBiometric`.** Drive visibility from `state.hasBiometric` — that flag reflects `enrolledKind() == BIOMETRIC`, which is the only state where `unwrap()` will prompt. If you show the button without an enrolment, you get a cryptic `KEY_INVALIDATED` instead.
- **`Stage.Authenticating` is the input gate.** Reject re-entrant click while a prompt is on screen. `BiometricPrompt` queues a second `authenticate()` call as `STATE_PENDING_CONFIRMATION` and behavior gets weird.
- **"Sign in different account" wipes everything.** Vault + store + session. Otherwise the next launch routes back into the previous account.
