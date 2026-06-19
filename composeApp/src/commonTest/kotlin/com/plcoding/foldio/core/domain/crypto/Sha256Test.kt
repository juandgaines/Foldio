package com.plcoding.foldio.core.domain.crypto

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Known-answer tests for the raw-bytes [sha256] helper that backs the
 * zero-knowledge authKey wire value (`Base64.encode(sha256(argon2idOutput))`).
 *
 * Vectors are the standard SHA-256 outputs (`printf 'abc' | shasum -a 256`),
 * asserted as the raw 32 bytes — NOT hex — because the whole point of this
 * helper (vs. [sha256Hex]) is that it returns the digest bytes the backend
 * base64-decodes and re-hashes. A hex-vs-raw regression would corrupt the wire
 * value and the server would reject the authKey with a length error.
 */
class Sha256Test {

    @Test
    fun `sha256 of abc matches known vector and is 32 raw bytes`() {
        // sha256("abc") = ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad
        val digest = sha256("abc".encodeToByteArray())
        assertEquals(32, digest.size)
        assertEquals(
            "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
            digest.toHex(),
        )
    }

    @Test
    fun `sha256 of empty input matches known vector`() {
        // sha256("") = e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855
        val digest = sha256(ByteArray(0))
        assertEquals(32, digest.size)
        assertEquals(
            "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
            digest.toHex(),
        )
    }

    @Test
    fun `sha256 is deterministic for the same input`() {
        val a = sha256("foldio".encodeToByteArray())
        val b = sha256("foldio".encodeToByteArray())
        assertTrue(a.contentEquals(b))
    }

    private fun ByteArray.toHex(): String = buildString(size * 2) {
        for (b in this@toHex) {
            val v = b.toInt() and 0xFF
            append("0123456789abcdef"[v ushr 4])
            append("0123456789abcdef"[v and 0x0F])
        }
    }
}
