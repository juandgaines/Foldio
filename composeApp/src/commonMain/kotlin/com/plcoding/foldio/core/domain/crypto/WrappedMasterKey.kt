package com.plcoding.foldio.core.domain.crypto

/**
 * Encrypted master-key blob exchanged with the server. Layout is exactly 60 bytes:
 *
 *   [12-byte IV][32-byte ciphertext][16-byte GCM auth tag]
 *
 * The wrapping key is derived from the user's password via Argon2id under a
 * domain-separated salt; the server never sees either the master key or the wrapping
 * key.
 */
class WrappedMasterKey(bytes: ByteArray) {

    private val _bytes: ByteArray = bytes.copyOf()

    init {
        require(_bytes.size == BYTES) {
            "wrapped master key must be $BYTES bytes, was ${_bytes.size}"
        }
    }

    fun copyBytes(): ByteArray = _bytes.copyOf()

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is WrappedMasterKey) return false
        return _bytes.contentEquals(other._bytes)
    }

    override fun hashCode(): Int = _bytes.contentHashCode()

    override fun toString(): String = "WrappedMasterKey(<${_bytes.size} bytes>)"

    companion object {
        const val IV_BYTES: Int = 12
        const val CIPHERTEXT_BYTES: Int = 32
        const val TAG_BYTES: Int = 16
        const val BYTES: Int = IV_BYTES + CIPHERTEXT_BYTES + TAG_BYTES
    }
}
