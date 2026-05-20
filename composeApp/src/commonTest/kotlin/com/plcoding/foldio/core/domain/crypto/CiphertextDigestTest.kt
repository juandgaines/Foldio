package com.plcoding.foldio.core.domain.crypto

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertNotEquals

/**
 * Covers AC-R5-1-014..016: streaming SHA-256 digest accumulates over chunk
 * bytes in order, finalizes to 64-char lowercase hex, and is order-sensitive.
 *
 * The expected hex constants below are standard SHA-256 outputs computed
 * with `printf 'abc' | shasum -a 256`. They are reproduced here so any
 * regression in the libsodium-backed iOS impl shows up as a hex-string
 * mismatch in a single test, not an opaque AEAD failure deep in the pipeline.
 */
class CiphertextDigestTest {

    @Test
    fun `empty digest matches known SHA-256 of empty input`() {
        // sha256("") = e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855
        val d = CiphertextDigest()
        val hex = d.final()
        assertEquals("e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855", hex)
    }

    @Test
    fun `single-shot digest of abc matches known SHA-256`() {
        // sha256("abc") = ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad
        val d = CiphertextDigest()
        d.update("abc".encodeToByteArray())
        assertEquals(
            "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
            d.final(),
        )
    }

    @Test
    fun `streaming updates equal single-shot digest`() {
        val streaming = CiphertextDigest()
        streaming.update("ab".encodeToByteArray())
        streaming.update("c".encodeToByteArray())

        val oneShot = CiphertextDigest()
        oneShot.update("abc".encodeToByteArray())

        assertEquals(oneShot.final(), streaming.final())
    }

    @Test
    fun `digest is 64 lowercase hex chars`() {
        val d = CiphertextDigest()
        d.update(ByteArray(100) { it.toByte() })
        val hex = d.final()
        assertEquals(64, hex.length)
        assertEquals(hex, hex.lowercase())
        assertEquals(true, hex.all { it in '0'..'9' || it in 'a'..'f' })
    }

    @Test
    fun `digest order matters - reverse order produces different hash`() {
        val a = CiphertextDigest().apply {
            update(byteArrayOf(0x01, 0x02))
            update(byteArrayOf(0x03, 0x04))
        }.final()
        val b = CiphertextDigest().apply {
            update(byteArrayOf(0x03, 0x04))
            update(byteArrayOf(0x01, 0x02))
        }.final()
        assertNotEquals(a, b)
    }

    @Test
    fun `final cannot be called twice`() {
        val d = CiphertextDigest()
        d.update("a".encodeToByteArray())
        d.final()
        assertFails { d.final() }
    }

    @Test
    fun `update after final throws`() {
        val d = CiphertextDigest()
        d.final()
        assertFails { d.update("x".encodeToByteArray()) }
    }
}
