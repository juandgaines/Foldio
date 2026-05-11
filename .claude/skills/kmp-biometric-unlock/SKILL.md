---
name: kmp-biometric-unlock
description: Add biometric unlock to a KMP/Android app using the master-key wrap pattern — MasterKey + MasterKeyVault (in-memory) + MasterKeyStore (hardware-backed) + BiometricActivityHolder (Android lifecycle) + BiometricEnrolmentSignal (post-login dialog plumbing) + BiometricUnlockViewModel. Use when adding "Unlock with Face ID / fingerprint", session re-lock, or any flow where biometrics gate access to a secret the app already holds.
---

# KMP Biometric Unlock — Master Key Wrap Pattern

Set up biometric authentication for a KMP app where biometrics protect a secret (typically a content-encryption master key) rather than acting as the primary login mechanism. The user logs in with credentials once; subsequent cold starts route through biometric unlock to re-populate the in-memory secret without going back to the server.

This is the pattern Foldio uses. The names below (`MasterKey`, `MasterKeyVault`, `MasterKeyStore`) are conventions — adapt the secret type to whatever your app actually holds (a JWT, a passphrase-derived key, a wrapped DEK, etc.), but keep the **three-tier separation**:

1. **The secret type** — opaque, redacted `toString()`, defensive `copyBytes()`.
2. **The vault** — process-lifetime in-memory holder. Never on disk.
3. **The store** — hardware-backed wrap on disk. Disk-resident, but cipher-protected by Keystore / Keychain.

If your secret is something other than a master key, rename consistently: e.g. `SessionKey` + `SessionKeyVault` + `SessionKeyStore`. The shape is what matters.

## When to load this skill

- Adding biometric unlock, app lock, or session re-lock to an existing logged-in flow
- Adding Face ID / Touch ID / fingerprint to KMP code (need both Android + iOS)
- Building post-login "Enable biometric?" enrolment offers
- Recovering from "biometric works on Android but iOS is broken / iOS wants something different"
- Touching `MasterKeyStore`, `MasterKeyVault`, `BiometricActivityHolder`, or `BiometricEnrolmentSignal` in this project

## Architecture overview

```
              login              biometric unlock
              ┌────┐             ┌──────────────┐
              │ VM │             │ UnlockVM     │
              └─┬──┘             └──────┬───────┘
                │ set()                 │ unwrap()
                ▼                       ▼
        ┌───────────────┐       ┌──────────────────┐
        │ MasterKeyVault│◄──────┤  MasterKeyStore  │
        │  (in-memory)  │  set()│ (HW-wrapped blob)│
        └───────┬───────┘       └─────────┬────────┘
                │ get()                   │ enroll/unwrap
                ▼                         ▼
       ┌──────────────────┐       ┌─────────────────┐
       │ content crypto   │       │ Android Keystore│
       │ (file/DB cipher) │       │ / iOS Keychain  │
       └──────────────────┘       └─────────────────┘
```

**Flow**

| Lifecycle event              | Vault       | Store                              |
|------------------------------|-------------|------------------------------------|
| Cold start, no enrolment     | empty       | empty → user must log in           |
| Login success                | `set()`     | `enroll(key, DEVICE_CREDENTIAL)`   |
| User taps "Enable biometric" | unchanged   | `enroll(key, BIOMETRIC)` (replaces)|
| Cold start, DEVICE_CREDENTIAL| `set()` after silent `unwrap()` | unchanged |
| Cold start, BIOMETRIC        | `set()` after prompted `unwrap()` | unchanged |
| Logout / token revoked       | `clear()`   | `clear()`                          |

## Key design rules

### 1. Vault vs. Store — never collapse them

| | Vault | Store |
|---|---|---|
| Lifetime | Process | Until `clear()` or uninstall |
| Storage | RAM only | Encrypted blob in files dir / Keychain |
| Threading | Lock-free reads | `suspend` (hits hardware) |
| Knows about biometrics? | No | Yes |

The vault is a dumb `MutableStateFlow<Secret?>` wrapper. Crypto call sites read from the vault. Only the store talks to platform hardware. **Do not put `suspend` on vault methods** — that's how you accidentally introduce I/O on every encrypt/decrypt call.

### 2. Two enrolment kinds, only one persisted at a time

`EnrolmentKind.DEVICE_CREDENTIAL` — silent unwrap on cold start. Encrypted under a hardware-backed key but **not** biometric-gated. This is the default "remember me" experience. Without this, every cold start would prompt the user even before they've opted into biometrics.

`EnrolmentKind.BIOMETRIC` — biometric-gated. Cold start routes to a `BiometricUnlockScreen` which calls `unwrap()` under a prompt.

`enroll(kind)` **replaces** the other kind. Only one is ever on disk. `enrolledKind(): EnrolmentKind?` drives cold-start routing.

This is the single most important design decision in this skill. If you keep only one kind, you must choose between:
- "Always prompt at cold start" (bad UX), or
- "Never prompt" (no biometrics at all).

Two kinds give you both: silent by default, opt-in to biometrics.

### 3. Biometric activity holder (Android only)

`BiometricPrompt` requires a `FragmentActivity`. Your `MasterKeyStore` is a Koin `single` with process lifetime — it cannot hold an activity reference safely. The bridge is `BiometricActivityHolder`:

- Holds a `WeakReference<FragmentActivity>`
- `MainActivity.onResume` calls `bind(this)`; `onPause` calls `unbind(this)`
- `MasterKeyStore.authenticateWithBiometric()` reads `holder.current()`; if null → `BiometricUnwrapFailure.UNAVAILABLE`

iOS does not need this — `LAContext.evaluatePolicy` is window-agnostic.

### 4. Enrolment signal at root composition

The post-login "Enable biometric unlock?" dialog cannot live on `LoginViewModel`'s state because login success **navigates away** before the dialog renders. Surface the dialog at the root composition (`App.kt`).

`BiometricEnrolmentSignal` is the plumbing: process-scoped Koin `single`, exposes `pending: StateFlow<Boolean>`, with `requestOffer()` / `confirm()` / `dismiss()`. `LoginViewModel` calls `requestOffer()` after a successful login. `App.kt` collects `pending` and overlays the dialog above whatever screen the user has just landed on.

`confirm()` reads the secret from the vault — it never holds the bytes itself.

### 5. Logging out clears both

`SessionManager.clearSession()` (or whatever your "logout / token reuse / inactivity expiry" path is) must call **both** `vault.clear()` and `store.clear()`. If you only clear the vault, the next cold start auto-unwraps back into the previous user's session.

## Directory structure

```
core/
  domain/
    crypto/                                # commonMain
      MasterKey.kt                         # opaque secret type
      MasterKeyVault.kt                    # interface + InMemoryMasterKeyVault
      MasterKeyStore.kt                    # interface + EnrolmentKind + BiometricUnwrapException
  data/
    crypto/
      MasterKeyStore.android.kt            # AndroidKeyStore + BiometricPrompt
      MasterKeyStore.ios.kt                # Keychain + LAContext
auth/
  domain/
    BiometricEnrolmentSignal.kt            # commonMain
  presentation/
    biometric/                             # commonMain
      BiometricUnlockScreen.kt
      BiometricUnlockViewModel.kt
      BiometricUnlockState.kt
      BiometricUnlockAction.kt
      BiometricUnlockEvent.kt
      BiometricEnrolmentDialog.kt
  platform/
    BiometricActivityHolder.kt             # androidMain
```

## Implementation order

1. **Domain contracts** (commonMain) — `MasterKey`, `MasterKeyVault` + impl, `MasterKeyStore` interface, `EnrolmentKind`, `BiometricUnwrapException`. See `examples/domain-contracts.md`.
2. **Android actual** — `BiometricActivityHolder` + `AndroidMasterKeyStore` (AES-256-GCM in AndroidKeyStore, two aliases). Wire `MainActivity.onResume/onPause`. See `examples/android-implementation.md`.
3. **iOS actual** — `IosMasterKeyStore` (Keychain generic password items, two accounts, `kSecAttrAccessControl = biometryCurrentSet` on the BIOMETRIC item). See `examples/ios-implementation.md`.
4. **DI wiring** — `MasterKeyVault` in commonMain module, `MasterKeyStore` + `BiometricActivityHolder` in each platform module. See `examples/di-wiring.md`.
5. **Login integration** — `AuthRepository.login()` calls `vault.set()` + `store.enroll(key, DEVICE_CREDENTIAL)`. `LoginViewModel` checks `store.isBiometricAvailable()` and calls `signal.requestOffer()`. See `examples/login-integration.md`.
6. **Cold-start routing** — Your root `MainViewModel` reads `store.enrolledKind()` and routes to BiometricUnlockRoute / HomeGraph / LoginRoute.
7. **Unlock screen + ViewModel** — Password fallback + biometric button. See `examples/unlock-viewmodel.md`.
8. **Enrolment signal + dialog** — Process-scoped signal, dialog rendered from `App.kt`. See `examples/enrolment-signal.md`.

## Cross-referenced skills

- **kmp-encryption** — Foundation for `MasterKeyStore` actuals; this skill extends it with the BIOMETRIC + DEVICE_CREDENTIAL dual-kind pattern.
- **kmp-platform-specific** — expect/actual layout for the store.
- **kmp-di-module** — Koin registration patterns.
- **kmp-screen** — 5-file MVVM layout for `BiometricUnlockScreen`.
- **kmp-error-handling** — `BiometricUnwrapException` follows the sealed-failure-reason pattern.
- **kmp-coroutines** — `suspendCancellableCoroutine` to bridge `BiometricPrompt` callbacks; `CancellationException` rethrow discipline.

## Important notes

- **Never serialize the secret to disk in plaintext.** The vault holds bytes in RAM only. The store writes only the hardware-wrapped blob.
- **Defensive byte copies.** Every accessor returns `bytes.copyOf()` and zeros transient arrays in `finally` blocks. The constant-time `equals` is for test code.
- **`CancellationException` discipline.** Catch-all blocks in suspend functions must re-throw `CancellationException` before mapping to `BiometricUnwrapException`. Failure to do so silently swallows coroutine cancellation.
- **`allowBackup="false"`** on AndroidManifest. Without it, the wrapped blob in `filesDir` ends up in Google Drive backups and survives onto other devices where the AndroidKeyStore alias does not exist — the user gets an unrecoverable "key invalidated" error on first launch after restore.
- **iOS: `kSecAttrSynchronizable = false` + `WhenUnlockedThisDeviceOnly`** on both items. Otherwise iCloud Keychain syncs them and the same restore-to-new-device failure occurs.
- **Android: `setInvalidatedByBiometricEnrollment(true)`** on the BIOMETRIC alias. When the user enrolls a new fingerprint, the wrapped blob becomes unusable — you must surface `KEY_INVALIDATED` and route back to password unlock + re-enrolment. Without this flag, an attacker who enrolls their own biometric could unwrap the existing blob.
- **iOS: `kSecAccessControlBiometryCurrentSet`** (not `BiometryAny`) for the same reason.
- **Don't prompt the user during `enroll()` for DEVICE_CREDENTIAL.** Only `BIOMETRIC` enrolment requires `BiometricPrompt` (to wrap with a user-auth-required key). DEVICE_CREDENTIAL enrolment must be silent so login auto-enrolls without UI churn.

## See also

- `examples/domain-contracts.md` — `MasterKey`, `MasterKeyVault`, `MasterKeyStore`, `EnrolmentKind`, `BiometricUnwrapException`.
- `examples/android-implementation.md` — `AndroidMasterKeyStore`, `BiometricActivityHolder`, `MainActivity` binding.
- `examples/ios-implementation.md` — `IosMasterKeyStore` with Keychain + LAContext.
- `examples/enrolment-signal.md` — `BiometricEnrolmentSignal` + root-composition dialog.
- `examples/unlock-viewmodel.md` — `BiometricUnlockViewModel` with password fallback.
- `examples/di-wiring.md` — Koin module registrations.
- `examples/login-integration.md` — Hooking login success into vault + store + signal.
- `references/failure-modes.md` — Mapping platform errors to `BiometricUnwrapFailure` and recovering from each.
- `references/security-rationale.md` — Why this shape (vault vs. store, dual-kind, signal-at-root).
