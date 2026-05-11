package com.plcoding.foldio.core.domain.crypto

/**
 * 32-byte symmetric key used to encrypt and decrypt all of the user's content. The
 * raw bytes never leave memory: they live only in [MasterKeyVault] for the duration of
 * an authenticated session, and are wrapped (AES-256-GCM under a password-derived key)
 * before being sent to the server or stored in [MasterKeyStore].
 */
class MasterKey(bytes: ByteArray) {

    private val _bytes: ByteArray = bytes.copyOf()

    init {
        require(_bytes.size == BYTES) {
            "master key must be $BYTES bytes, was ${_bytes.size}"
        }
    }

    /**
     * Defensive copy — callers must NOT retain a reference to this byte array beyond
     * the call site. Holding the reference defeats the in-memory-only invariant; if a
     * caller needs the raw bytes for an AEAD wrap/unwrap, it should consume the array
     * inside the same suspend function and not store it.
     */
    fun copyBytes(): ByteArray = _bytes.copyOf()

    /**
     * Constant-time comparison so leaked timing differences cannot be used to recover
     * key bytes. We never expect to compare master keys in production code paths, but
     * test code does (e.g. wrap-then-unwrap round trip).
     */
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

    /** Never include the raw bytes in `toString()` — they would otherwise leak via logs. */
    override fun toString(): String = "MasterKey(<redacted>)"

    companion object {
        const val BYTES: Int = 32
    }
}
