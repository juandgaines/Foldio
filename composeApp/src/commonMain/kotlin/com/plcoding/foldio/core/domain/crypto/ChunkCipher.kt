package com.plcoding.foldio.core.domain.crypto

/**
 * Content-chunk AEAD codec for the zero-knowledge upload pipeline (R5.1).
 *
 * **Not** to be confused with `core.data.encryption.CryptoProvider` — that is
 * AES-256-CBC under an Android Keystore / iOS Keychain key and is reserved for
 * token-auth data at rest. [ChunkCipher] operates on file content bytes only,
 * uses AES-256-GCM, and consumes the in-memory [MasterKey] directly.
 *
 * ## Cryptographic contract (locked, see `docs/zero-knowledge-auth-guide-v5.md` §10/§11)
 *
 * Per Option B in §11, every chunk of every file is sealed with the user's
 * 32-byte [MasterKey] as the AES-256-GCM key. There is **no** per-file DEK
 * derivation, no `clientFileUUID`, no `deriveFileKey()` step. Uniqueness comes
 * from the deterministic nonce derivation below.
 *
 * Per §10:
 *
 * - **Nonce (12 B)** = `HKDF-SHA-256(ikm = masterKey, info = fileId ‖ versionId ‖ chunkIndex, L = 12)`.
 *   Canonical `info` is exactly 36 bytes: UUIDs big-endian 16 B each + `chunkIndex`
 *   as `UInt32` big-endian 4 B. No separators, no length prefixes. HKDF salt is
 *   empty (zero-length).
 * - **AAD (41 B)** = `fileId ‖ versionId ‖ chunkIndex ‖ chunkCount ‖ isLastChunk`,
 *   with `chunkIndex` / `chunkCount` as `UInt32` big-endian and `isLastChunk`
 *   as a single byte (`0x00` / `0x01`). The reader MUST reconstruct the AAD
 *   from coordinates it independently knows — never trust label bytes from
 *   the wire.
 * - **Wire format** = `12-byte nonce ‖ ciphertext ‖ 16-byte AEAD tag`.
 *   Non-final chunk wire size = `chunkSize + 28`. Final chunk wire size =
 *   `(plaintextSize mod chunkSize) + 28` (or `chunkSize + 28` if the file
 *   length is an exact multiple of `chunkSize`).
 *
 * ## Determinism / resume
 *
 * [deriveNonce] is purely a function of its inputs. Re-running [seal] with
 * the same `(masterKey, fileId, versionId, chunkIndex, plaintext, aad)`
 * produces bit-identical ciphertext + tag. Resume flows re-derive the nonce
 * and AAD from the persisted `(fileId, versionId, plaintextSize, chunkSize,
 * chunkCount)` and re-encrypt skipped chunks — the server-side per-chunk
 * SHA-256 acts as the integrity guard.
 *
 * ## Thread safety
 *
 * Implementations must be safe to call from any coroutine context. Both
 * actuals are stateless (each call instantiates its own cipher / digest) so
 * a single instance can be registered as a Koin `single` and shared across
 * concurrent uploads.
 *
 * ## Main-safety
 *
 * Each [seal] / [open] / [deriveNonce] call is CPU-bound (≤ a few ms on a
 * 5 MiB chunk on mid-range devices). Callers MUST dispatch to
 * `DispatcherProvider.default` — these functions are intentionally non-suspend
 * because they are pure compute, and the wrapping suspend boundary is the
 * upload pipeline's responsibility (so the dispatcher can be wrapped around
 * "read chunk + seal + write to temp file" as a single off-main unit).
 */
interface ChunkCipher {

    /**
     * Derives the deterministic 12-byte nonce for a chunk per ZK-guide §10.
     *
     * @param fileId Client-generated UUID, stable across resumes and persisted
     *               in `pending_uploads`.
     * @param versionId Client-generated UUID for the version being created.
     *                  New file: random UUID. Update: a new random UUID
     *                  (NOT the prior `currentVersionId`; the prior one
     *                  becomes the `baseVersionId` sent to the server).
     * @param chunkIndex Zero-based chunk index in `[0, chunkCount)`.
     * @return Exactly [NONCE_BYTES] bytes.
     */
    fun deriveNonce(
        masterKey: MasterKey,
        fileId: ByteArray,
        versionId: ByteArray,
        chunkIndex: Int,
    ): ByteArray

    /**
     * Seals one plaintext chunk under [masterKey] using the derived [nonce]
     * and [aad]. Returns a [SealedChunk] that carries the nonce alongside
     * the ciphertext + tag — use [SealedChunk.toWireBytes] for the wire
     * envelope when a single buffer is required.
     */
    fun seal(
        masterKey: MasterKey,
        nonce: ByteArray,
        aad: ByteArray,
        plaintext: ByteArray,
    ): SealedChunk

    /**
     * Opens a sealed chunk. Throws [AeadIntegrityException] if the tag does
     * not validate (wrong key, tampered ciphertext, tampered nonce, or
     * tampered AAD).
     */
    fun open(
        masterKey: MasterKey,
        nonce: ByteArray,
        aad: ByteArray,
        ciphertext: ByteArray,
        tag: ByteArray,
    ): ByteArray

    companion object {
        const val NONCE_BYTES: Int = 12
        const val TAG_BYTES: Int = 16

        /** Per-chunk wire overhead = nonce (12 B) + tag (16 B). */
        const val OVERHEAD_BYTES: Int = NONCE_BYTES + TAG_BYTES

        /** Server-mandated plaintext chunk size — `foldio.upload.chunk-size-bytes`. */
        const val CHUNK_SIZE_BYTES: Int = 5_242_880

        /** Length of the canonical `info` input to HKDF (16 + 16 + 4). */
        const val INFO_BYTES: Int = 36

        /** Length of the per-chunk AAD record (16 + 16 + 4 + 4 + 1). */
        const val AAD_BYTES: Int = 41
    }
}

/**
 * The complete sealed-page bundle per ZK-guide §10 — nonce, ciphertext, and
 * AEAD tag together. Carrying the nonce here (rather than as a separate
 * variable the caller has to thread to [toWireBytes]) eliminates a class
 * of "wrong nonce concatenated to right ciphertext" footguns: the nonce is
 * captured at [ChunkCipher.seal] time and travels with its ciphertext.
 *
 * The three arrays are stored split (not pre-concatenated) so callers
 * writing to a streaming sink can write nonce / ciphertext / tag with zero
 * extra allocations. Use [toWireBytes] when a single buffer is required.
 */
class SealedChunk(
    val nonce: ByteArray,
    val ciphertext: ByteArray,
    val tag: ByteArray,
) {
    init {
        require(nonce.size == ChunkCipher.NONCE_BYTES) {
            "nonce must be ${ChunkCipher.NONCE_BYTES} bytes, was ${nonce.size}"
        }
        require(tag.size == ChunkCipher.TAG_BYTES) {
            "tag must be ${ChunkCipher.TAG_BYTES} bytes, was ${tag.size}"
        }
    }

    /** Wire format `nonce ‖ ciphertext ‖ tag`, total size `nonce + ciphertext + tag` bytes. */
    fun toWireBytes(): ByteArray {
        val out = ByteArray(nonce.size + ciphertext.size + tag.size)
        nonce.copyInto(out, 0)
        ciphertext.copyInto(out, nonce.size)
        tag.copyInto(out, nonce.size + ciphertext.size)
        return out
    }
}

/** Thrown by [ChunkCipher.open] when the AEAD tag does not validate. */
class AeadIntegrityException(message: String) : Exception(message)

/**
 * Returns the production [ChunkCipher] for the current platform.
 *
 * - Android: JCE `AES/GCM/NoPadding` + BouncyCastle HKDF-SHA-256.
 * - iOS: libsodium `crypto_aead_aes256gcm_*` + `crypto_kdf_hkdf_sha256_*`.
 *
 * Bound as a Koin `single` in `UploadModule`; this factory exists so test
 * code (and any other commonMain consumer) can pick up the real cipher
 * without going through the Koin graph.
 */
expect fun defaultChunkCipher(): ChunkCipher

/**
 * Builds the canonical 36-byte `info` input to HKDF per ZK-guide §10:
 * `fileId.bytes || versionId.bytes || chunkIndex.bigEndianBytes`.
 *
 * @throws IllegalArgumentException if either UUID byte array is not 16 bytes.
 */
fun chunkNonceInfo(fileId: ByteArray, versionId: ByteArray, chunkIndex: Int): ByteArray {
    require(fileId.size == 16) { "fileId must be 16 bytes, was ${fileId.size}" }
    require(versionId.size == 16) { "versionId must be 16 bytes, was ${versionId.size}" }
    require(chunkIndex >= 0) { "chunkIndex must be ≥ 0, was $chunkIndex" }
    val out = ByteArray(ChunkCipher.INFO_BYTES)
    fileId.copyInto(out, 0)
    versionId.copyInto(out, 16)
    // chunkIndex as UInt32 big-endian
    out[32] = ((chunkIndex ushr 24) and 0xFF).toByte()
    out[33] = ((chunkIndex ushr 16) and 0xFF).toByte()
    out[34] = ((chunkIndex ushr 8) and 0xFF).toByte()
    out[35] = (chunkIndex and 0xFF).toByte()
    return out
}

/**
 * Builds the 41-byte per-chunk AAD label per ZK-guide §10:
 * `fileId ‖ versionId ‖ chunkIndex(U32 BE) ‖ chunkCount(U32 BE) ‖ isLastChunk(1B)`.
 *
 * Callers reconstruct this locally from coordinates they independently know —
 * never from server-supplied bytes.
 */
fun chunkAad(
    fileId: ByteArray,
    versionId: ByteArray,
    chunkIndex: Int,
    chunkCount: Int,
): ByteArray {
    require(fileId.size == 16) { "fileId must be 16 bytes, was ${fileId.size}" }
    require(versionId.size == 16) { "versionId must be 16 bytes, was ${versionId.size}" }
    require(chunkIndex >= 0) { "chunkIndex must be ≥ 0, was $chunkIndex" }
    require(chunkCount > 0) { "chunkCount must be > 0, was $chunkCount" }
    require(chunkIndex < chunkCount) {
        "chunkIndex ($chunkIndex) must be < chunkCount ($chunkCount)"
    }
    val out = ByteArray(ChunkCipher.AAD_BYTES)
    fileId.copyInto(out, 0)
    versionId.copyInto(out, 16)
    out[32] = ((chunkIndex ushr 24) and 0xFF).toByte()
    out[33] = ((chunkIndex ushr 16) and 0xFF).toByte()
    out[34] = ((chunkIndex ushr 8) and 0xFF).toByte()
    out[35] = (chunkIndex and 0xFF).toByte()
    out[36] = ((chunkCount ushr 24) and 0xFF).toByte()
    out[37] = ((chunkCount ushr 16) and 0xFF).toByte()
    out[38] = ((chunkCount ushr 8) and 0xFF).toByte()
    out[39] = (chunkCount and 0xFF).toByte()
    // out[40] = isLastChunk (ZK-guide §10, 41st byte of AAD). Derived from
    // (chunkIndex, chunkCount) — not passed as a separate parameter — because
    // it's a function of coords the caller already supplies. Defends against
    // append attacks: a forged "new last chunk" can't be sealed without the
    // master key, and the original last chunk's AAD still says it's last.
    out[40] = if (chunkIndex == chunkCount - 1) 0x01.toByte() else 0x00.toByte()
    return out
}
