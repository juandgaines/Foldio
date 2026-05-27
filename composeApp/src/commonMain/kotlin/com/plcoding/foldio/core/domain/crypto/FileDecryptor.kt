package com.plcoding.foldio.core.domain.crypto

import com.plcoding.foldio.core.domain.coroutines.DispatcherProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * Decrypt-on-access codec for the zero-knowledge download path (R5.4 / ADR-019).
 *
 * The inverse of the [com.plcoding.foldio.upload.data.UploadRepositoryImpl]
 * encrypt pass: given the assembled ciphertext envelope of a file version
 * (every chunk's `nonce ‖ ciphertext ‖ tag` concatenated in chunk-index order,
 * exactly as the uploader streamed it to S3), reconstruct the plaintext.
 *
 * ## Wire layout (must mirror the uploader)
 *
 * Per [ChunkCipher], each chunk on the wire is
 * `[12B nonce][ciphertext][16B GCM tag]`. The uploader seals fixed-size
 * plaintext chunks of [ChunkCipher.CHUNK_SIZE_BYTES] (the server-mandated
 * plaintext chunk size), so each non-final wire chunk is
 * `CHUNK_SIZE_BYTES + OVERHEAD_BYTES` bytes and the final wire chunk is
 * `(plaintextSize mod CHUNK_SIZE_BYTES) + OVERHEAD_BYTES` (or a full chunk if
 * the file length is an exact multiple). `chunkCount = ceil(plaintextSize /
 * CHUNK_SIZE_BYTES)`. The decryptor splits [ciphertext] on this same boundary —
 * it derives the boundary from `plaintextSize`, NOT from any length field on
 * the wire.
 *
 * ## Integrity
 *
 * Nonce and AAD are reconstructed locally per chunk via [chunkNonceInfo] /
 * [chunkAad] from `(fileId, versionId, chunkIndex, chunkCount)` — never trusted
 * from wire bytes. Any tamper (wrong key, flipped ciphertext byte, truncated /
 * reordered chunk, forged "last chunk") fails the GCM tag check in
 * [ChunkCipher.open], surfaced as [DecryptionException] with no partial
 * plaintext returned.
 *
 * ## Main-safety
 *
 * Decryption is CPU-bound (AES-256-GCM over up to 1 GB). [decrypt] dispatches
 * to [DispatcherProvider.default] internally, so callers may invoke it from any
 * context.
 *
 * ## Security
 *
 * Plaintext is returned only to the immediate caller (an app-private sink) and
 * must never be logged. The master key is read from [MasterKeyVault] at call
 * time and consumed within the call.
 */
interface FileDecryptor {

    /**
     * Decrypts the full assembled [ciphertext] envelope of a file version back
     * to its original plaintext bytes.
     *
     * @param fileId Canonical UUID string of the file (stable across versions).
     * @param versionId Canonical UUID string of the version being decrypted.
     * @param plaintextSize Cleartext byte count of the file (from
     *   `FileVersionDto.plaintextSize`). Determines the chunk boundary and the
     *   expected output length.
     * @param ciphertext The complete encrypted envelope (every chunk's
     *   `nonce ‖ ciphertext ‖ tag` concatenated in order).
     * @return The decrypted plaintext, exactly [plaintextSize] bytes.
     * @throws DecryptionException on any AEAD integrity failure, a malformed
     *   envelope (size mismatch), or a locked vault.
     */
    suspend fun decrypt(
        fileId: String,
        versionId: String,
        plaintextSize: Long,
        ciphertext: ByteArray,
    ): ByteArray
}

/**
 * Thrown by [FileDecryptor.decrypt] for any failure that prevents producing the
 * full, verified plaintext. Carries no plaintext or key material. [reason]
 * lets callers route to the right recovery (re-download on a corrupt envelope,
 * prompt unlock on a locked vault).
 */
class DecryptionException(
    val reason: Reason,
    message: String,
    cause: Throwable? = null,
) : Exception(message, cause) {

    enum class Reason {
        /** Master key absent — session locked / logged out. Prompt unlock. */
        VAULT_LOCKED,

        /** Envelope length is inconsistent with `plaintextSize`. Re-download. */
        MALFORMED_ENVELOPE,

        /** A chunk's GCM tag did not validate (tamper / wrong key). Re-download. */
        INTEGRITY,
    }
}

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
        plaintextSize: Long,
        ciphertext: ByteArray,
    ): ByteArray = withContext(dispatchers.default) {
        val masterKey = masterKeyVault.get()
            ?: throw DecryptionException(
                DecryptionException.Reason.VAULT_LOCKED,
                "master key not in memory",
            )

        require(plaintextSize >= 0) { "plaintextSize must be >= 0, was $plaintextSize" }

        val fileIdBytes = uuidToBytes(fileId)
        val versionIdBytes = uuidToBytes(versionId)
        val chunkSize = ChunkCipher.CHUNK_SIZE_BYTES

        // Empty file: zero chunks, zero bytes. Validate the envelope is empty too.
        if (plaintextSize == 0L) {
            if (ciphertext.isNotEmpty()) {
                throw DecryptionException(
                    DecryptionException.Reason.MALFORMED_ENVELOPE,
                    "expected empty envelope for 0-byte plaintext, was ${ciphertext.size}",
                )
            }
            return@withContext ByteArray(0)
        }

        val chunkCount = ((plaintextSize + chunkSize - 1) / chunkSize).toInt()
        val expectedEnvelopeSize =
            plaintextSize + chunkCount.toLong() * ChunkCipher.OVERHEAD_BYTES
        if (ciphertext.size.toLong() != expectedEnvelopeSize) {
            // Truncated / padded transfer, or wrong plaintextSize for this blob.
            throw DecryptionException(
                DecryptionException.Reason.MALFORMED_ENVELOPE,
                "envelope size ${ciphertext.size} != expected $expectedEnvelopeSize " +
                    "(plaintextSize=$plaintextSize, chunkCount=$chunkCount)",
            )
        }

        val plaintext = ByteArray(plaintextSize.toInt())
        var wireOffset = 0
        var plainOffset = 0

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

            val nonce = ciphertext.copyOfRange(wireOffset, wireOffset + ChunkCipher.NONCE_BYTES)
            val ctStart = wireOffset + ChunkCipher.NONCE_BYTES
            val ctEnd = wireOffset + wireChunkSize - ChunkCipher.TAG_BYTES
            val ct = ciphertext.copyOfRange(ctStart, ctEnd)
            val tag = ciphertext.copyOfRange(ctEnd, wireOffset + wireChunkSize)

            // Reconstruct nonce + AAD from coordinates we independently know.
            val derivedNonce =
                chunkCipher.deriveNonce(masterKey, fileIdBytes, versionIdBytes, index)
            if (!derivedNonce.contentEquals(nonce)) {
                // The wire nonce is deterministic — a mismatch means the blob
                // does not belong to this (fileId, versionId, chunkIndex).
                throw DecryptionException(
                    DecryptionException.Reason.INTEGRITY,
                    "nonce mismatch at chunk $index",
                )
            }
            val aad = chunkAad(fileIdBytes, versionIdBytes, index, chunkCount)

            val chunkPlain = try {
                chunkCipher.open(masterKey, nonce, aad, ct, tag)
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

        plaintext
    }
}

/**
 * Parses a canonical UUID string into its 16-byte big-endian form for the
 * ZK §10 nonce / AAD inputs. Local to the crypto layer (the equivalent helper
 * in the upload package is `internal`); kept private so the only public surface
 * here is [FileDecryptor].
 */
private fun uuidToBytes(uuid: String): ByteArray {
    val stripped = uuid.lowercase().replace("-", "")
    require(stripped.length == 32) {
        "UUID must be 32 hex chars after stripping hyphens, was ${stripped.length}"
    }
    val out = ByteArray(16)
    for (i in 0 until 16) {
        val hi = hexVal(stripped[i * 2])
        val lo = hexVal(stripped[i * 2 + 1])
        out[i] = ((hi shl 4) or lo).toByte()
    }
    return out
}

private fun hexVal(c: Char): Int = when (c) {
    in '0'..'9' -> c - '0'
    in 'a'..'f' -> c - 'a' + 10
    in 'A'..'F' -> c - 'A' + 10
    else -> throw IllegalArgumentException("invalid hex char in UUID")
}
