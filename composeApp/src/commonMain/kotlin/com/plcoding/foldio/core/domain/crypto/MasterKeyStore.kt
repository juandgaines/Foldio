package com.plcoding.foldio.core.domain.crypto

/**
 * The opt-in biometric copy of the master key (ADR-038). Apart from the in-memory
 * [MasterKeyVault], this is the only place the master key is persisted, and every read
 * needs a biometric prompt. Background jobs never read it: they open a per-file
 * `localDek` via [LocalDekSealer].
 *
 * Lifecycle:
 *  - [enroll]: the user opts in (post-login dialog or Settings).
 *  - [unwrap]: the unlock screen, under the platform prompt.
 *  - [clear]: logout / forced logout / password change, and Settings' biometric-off toggle.
 *  - [purgeLegacySlots]: every launch, deletes the silent copies older builds wrote.
 *
 * Implementations:
 *  - Android: AndroidKeyStore AES-256-GCM key with `setUserAuthenticationRequired(true)`
 *    behind `BiometricPrompt`; blob in the private files dir (`allowBackup="false"`).
 *  - iOS: Keychain item with `.biometryCurrentSet`, `WhenUnlockedThisDeviceOnly`,
 *    never synchronised.
 *
 * Threading: every method is `suspend` and dispatches hardware calls off the caller.
 */
interface MasterKeyStore {

    /**
     * `true` if the device can show a biometric prompt right now (hardware present,
     * biometrics enrolled, not locked out). When `false` the enrolment offer is hidden
     * (UPG-001-034).
     */
    suspend fun isBiometricAvailable(): Boolean

    /**
     * [EnrolmentKind.BIOMETRIC] when a biometric blob is persisted, else `null`. Only
     * decides whether the unlock screen offers the biometric CTA; cold start always
     * routes a locked session to the unlock screen.
     */
    suspend fun enrolledKind(): EnrolmentKind?

    /** Shortcut for `enrolledKind() != null`. */
    suspend fun hasEnrolledKey(): Boolean = enrolledKind() != null

    /**
     * Persists [masterKey] behind the platform biometric gate, replacing any prior blob.
     *
     * @throws BiometricUnwrapException when the platform refuses to set up the key
     *   (no biometrics, prompt cancelled).
     */
    suspend fun enroll(masterKey: MasterKey, kind: EnrolmentKind = EnrolmentKind.BIOMETRIC)

    /**
     * Returns the [MasterKey] after a biometric prompt.
     *
     * @throws BiometricUnwrapException when the user cancels, fails too many times,
     *   the hardware is unavailable, or the OS invalidated the key (biometric set changed).
     */
    suspend fun unwrap(): MasterKey

    /** Removes the biometric blob and its hardware key. Safe when nothing is enrolled. */
    suspend fun clear()

    /**
     * Deletes the silent master-key copies pre-ADR-038 builds wrote (the device-credential
     * slot and the Worker slot), so an upgraded install keeps no prompt-free copy of the
     * master key. Idempotent; each slot is deleted independently and failures are logged,
     * not thrown.
     */
    suspend fun purgeLegacySlots()
}

/** The persisted enrolment kinds — see [MasterKeyStore]. */
enum class EnrolmentKind {
    /** Biometric-gated unwrap, triggered by the unlock screen. */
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
