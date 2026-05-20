package com.plcoding.foldio.core.domain.crypto

import java.security.MessageDigest

/**
 * Android [CiphertextDigest] backed by `MessageDigest("SHA-256")` — the JDK
 * implementation is the JCE provider's native SHA-256, no third-party
 * dependency needed.
 */
actual class CiphertextDigest actual constructor() {

    private val md: MessageDigest = MessageDigest.getInstance("SHA-256")
    private var finalized: Boolean = false

    actual fun update(bytes: ByteArray) {
        check(!finalized) { "CiphertextDigest already finalized" }
        md.update(bytes)
    }

    actual fun final(): String {
        check(!finalized) { "CiphertextDigest already finalized" }
        finalized = true
        val out = md.digest()
        // Lowercase hex per backend contract `expectedCiphertextSha256`.
        return buildString(out.size * 2) {
            for (b in out) {
                val v = b.toInt() and 0xFF
                append(HEX[v ushr 4])
                append(HEX[v and 0x0F])
            }
        }
    }

    private companion object {
        val HEX = "0123456789abcdef".toCharArray()
    }
}
