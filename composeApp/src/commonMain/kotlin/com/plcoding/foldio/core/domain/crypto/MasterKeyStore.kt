package com.plcoding.foldio.core.domain.crypto

/**
 * Hardware-backed persistent storage for the wrapped master key, gated on biometric
 * authentication when supported by the device.
 *
 * Used by the optional "biometric unlock" flow (UPG-001-027 onwards): after a
 * successful password login, the user can opt in to enrol biometrics; on subsequent
 * cold starts the master key can be unwrapped via Face ID / Touch ID / fingerprint
 * instead of re-deriving from password.
 *
 * Lifecycle:
 *  - [enroll]: called when the user accepts the "Enable biometric unlock?" prompt.
 *  - [unwrap]: called on cold start if [hasEnrolledKey] returns `true`. Triggers a
 *    biometric prompt; on success returns the master key; on failure throws
 *    [BiometricUnwrapException].
 *  - [clear]: called from `SessionManager.clearSession()` so logout / token reuse /
 *    inactivity expiry remove the wrapped blob alongside server tokens.
 *
 * Implementations:
 *  - Android: Keystore-backed AES-256-GCM key with `setUserAuthenticationRequired = true`
 *    so unwrap() routes through `BiometricPrompt`. Wrapped blob persisted via DataStore
 *    or a backup-excluded file. Per UPG-001-033, backup exclusion is mandatory.
 *  - iOS: Keychain item with `kSecAttrAccessibleWhenUnlockedThisDeviceOnly` and
 *    `kSecAttrAccessControl = .biometryCurrentSet`. `kSecAttrSynchronizable = false`
 *    keeps the item out of iCloud Keychain.
 *
 * Threading: every method is `suspend`. Implementations dispatch hardware calls onto
 * a background dispatcher; callers can invoke from any context.
 */
expect class MasterKeyStore {

    /**
     * Returns `true` if the device supports a biometric prompt right now (hardware
     * present, biometrics enrolled, hardware not locked out). When `false`, the
     * "Enable biometric unlock?" prompt should not be shown (UPG-001-034).
     */
    suspend fun isBiometricAvailable(): Boolean

    /**
     * Returns `true` when [enroll] has previously been called and the wrapped blob
     * still exists. The cold-start path keys off this flag to decide whether to show
     * the biometric prompt or fall through to password entry.
     */
    suspend fun hasEnrolledKey(): Boolean

    /**
     * Persists [masterKey] into the platform secure-storage item, gated on biometric
     * authentication for subsequent reads. Replaces any existing enrolment.
     *
     * Throws [BiometricUnwrapException] if the platform refuses to set up the key
     * (e.g. user cancels the enrolment prompt where one is required).
     */
    suspend fun enroll(masterKey: MasterKey)

    /**
     * Triggers the platform biometric prompt and returns the unwrapped [MasterKey] on
     * success.
     *
     * @throws BiometricUnwrapException when the user cancels, fails too many times,
     *   the hardware is unavailable, or the wrapped blob has been invalidated by the
     *   OS (e.g. enrolled biometrics changed, requiring re-enrolment).
     */
    suspend fun unwrap(): MasterKey

    /**
     * Removes the wrapped blob and the underlying hardware key alias. Safe to call
     * when no enrolment exists.
     */
    suspend fun clear()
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
