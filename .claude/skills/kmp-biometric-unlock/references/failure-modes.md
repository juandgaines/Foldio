# Failure modes — mapping platform errors and recovering

## `BiometricUnwrapFailure` reasons

| Reason | Android sources | iOS sources | UX recovery |
|---|---|---|---|
| `USER_CANCELLED` | `ERROR_USER_CANCELED`, `ERROR_NEGATIVE_BUTTON`, `ERROR_CANCELED` | `LAErrorUserCancel`, `LAErrorSystemCancel`, `LAErrorUserFallback`, `LAErrorAuthenticationFailed` | Stay on unlock screen, show "Use password" path |
| `LOCKOUT` | `ERROR_LOCKOUT`, `ERROR_LOCKOUT_PERMANENT` | `LAErrorBiometryLockout` | Disable biometric button, force password unlock |
| `KEY_INVALIDATED` | `KeyPermanentlyInvalidatedException` on cipher init, missing blob, blob shorter than IV | `errSecItemNotFound`, decrypted bytes wrong size | Wipe enrolment, route to password unlock + re-enrol after success |
| `UNAVAILABLE` | `ERROR_NO_BIOMETRICS`, `ERROR_HW_NOT_PRESENT`, `ERROR_HW_UNAVAILABLE`, `UserNotAuthenticatedException`, activity holder empty | `LAErrorBiometryNotAvailable`, `LAErrorBiometryNotEnrolled`, `LAErrorPasscodeNotSet`, `canEvaluatePolicy == false` | Hide biometric button, keep password unlock as the only path |
| `UNKNOWN` | Any other `errorCode`, `null` cipher in `AuthenticationResult`, OSStatus errors during enroll | Any other `LAError` code, generic OSStatus failures | Generic error banner, allow retry |

## Recovery: `KEY_INVALIDATED`

This is the only failure mode that requires destructive recovery. The wrapped blob is no longer decipherable, usually because:

- User added or removed a biometric enrolment (Android, due to `setInvalidatedByBiometricEnrollment(true)`; iOS, due to `kSecAccessControlBiometryCurrentSet`)
- User changed the device passcode and then re-enrolled biometrics
- App was restored from a backup onto a different device (only happens if `allowBackup="false"` / `kSecAttrSynchronizable=false` were missed)

Recovery:

```kotlin
private suspend fun handleKeyInvalidated() {
    runCatching { masterKeyStore.clear() }
    // Surface a one-time banner: "Biometric unlock has been reset. Please sign in
    // with your password to re-enable it."
    _state.update {
        it.copy(
            stage = Stage.Cancelled,
            errorBanner = UiText.Resource(R.string.biometric_invalidated_re_enrol),
            hasBiometric = false,
        )
    }
}
```

After the user successfully unlocks with password, `signal.requestOffer()` should fire again so they can opt back in.

## Recovery: `LOCKOUT`

Two flavors on Android:
- `ERROR_LOCKOUT` — temporary, ~30 seconds, but the actual duration is undocumented.
- `ERROR_LOCKOUT_PERMANENT` — until the user authenticates with device credential (passcode/PIN/pattern).

iOS has only `LAErrorBiometryLockout`, which behaves like Android's permanent lockout.

Either way, the unlock screen's `Stage.Authenticating` should fall back to `Stage.Cancelled` with the biometric button disabled for the rest of the screen's lifetime. Password unlock remains available.

## Common bugs

### 1. `IllegalStateException: BiometricPrompt requires FragmentActivity`

`MainActivity` extends `ComponentActivity` instead of `FragmentActivity`. Fix: change the parent class. Compose works fine inside `FragmentActivity`.

### 2. `BiometricPrompt` shows then immediately dismisses

`BiometricActivityHolder.current()` returned a paused activity (the user pulled the app to background while the prompt was about to show). The fix is already in the implementation: `onPause()` calls `unbind()`. If you forget to unbind, the prompt fires against a stale activity and platform code dismisses it.

### 3. iOS: prompt fires twice

Two common causes:
- Calling `evaluatePolicy` AND letting `SecItemCopyMatching` trigger its own prompt. Fix: drive the prompt explicitly via `LAContext.evaluatePolicy`, then pass that same context to `SecItemCopyMatching` via `kSecUseAuthenticationContext`. The Keychain reuses the authenticated context without re-prompting.
- The callback continuation resumes twice. Guard with `cont.isCompleted` before every `cont.resume` call inside `LAContext.evaluatePolicy`.

### 4. Android: enrolment fails with `UserNotAuthenticatedException`

The BIOMETRIC alias has `setUserAuthenticationRequired(true)`. The `Cipher.init(ENCRYPT_MODE, key)` call needs a prior `BiometricPrompt.authenticate()` invocation with the cipher as a `CryptoObject`. The implementation in this skill does this correctly — it wraps `cipher.init` in a try/catch that maps the exception to `UNAVAILABLE`. If you see this exception leaking, check whether you accidentally bypassed `authenticateWithBiometric()` during enrol.

### 5. Cold start lands on Home, but content can't decrypt

Symptom: vault `isUnlocked == true`, but content-decryption call sites get garbage / decrypt failures. Root cause is almost always that `MasterKey` was constructed from the wrong byte range — e.g. forgetting to strip the IV from the wrapped blob before decryption. Verify the blob layout and the `copyOfRange` indices.

### 6. Cold start prompts user even though they never enabled biometric

`enrolledKind()` is returning `BIOMETRIC` when it should return `DEVICE_CREDENTIAL`. Common cause: the check order in `enrolledKind()` was inverted, and an old BIOMETRIC blob was left over from a prior install. Implementation invariant: `enroll()` MUST call `clearInternal()` before writing the new blob, regardless of which kind is being enrolled. If you skip that step you accumulate both kinds and the lookup order picks the wrong one.

### 7. After logout, next launch silently logs the user back in

`SessionManager.clearSession()` cleared tokens but not the store. The next cold start sees `enrolledKind() == DEVICE_CREDENTIAL`, unwraps silently, and the app is "logged in" against a wrapped key for a session the server already invalidated. Fix:

```kotlin
override suspend fun clearSession() {
    tokenStore.clear()
    masterKeyVault.clear()
    masterKeyStore.clear()   // ← don't forget this
    kdfParamsCache.clear()
}
```
