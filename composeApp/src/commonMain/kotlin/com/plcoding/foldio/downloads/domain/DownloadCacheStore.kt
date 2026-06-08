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
}
