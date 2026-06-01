package com.plcoding.foldio.core.domain.crypto

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/**
 * Covers AC-R5-1-001..010 (nonce derivation + AES-GCM seal/open) using the
 * platform's production [ChunkCipher]. On Android JVM (commonTest target)
 * this is `AndroidChunkCipher` (JCE + BouncyCastle HKDF).
 *
 * Test vectors are deterministic but chosen by us — there is no published
 * NIST KAT for "HKDF-SHA-256 nonce with our 36-byte info layout". The shape
 * tests verify the byte encoding rules from ZK-guide §10; the round-trip
 * tests verify AEAD properties.
 */
class ChunkCipherTest {

    // 32-byte master key — fixed pattern so the test is deterministic.
    private val masterKeyBytes: ByteArray = ByteArray(32) { it.toByte() }
    private val masterKey: MasterKey = MasterKey(masterKeyBytes)

    // Two fixed UUIDs (16 bytes each).
    private val fileIdA: ByteArray = ByteArray(16) { (it + 1).toByte() }
    private val fileIdB: ByteArray = ByteArray(16) { (it + 100).toByte() }
    private val versionIdA: ByteArray = ByteArray(16) { (0x80 or it).toByte() }
    private val versionIdB: ByteArray = ByteArray(16) { (0xC0 or it).toByte() }

    private val cipher: ChunkCipher = defaultChunkCipher()

    // ----- chunkNonceInfo layout (AC-R5-1-002) -----

    @Test
    fun `chunkNonceInfo encodes file_id then version_id then big-endian chunk_index`() {
        val info = chunkNonceInfo(fileIdA, versionIdA, chunkIndex = 0x01020304)
        assertEquals(36, info.size)
        // bytes 0..15 = fileIdA
        assertContentEquals(fileIdA, info.copyOfRange(0, 16))
        // bytes 16..31 = versionIdA
        assertContentEquals(versionIdA, info.copyOfRange(16, 32))
        // bytes 32..35 = chunkIndex 0x01020304 big-endian
        assertEquals(0x01.toByte(), info[32])
        assertEquals(0x02.toByte(), info[33])
        assertEquals(0x03.toByte(), info[34])
        assertEquals(0x04.toByte(), info[35])
    }

    @Test
    fun `chunkNonceInfo rejects non-16-byte uuids`() {
        assertFails { chunkNonceInfo(ByteArray(15), versionIdA, 0) }
        assertFails { chunkNonceInfo(fileIdA, ByteArray(17), 0) }
    }

    @Test
    fun `chunkNonceInfo rejects negative chunk index`() {
        assertFails { chunkNonceInfo(fileIdA, versionIdA, -1) }
    }

    // ----- chunkAad layout -----

    @Test
    fun `chunkAad encodes 41-byte position label`() {
        val aad = chunkAad(fileIdA, versionIdA, chunkIndex = 0, chunkCount = 3)
        assertEquals(41, aad.size)
        assertContentEquals(fileIdA, aad.copyOfRange(0, 16))
        assertContentEquals(versionIdA, aad.copyOfRange(16, 32))
        // chunkIndex = 0 (big-endian)
        assertEquals(0x00.toByte(), aad[32])
        assertEquals(0x00.toByte(), aad[33])
        assertEquals(0x00.toByte(), aad[34])
        assertEquals(0x00.toByte(), aad[35])
        // chunkCount = 3 (big-endian)
        assertEquals(0x00.toByte(), aad[36])
        assertEquals(0x00.toByte(), aad[37])
        assertEquals(0x00.toByte(), aad[38])
        assertEquals(0x03.toByte(), aad[39])
        // isLastChunk = 0 (this is chunk 0 of 3)
        assertEquals(0x00.toByte(), aad[40])
    }

    @Test
    fun `chunkAad sets isLastChunk byte to 1 for final chunk`() {
        val aad = chunkAad(fileIdA, versionIdA, chunkIndex = 2, chunkCount = 3)
        assertEquals(0x01.toByte(), aad[40])
    }

    @Test
    fun `chunkAad rejects chunkIndex out of range`() {
        assertFails { chunkAad(fileIdA, versionIdA, chunkIndex = 3, chunkCount = 3) }
    }

    // ----- deriveNonce (AC-R5-1-001, AC-R5-1-003, AC-R5-1-004) -----

    @Test
    fun `deriveNonce returns 12 bytes`() {
        val nonce = cipher.deriveNonce(masterKey, fileIdA, versionIdA, 0)
        assertEquals(ChunkCipher.NONCE_BYTES, nonce.size)
    }

    @Test
    fun `deriveNonce is deterministic for identical inputs`() {
        val a = cipher.deriveNonce(masterKey, fileIdA, versionIdA, 5)
        val b = cipher.deriveNonce(masterKey, fileIdA, versionIdA, 5)
        assertContentEquals(a, b)
    }

    @Test
    fun `deriveNonce changes when chunkIndex changes`() {
        val n0 = cipher.deriveNonce(masterKey, fileIdA, versionIdA, 0)
        val n1 = cipher.deriveNonce(masterKey, fileIdA, versionIdA, 1)
        assertNotEquals(n0.toList(), n1.toList())
    }

    @Test
    fun `deriveNonce changes when versionId changes`() {
        val a = cipher.deriveNonce(masterKey, fileIdA, versionIdA, 0)
        val b = cipher.deriveNonce(masterKey, fileIdA, versionIdB, 0)
        assertNotEquals(a.toList(), b.toList())
    }

    @Test
    fun `deriveNonce changes when fileId changes`() {
        val a = cipher.deriveNonce(masterKey, fileIdA, versionIdA, 0)
        val b = cipher.deriveNonce(masterKey, fileIdB, versionIdA, 0)
        assertNotEquals(a.toList(), b.toList())
    }

    @Test
    fun `deriveNonce changes when masterKey changes`() {
        val otherKey = MasterKey(ByteArray(32) { (0xFF - it).toByte() })
        val a = cipher.deriveNonce(masterKey, fileIdA, versionIdA, 0)
        val b = cipher.deriveNonce(otherKey, fileIdA, versionIdA, 0)
        assertNotEquals(a.toList(), b.toList())
    }

    /**
     * Phase 6 code-review NOTE-003: pin one row of the HKDF output against an
     * externally-computed reference vector so a future swap of the HKDF
     * implementation (Android JCE/BouncyCastle ↔ iOS manual HMAC-SHA-256)
     * cannot diverge silently. The structural tests above only verify the
     * `info` byte layout; this test verifies the actual `T(1)[0..12]` output
     * of RFC 5869 HKDF-SHA-256.
     *
     * Inputs:
     *   ikm  (masterKey)  = 32 × 0x00
     *   salt (HKDF salt)  = empty → expanded to 32 × 0x00 per RFC 5869 §2.2
     *   info              = fileId(16 × 0x00) ‖ versionId(16 × 0x00) ‖ chunkIndex(4 × 0x00) = 36 × 0x00
     *   L                 = 12 (ChunkCipher.NONCE_BYTES)
     *
     * Reference (computed with Python `hmac.new(...).digest()`):
     *
     *   PRK = HMAC-SHA-256(key = zeroes_32, msg = zeroes_32)
     *       = 33ad0a1c607ec03b09e6cd9893680ce210adf300aa1f2660e1b22e10f170f92a
     *   T(1) = HMAC-SHA-256(key = PRK, msg = zeroes_36 ‖ 0x01)
     *        = 1d6c1496f55399556d3a407f0aaefb59e2a7508cb36f0523904caa5db62c6682
     *   nonce = T(1)[0..12]
     *         = 1d6c1496f55399556d3a407f
     */
    @Test
    fun `deriveNonce matches external RFC 5869 HKDF-SHA-256 vector for all-zero inputs`() {
        val zeroKey = MasterKey(ByteArray(32))
        val zeroFileId = ByteArray(16)
        val zeroVersionId = ByteArray(16)
        val nonce = cipher.deriveNonce(zeroKey, zeroFileId, zeroVersionId, chunkIndex = 0)
        val expected = byteArrayOf(
            0x1d.toByte(), 0x6c.toByte(), 0x14.toByte(), 0x96.toByte(),
            0xf5.toByte(), 0x53.toByte(), 0x99.toByte(), 0x55.toByte(),
            0x6d.toByte(), 0x3a.toByte(), 0x40.toByte(), 0x7f.toByte(),
        )
        assertContentEquals(expected, nonce)
    }

    // ----- seal/open round trip (AC-R5-1-006, 007, 008) -----

    @Test
    fun `seal produces plaintext-length ciphertext plus 16-byte tag`() {
        val plaintext = ByteArray(1024) { (it % 256).toByte() }
        val nonce = cipher.deriveNonce(masterKey, fileIdA, versionIdA, 0)
        val aad = chunkAad(fileIdA, versionIdA, 0, 1)
        val sealed = cipher.seal(masterKeyBytes, nonce, aad, plaintext)
        assertEquals(plaintext.size, sealed.ciphertext.size)
        assertEquals(ChunkCipher.TAG_BYTES, sealed.tag.size)
    }

    @Test
    fun `SealedChunk toWireBytes returns nonce-ct-tag concatenation of size plaintext+28`() {
        val plaintext = ByteArray(5000) { (it % 256).toByte() }
        val nonce = cipher.deriveNonce(masterKey, fileIdA, versionIdA, 0)
        val aad = chunkAad(fileIdA, versionIdA, 0, 1)
        val sealed = cipher.seal(masterKeyBytes, nonce, aad, plaintext)
        // SealedChunk now carries the nonce — no need to thread it separately.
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
        val nonce = cipher.deriveNonce(masterKey, fileIdA, versionIdA, 0)
        val aad = chunkAad(fileIdA, versionIdA, 0, 1)
        val sealed = cipher.seal(masterKeyBytes, nonce, aad, plaintext)
        val recovered = cipher.open(masterKeyBytes, nonce, aad, sealed.ciphertext, sealed.tag)
        assertContentEquals(plaintext, recovered)
    }

    // ----- AEAD integrity (AC-R5-1-009, 010) -----

    @Test
    fun `open throws AeadIntegrityException on tampered tag`() {
        val plaintext = ByteArray(64) { it.toByte() }
        val nonce = cipher.deriveNonce(masterKey, fileIdA, versionIdA, 0)
        val aad = chunkAad(fileIdA, versionIdA, 0, 1)
        val sealed = cipher.seal(masterKeyBytes, nonce, aad, plaintext)
        val tampered = sealed.tag.copyOf().also { it[0] = (it[0].toInt() xor 0x01).toByte() }
        assertFailsWith<AeadIntegrityException> {
            cipher.open(masterKeyBytes, nonce, aad, sealed.ciphertext, tampered)
        }
    }

    @Test
    fun `open throws AeadIntegrityException on tampered ciphertext`() {
        val plaintext = ByteArray(64) { it.toByte() }
        val nonce = cipher.deriveNonce(masterKey, fileIdA, versionIdA, 0)
        val aad = chunkAad(fileIdA, versionIdA, 0, 1)
        val sealed = cipher.seal(masterKeyBytes, nonce, aad, plaintext)
        val tampered = sealed.ciphertext.copyOf().also { it[10] = (it[10].toInt() xor 0xFF).toByte() }
        assertFailsWith<AeadIntegrityException> {
            cipher.open(masterKeyBytes, nonce, aad, tampered, sealed.tag)
        }
    }

    @Test
    fun `open throws AeadIntegrityException on wrong key`() {
        val plaintext = ByteArray(64) { it.toByte() }
        val nonce = cipher.deriveNonce(masterKey, fileIdA, versionIdA, 0)
        val aad = chunkAad(fileIdA, versionIdA, 0, 1)
        val sealed = cipher.seal(masterKeyBytes, nonce, aad, plaintext)
        val wrongKey = ByteArray(32) { (0xAA xor it).toByte() }
        assertFailsWith<AeadIntegrityException> {
            cipher.open(wrongKey, nonce, aad, sealed.ciphertext, sealed.tag)
        }
    }

    @Test
    fun `open throws AeadIntegrityException on tampered aad`() {
        val plaintext = ByteArray(64) { it.toByte() }
        val nonce = cipher.deriveNonce(masterKey, fileIdA, versionIdA, 0)
        val aad = chunkAad(fileIdA, versionIdA, 0, 2)
        val sealed = cipher.seal(masterKeyBytes, nonce, aad, plaintext)
        // Pretend the chunk was supposed to be index 1 of 2 (last chunk).
        val wrongAad = chunkAad(fileIdA, versionIdA, 1, 2)
        assertFailsWith<AeadIntegrityException> {
            cipher.open(masterKeyBytes, nonce, wrongAad, sealed.ciphertext, sealed.tag)
        }
    }

    // ----- Deterministic resume (AC-R5-1-011, 012) -----

    @Test
    fun `seal with same inputs produces bit-identical ciphertext on retry`() {
        val plaintext = ByteArray(5000) { (it % 256).toByte() }
        val nonce = cipher.deriveNonce(masterKey, fileIdA, versionIdA, 0)
        val aad = chunkAad(fileIdA, versionIdA, 0, 1)
        val a = cipher.seal(masterKeyBytes, nonce, aad, plaintext)
        val b = cipher.seal(masterKeyBytes, nonce, aad, plaintext)
        assertContentEquals(a.ciphertext, b.ciphertext)
        assertContentEquals(a.tag, b.tag)
    }

    @Test
    fun `consecutive chunk indices produce distinct nonces`() {
        val n0 = cipher.deriveNonce(masterKey, fileIdA, versionIdA, 0)
        val n1 = cipher.deriveNonce(masterKey, fileIdA, versionIdA, 1)
        val n2 = cipher.deriveNonce(masterKey, fileIdA, versionIdA, 2)
        assertTrue(!n0.contentEquals(n1))
        assertTrue(!n1.contentEquals(n2))
        assertTrue(!n0.contentEquals(n2))
    }
}
