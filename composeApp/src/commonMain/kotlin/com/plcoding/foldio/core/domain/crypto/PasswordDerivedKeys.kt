package com.plcoding.foldio.core.domain.crypto

/**
 * The two keys one Argon2id run yields (ADR-037). [authKey] is sent to the server;
 * [wrappingKey] wraps the [MasterKey] and never leaves the device.
 */
class PasswordDerivedKeys(
    val authKey: ByteArray,
    val wrappingKey: ByteArray,
) {
    companion object {
        // Wire contract: changing a label changes every account's keys.
        private const val AUTH_KEY_INFO: String = "foldio-auth-key-v1"
        private const val WRAPPING_KEY_INFO: String = "foldio-wrapping-key-v1"

        /**
         * Splits the Argon2id [seed] under fixed labels, so no server-chosen salt can make
         * the sent authKey equal the wrapping key (that would mean inverting HKDF).
         */
        internal fun fromSeed(seed: ByteArray): PasswordDerivedKeys = PasswordDerivedKeys(
            authKey = hkdfSha256(seed, AUTH_KEY_INFO),
            wrappingKey = hkdfSha256(seed, WRAPPING_KEY_INFO),
        )
    }
}
