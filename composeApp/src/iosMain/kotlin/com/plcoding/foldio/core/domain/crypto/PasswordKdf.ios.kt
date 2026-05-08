package com.plcoding.foldio.core.domain.crypto

/**
 * UPG-001 R1 — iOS placeholder.
 *
 * The real implementation needs Argon2id, which CryptoKit does not expose. The chosen
 * provider was libsodium via cocoapods (`pod("libsodium")`), but the default Spec
 * source fails to compile under Xcode 26.2 (clang frontend errors in
 * `argon2-encoding.c` and `blake2b-ref.c`). The pod is currently commented out in
 * `composeApp/build.gradle.kts`.
 *
 * Until ios-dev pins a working version (or swaps to a prebuilt XCFramework / pure-Kotlin
 * Argon2id), this actual throws [NotImplementedError] from every method so commonMain
 * and androidMain stay compilable. Login / register / password-change on iOS will fail
 * loudly until this is resolved.
 *
 * Tracked under UPG-001 R1 iOS punch list.
 */
actual class PasswordKdf {

    actual suspend fun derive(password: String, params: KdfParams): ByteArray {
        throw NotImplementedError(IOS_KDF_PENDING)
    }

    actual suspend fun wrapMasterKey(
        masterKey: MasterKey,
        wrappingKey: ByteArray,
    ): WrappedMasterKey {
        throw NotImplementedError(IOS_KDF_PENDING)
    }

    actual suspend fun unwrapMasterKey(
        wrapped: WrappedMasterKey,
        wrappingKey: ByteArray,
    ): MasterKey {
        throw NotImplementedError(IOS_KDF_PENDING)
    }

    actual fun generateSalt(): ByteArray {
        throw NotImplementedError(IOS_KDF_PENDING)
    }

    actual fun generateMasterKey(): MasterKey {
        throw NotImplementedError(IOS_KDF_PENDING)
    }

    private companion object {
        const val IOS_KDF_PENDING =
            "PasswordKdf.ios is pending an Argon2id provider — see UPG-001 R1 iOS punch list."
    }
}
