package com.plcoding.foldio.core.domain.crypto

/**
 * Argon2id parameters used to derive the `authKey` and the master-key wrapping key
 * from the user's plaintext password.
 *
 * The values mirror the canonical set the server enforces (see
 * `docs/backend-api/01-authentication.md`). Any deviation causes the server to reject
 * the registration / password-change with `AUTH_KDF_MISMATCH`, so the client constants
 * MUST equal these values.
 */
data class KdfParams(
    val salt: ByteArray,
    val kdfFunction: String = ARGON2ID,
    val kdfMemoryKb: Int = MEMORY_KB,
    val kdfIterations: Int = ITERATIONS,
    val kdfParallelism: Int = PARALLELISM,
    val outputBytes: Int = OUTPUT_BYTES,
) {
    init {
        require(salt.size == SALT_BYTES) {
            "salt must be $SALT_BYTES bytes, was ${salt.size}"
        }
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is KdfParams) return false
        return salt.contentEquals(other.salt) &&
            kdfFunction == other.kdfFunction &&
            kdfMemoryKb == other.kdfMemoryKb &&
            kdfIterations == other.kdfIterations &&
            kdfParallelism == other.kdfParallelism &&
            outputBytes == other.outputBytes
    }

    override fun hashCode(): Int {
        var result = salt.contentHashCode()
        result = 31 * result + kdfFunction.hashCode()
        result = 31 * result + kdfMemoryKb
        result = 31 * result + kdfIterations
        result = 31 * result + kdfParallelism
        result = 31 * result + outputBytes
        return result
    }

    companion object {
        const val ARGON2ID: String = "argon2id"
        const val MEMORY_KB: Int = 65_536
        const val ITERATIONS: Int = 3
        const val PARALLELISM: Int = 1
        const val OUTPUT_BYTES: Int = 32
        const val SALT_BYTES: Int = 16
    }
}
