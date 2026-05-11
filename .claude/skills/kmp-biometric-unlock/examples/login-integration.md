# Login integration — populating vault + store on success

The login path has three responsibilities after the server returns success:

1. **Set the vault** so reactive routing can flip to `LoggedInUnlocked`.
2. **Enroll DEVICE_CREDENTIAL** so cold-start unlock is silent until the user opts into biometrics.
3. **Optionally offer biometric** via `BiometricEnrolmentSignal.requestOffer()`.

Step 3 is the **only** thing the ViewModel does — steps 1 and 2 belong in the repository, not the VM, so they're atomic with token storage.

## AuthRepository

```kotlin
class AuthRepositoryImpl(
    private val api: AuthApi,
    private val sessionManager: SessionManager,
    private val masterKeyVault: MasterKeyVault,
    private val masterKeyStore: MasterKeyStore,
    private val passwordKdf: PasswordKdf,
    private val kdfParamsCache: KdfParamsCache,
    private val logger: AppLogger,
) : AuthRepository {

    override suspend fun login(email: String, password: String): Result<Unit, AuthError> {
        // 1. Hit the server, get tokens + wrapped master key + KDF params.
        val response = api.login(email, password)
            .getOrElse { return it.toResult() }

        // 2. Derive the wrapping key from the user's password.
        val wrappingKey = passwordKdf.derive(password, response.kdfSalt, response.kdfParams)

        // 3. Unwrap the master key (AES-256-GCM under the wrapping key).
        val masterKey = unwrapMasterKey(response.wrappedMasterKey, wrappingKey)
            ?: return Result.failure(AuthError.MasterKeyUnwrapFailed)

        // 4. Persist tokens + KDF params for password unlock later.
        sessionManager.setSession(
            email = email,
            accessToken = response.accessToken,
            refreshToken = response.refreshToken,
        )
        kdfParamsCache.put(response.kdfSalt, response.kdfParams, response.wrappedMasterKey)

        // 5. CRITICAL: vault populated BEFORE the store enrolls. If enroll() throws,
        //    the vault is still populated and the user is logged in — they just
        //    won't have cold-start unlock until they retry from Settings.
        masterKeyVault.set(masterKey)

        // 6. Silent DEVICE_CREDENTIAL enrolment. Non-fatal if it fails.
        runCatching {
            masterKeyStore.enroll(masterKey, EnrolmentKind.DEVICE_CREDENTIAL)
        }.onFailure { e ->
            logger.warn(LOG_TAG, "DEVICE_CREDENTIAL enrolment failed: ${e.message}")
        }

        return Result.success(Unit)
    }
}
```

## LoginViewModel

The ViewModel only handles step 3 — offering biometric enrolment.

```kotlin
private fun submit() {
    viewModelScope.launch {
        _state.update { it.copy(isSubmitting = true) }
        authRepository.login(state.value.email, state.value.password)
            .onSuccess { offerBiometricIfEligible() }
            .onFailure { error ->
                _state.update {
                    it.copy(isSubmitting = false, errorBanner = error.toAuthUiText())
                }
            }
    }
}

private suspend fun offerBiometricIfEligible() {
    val eligible = runCatching {
        masterKeyStore.isBiometricAvailable() &&
            masterKeyStore.enrolledKind() != EnrolmentKind.BIOMETRIC
    }.getOrDefault(false)
    if (eligible) {
        biometricEnrolmentSignal.requestOffer()
    }
    // No navigation event needed — MainViewModel.uiState reactively flips to
    // LoggedInUnlocked the moment masterKeyVault.set() runs in the repo.
}
```

## Ordering matters

| Order | Effect |
|---|---|
| ✅ `vault.set()` → `store.enroll()` → `signal.requestOffer()` | User lands on Home, dialog overlays. Even if enrol throws, user stays logged in. |
| ❌ `signal.requestOffer()` → `vault.set()` | Signal fires while vault is empty; root collector hasn't navigated yet, so dialog appears on LoginScreen and gets nuked when nav happens. |
| ❌ `store.enroll()` before `vault.set()` | Same problem inverted: store has the wrapped blob but vault is empty, so any content access fires before vault is populated → race-y NPE. |

## `unlockWithPassword` — the offline cousin

Same shape, no network. Re-derives the wrapping key from cached KDF params + user's typed password, unwraps the cached wrapped master key, populates the vault. Used by `BiometricUnlockViewModel.unlockWithPassword()` when the user can't or won't use biometrics.

```kotlin
override suspend fun unlockWithPassword(password: String): Result<Unit, AuthError> {
    val cached = kdfParamsCache.get()
        ?: return Result.failure(AuthError.NoCachedSession)

    val wrappingKey = passwordKdf.derive(password, cached.salt, cached.params)
    val masterKey = unwrapMasterKey(cached.wrappedMasterKey, wrappingKey)
        ?: return Result.failure(AuthError.InvalidCredentials)

    masterKeyVault.set(masterKey)
    // No store mutation — the existing enrolment (BIOMETRIC or DEVICE_CREDENTIAL)
    // is still valid; we just re-populated the vault.
    return Result.success(Unit)
}
```

## Cold-start routing — quick sketch

Put this in your root `MainViewModel`. The vault's `isUnlocked` flow is what gates content; the store's `enrolledKind()` decides which unlock screen to show.

```kotlin
class MainViewModel(
    private val sessionManager: SessionManager,
    private val masterKeyVault: MasterKeyVault,
    private val masterKeyStore: MasterKeyStore,
) : ViewModel() {

    val uiState: StateFlow<RootUiState> = combine(
        sessionManager.hasTokens,           // StateFlow<Boolean>
        masterKeyVault.isUnlocked,          // StateFlow<Boolean>
    ) { hasTokens, isUnlocked ->
        when {
            !hasTokens -> RootUiState.LoggedOut
            isUnlocked -> RootUiState.LoggedInUnlocked
            else -> when (masterKeyStore.enrolledKind()) {
                EnrolmentKind.DEVICE_CREDENTIAL -> {
                    // Silent unwrap on a background coroutine.
                    viewModelScope.launch {
                        runCatching {
                            val key = masterKeyStore.unwrap()
                            masterKeyVault.set(key)
                        }
                    }
                    RootUiState.LoggedInLocked   // until the launch above completes
                }
                EnrolmentKind.BIOMETRIC -> RootUiState.LoggedInLocked
                null -> RootUiState.LoggedOut   // tokens but no key — degenerate, force re-login
            }
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, RootUiState.Loading)
}
```
