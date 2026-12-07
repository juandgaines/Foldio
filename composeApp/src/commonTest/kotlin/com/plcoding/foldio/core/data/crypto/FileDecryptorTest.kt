package com.plcoding.foldio.core.data.crypto

import com.plcoding.foldio.core.domain.crypto.AeadIntegrityException
import com.plcoding.foldio.core.domain.crypto.ChunkCipher
import com.plcoding.foldio.core.domain.crypto.DEK_BYTES
import com.plcoding.foldio.core.domain.crypto.DecryptionException
import com.plcoding.foldio.core.domain.crypto.InMemoryMasterKeyVault
import com.plcoding.foldio.core.domain.crypto.MasterKey
import com.plcoding.foldio.core.domain.crypto.MasterKeyVault
import com.plcoding.foldio.core.domain.crypto.chunkAadPosition
import com.plcoding.foldio.core.domain.crypto.defaultChunkCipher
import com.plcoding.foldio.core.domain.crypto.generateDek
import com.plcoding.foldio.core.domain.crypto.secureRandomBytes
import com.plcoding.foldio.core.domain.crypto.wrapDek
import com.plcoding.foldio.core.test.TestDispatcherProvider
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/**
 * Round-trip + tamper coverage for [DefaultFileDecryptor] under the per-version
 * DEK envelope model (ADR-023).
 *
 * Builds the on-wire envelope exactly as `UploadRepositoryImpl.encryptAllChunks`
 * does post-migration:
 *  - A fresh random 32-byte DEK is wrapped under the masterKey → `wrappedDek`.
 *  - Each chunk is sealed under the **DEK** with a **random** per-chunk nonce
 *    and a 9-byte **position-only** AAD `(chunkIndex, chunkCount, isLastChunk)`.
 *  - Wire format: `nonce ‖ ciphertext ‖ tag` per chunk, concatenated.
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

    // Canonical UUID strings — retained on the API for diagnostic logging only
    // (post-ADR-023 they no longer participate in nonce or AAD derivation).
    private val fileId = "11111111-2222-3333-4444-555555555555"
    private val versionId = "aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee"

    /** Fixed test DEK so the wrap output is reproducible across tests. */
    private val dek = ByteArray(32) { (it * 11 + 7).toByte() }
    private val wrappedDek: String = wrapDek(dek = dek, masterKey = masterKeyBytes, chunkCipher = cipher)

    /**
     * Mirrors the post-ADR-023 uploader: seals [plaintext] under the [dek] with
     * a random nonce per chunk and the 9-byte position-only AAD, then
     * concatenates the wire envelopes.
     */
    private fun seal(plaintext: ByteArray): ByteArray {
        val chunkSize = ChunkCipher.CHUNK_SIZE_BYTES
        val size = plaintext.size
        val chunkCount = if (size == 0) 0 else (size + chunkSize - 1) / chunkSize
        val out = ArrayList<Byte>()
        for (index in 0 until chunkCount) {
            val offset = index * chunkSize
            val len = minOf(chunkSize, size - offset)
            val chunk = plaintext.copyOfRange(offset, offset + len)
            val nonce = secureRandomBytes(ChunkCipher.NONCE_BYTES)
            val aad = chunkAadPosition(index, chunkCount)
            val sealed = cipher.seal(dek, nonce, aad, chunk)
            out.addAll(sealed.toWireBytes().toList())
        }
        return out.toByteArray()
    }

    @Test
    fun `round trip single partial chunk`() = runTest {
        val plaintext = ByteArray(4096) { (it * 31 % 256).toByte() }
        val envelope = seal(plaintext)
        val recovered = decryptor.decrypt(fileId, versionId, wrappedDek, envelope)
        assertContentEquals(plaintext, recovered)
    }

    @Test
    fun `round trip exact multiple of chunk size`() = runTest {
        // Two full chunks, no remainder.
        val plaintext = ByteArray(2 * ChunkCipher.CHUNK_SIZE_BYTES) { (it % 251).toByte() }
        val envelope = seal(plaintext)
        val recovered = decryptor.decrypt(fileId, versionId, wrappedDek, envelope)
        assertContentEquals(plaintext, recovered)
    }

    @Test
    fun `round trip multi chunk with partial last chunk`() = runTest {
        // One full chunk + a partial last chunk.
        val plaintext = ByteArray(ChunkCipher.CHUNK_SIZE_BYTES + 1234) { (it * 7 % 256).toByte() }
        val envelope = seal(plaintext)
        val recovered = decryptor.decrypt(fileId, versionId, wrappedDek, envelope)
        assertContentEquals(plaintext, recovered)
    }

    @Test
    fun `round trip empty file`() = runTest {
        val recovered = decryptor.decrypt(fileId, versionId, wrappedDek, ByteArray(0))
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
            decryptor.decrypt(fileId, versionId, wrappedDek, envelope)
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
            decryptor.decrypt(fileId, versionId, wrappedDek, truncated)
        }
        assertEquals(DecryptionException.Reason.INTEGRITY, e.reason)
    }

    @Test
    fun `locked vault fails before any fetch`() = runTest {
        val lockedVault = InMemoryMasterKeyVault()
        val lockedDecryptor = DefaultFileDecryptor(cipher, lockedVault, dispatchers)
        val e = assertFailsWith<DecryptionException> {
            lockedDecryptor.decrypt(fileId, versionId, wrappedDek, ByteArray(38))
        }
        assertEquals(DecryptionException.Reason.VAULT_LOCKED, e.reason)
    }

    @Test
    fun `keyed overload decrypts using the supplied key even when the vault is empty`() = runTest {
        // ADR-011 Worker path: the in-memory vault is empty (process death) but
        // the Worker supplies the key it unwrapped from the secure-storage slot.
        // Same envelope round-trips through the keyed overload.
        val lockedVault = InMemoryMasterKeyVault()
        val workerDecryptor = DefaultFileDecryptor(cipher, lockedVault, dispatchers)
        val plaintext = ByteArray(4096) { (it * 13 % 256).toByte() }
        val envelope = seal(plaintext)

        val recovered = workerDecryptor.decrypt(
            fileId, versionId, wrappedDek, envelope, MasterKey(masterKeyBytes),
        )
        assertContentEquals(plaintext, recovered)
    }

    @Test
    fun `keyed overload never reports VAULT_LOCKED — a wrong key is INTEGRITY`() = runTest {
        // The keyed path takes the key as given (never reads the vault), so a
        // wrong key fails the wrappedDek unwrap AEAD tag → INTEGRITY, NOT the
        // VAULT_LOCKED reason the no-key path raises on a missing key.
        val lockedVault = InMemoryMasterKeyVault()
        val workerDecryptor = DefaultFileDecryptor(cipher, lockedVault, dispatchers)
        val plaintext = ByteArray(4096) { it.toByte() }
        val envelope = seal(plaintext)
        val wrongKey = ByteArray(32) { (it + 99).toByte() }

        val e = assertFailsWith<DecryptionException> {
            workerDecryptor.decrypt(fileId, versionId, wrappedDek, envelope, MasterKey(wrongKey))
        }
        assertEquals(DecryptionException.Reason.INTEGRITY, e.reason)
    }

    @Test
    fun `vault overload and keyed overload produce identical plaintext`() = runTest {
        // The no-key overload reads the vault then delegates to the keyed core,
        // so both paths must yield the same bytes for the same envelope+key.
        val plaintext = ByteArray(ChunkCipher.CHUNK_SIZE_BYTES + 777) { (it * 5 % 256).toByte() }
        val envelope = seal(plaintext)

        val viaVault = decryptor.decrypt(fileId, versionId, wrappedDek, envelope)
        val viaKey = decryptor.decrypt(
            fileId, versionId, wrappedDek, envelope, MasterKey(masterKeyBytes),
        )
        assertContentEquals(viaVault, viaKey)
        assertContentEquals(plaintext, viaKey)
    }

    /**
     * Drives [DefaultFileDecryptor.decryptStream] over an in-memory [envelope],
     * accumulating the plaintext the decryptor writes. [readFully] serves the
     * envelope front-to-back exactly `len` bytes at a time; [write] copies the
     * decryptor's reused plaintext buffer into the output (the contract says the
     * buffer must be consumed before returning, which this copy honours).
     */
    private suspend fun streamDecrypt(envelope: ByteArray): ByteArray {
        var readOffset = 0
        val out = ArrayList<Byte>()
        decryptor.decryptStream(
            fileId = fileId,
            versionId = versionId,
            wrappedDek = wrappedDek,
            masterKey = MasterKey(masterKeyBytes),
            cipherSize = envelope.size.toLong(),
            readFully = { buf, len ->
                // Exactly `len` bytes from the current cursor — the production
                // file/network readers loop their source to fulfil this; here the
                // backing array always has the bytes available.
                envelope.copyInto(buf, 0, readOffset, readOffset + len)
                readOffset += len
            },
            write = { buf, len ->
                for (i in 0 until len) out.add(buf[i])
            },
        )
        return out.toByteArray()
    }

    @Test
    fun `decryptStream single partial chunk matches whole-buffer decrypt`() = runTest {
        val plaintext = ByteArray(4096) { (it * 31 % 256).toByte() }
        val envelope = seal(plaintext)
        val whole = decryptor.decrypt(fileId, versionId, wrappedDek, envelope)
        val streamed = streamDecrypt(envelope)
        assertContentEquals(plaintext, streamed)
        assertContentEquals(whole, streamed)
    }

    @Test
    fun `decryptStream multi chunk with partial last chunk matches whole-buffer decrypt`() = runTest {
        // > CHUNK_SIZE_BYTES → forces the multi-chunk streaming loop with a
        // partial final chunk (the big-file shape that OOM'd on the wire).
        val plaintext = ByteArray(2 * ChunkCipher.CHUNK_SIZE_BYTES + 9871) { (it * 7 % 256).toByte() }
        val envelope = seal(plaintext)
        val whole = decryptor.decrypt(fileId, versionId, wrappedDek, envelope)
        val streamed = streamDecrypt(envelope)
        assertContentEquals(plaintext, streamed)
        assertContentEquals(whole, streamed)
    }

    @Test
    fun `decryptStream exact multiple of chunk size matches whole-buffer decrypt`() = runTest {
        val plaintext = ByteArray(2 * ChunkCipher.CHUNK_SIZE_BYTES) { (it % 251).toByte() }
        val envelope = seal(plaintext)
        val streamed = streamDecrypt(envelope)
        assertContentEquals(plaintext, streamed)
    }

    @Test
    fun `decryptStream empty file yields empty output`() = runTest {
        val streamed = streamDecrypt(ByteArray(0))
        assertEquals(0, streamed.size)
    }

    @Test
    fun `decryptStream surfaces tampered chunk as integrity`() = runTest {
        val plaintext = ByteArray(8192) { it.toByte() }
        val envelope = seal(plaintext)
        envelope[ChunkCipher.NONCE_BYTES + 5] =
            (envelope[ChunkCipher.NONCE_BYTES + 5].toInt() xor 0xFF).toByte()
        val e = assertFailsWith<DecryptionException> { streamDecrypt(envelope) }
        assertEquals(DecryptionException.Reason.INTEGRITY, e.reason)
    }

    /** Drives the raw-DEK [DefaultFileDecryptor.decryptStream] overload (ADR-038). */
    private suspend fun streamDecryptWithDek(envelope: ByteArray, key: ByteArray): ByteArray {
        var readOffset = 0
        val out = ArrayList<Byte>()
        decryptor.decryptStream(
            fileId = fileId,
            versionId = versionId,
            dek = key,
            cipherSize = envelope.size.toLong(),
            readFully = { buf, len ->
                envelope.copyInto(buf, 0, readOffset, readOffset + len)
                readOffset += len
            },
            write = { buf, len ->
                for (i in 0 until len) out.add(buf[i])
            },
        )
        return out.toByteArray()
    }

    @Test
    fun `decryptStream dek overload matches master-key overload`() = runTest {
        val plaintext = ByteArray(ChunkCipher.CHUNK_SIZE_BYTES + 4321) { (it * 13 % 256).toByte() }
        val envelope = seal(plaintext)
        val viaMasterKey = streamDecrypt(envelope)
        val viaDek = streamDecryptWithDek(envelope, dek.copyOf())
        assertContentEquals(plaintext, viaDek)
        assertContentEquals(viaMasterKey, viaDek)
    }

    @Test
    fun `decryptStream dek overload does not zero the caller's dek`() = runTest {
        val callerDek = dek.copyOf()
        streamDecryptWithDek(seal(ByteArray(4096) { it.toByte() }), callerDek)
        assertContentEquals(dek, callerDek)
    }

    @Test
    fun `decryptStream dek overload surfaces tampered chunk as integrity`() = runTest {
        val envelope = seal(ByteArray(8192) { it.toByte() })
        envelope[ChunkCipher.NONCE_BYTES + 5] =
            (envelope[ChunkCipher.NONCE_BYTES + 5].toInt() xor 0xFF).toByte()
        val e = assertFailsWith<DecryptionException> { streamDecryptWithDek(envelope, dek.copyOf()) }
        assertEquals(DecryptionException.Reason.INTEGRITY, e.reason)
    }

    @Test
    fun `wrong masterKey fails wrappedDek unwrap as integrity`() = runTest {
        // A wrappedDek minted under masterKey-A presented for unwrap under
        // masterKey-B fails the wrap's AEAD tag — surface as INTEGRITY, no
        // partial DEK bytes leak.
        val otherKey = ByteArray(32) { (it + 99).toByte() }
        val otherVault = InMemoryMasterKeyVault().apply { set(MasterKey(otherKey)) }
        val otherDecryptor = DefaultFileDecryptor(cipher, otherVault, dispatchers)
        val plaintext = ByteArray(4096) { it.toByte() }
        val envelope = seal(plaintext)
        val e = assertFailsWith<DecryptionException> {
            otherDecryptor.decrypt(fileId, versionId, wrappedDek, envelope)
        }
        assertEquals(DecryptionException.Reason.INTEGRITY, e.reason)
    }
}
