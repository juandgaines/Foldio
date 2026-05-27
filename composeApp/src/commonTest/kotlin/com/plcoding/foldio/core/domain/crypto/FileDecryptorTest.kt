package com.plcoding.foldio.core.domain.crypto

import com.plcoding.foldio.core.test.TestDispatcherProvider
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/**
 * Round-trip + tamper coverage for [DefaultFileDecryptor] (R5.4 / ADR-019).
 *
 * Builds the on-wire envelope exactly as `UploadRepositoryImpl.encryptAllChunks`
 * does — fixed [ChunkCipher.CHUNK_SIZE_BYTES] plaintext chunks, each sealed to
 * `nonce ‖ ciphertext ‖ tag` and concatenated in chunk-index order — then
 * decrypts it back and asserts byte-for-byte equality. The decryptor splits on
 * the same boundary it must mirror, so a drift in the chunk-size constant or
 * the wire layout fails these tests.
 *
 * Uses the platform [ChunkCipher] (`AndroidChunkCipher` on the JVM commonTest
 * target) so the seal side and the open side share one real implementation.
 */
class FileDecryptorTest {

    private val cipher: ChunkCipher = defaultChunkCipher()
    private val masterKeyBytes = ByteArray(32) { (it + 3).toByte() }
    private val vault = InMemoryMasterKeyVault().apply { set(MasterKey(masterKeyBytes)) }
    private val dispatchers = TestDispatcherProvider()

    private val decryptor = DefaultFileDecryptor(cipher, vault, dispatchers)

    // Canonical UUID strings (their uuidToBytes form is what the cipher sees).
    private val fileId = "11111111-2222-3333-4444-555555555555"
    private val versionId = "aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee"

    /**
     * Mirrors the uploader: seals `plaintext` in [ChunkCipher.CHUNK_SIZE_BYTES]
     * chunks and concatenates the wire envelopes.
     */
    private fun seal(plaintext: ByteArray): ByteArray {
        val fileIdBytes = uuid16(fileId)
        val versionIdBytes = uuid16(versionId)
        val chunkSize = ChunkCipher.CHUNK_SIZE_BYTES
        val size = plaintext.size
        val chunkCount = if (size == 0) 0 else (size + chunkSize - 1) / chunkSize
        val out = ArrayList<Byte>()
        for (index in 0 until chunkCount) {
            val offset = index * chunkSize
            val len = minOf(chunkSize, size - offset)
            val chunk = plaintext.copyOfRange(offset, offset + len)
            val nonce = cipher.deriveNonce(MasterKey(masterKeyBytes), fileIdBytes, versionIdBytes, index)
            val aad = chunkAad(fileIdBytes, versionIdBytes, index, chunkCount)
            val sealed = cipher.seal(MasterKey(masterKeyBytes), nonce, aad, chunk)
            out.addAll(sealed.toWireBytes().toList())
        }
        return out.toByteArray()
    }

    @Test
    fun `round trip single partial chunk`() = runTest {
        val plaintext = ByteArray(4096) { (it * 31 % 256).toByte() }
        val envelope = seal(plaintext)
        val recovered = decryptor.decrypt(fileId, versionId, envelope)
        assertContentEquals(plaintext, recovered)
    }

    @Test
    fun `round trip exact multiple of chunk size`() = runTest {
        // Two full chunks, no remainder.
        val plaintext = ByteArray(2 * ChunkCipher.CHUNK_SIZE_BYTES) { (it % 251).toByte() }
        val envelope = seal(plaintext)
        val recovered = decryptor.decrypt(fileId, versionId, envelope)
        assertContentEquals(plaintext, recovered)
    }

    @Test
    fun `round trip multi chunk with partial last chunk`() = runTest {
        // One full chunk + a partial last chunk.
        val plaintext = ByteArray(ChunkCipher.CHUNK_SIZE_BYTES + 1234) { (it * 7 % 256).toByte() }
        val envelope = seal(plaintext)
        val recovered = decryptor.decrypt(fileId, versionId, envelope)
        assertContentEquals(plaintext, recovered)
    }

    @Test
    fun `round trip empty file`() = runTest {
        val recovered = decryptor.decrypt(fileId, versionId, ByteArray(0))
        assertEquals(0, recovered.size)
    }

    @Test
    fun `tamper in ciphertext fails AEAD with no partial plaintext`() = runTest {
        val plaintext = ByteArray(8192) { it.toByte() }
        val envelope = seal(plaintext)
        // Flip a byte inside the first chunk's ciphertext region (past the nonce).
        envelope[ChunkCipher.NONCE_BYTES + 5] =
            (envelope[ChunkCipher.NONCE_BYTES + 5].toInt() xor 0xFF).toByte()
        val e = assertFailsWith<DecryptionException> {
            decryptor.decrypt(fileId, versionId, envelope)
        }
        assertEquals(DecryptionException.Reason.INTEGRITY, e.reason)
    }

    @Test
    fun `truncated envelope fails integrity`() = runTest {
        // The plaintext size is now derived from the envelope, so a truncated
        // envelope is decoded as a (slightly smaller) valid-looking blob whose
        // final chunk's GCM tag no longer validates → INTEGRITY (the missing
        // tail corrupts the last chunk), rather than the old up-front size check.
        val plaintext = ByteArray(4096) { it.toByte() }
        val envelope = seal(plaintext)
        val truncated = envelope.copyOfRange(0, envelope.size - 1)
        val e = assertFailsWith<DecryptionException> {
            decryptor.decrypt(fileId, versionId, truncated)
        }
        assertEquals(DecryptionException.Reason.INTEGRITY, e.reason)
    }

    @Test
    fun `locked vault fails before any fetch`() = runTest {
        val lockedVault = InMemoryMasterKeyVault()
        val lockedDecryptor = DefaultFileDecryptor(cipher, lockedVault, dispatchers)
        val e = assertFailsWith<DecryptionException> {
            lockedDecryptor.decrypt(fileId, versionId, ByteArray(38))
        }
        assertEquals(DecryptionException.Reason.VAULT_LOCKED, e.reason)
    }

    /** Local copy of the UUID→16-byte parse the decryptor uses internally. */
    private fun uuid16(uuid: String): ByteArray {
        val s = uuid.lowercase().replace("-", "")
        val out = ByteArray(16)
        for (i in 0 until 16) {
            out[i] = ((hex(s[i * 2]) shl 4) or hex(s[i * 2 + 1])).toByte()
        }
        return out
    }

    private fun hex(c: Char): Int = when (c) {
        in '0'..'9' -> c - '0'
        in 'a'..'f' -> c - 'a' + 10
        else -> error("bad hex")
    }
}
