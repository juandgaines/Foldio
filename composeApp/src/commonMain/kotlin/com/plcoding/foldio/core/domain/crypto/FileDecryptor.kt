package com.plcoding.foldio.core.domain.crypto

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

    /**
     * Keyed overload for **background** callers (Android `CoroutineWorker` /
     * iOS `BGTask` handler) that run AFTER the foreground process has died, when
     * the in-memory [MasterKeyVault] is empty (ADR-011). The caller supplies the
     * master key it read from the Worker-accessible secure-storage slot via
     * [com.plcoding.foldio.upload.data.WorkerMasterKeyProvider].
     *
     * Identical crypto to the no-key [decrypt]; the ONLY difference is where the
     * master key comes from. Foreground / iOS in-process callers keep using the
     * vault-reading overload above.
     *
     * @param masterKey the master key the caller already unwrapped from the
     *   Worker slot. Never read from the vault on this path.
     * @throws DecryptionException on any AEAD integrity failure or a degenerate
     *   envelope — but NEVER [DecryptionException.Reason.VAULT_LOCKED], since the
     *   key is supplied, not vault-read.
     */
    suspend fun decrypt(
        fileId: String,
        versionId: String,
        wrappedDek: String,
        ciphertext: ByteArray,
        masterKey: MasterKey,
    ): ByteArray

    /**
     * **Streaming** keyed decrypt for big files (#298). Identical crypto to the
     * whole-buffer [decrypt] overloads — same nonce / AAD / tag / wire layout,
     * byte-identical output — but holds **at most one wire chunk plus its
     * plaintext** in RAM at any moment, so a multi-GB export never allocates a
     * `ByteArray(cipherSize)` / `ByteArray(plaintextSize)` and never OOMs.
     *
     * The decryptor owns only the crypto; the caller owns the byte transport
     * via two suspend callbacks, so commonMain stays free of any platform
     * stream type (no `java.io`, no extra dependency):
     *
     *  - [readFully] pulls **exactly** `len` bytes of the ciphertext envelope —
     *    starting where the previous call left off — into the front of the
     *    supplied reusable `buf`. The implementation MUST fill all `len` bytes
     *    (looping its underlying source if a single read returns short) or throw
     *    if the source is exhausted early. The decryptor reuses one buffer
     *    across chunks, so the callback must NOT retain `buf` past the call.
     *  - [write] receives the decrypted plaintext for one chunk in the front
     *    `len` bytes of `buf`. The callback MUST consume those bytes before
     *    returning (the buffer is reused). Never log them.
     *
     * The envelope is read strictly front-to-back in chunk-index order, so a
     * sequential file `InputStream` (cache file) or a sequential network stream
     * satisfies [readFully] without seeking.
     *
     * @param cipherSize total size of the ciphertext envelope in bytes — the
     *   length the on-disk temp / cached cipher file reports. `chunkCount` and
     *   `plaintextSize` are derived from it exactly as the whole-buffer overload
     *   derives them from `ciphertext.size`.
     * @throws DecryptionException on any AEAD integrity failure or a degenerate
     *   envelope (`cipherSize` too small for its chunks' overhead). Never
     *   [DecryptionException.Reason.VAULT_LOCKED] — the key is supplied.
     */
    suspend fun decryptStream(
        fileId: String,
        versionId: String,
        wrappedDek: String,
        masterKey: MasterKey,
        cipherSize: Long,
        readFully: suspend (buf: ByteArray, len: Int) -> Unit,
        write: suspend (buf: ByteArray, len: Int) -> Unit,
    )

    /**
     * Streaming decrypt with an already-open per-file [dek] (ADR-038), for
     * background Workers that recovered it from a `localDek` and never hold the
     * master key. Same crypto, wire layout and errors as the master-key overload,
     * minus the unwrap.
     *
     * The caller owns [dek] and must zero it; this method never does. (The
     * master-key overload zeroes the DEK it unwrapped itself.)
     */
    suspend fun decryptStream(
        fileId: String,
        versionId: String,
        dek: ByteArray,
        cipherSize: Long,
        readFully: suspend (buf: ByteArray, len: Int) -> Unit,
        write: suspend (buf: ByteArray, len: Int) -> Unit,
    )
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

