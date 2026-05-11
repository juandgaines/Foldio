package com.plcoding.foldio.core.domain.crypto

/**
 * UPG-001 R2 — iOS placeholder.
 *
 * The real implementation persists the wrapped master key in the iOS Keychain with
 * `kSecAttrAccessibleWhenUnlockedThisDeviceOnly` + `kSecAttrAccessControl =
 * .biometryCurrentSet`, gated by `LAContext.evaluatePolicy(...)`.
 *
 * ios-dev hasn't landed the actual yet (blocked downstream of the libsodium pod
 * decision in [PasswordKdf.ios.kt] — until the KDF works on iOS, the master key has
 * nothing to wrap). [isBiometricAvailable] returns `false` so the UI does not offer
 * biometric enrolment on iOS for now; every other method throws.
 *
 * Tracked under UPG-001 R2 iOS punch list.
 */
actual class MasterKeyStore {

    actual suspend fun isBiometricAvailable(): Boolean = false

    actual suspend fun hasEnrolledKey(): Boolean = false

    actual suspend fun enroll(masterKey: MasterKey) {
        throw NotImplementedError(IOS_STORE_PENDING)
    }

    actual suspend fun unwrap(): MasterKey {
        throw BiometricUnwrapException(BiometricUnwrapFailure.UNAVAILABLE)
    }

    actual suspend fun clear() {
        // No-op until enrolment is implemented. clear() is called from logout flows
        // and must not throw — there's nothing to clear yet on iOS.
    }

    private companion object {
        const val IOS_STORE_PENDING =
            "MasterKeyStore.ios is pending Keychain + LAContext wiring — see UPG-001 R2 iOS punch list."
    }
}
