package com.plcoding.foldio.core.domain.crypto

/**
 * Hardware-backed persistent storage for the wrapped master key.
 *
 * Two enrolment kinds are supported (see [EnrolmentKind]):
 *  - [EnrolmentKind.DEVICE_CREDENTIAL] — hardware-backed, NOT silent on cold start
 *    (Issue 3 / lock-on-cold-start). The blob is encrypted under a hardware-backed
 *    key and is readable without a biometric prompt, BUT the cold-start gate no
 *    longer auto-unwraps it: it routes to [BiometricUnlockScreen] where the user
 *    unlocks via password (offline KDF re-derive). The silent auto-unwrap was
 *    removed so the in-memory vault is never auto-repopulated after process death.
 *  - [EnrolmentKind.BIOMETRIC] — biometric-gated unwrap. Higher security; cold start
 *    routes through [BiometricUnlockScreen] which calls [unwrap], triggering a
 *    Face ID / Touch ID / fingerprint prompt. Opt-in via the post-login enrolment
 *    dialog or Settings.
 *
 * Only ONE kind is enrolled at any time: enrolling one kind replaces the other.
 *
 * Lifecycle:
 *  - [enroll]: called after a successful login (DEVICE_CREDENTIAL by default) or
 *    when the user opts in to biometric (BIOMETRIC).
 *  - [unwrap]: called from the unlock screen for BIOMETRIC (triggers the platform
 *    prompt). Post-Issue-3 it is NO LONGER called on cold start for
 *    DEVICE_CREDENTIAL — that path routes to password unlock instead. The method
 *    itself still returns silently for DEVICE_CREDENTIAL if invoked. On failure
 *    throws [BiometricUnwrapException].
 *  - [clear]: called from `SessionManager.clearSession()` so logout / token reuse /
 *    inactivity expiry remove the wrapped blob alongside server tokens.
 *
 * Implementations:
 *  - Android: AndroidKeyStore-backed AES-256-GCM key. BIOMETRIC alias has
 *    `setUserAuthenticationRequired(true)` and routes through `BiometricPrompt`;
 *    DEVICE_CREDENTIAL alias does not require user auth — encrypted at rest in TEE
 *    /StrongBox but readable without prompt. Both blobs persisted in the app's
 *    private files dir and excluded from cloud backups via `android:allowBackup="false"`.
 *  - iOS: Keychain items with `kSecAttrAccessibleWhenUnlockedThisDeviceOnly` and
 *    `kSecAttrSynchronizable = false`. BIOMETRIC adds
 *    `kSecAttrAccessControl = .biometryCurrentSet`; DEVICE_CREDENTIAL omits it so
 *    `SecItemCopyMatching` returns the bytes without a biometric prompt.
 *
 * Threading: every method is `suspend`. Implementations dispatch hardware calls onto
 * a background dispatcher; callers can invoke from any context.
 */
interface MasterKeyStore {

    /**
     * Returns `true` if the device supports a biometric prompt right now (hardware
     * present, biometrics enrolled, hardware not locked out). When `false`, the
     * "Enable biometric unlock?" prompt should not be shown (UPG-001-034) — but a
     * DEVICE_CREDENTIAL enrolment can still proceed since it doesn't require
     * biometrics.
     */
    suspend fun isBiometricAvailable(): Boolean

    /**
     * Which kind of enrolment is currently persisted, or `null` if none is. Cold-start
     * routing (see [com.plcoding.foldio.MainViewModel]) uses this to decide between:
     *  - `null` → user must log in
     *  - `DEVICE_CREDENTIAL` → route to BiometricUnlockScreen (password-only path,
     *    `hasBiometric=false`); cold start does NOT auto-unwrap (Issue 3)
     *  - `BIOMETRIC` → route to BiometricUnlockScreen which calls [unwrap] under a prompt
     */
    suspend fun enrolledKind(): EnrolmentKind?

    /**
     * Backwards-compatible shortcut: `enrolledKind() != null`.
     */
    suspend fun hasEnrolledKey(): Boolean = enrolledKind() != null

    /**
     * Persists [masterKey] into the platform secure-storage item under [kind]'s
     * protection class. Enrolling a new kind replaces any existing enrolment of
     * either kind so callers can freely switch (e.g. user upgrades from
     * DEVICE_CREDENTIAL to BIOMETRIC in Settings).
     *
     * For BIOMETRIC, throws [BiometricUnwrapException] when the platform refuses to
     * set up the key (e.g. user cancels the enrolment prompt). DEVICE_CREDENTIAL
     * enrolment never prompts and only fails on hardware/storage errors.
     */
    suspend fun enroll(masterKey: MasterKey, kind: EnrolmentKind = EnrolmentKind.BIOMETRIC)

    /**
     * Returns the unwrapped [MasterKey] from whichever enrolment kind is persisted.
     * For BIOMETRIC this triggers the platform prompt; for DEVICE_CREDENTIAL it
     * returns silently.
     *
     * @throws BiometricUnwrapException when the user cancels, fails too many times,
     *   the hardware is unavailable, or the wrapped blob has been invalidated by the
     *   OS (e.g. enrolled biometrics changed, requiring re-enrolment).
     */
    suspend fun unwrap(): MasterKey

    /**
     * Removes the wrapped blob(s) and the underlying hardware key alias(es) for both
     * enrolment kinds. Safe to call when no enrolment exists.
     */
    suspend fun clear()

    /**
     * Persists [masterKey] into a SECOND, parallel platform secure-storage slot
     * designed for background access. Unlike [enroll], this slot is ALWAYS
     * silent — Android: Keystore alias with `setUserAuthenticationRequired(false)`;
     * iOS: Keychain item with `kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly`.
     *
     * The foreground biometric / device-credential UX choice expressed via
     * [enroll] is orthogonal to whether background uploads can read the key:
     * the foreground app calls this immediately after a successful [enroll] /
     * [unwrap] so background consumers (R5.2c `UploadWorker` /
     * `BGTaskScheduler` handler) can read via [unwrapWorkerKey] without any
     * user interaction. See ADR-011.
     *
     * Idempotent: calling twice replaces the previous slot value. Implementations
     * dispatch hardware calls onto a background dispatcher.
     */
    suspend fun enrollWorkerKey(masterKey: MasterKey)

    /**
     * Returns the [MasterKey] from the Worker slot, or `null` if no slot has
     * been enrolled OR if the device is in direct-boot mode (Android
     * pre-user-unlock) / pre-first-unlock (iOS). Never prompts the user.
     *
     * Used by the R5.2c `WorkerMasterKeyProvider`. Foreground code should
     * continue to use [MasterKeyVault.get] + [unwrap].
     */
    suspend fun unwrapWorkerKey(): MasterKey?

    /**
     * Removes the Worker slot blob + underlying hardware alias. MUST be called
     * synchronously alongside [clear] on logout / token-reuse / inactivity —
     * leaving it behind is a real security leak per ADR-011 §Consequences.
     * Safe to call when no slot exists.
     */
    suspend fun clearWorkerKey()
}

/**
 * Two enrolment kinds for the master key blob — see [MasterKeyStore] for semantics.
 */
enum class EnrolmentKind {
    /**
     * Hardware-backed, readable without a biometric prompt — but post-Issue-3 it
     * requires an explicit unlock on every cold start (the gate routes to the
     * password unlock screen; no silent auto-unwrap / auto-restore after process
     * death). Worker-key background access is a separate slot (see
     * [MasterKeyStore.enrollWorkerKey]) and is unaffected.
     */
    DEVICE_CREDENTIAL,

    /**
     * Biometric-gated unwrap. Cold start routes through BiometricUnlockScreen which
     * calls [MasterKeyStore.unwrap] to trigger the platform prompt.
     */
    BIOMETRIC,
}

/**
 * Thrown by [MasterKeyStore.unwrap] / [MasterKeyStore.enroll] when the platform
 * biometric flow cannot complete. Subtypes are platform-specific; callers branch on
 * [reason] to decide whether to fall back to password entry, prompt the user to
 * re-enrol, or surface a generic failure.
 */
class BiometricUnwrapException(
    val reason: BiometricUnwrapFailure,
    cause: Throwable? = null,
) : Exception("Biometric unwrap failed: $reason", cause)

enum class BiometricUnwrapFailure {
    /** User cancelled the prompt. Fall through to password entry. */
    USER_CANCELLED,

    /** Too many failed attempts; hardware temporarily locked out. */
    LOCKOUT,

    /** Biometric set changed (new fingerprint enrolled, etc.) — wrapped key is no longer usable. */
    KEY_INVALIDATED,

    /** No biometrics enrolled or hardware missing at unwrap time. */
    UNAVAILABLE,

    /** Anything else — typically a hardware or OS error. */
    UNKNOWN,
}
