package com.plcoding.foldio.core.data.crypto

import com.plcoding.foldio.core.domain.coroutines.DispatcherProvider
import com.plcoding.foldio.core.domain.crypto.AeadIntegrityException
import com.plcoding.foldio.core.domain.crypto.ChunkCipher
import com.plcoding.foldio.core.domain.crypto.DecryptionException
import com.plcoding.foldio.core.domain.crypto.FileDecryptor
import com.plcoding.foldio.core.domain.crypto.MasterKey
import com.plcoding.foldio.core.domain.crypto.MasterKeyVault
import com.plcoding.foldio.core.domain.crypto.chunkAadPosition
import com.plcoding.foldio.core.domain.crypto.unwrapDek
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * Default [FileDecryptor]. Pure commonMain: delegates the per-chunk crypto to
 * the platform [ChunkCipher] and reads the key from [MasterKeyVault], so a
 * single binding works on both targets.
 */
internal class DefaultFileDecryptor(
    private val chunkCipher: ChunkCipher,
    private val masterKeyVault: MasterKeyVault,
    private val dispatchers: DispatcherProvider,
) : FileDecryptor {

    override suspend fun decrypt(
        fileId: String,
        versionId: String,
        wrappedDek: String,
        ciphertext: ByteArray,
    ): ByteArray {
        // Foreground / iOS in-process path: read the key from the in-memory
        // vault, then delegate to the keyed core. A missing key is a locked
        // vault (unchanged behaviour).
        val masterKey = masterKeyVault.get()
            ?: throw DecryptionException(
                DecryptionException.Reason.VAULT_LOCKED,
                "master key not in memory",
            )
        return decrypt(fileId, versionId, wrappedDek, ciphertext, masterKey)
    }

    override suspend fun decrypt(
        fileId: String,
        versionId: String,
        wrappedDek: String,
        ciphertext: ByteArray,
        masterKey: MasterKey,
    ): ByteArray = withContext(dispatchers.default) {
        // Unwrap once per file-open and hold the DEK only for the decrypt loop
        // (ADR-023 §Decision DEK lifecycle). A wrong masterKey or tampered
        // wrap fails the AEAD tag on the wrap — surface as INTEGRITY.
        val masterKeyBytes = masterKey.copyBytes()
        val dek = try {
            unwrapDek(wrappedDek, masterKeyBytes, chunkCipher)
        } catch (e: AeadIntegrityException) {
            throw DecryptionException(
                DecryptionException.Reason.INTEGRITY,
                "wrappedDek unwrap failed for $fileId/$versionId",
                e,
            )
        } catch (e: IllegalArgumentException) {
            throw DecryptionException(
                DecryptionException.Reason.MALFORMED_ENVELOPE,
                "malformed wrappedDek for $fileId/$versionId: ${e.message}",
                e,
            )
        } finally {
            masterKeyBytes.fill(0)
        }

        val chunkSize = ChunkCipher.CHUNK_SIZE_BYTES
        val overhead = ChunkCipher.OVERHEAD_BYTES

        // Empty envelope → empty file.
        if (ciphertext.isEmpty()) {
            dek.fill(0)
            return@withContext ByteArray(0)
        }

        // Derive the chunk count + plaintext size FROM the envelope (see the
        // interface KDoc): each wire chunk is `plaintextChunk + overhead` with
        // every chunk but the last a full CHUNK_SIZE, so the envelope size alone
        // determines both. Long math so a ~2 GB envelope can't overflow the ceil.
        val wireChunkMax = (chunkSize + overhead).toLong()
        val chunkCount = ((ciphertext.size.toLong() + wireChunkMax - 1) / wireChunkMax).toInt()
        val plaintextSize = ciphertext.size.toLong() - chunkCount.toLong() * overhead
        if (plaintextSize < 0) {
            // Envelope can't even hold its chunks' nonce+tag overhead → corrupt.
            dek.fill(0)
            throw DecryptionException(
                DecryptionException.Reason.MALFORMED_ENVELOPE,
                "envelope ${ciphertext.size} too small for $chunkCount chunk(s) of $overhead-byte overhead",
            )
        }

        val plaintext = ByteArray(plaintextSize.toInt())
        var wireOffset = 0
        var plainOffset = 0

        try {
            for (index in 0 until chunkCount) {
                // Long-running CPU loop on a ~1 GB file (~200 chunks); let a cancel
                // (screen left, eviction) be observed within a chunk.
                currentCoroutineContext().ensureActive()

                val plainLen = if (index == chunkCount - 1) {
                    (plaintextSize - index.toLong() * chunkSize).toInt()
                } else {
                    chunkSize
                }
                val wireChunkSize = plainLen + ChunkCipher.OVERHEAD_BYTES

                // Per ADR-023: nonce is RANDOM per-chunk, read from wire (not
                // HKDF-derived). AAD authenticates chunk position only.
                val nonce = ciphertext.copyOfRange(wireOffset, wireOffset + ChunkCipher.NONCE_BYTES)
                val ctStart = wireOffset + ChunkCipher.NONCE_BYTES
                val ctEnd = wireOffset + wireChunkSize - ChunkCipher.TAG_BYTES
                val ct = ciphertext.copyOfRange(ctStart, ctEnd)
                val tag = ciphertext.copyOfRange(ctEnd, wireOffset + wireChunkSize)

                val aad = chunkAadPosition(index, chunkCount)

                val chunkPlain = try {
                    chunkCipher.open(dek, nonce, aad, ct, tag)
                } catch (e: AeadIntegrityException) {
                    throw DecryptionException(
                        DecryptionException.Reason.INTEGRITY,
                        "AEAD tag failed at chunk $index",
                        e,
                    )
                }
                if (chunkPlain.size != plainLen) {
                    throw DecryptionException(
                        DecryptionException.Reason.MALFORMED_ENVELOPE,
                        "chunk $index decrypted to ${chunkPlain.size}, expected $plainLen",
                    )
                }

                chunkPlain.copyInto(plaintext, plainOffset)
                wireOffset += wireChunkSize
                plainOffset += plainLen
            }
        } finally {
            // Drop the DEK bytes (best-effort; the GC will free the array shortly
            // after `dek` goes out of scope but explicit zero defends against
            // post-decrypt heap dumps).
            dek.fill(0)
        }

        plaintext
    }

    override suspend fun decryptStream(
        fileId: String,
        versionId: String,
        wrappedDek: String,
        masterKey: MasterKey,
        cipherSize: Long,
        readFully: suspend (buf: ByteArray, len: Int) -> Unit,
        write: suspend (buf: ByteArray, len: Int) -> Unit,
    ) {
        // Same DEK lifecycle as the whole-buffer overload: unwrap once, zero the
        // master-key copy immediately. This path owns the unwrapped DEK, so it
        // zeroes it after the shared chunk loop.
        val masterKeyBytes = masterKey.copyBytes()
        val dek = try {
            unwrapDek(wrappedDek, masterKeyBytes, chunkCipher)
        } catch (e: AeadIntegrityException) {
            throw DecryptionException(
                DecryptionException.Reason.INTEGRITY,
                "wrappedDek unwrap failed for $fileId/$versionId",
                e,
            )
        } catch (e: IllegalArgumentException) {
            throw DecryptionException(
                DecryptionException.Reason.MALFORMED_ENVELOPE,
                "malformed wrappedDek for $fileId/$versionId: ${e.message}",
                e,
            )
        } finally {
            masterKeyBytes.fill(0)
        }
        try {
            decryptStream(fileId, versionId, dek, cipherSize, readFully, write)
        } finally {
            dek.fill(0)
        }
    }

    // The caller owns [dek] and zeroes it; this chunk loop never does.
    override suspend fun decryptStream(
        fileId: String,
        versionId: String,
        dek: ByteArray,
        cipherSize: Long,
        readFully: suspend (buf: ByteArray, len: Int) -> Unit,
        write: suspend (buf: ByteArray, len: Int) -> Unit,
    ) = withContext(dispatchers.default) {
        val chunkSize = ChunkCipher.CHUNK_SIZE_BYTES
        val overhead = ChunkCipher.OVERHEAD_BYTES

        // Empty envelope → empty file. Nothing to read, nothing to write.
        if (cipherSize == 0L) return@withContext

        // chunkCount + plaintextSize derived from cipherSize exactly as the
        // whole-buffer overload derives them from ciphertext.size (see KDoc).
        val wireChunkMax = (chunkSize + overhead).toLong()
        val chunkCount = ((cipherSize + wireChunkMax - 1) / wireChunkMax).toInt()
        val plaintextSize = cipherSize - chunkCount.toLong() * overhead
        if (plaintextSize < 0) {
            throw DecryptionException(
                DecryptionException.Reason.MALFORMED_ENVELOPE,
                "envelope $cipherSize too small for $chunkCount chunk(s) of $overhead-byte overhead",
            )
        }

        // One reused wire buffer sized to the largest possible wire chunk — the
        // single largest allocation, ~5 MiB + 28 B, regardless of file size.
        val wireBuf = ByteArray(chunkSize + overhead)

        for (index in 0 until chunkCount) {
            // Let a cancel (screen left, Worker stop) be observed per chunk.
            currentCoroutineContext().ensureActive()

            val plainLen = if (index == chunkCount - 1) {
                (plaintextSize - index.toLong() * chunkSize).toInt()
            } else {
                chunkSize
            }
            val wireChunkSize = plainLen + overhead

            // Pull EXACTLY this chunk's wire bytes into the front of wireBuf;
            // the caller's readFully guarantees the full count or throws.
            readFully(wireBuf, wireChunkSize)

            // Split the in-buffer wire chunk into nonce ‖ ciphertext ‖ tag
            // (copies are bounded by one chunk; the wire layout is unchanged
            // from the whole-buffer path).
            val nonce = wireBuf.copyOfRange(0, ChunkCipher.NONCE_BYTES)
            val ctEnd = wireChunkSize - ChunkCipher.TAG_BYTES
            val ct = wireBuf.copyOfRange(ChunkCipher.NONCE_BYTES, ctEnd)
            val tag = wireBuf.copyOfRange(ctEnd, wireChunkSize)

            val aad = chunkAadPosition(index, chunkCount)

            val chunkPlain = try {
                chunkCipher.open(dek, nonce, aad, ct, tag)
            } catch (e: AeadIntegrityException) {
                throw DecryptionException(
                    DecryptionException.Reason.INTEGRITY,
                    "AEAD tag failed at chunk $index",
                    e,
                )
            }
            if (chunkPlain.size != plainLen) {
                throw DecryptionException(
                    DecryptionException.Reason.MALFORMED_ENVELOPE,
                    "chunk $index decrypted to ${chunkPlain.size}, expected $plainLen",
                )
            }

            // Hand the plaintext chunk to the sink; the callback consumes it
            // before returning (it is never retained / logged here).
            write(chunkPlain, chunkPlain.size)
        }
    }
}
