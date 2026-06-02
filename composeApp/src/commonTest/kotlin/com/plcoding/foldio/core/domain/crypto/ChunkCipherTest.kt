package com.plcoding.foldio.core.domain.crypto

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFailsWith

/**
 * Post-ADR-023 [ChunkCipher] coverage: position-only AAD shape, seal/open
 * round-trip under random per-chunk nonces, and AEAD tag-integrity properties.
 *
 * Wrap/unwrap and within/cross-user DEK substitution are covered by
 * `DekEnvelopeTest`; end-to-end envelope decrypt by `FileDecryptorTest`;
 * server-byte-copy correctness by `ServerByteCopySimulationTest`.
 */
class ChunkCipherTest {

    // Fixed test DEK (32 bytes) — deterministic so the round-trip tests are
    // reproducible regardless of CSPRNG state.
    private val dek: ByteArray = ByteArray(32) { (it + 1).toByte() }

    private val cipher: ChunkCipher = defaultChunkCipher()

    // ----- chunkAadPosition layout (AC-DEK-CRYPTO-006) -----

    @Test
    fun `chunkAadPosition encodes 9-byte position label`() {
        val aad = chunkAadPosition(chunkIndex = 0, chunkCount = 3)
        assertEquals(ChunkCipher.AAD_POSITION_BYTES, aad.size)
        // chunkIndex = 0 (big-endian)
        assertEquals(0x00.toByte(), aad[0])
        assertEquals(0x00.toByte(), aad[1])
        assertEquals(0x00.toByte(), aad[2])
        assertEquals(0x00.toByte(), aad[3])
        // chunkCount = 3 (big-endian)
        assertEquals(0x00.toByte(), aad[4])
        assertEquals(0x00.toByte(), aad[5])
        assertEquals(0x00.toByte(), aad[6])
        assertEquals(0x03.toByte(), aad[7])
        // isLastChunk = 0 (this is chunk 0 of 3)
        assertEquals(0x00.toByte(), aad[8])
    }

    @Test
    fun `chunkAadPosition encodes large indices in big-endian`() {
        val aad = chunkAadPosition(chunkIndex = 0x01020304, chunkCount = 0x05060708)
        assertEquals(0x01.toByte(), aad[0])
        assertEquals(0x02.toByte(), aad[1])
        assertEquals(0x03.toByte(), aad[2])
        assertEquals(0x04.toByte(), aad[3])
        assertEquals(0x05.toByte(), aad[4])
        assertEquals(0x06.toByte(), aad[5])
        assertEquals(0x07.toByte(), aad[6])
        assertEquals(0x08.toByte(), aad[7])
    }

    @Test
    fun `chunkAadPosition sets isLastChunk byte to 1 for final chunk`() {
        val aad = chunkAadPosition(chunkIndex = 2, chunkCount = 3)
        assertEquals(0x01.toByte(), aad[8])
    }

    @Test
    fun `chunkAadPosition sets isLastChunk to 1 for a single chunk`() {
        val aad = chunkAadPosition(chunkIndex = 0, chunkCount = 1)
        assertEquals(0x01.toByte(), aad[8])
    }

    @Test
    fun `chunkAadPosition rejects chunkIndex out of range`() {
        assertFails { chunkAadPosition(chunkIndex = 3, chunkCount = 3) }
        assertFails { chunkAadPosition(chunkIndex = -1, chunkCount = 3) }
        assertFails { chunkAadPosition(chunkIndex = 0, chunkCount = 0) }
    }

    // ----- seal/open round trip (AC-DEK-CRYPTO-008) -----

    @Test
    fun `seal produces plaintext-length ciphertext plus 16-byte tag`() {
        val plaintext = ByteArray(1024) { (it % 256).toByte() }
        val nonce = secureRandomBytes(ChunkCipher.NONCE_BYTES)
        val aad = chunkAadPosition(chunkIndex = 0, chunkCount = 1)
        val sealed = cipher.seal(dek, nonce, aad, plaintext)
        assertEquals(plaintext.size, sealed.ciphertext.size)
        assertEquals(ChunkCipher.TAG_BYTES, sealed.tag.size)
    }

    @Test
    fun `SealedChunk toWireBytes returns nonce-ct-tag concatenation of size plaintext+28`() {
        val plaintext = ByteArray(5000) { (it % 256).toByte() }
        val nonce = secureRandomBytes(ChunkCipher.NONCE_BYTES)
        val aad = chunkAadPosition(chunkIndex = 0, chunkCount = 1)
        val sealed = cipher.seal(dek, nonce, aad, plaintext)
        assertContentEquals(nonce, sealed.nonce)
        val wire = sealed.toWireBytes()
        assertEquals(plaintext.size + ChunkCipher.OVERHEAD_BYTES, wire.size)
        assertContentEquals(nonce, wire.copyOfRange(0, ChunkCipher.NONCE_BYTES))
        assertContentEquals(
            sealed.ciphertext,
            wire.copyOfRange(ChunkCipher.NONCE_BYTES, ChunkCipher.NONCE_BYTES + sealed.ciphertext.size),
        )
        assertContentEquals(
            sealed.tag,
            wire.copyOfRange(wire.size - ChunkCipher.TAG_BYTES, wire.size),
        )
    }

    @Test
    fun `open returns original plaintext for round-tripped chunk`() {
        val plaintext = ByteArray(2048) { (it * 7).toByte() }
        val nonce = secureRandomBytes(ChunkCipher.NONCE_BYTES)
        val aad = chunkAadPosition(chunkIndex = 0, chunkCount = 1)
        val sealed = cipher.seal(dek, nonce, aad, plaintext)
        val recovered = cipher.open(dek, nonce, aad, sealed.ciphertext, sealed.tag)
        assertContentEquals(plaintext, recovered)
    }

    // ----- AEAD integrity (AC-DEK-CRYPTO-010) -----

    @Test
    fun `open throws AeadIntegrityException on tampered tag`() {
        val plaintext = ByteArray(64) { it.toByte() }
        val nonce = secureRandomBytes(ChunkCipher.NONCE_BYTES)
        val aad = chunkAadPosition(chunkIndex = 0, chunkCount = 1)
        val sealed = cipher.seal(dek, nonce, aad, plaintext)
        val tampered = sealed.tag.copyOf().also { it[0] = (it[0].toInt() xor 0x01).toByte() }
        assertFailsWith<AeadIntegrityException> {
            cipher.open(dek, nonce, aad, sealed.ciphertext, tampered)
        }
    }

    @Test
    fun `open throws AeadIntegrityException on tampered ciphertext`() {
        val plaintext = ByteArray(64) { it.toByte() }
        val nonce = secureRandomBytes(ChunkCipher.NONCE_BYTES)
        val aad = chunkAadPosition(chunkIndex = 0, chunkCount = 1)
        val sealed = cipher.seal(dek, nonce, aad, plaintext)
        val tampered = sealed.ciphertext.copyOf().also { it[10] = (it[10].toInt() xor 0xFF).toByte() }
        assertFailsWith<AeadIntegrityException> {
            cipher.open(dek, nonce, aad, tampered, sealed.tag)
        }
    }

    @Test
    fun `open throws AeadIntegrityException on wrong DEK`() {
        val plaintext = ByteArray(64) { it.toByte() }
        val nonce = secureRandomBytes(ChunkCipher.NONCE_BYTES)
        val aad = chunkAadPosition(chunkIndex = 0, chunkCount = 1)
        val sealed = cipher.seal(dek, nonce, aad, plaintext)
        val wrongDek = ByteArray(32) { (0xAA xor it).toByte() }
        assertFailsWith<AeadIntegrityException> {
            cipher.open(wrongDek, nonce, aad, sealed.ciphertext, sealed.tag)
        }
    }

    @Test
    fun `open throws AeadIntegrityException on tampered position AAD`() {
        val plaintext = ByteArray(64) { it.toByte() }
        val nonce = secureRandomBytes(ChunkCipher.NONCE_BYTES)
        val aad = chunkAadPosition(chunkIndex = 0, chunkCount = 2)
        val sealed = cipher.seal(dek, nonce, aad, plaintext)
        // Pretend the chunk was supposed to be index 1 of 2 (last chunk).
        val wrongAad = chunkAadPosition(chunkIndex = 1, chunkCount = 2)
        assertFailsWith<AeadIntegrityException> {
            cipher.open(dek, nonce, wrongAad, sealed.ciphertext, sealed.tag)
        }
    }

    // ----- Resume identity (the temp blob is the canonical record) -----

    @Test
    fun `seal with same DEK and nonce and AAD and plaintext is deterministic`() {
        // The DEK + nonce + AAD + plaintext fully determine the AES-GCM
        // output. Resume relies on this: the persisted ciphertext is re-PUT
        // verbatim, never re-encrypted with a fresh nonce.
        val plaintext = ByteArray(5000) { (it % 256).toByte() }
        val nonce = secureRandomBytes(ChunkCipher.NONCE_BYTES)
        val aad = chunkAadPosition(chunkIndex = 0, chunkCount = 1)
        val a = cipher.seal(dek, nonce, aad, plaintext)
        val b = cipher.seal(dek, nonce, aad, plaintext)
        assertContentEquals(a.ciphertext, b.ciphertext)
        assertContentEquals(a.tag, b.tag)
    }
}
