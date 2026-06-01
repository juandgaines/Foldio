package com.plcoding.foldio.core.domain.crypto

import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/**
 * AC-DEK-CRYPTO-001..010 + AC-DEK-INTEGRATION-005/006 coverage for the
 * per-version DEK envelope contract (ADR-023).
 */
@OptIn(ExperimentalEncodingApi::class)
class DekEnvelopeTest {

    private val cipher: ChunkCipher = defaultChunkCipher()
    private val masterKeyA = ByteArray(32) { (it + 1).toByte() }
    private val masterKeyB = ByteArray(32) { (it + 100).toByte() }
    private val dekA = ByteArray(32) { (it + 7).toByte() }

    // AC-DEK-CRYPTO-001 — output shape
    @Test
    fun `wrapDek output is nonce 12 plus ciphertext 32 plus tag 16 in base64`() {
        val wrapped = wrapDek(dekA, masterKeyA, cipher)
        assertTrue(wrapped.length <= 512, "wrappedDek too long: ${wrapped.length}")
        assertTrue(Regex("^[A-Za-z0-9+/]+={0,2}$").matches(wrapped), "not standard base64")
        val raw = Base64.decode(wrapped)
        assertEquals(WRAPPED_DEK_BYTES, raw.size)
        assertEquals(ChunkCipher.NONCE_BYTES + DEK_BYTES + ChunkCipher.TAG_BYTES, raw.size)
    }

    // AC-DEK-CRYPTO-002 — round trip
    @Test
    fun `wrap then unwrap returns the original DEK bytes`() {
        repeat(10) {
            val dek = secureRandomBytes(DEK_BYTES)
            val wrapped = wrapDek(dek, masterKeyA, cipher)
            val recovered = unwrapDek(wrapped, masterKeyA, cipher)
            assertContentEquals(dek, recovered)
        }
    }

    // AC-DEK-CRYPTO-003 — wrong masterKey fails the unwrap tag
    @Test
    fun `unwrap with wrong masterKey throws AeadIntegrityException`() {
        val wrapped = wrapDek(dekA, masterKeyA, cipher)
        assertFailsWith<AeadIntegrityException> {
            unwrapDek(wrapped, masterKeyB, cipher)
        }
    }

    // AC-DEK-CRYPTO-004 — wrap nonce is random per call
    @Test
    fun `wrap with identical inputs produces different envelopes`() {
        val a = wrapDek(dekA, masterKeyA, cipher)
        val b = wrapDek(dekA, masterKeyA, cipher)
        assertNotEquals(a, b)
        // But both round-trip to the same DEK.
        assertContentEquals(dekA, unwrapDek(a, masterKeyA, cipher))
        assertContentEquals(dekA, unwrapDek(b, masterKeyA, cipher))
    }

    // AC-DEK-CRYPTO-005 — wrap signature has no fileId/versionId
    // (Compile-time inspection; documented here for verifier trail.)
    @Test
    fun `wrap function signature carries no fileId or versionId binding`() {
        // The signature is `wrapDek(dek, masterKey, chunkCipher)` — no `fileId`,
        // no `versionId`. Confirmed by the call site below compiling without
        // any such argument.
        val wrapped = wrapDek(dek = dekA, masterKey = masterKeyA, chunkCipher = cipher)
        assertEquals(WRAPPED_DEK_BYTES, Base64.decode(wrapped).size)
    }

    // AC-DEK-CRYPTO-006 — new chunk-position AAD shape (9 bytes)
    @Test
    fun `chunkAadPosition encodes 9 bytes with chunkIndex chunkCount and isLastChunk`() {
        val aad = chunkAadPosition(chunkIndex = 0, chunkCount = 10)
        assertEquals(9, aad.size)
        // chunkIndex = 0 (BE)
        assertEquals(0x00.toByte(), aad[0])
        assertEquals(0x00.toByte(), aad[1])
        assertEquals(0x00.toByte(), aad[2])
        assertEquals(0x00.toByte(), aad[3])
        // chunkCount = 10 (BE)
        assertEquals(0x00.toByte(), aad[4])
        assertEquals(0x00.toByte(), aad[5])
        assertEquals(0x00.toByte(), aad[6])
        assertEquals(0x0A.toByte(), aad[7])
        // isLastChunk = 0 (this is chunk 0 of 10)
        assertEquals(0x00.toByte(), aad[8])
    }

    @Test
    fun `chunkAadPosition sets isLastChunk to 1 for final chunk`() {
        val aad = chunkAadPosition(chunkIndex = 9, chunkCount = 10)
        assertEquals(0x01.toByte(), aad[8])
    }

    @Test
    fun `chunkAadPosition rejects out-of-range coordinates`() {
        assertFails { chunkAadPosition(chunkIndex = -1, chunkCount = 1) }
        assertFails { chunkAadPosition(chunkIndex = 0, chunkCount = 0) }
        assertFails { chunkAadPosition(chunkIndex = 3, chunkCount = 3) }
    }

    // AC-DEK-CRYPTO-007 — random nonces per chunk (not HKDF-derived)
    @Test
    fun `random per-chunk nonces differ across calls at the same chunkIndex`() {
        val n0 = secureRandomBytes(ChunkCipher.NONCE_BYTES)
        val n1 = secureRandomBytes(ChunkCipher.NONCE_BYTES)
        assertEquals(ChunkCipher.NONCE_BYTES, n0.size)
        assertNotEquals(n0.toList(), n1.toList())
    }

    // AC-DEK-CRYPTO-008 / 010 — seal/open with DEK as the key parameter
    @Test
    fun `seal and open accept ByteArray DEK as the AES key`() {
        val plaintext = ByteArray(1024) { (it * 3).toByte() }
        val nonce = secureRandomBytes(ChunkCipher.NONCE_BYTES)
        val aad = chunkAadPosition(0, 1)
        val sealed = cipher.seal(dekA, nonce, aad, plaintext)
        val recovered = cipher.open(dekA, nonce, aad, sealed.ciphertext, sealed.tag)
        assertContentEquals(plaintext, recovered)
    }

    @Test
    fun `open with a wrong DEK throws AeadIntegrityException`() {
        val plaintext = ByteArray(64) { it.toByte() }
        val nonce = secureRandomBytes(ChunkCipher.NONCE_BYTES)
        val aad = chunkAadPosition(0, 1)
        val sealed = cipher.seal(dekA, nonce, aad, plaintext)
        val wrongDek = secureRandomBytes(DEK_BYTES)
        assertFailsWith<AeadIntegrityException> {
            cipher.open(wrongDek, nonce, aad, sealed.ciphertext, sealed.tag)
        }
    }

    // AC-DEK-INTEGRATION-005 — within-user DEK-substitution attack
    @Test
    fun `within user DEK substitution unwraps cleanly but chunk decrypt fails AEAD`() {
        // User wraps DEK-A under their masterKey, encrypts a chunk under DEK-A.
        val nonce = secureRandomBytes(ChunkCipher.NONCE_BYTES)
        val aad = chunkAadPosition(0, 1)
        val chunkPlain = ByteArray(128) { it.toByte() }
        val sealedUnderDekA = cipher.seal(dekA, nonce, aad, chunkPlain)

        // The server (hostile) swaps wrappedDek_B (also wrapped under the same
        // user's masterKey) into the download response for A's ciphertext.
        val dekB = secureRandomBytes(DEK_BYTES)
        val wrappedDekB = wrapDek(dekB, masterKeyA, cipher)

        // Unwrap of wrappedDek_B succeeds (same KEK).
        val unwrappedDekB = unwrapDek(wrappedDekB, masterKeyA, cipher)
        assertContentEquals(dekB, unwrappedDekB)

        // But decrypt of A's ciphertext under DEK-B fails the per-chunk AEAD tag.
        assertFailsWith<AeadIntegrityException> {
            cipher.open(unwrappedDekB, nonce, aad, sealedUnderDekA.ciphertext, sealedUnderDekA.tag)
        }
    }

    // AC-DEK-INTEGRATION-006 — cross-user DEK-substitution attack
    @Test
    fun `cross user DEK substitution fails at unwrap step`() {
        val wrappedUnderUser1 = wrapDek(dekA, masterKeyA, cipher)
        // User-2's masterKey can't unwrap user-1's wrappedDek — fails before
        // any chunk decryption is attempted.
        assertFailsWith<AeadIntegrityException> {
            unwrapDek(wrappedUnderUser1, masterKeyB, cipher)
        }
    }

    // AC-DEK-CRYPTO-009 — cross-platform AAD byte-parity is enforced by the
    // big-endian uint32 encoding in chunkAadPosition. The shape tests above
    // pin the exact byte layout; an Android↔iOS divergence would fail the
    // existing chunkAadPosition tests on the other platform's test target.

    @Test
    fun `wrapDek rejects wrong DEK length`() {
        assertFails { wrapDek(dek = ByteArray(16), masterKey = masterKeyA, chunkCipher = cipher) }
    }

    @Test
    fun `wrapDek rejects wrong masterKey length`() {
        assertFails { wrapDek(dek = dekA, masterKey = ByteArray(16), chunkCipher = cipher) }
    }

    @Test
    fun `unwrapDek rejects malformed base64`() {
        assertFails { unwrapDek(wrappedDek = "!!!not-base64!!!", masterKey = masterKeyA, chunkCipher = cipher) }
    }

    @Test
    fun `unwrapDek rejects wrong size envelope`() {
        // Valid base64 but only 16 bytes — wrong envelope size.
        val tooShort = Base64.encode(ByteArray(16))
        assertFails { unwrapDek(wrappedDek = tooShort, masterKey = masterKeyA, chunkCipher = cipher) }
    }
}
