package com.plcoding.foldio.core.domain.crypto

/**
 * Content-chunk AEAD codec for the zero-knowledge upload pipeline.
 *
 * **Not** to be confused with `core.data.encryption.CryptoProvider` — that is
 * AES-256-CBC under an Android Keystore / iOS Keychain key and is reserved for
 * token-auth data at rest. [ChunkCipher] operates on file content bytes only
 * and uses AES-256-GCM.
 *
 * ## Cryptographic contract (locked, ADR-023 + ZK guide §14)
 *
 * Per the per-version-DEK envelope model:
 *
 * - The AES-256-GCM **key** is a per-version **DEK** (Data Encryption Key) — 32
 *   random bytes generated client-side at upload time, wrapped under the user's
 *   [MasterKey] as the `wrappedDek` blob, sent on the wire alongside the chunks,
 *   and stored on the server's version row. See [wrapDek] / [unwrapDek] and
 *   ADR-023 for the envelope contract.
 * - **Nonce (12 B)** is **random per chunk** — read from a CSPRNG and emitted
 *   on the wire as part of the chunk's envelope. The legacy
 *   HKDF-derived-nonce path (pre-ADR-023) is gone for new uploads, though
 *   [deriveNonce] remains on the interface for binary back-compat (it is no
 *   longer called from the upload / download code path).
 * - **AAD (9 B)** authenticates chunk **position only** — `chunkIndex` (UInt32
 *   big-endian) ‖ `chunkCount` (UInt32 big-endian) ‖ `isLastChunk` (one byte).
 *   See [chunkAadPosition]. The reader reconstructs the AAD locally from
 *   coordinates it independently knows — never trust label bytes from the
 *   wire. `fileId` / `versionId` are deliberately absent so that server-side
 *   byte-copy of ciphertext + `wrappedDek` (the mechanism behind restore and
 *   cross-file copy) decrypts cleanly on the new row.
 * - **Wire format** = `12-byte nonce ‖ ciphertext ‖ 16-byte AEAD tag`.
 *   Non-final chunk wire size = `chunkSize + 28`. Final chunk wire size =
 *   `(plaintextSize mod chunkSize) + 28` (or `chunkSize + 28` if the file
 *   length is an exact multiple of `chunkSize`).
 *
 * ## Resume semantics
 *
 * The persisted temp ciphertext (`pending_uploads.temporaryCipherFilePath`) is
 * the canonical record of "what the server is expecting" for an in-flight
 * upload. Resume reads it back verbatim and re-PUTs the missing chunks; it
 * never re-encrypts, because the wire nonces are random and would not match.
 * The DEK itself is recovered by unwrapping `pending_uploads.wrappedDek`
 * under the worker-accessible masterKey slot (ADR-011).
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
 * Each [seal] / [open] call is CPU-bound (≤ a few ms on a 5 MiB chunk on
 * mid-range devices). Callers MUST dispatch to `DispatcherProvider.default` —
 * these functions are intentionally non-suspend because they are pure compute,
 * and the wrapping suspend boundary is the upload pipeline's responsibility
 * (so the dispatcher can be wrapped around "read chunk + seal + write to temp
 * file" as a single off-main unit).
 */
interface ChunkCipher {

    /**
     * **Legacy** HKDF-derived nonce path (pre-ADR-023). Retained on the
     * interface so existing platform actuals continue to compile, but **not**
     * called from the upload or download paths post-migration — new uploads
     * use random nonces from [secureRandomBytes] (AC-DEK-CRYPTO-007).
     *
     * Will be removed when no production call site references it.
     */
    fun deriveNonce(
        masterKey: MasterKey,
        fileId: ByteArray,
        versionId: ByteArray,
        chunkIndex: Int,
    ): ByteArray

    /**
     * Seals one plaintext chunk under a raw 32-byte AES-256-GCM [key] using the
     * supplied [nonce] and [aad]. Returns a [SealedChunk] that carries the
     * nonce alongside the ciphertext + tag — use [SealedChunk.toWireBytes] for
     * the wire envelope when a single buffer is required.
     *
     * Post-ADR-023 the [key] is a per-version DEK (not the masterKey
     * directly). The masterKey is used only by [wrapDek] / [unwrapDek] to
     * envelope the DEK on the wire.
     */
    fun seal(
        key: ByteArray,
        nonce: ByteArray,
        aad: ByteArray,
        plaintext: ByteArray,
    ): SealedChunk

    /**
     * Opens a sealed chunk. Throws [AeadIntegrityException] if the tag does
     * not validate (wrong key, tampered ciphertext, tampered nonce, or
     * tampered AAD).
     *
     * Post-ADR-023 the [key] is the per-version DEK obtained by [unwrapDek].
     */
    fun open(
        key: ByteArray,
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

        /**
         * **Legacy** per-chunk AAD record length (`fileId ‖ versionId ‖ chunkIndex ‖
         * chunkCount ‖ isLastChunk`). The post-ADR-023 AAD is
         * [AAD_POSITION_BYTES]; this constant is kept for tests pinning the
         * old shape.
         */
        @Deprecated("Use AAD_POSITION_BYTES for post-ADR-023 position-only AAD.")
        const val AAD_BYTES: Int = 41

        /**
         * Length of the post-ADR-023 per-chunk AAD record:
         * `chunkIndex (4) ‖ chunkCount (4) ‖ isLastChunk (1) = 9 bytes`. See
         * [chunkAadPosition] for the canonical byte layout.
         */
        const val AAD_POSITION_BYTES: Int = 9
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
 * Builds the post-ADR-023 9-byte per-chunk AAD label:
 * `chunkIndex (UInt32 BE, 4 B) ‖ chunkCount (UInt32 BE, 4 B) ‖ isLastChunk (1 B)`.
 *
 * Callers reconstruct this locally from coordinates they independently know —
 * never from server-supplied bytes.
 *
 * `fileId` and `versionId` are **deliberately absent**: post-ADR-023 the
 * envelope identity is carried by `wrappedDek` (per-version, stored on the
 * row), not by the per-chunk AAD. This is what allows server-side ciphertext
 * byte-copy (the mechanism behind restore and cross-file copy) to decrypt
 * cleanly on the new row — see ADR-023 §Crypto contracts and ZK guide §14.
 *
 * The byte encoding is identical across Android and iOS (no endianness drift,
 * no length prefix) per AC-DEK-CRYPTO-009 — both platforms produce the same
 * bytes for the same `(chunkIndex, chunkCount, isLastChunk)` inputs.
 *
 * @throws IllegalArgumentException if [chunkIndex] is negative, [chunkCount]
 *   is not positive, or [chunkIndex] is out of range for [chunkCount].
 */
fun chunkAadPosition(chunkIndex: Int, chunkCount: Int): ByteArray {
    require(chunkIndex >= 0) { "chunkIndex must be ≥ 0, was $chunkIndex" }
    require(chunkCount > 0) { "chunkCount must be > 0, was $chunkCount" }
    require(chunkIndex < chunkCount) {
        "chunkIndex ($chunkIndex) must be < chunkCount ($chunkCount)"
    }
    val out = ByteArray(ChunkCipher.AAD_POSITION_BYTES)
    out[0] = ((chunkIndex ushr 24) and 0xFF).toByte()
    out[1] = ((chunkIndex ushr 16) and 0xFF).toByte()
    out[2] = ((chunkIndex ushr 8) and 0xFF).toByte()
    out[3] = (chunkIndex and 0xFF).toByte()
    out[4] = ((chunkCount ushr 24) and 0xFF).toByte()
    out[5] = ((chunkCount ushr 16) and 0xFF).toByte()
    out[6] = ((chunkCount ushr 8) and 0xFF).toByte()
    out[7] = (chunkCount and 0xFF).toByte()
    // isLastChunk derived from coords — defends against append attacks. The
    // forger can't seal a "new last chunk" without the DEK, and the original
    // last chunk's AAD still authenticates that it IS last.
    out[8] = if (chunkIndex == chunkCount - 1) 0x01.toByte() else 0x00.toByte()
    return out
}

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
 * **Legacy** 41-byte per-chunk AAD label pre-ADR-023:
 * `fileId ‖ versionId ‖ chunkIndex(U32 BE) ‖ chunkCount(U32 BE) ‖ isLastChunk(1B)`.
 *
 * Use [chunkAadPosition] for the post-ADR-023 9-byte position-only AAD. This
 * function is kept for tests that pin the legacy shape and so existing helpers
 * still compile; it is **not** called from the upload or download paths
 * post-migration.
 */
@Deprecated(
    "Use chunkAadPosition for the post-ADR-023 9-byte position-only AAD.",
    ReplaceWith("chunkAadPosition(chunkIndex, chunkCount)"),
)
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
