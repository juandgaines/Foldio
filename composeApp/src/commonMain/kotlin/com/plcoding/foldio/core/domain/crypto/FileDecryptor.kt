package com.plcoding.foldio.core.domain.crypto

import com.plcoding.foldio.core.domain.coroutines.DispatcherProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * Decrypt-on-access codec for the zero-knowledge download path (ADR-019 + ADR-023).
 *
 * The inverse of the [com.plcoding.foldio.upload.data.UploadRepositoryImpl]
 * encrypt pass: given the assembled ciphertext envelope of a file version
 * (every chunk's `nonce ‖ ciphertext ‖ tag` concatenated in chunk-index order,
 * exactly as the uploader streamed it to S3) plus the version's `wrappedDek`,
 * reconstruct the plaintext.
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
 * ## Integrity (ADR-023)
 *
 * - The **DEK** is recovered by [unwrapDek] from the supplied `wrappedDek`
 *   under the in-memory masterKey. A wrong masterKey or a tampered wrap fails
 *   the unwrap AEAD tag — `AeadIntegrityException` surfaces as
 *   `DecryptionException(INTEGRITY)`.
 * - The **per-chunk nonce** is read from the first 12 bytes of each wire
 *   chunk (random per-chunk; no longer HKDF-derived).
 * - The **per-chunk AAD** is reconstructed locally via [chunkAadPosition] from
 *   `(chunkIndex, chunkCount)` only. `fileId` / `versionId` are absent — they
 *   are no longer needed for crypto by design (ADR-023 §Crypto contracts).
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
 * must never be logged. The DEK is unwrapped once per call, held in a local
 * variable for the duration of the decrypt loop, and goes out of scope when
 * [decrypt] returns. The master key is read from [MasterKeyVault] at call time.
 */
interface FileDecryptor {

    /**
     * Decrypts the full assembled [ciphertext] envelope of a file version back
     * to its original plaintext bytes.
     *
     * The plaintext size is **derived from the envelope itself**, not supplied
     * by the caller. The envelope is self-describing: every wire chunk is
     * `plaintextChunk + OVERHEAD_BYTES` and every chunk but the last is a full
     * `CHUNK_SIZE_BYTES`, so `chunkCount = ceil(envelope / (CHUNK_SIZE + OVERHEAD))`
     * and `plaintextSize = envelope − chunkCount·OVERHEAD`.
     *
     * @param fileId Canonical UUID string of the file. Retained for diagnostic
     *   logging only — not used in nonce or AAD derivation post-ADR-023.
     * @param versionId Canonical UUID string of the version being decrypted.
     *   Retained for diagnostic logging only.
     * @param wrappedDek Base64-encoded wrapped DEK from the server's version
     *   metadata or download-url response. The DEK is unwrapped once and held
     *   in RAM for the duration of this call.
     * @param ciphertext The complete encrypted envelope (every chunk's
     *   `nonce ‖ ciphertext ‖ tag` concatenated in order).
     * @return The decrypted plaintext.
     * @throws DecryptionException on any AEAD integrity failure, a degenerate
     *   envelope (smaller than one chunk's overhead), or a locked vault.
     */
    suspend fun decrypt(
        fileId: String,
        versionId: String,
        wrappedDek: String,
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
        wrappedDek: String,
        ciphertext: ByteArray,
    ): ByteArray = withContext(dispatchers.default) {
        val masterKey = masterKeyVault.get()
            ?: throw DecryptionException(
                DecryptionException.Reason.VAULT_LOCKED,
                "master key not in memory",
            )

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
