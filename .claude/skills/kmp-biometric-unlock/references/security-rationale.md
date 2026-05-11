# Security rationale — why this shape

## Threat model

This skill protects a secret (typically a content-encryption master key) under three threats:

1. **Lost device, locked.** Attacker has the device but no biometrics enrolled and doesn't know the passcode. The Secure Enclave / Keystore HAL refuses to unwrap the blob. Content remains encrypted at rest.
2. **Lost device, unlocked.** Attacker has access to a foregrounded session. Out of scope — the app is already running with the vault populated. Treat session timeouts and re-lock-on-background as separate features.
3. **Attacker enrols their own biometric.** Without `setInvalidatedByBiometricEnrollment(true)` / `biometryCurrentSet`, the wrapped blob would remain unwrappable under the new fingerprint. With them, the blob is invalidated — the attacker must know the user's password to re-derive the key.

## Why split vault from store

Conflating them seems tempting — both hold "the master key." Resist.

**Vault is hot path.** Every file decrypt, every DB row read, hits `vault.get()`. Making this `suspend` forces every encryption call site to be async-aware, leaks the dispatcher into pure logic, and rules out using it from synchronous Compose code (e.g. `derivedStateOf`). The vault must be lock-free reads.

**Store is cold path.** `enroll` / `unwrap` / `clear` happen at most a handful of times per session. Hitting AndroidKeyStore / Keychain is `suspend` because the hardware call is slow (tens of ms on modern devices, hundreds on older ones).

**Separation enforces no-disk-plaintext.** The vault has no `clear()`-to-disk semantics. There's no API surface that could accidentally write the bytes anywhere persistent. Code review can confirm this in seconds — the vault file is 30 lines and grep for `File.write` / `DataStore` / `prefs` returns nothing.

## Why two enrolment kinds

A naïve "one kind" implementation would force a UX choice:

- **Always biometric.** User who hasn't opted in gets prompted at every cold start before they've even seen the consent dialog. Unacceptable for a logged-in app where biometrics is a feature, not a gate.
- **No biometric.** Cold start always silently restores the session. No way to add biometrics later without re-architecting.

DEVICE_CREDENTIAL fills the gap. It's the "encrypted at rest in TEE but no user prompt" option that Android explicitly supports via `setUserAuthenticationRequired(false)` and that iOS supports via omitting `kSecAttrAccessControl`. The bytes are still encrypted by the platform — just not biometric-gated.

The "only one kind on disk at a time" invariant matters: if both blobs existed, the lookup order would determine UX, and a bug in the lookup would change the user's experience without changing any state. Easier to reason about when only one exists.

## Why the enrolment signal is process-scoped

The dialog must overlay the home graph that login navigation puts the user on. Three options:

1. **Pass state down through navigation.** Doesn't survive the nav transition cleanly; state on the source route is gone by the time the destination renders.
2. **Re-derive the offer condition on home screen.** Brittle — couples home VM to biometric concerns it shouldn't know about.
3. **Process-scoped signal in Koin.** Clean: emitter (LoginVM) is decoupled from receiver (App.kt root composable). Survives any navigation. Single source of truth.

Option 3 wins. The cost is a Koin `single` that's basically a `MutableStateFlow<Boolean>` wrapper — trivial.

## Why `BiometricActivityHolder` is not just `static currentActivity`

`MasterKeyStore` is process-scoped. Activities are short-lived. If the store stored a strong reference to the activity, every config change would leak the previous activity until the next biometric call replaced it. The holder uses a `WeakReference`, and `onPause` actively clears it — so:

- A null `current()` is a valid signal that "no activity is foregrounded right now" (e.g. app is paused mid-prompt).
- A non-null `current()` is guaranteed to be the active activity (within a frame of error during config change, but `BiometricPrompt` itself tolerates that).
- The GC can collect activities normally; nothing in the biometric path extends their lifetime.

## Why iOS doesn't need a holder

`LAContext.evaluatePolicy` shows a system-level overlay that doesn't need a window or view controller reference. The Keychain `SecItemCopyMatching` call similarly works without UI context. The asymmetry is real, not an oversight — don't add an iOS equivalent of `BiometricActivityHolder` "for consistency."

## Why `setInvalidatedByBiometricEnrollment` and `biometryCurrentSet`

Without these, an attacker who briefly gets unlocked-device access could:

1. Add their own fingerprint to the device.
2. Wait for the user to lock the device.
3. Steal the device, unlock with their own fingerprint.
4. Open the app — the wrapped blob is still valid, biometric auth succeeds against the attacker's print, the blob is unwrapped, full session access.

With these flags, step 4 fails — the blob is invalidated the moment step 1 completes. The attacker now needs the user's password, which they presumably don't have (otherwise this whole scheme is moot).

The cost: a legitimate user who adds a new fingerprint must re-authenticate with their password once and re-enroll biometrics. This is the right trade-off for a security feature.

## Why `allowBackup="false"` / `kSecAttrSynchronizable=false`

Both wrapped blobs are bound to device-specific hardware keys. If they leak to another device:

- **Android Google Drive backup.** The blob is restored on a new device, but the AndroidKeyStore alias from the original device is not. Cipher init fails with `KeyPermanentlyInvalidatedException`. UX: "Biometric unlock is broken on first launch."
- **iCloud Keychain sync.** Same problem — the encrypted item is synced, but the Secure Enclave class key is device-bound. Decryption fails opaquely.

Either way, the user sees an unrecoverable error on a device they've never had biometrics on. Disable both backup paths for the wrapped blobs.

## Why constant-time `MasterKey.equals`

Defense-in-depth. Production code never compares master keys. Test code does (`assertEquals(originalKey, roundTrippedKey)` after a wrap/unwrap test). The constant-time comparison is cheap and removes a class of timing-leak bugs by construction. Costs nothing, removes a footgun.

## Why `copyBytes()` and zero-fill

Every accessor copies. Every transient `ByteArray` is `fill(0)`-ed in `finally`. The goal isn't to prevent a determined attacker with a memory dump — that's impossible in a managed runtime. The goal is to prevent the bytes from showing up in:

- Crash dumps (heap snapshots include `ByteArray` contents but typically miss values that have been zeroed before the crash).
- Garbage collection traces.
- Accidental logging (a `toString()` of an arbitrary object pile-up).

Combined with `MasterKey.toString() = "MasterKey(<redacted>)"`, this gives you a reasonable "the bytes don't escape" story for security review.
