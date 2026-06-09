package com.plcoding.foldio.downloads.domain

/**
 * Durable encrypted-at-rest store for downloaded ciphertext envelopes
 * (R5.4 / ADR-019). The inverse of the upload-side
 * [com.plcoding.foldio.upload.data.TempCipherStore]: where that one is a
 * transient per-upload buffer deleted on success, this one *retains* the
 * fetched envelope for a completed download so the file is openable offline
 * via decrypt-on-access.
 *
 * Keyed by `(fileId, versionId)` — a download pins a specific version, and
 * the same file can have multiple cached versions over its lifetime. The
 * stored bytes are the already-encrypted ZK envelope (every chunk's
 * `nonce ‖ ciphertext ‖ tag`), never plaintext; the plaintext is produced on
 * access through `FileContentResolver` / `FileDecryptor` and never persisted.
 *
 * Production wiring (R5.4):
 *
 *  - Android — `AndroidFileDownloadCacheStore` under
 *    `Context.filesDir/download_cipher_cache/<fileId>_<versionId>.bin`.
 *  - iOS — `IosFileDownloadCacheStore` under
 *    `NSDocumentDirectory/download_cipher_cache/<fileId>_<versionId>.bin`.
 *
 * `filesDir` / `NSDocumentDirectory` (NOT `cacheDir` / `NSTemporaryDirectory`)
 * because the OS can reclaim cache content under storage pressure — that would
 * silently evict a file the user marked for offline access, violating
 * CLAUDE.md §Offline ("previously downloaded files remain accessible"). Only
 * our own [delete] (user-initiated eviction) or app uninstall removes content.
 * Both stores produce the same `file://<absolute path>` handle shape.
 */
interface DownloadCacheStore {

    /**
     * Writes the full ciphertext [envelope] for `(fileId, versionId)`,
     * replacing any prior bytes for the same key. Returns an opaque handle
     * (the absolute `file://…` path) persisted in
     * `downloads.localCiphertextPath`.
     */
    suspend fun write(fileId: String, versionId: String, envelope: ByteArray): String

    /**
     * Reads the full cached envelope back. Returns null if nothing is cached
     * for `(fileId, versionId)` (evicted, never downloaded, or reclaimed).
     */
    suspend fun read(fileId: String, versionId: String): ByteArray?

    /** Cached envelope size in bytes, or null if absent. */
    suspend fun size(fileId: String, versionId: String): Long?

    /** Deletes the cached envelope for `(fileId, versionId)`. Idempotent. */
    suspend fun delete(fileId: String, versionId: String)

    /**
     * Appends [bytes] to the in-progress partial download for
     * `(fileId, versionId)` — the `.bin.part` sibling of the final `.bin`
     * (W5b / ADR-027). Creates the `.part` on first append. Used by the
     * resumable Worker download loop to accumulate ranged slices across
     * app-kill / reboot.
     *
     * The caller guarantees alignment: it only ever appends bytes that continue
     * the existing partial from its current [partialSize] (a chunk-aligned
     * cursor). Appending a misaligned or overlapping slice would corrupt the
     * envelope's chunk boundaries and surface as an AEAD tag failure at
     * decrypt-on-access — the store does not validate this.
     */
    suspend fun appendPartial(fileId: String, versionId: String, bytes: ByteArray)

    /**
     * Current size in bytes of the partial `.bin.part` for `(fileId, versionId)`,
     * or `0` if no partial exists yet (never started, or already promoted /
     * deleted). The resume loop divides this by the per-record envelope stride
     * to derive the chunk-aligned Range cursor for the next fetch.
     */
    suspend fun partialSize(fileId: String, versionId: String): Long

    /**
     * Atomically promotes the completed partial to the final cached envelope:
     * renames `<fileId>_<versionId>.bin.part` → `<fileId>_<versionId>.bin`
     * (W5b / ADR-027). Returns the opaque `file://…` handle to the promoted
     * `.bin`, the same shape [write] returns, for persisting in
     * `downloads.localCiphertextPath` on the COMPLETED transition.
     *
     * The rename is atomic so a crash mid-promote can never leave a truncated
     * `.bin` that the UI would treat as a complete, openable file.
     */
    suspend fun promotePartial(fileId: String, versionId: String): String

    /**
     * Deletes the partial `.bin.part` for `(fileId, versionId)`, leaving any
     * promoted `.bin` untouched. Idempotent (a no-op when no partial exists).
     * Called on cancel, and by the resume loop to truncate a torn trailing
     * record back to an aligned offset before re-requesting.
     */
    suspend fun deletePartial(fileId: String, versionId: String)
}
