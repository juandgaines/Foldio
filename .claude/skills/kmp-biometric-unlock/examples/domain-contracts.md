# Domain contracts (commonMain)

The interfaces and value types every other piece of this skill depends on. Place under `core/domain/crypto/`. Rename `MasterKey` → `<YourSecret>` consistently if your app's secret isn't a master encryption key.

## 1. The secret type

Opaque wrapper around a `ByteArray`. Constant-time equality, redacted `toString()`, defensive copies.

```kotlin
package com.<org>.<app>.core.domain.crypto

/**
 * N-byte symmetric secret. The raw bytes never leave memory: they live only in
 * [MasterKeyVault] for the duration of an authenticated session, and are wrapped
 * (e.g. AES-256-GCM under a password-derived key) before being written to disk.
 */
class MasterKey(bytes: ByteArray) {

    private val _bytes: ByteArray = bytes.copyOf()

    init {
        require(_bytes.size == BYTES) {
            "master key must be $BYTES bytes, was ${_bytes.size}"
        }
    }

    /**
     * Defensive copy — callers must NOT retain a reference to this byte array
     * beyond the call site. Consume it inside the same suspend function and let
     * the GC reclaim it.
     */
    fun copyBytes(): ByteArray = _bytes.copyOf()

    /** Constant-time comparison so timing differences cannot leak key bytes. */
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is MasterKey) return false
        if (_bytes.size != other._bytes.size) return false
        var diff = 0
        for (i in _bytes.indices) {
            diff = diff or (_bytes[i].toInt() xor other._bytes[i].toInt())
        }
        return diff == 0
    }

    override fun hashCode(): Int = _bytes.contentHashCode()

    /** Never include the raw bytes in toString() — they would leak via logs. */
    override fun toString(): String = "MasterKey(<redacted>)"

    companion object {
        const val BYTES: Int = 32
    }
}
```

## 2. The vault — in-memory holder

```kotlin
package com.<org>.<app>.core.domain.crypto

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Process-lifetime in-memory holder for the current user's [MasterKey].
 *
 * Lifecycle:
 *  - Login or biometric unlock calls [set]
 *  - Content-encryption call sites read via [get]
 *  - Logout / session revoked / inactivity expiry calls [clear]
 *
 * The master key is never written to disk in plaintext. The biometric path
 * persists a hardware-wrapped copy via [MasterKeyStore]; that is a separate
 * concern — the vault holds the raw bytes only while the process is alive.
 */
interface MasterKeyVault {

    /**
     * Observable view of "is the master key currently in memory?". The root
     * session gate uses this on cold start to decide whether the user can
     * proceed to content (vault populated by login or unwrap) or must first
     * unlock (tokens hydrated, vault empty).
     *
     * Emits `false` after every [clear] and `true` after every [set]. Initial
     * value is `false` since the vault always starts empty on cold process start.
     */
    val isUnlocked: StateFlow<Boolean>

    fun set(masterKey: MasterKey)

    fun get(): MasterKey?

    fun clear()
}

/**
 * Default [MasterKeyVault]. Reference reads/writes on [MutableStateFlow] are
 * atomic and changes propagate via the standard StateFlow contract. We don't
 * need read-modify-write semantics — set/get/clear are each a single replacement.
 */
internal class InMemoryMasterKeyVault : MasterKeyVault {

    private val ref = MutableStateFlow<MasterKey?>(null)

    private val _isUnlocked = MutableStateFlow(false)
    override val isUnlocked: StateFlow<Boolean> = _isUnlocked.asStateFlow()

    override fun set(masterKey: MasterKey) {
        ref.value = masterKey
        _isUnlocked.value = true
    }

    override fun get(): MasterKey? = ref.value

    override fun clear() {
        ref.value = null
        _isUnlocked.value = false
    }
}
```

> **Why `internal`?** The class is bound to its interface in DI. Test code uses the interface; production code never instantiates `InMemoryMasterKeyVault` directly.

## 3. The store — hardware-backed wrap

```kotlin
package com.<org>.<app>.core.domain.crypto

/**
 * Hardware-backed persistent storage for the wrapped master key.
 *
 * Two enrolment kinds (see [EnrolmentKind]):
 *  - [EnrolmentKind.DEVICE_CREDENTIAL] — silent unwrap on cold start. Encrypted
 *    under a hardware-backed key but NOT biometric-gated. The default "remember
 *    me" experience.
 *  - [EnrolmentKind.BIOMETRIC] — biometric-gated unwrap. Cold start routes through
 *    BiometricUnlockScreen which calls [unwrap] under a prompt. Opt-in via the
 *    post-login enrolment dialog or Settings.
 *
 * Only ONE kind is enrolled at any time: enrolling one kind replaces the other.
 *
 * Implementations:
 *  - Android: AndroidKeyStore-backed AES-256-GCM. BIOMETRIC alias has
 *    setUserAuthenticationRequired(true) + setInvalidatedByBiometricEnrollment(true)
 *    and routes through BiometricPrompt; DEVICE_CREDENTIAL alias does not require
 *    user auth — encrypted at rest in TEE/StrongBox but readable without prompt.
 *    Blobs persist in the app's filesDir and `android:allowBackup="false"` prevents
 *    them from leaking via Google Drive backup.
 *  - iOS: Keychain items with kSecAttrAccessibleWhenUnlockedThisDeviceOnly and
 *    kSecAttrSynchronizable = false. BIOMETRIC adds
 *    kSecAttrAccessControl = .biometryCurrentSet; DEVICE_CREDENTIAL omits it so
 *    SecItemCopyMatching returns the bytes without a biometric prompt.
 *
 * Threading: every method is suspend. Implementations dispatch hardware calls
 * onto a background dispatcher; callers can invoke from any context.
 */
interface MasterKeyStore {

    /**
     * `true` if the device supports a biometric prompt right now (hardware
     * present, biometrics enrolled, not locked out). When `false`, the "Enable
     * biometric unlock?" prompt should not be shown — but a DEVICE_CREDENTIAL
     * enrolment can still proceed since it doesn't require biometrics.
     */
    suspend fun isBiometricAvailable(): Boolean

    /**
     * Which kind of enrolment is persisted, or `null` if none. Cold-start
     * routing uses this:
     *  - `null` → user must log in
     *  - DEVICE_CREDENTIAL → call [unwrap] silently and route to Home
     *  - BIOMETRIC → route to BiometricUnlockScreen which calls [unwrap] under a prompt
     */
    suspend fun enrolledKind(): EnrolmentKind?

    /** Shortcut: `enrolledKind() != null`. */
    suspend fun hasEnrolledKey(): Boolean = enrolledKind() != null

    /**
     * Persists [masterKey] under [kind]'s protection class. Enrolling a new
     * kind replaces any existing enrolment of either kind, so callers can
     * switch (e.g. user upgrades from DEVICE_CREDENTIAL to BIOMETRIC in Settings).
     *
     * For BIOMETRIC, throws [BiometricUnwrapException] when the platform refuses
     * to set up the key (e.g. user cancels). DEVICE_CREDENTIAL enrolment never
     * prompts and only fails on hardware/storage errors.
     */
    suspend fun enroll(masterKey: MasterKey, kind: EnrolmentKind = EnrolmentKind.BIOMETRIC)

    /**
     * Returns the unwrapped [MasterKey] from whichever enrolment kind is
     * persisted. For BIOMETRIC this triggers the platform prompt; for
     * DEVICE_CREDENTIAL it returns silently.
     *
     * @throws BiometricUnwrapException when the user cancels, fails too many
     *   times, the hardware is unavailable, or the wrapped blob has been
     *   invalidated by the OS (e.g. enrolled biometrics changed).
     */
    suspend fun unwrap(): MasterKey

    /**
     * Removes the wrapped blob(s) and the underlying hardware key alias(es) for
     * both enrolment kinds. Safe to call when no enrolment exists.
     */
    suspend fun clear()
}

enum class EnrolmentKind {
    /** Silent cold-start unwrap. The default "remember me" path. */
    DEVICE_CREDENTIAL,

    /** Biometric-gated unwrap. Triggers Face ID / fingerprint at [unwrap]. */
    BIOMETRIC,
}

/**
 * Thrown by [MasterKeyStore.unwrap] / [MasterKeyStore.enroll]. Callers branch
 * on [reason] to decide whether to fall back to password entry, prompt the
 * user to re-enrol, or surface a generic failure.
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

    /** Biometric set changed (new fingerprint enrolled, etc.) — wrapped key invalidated. */
    KEY_INVALIDATED,

    /** No biometrics enrolled or hardware missing at unwrap time. */
    UNAVAILABLE,

    /** Anything else — typically a hardware or OS error. */
    UNKNOWN,
}
```
