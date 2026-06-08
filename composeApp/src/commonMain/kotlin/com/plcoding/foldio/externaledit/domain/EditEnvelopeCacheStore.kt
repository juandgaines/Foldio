package com.plcoding.foldio.externaledit.domain

/**
 * Transient encrypted-at-rest store for **edit-warmed** ciphertext envelopes
 * (ADR-026). Sibling to [com.plcoding.foldio.downloads.domain.DownloadCacheStore]
 * with deliberately weaker durability semantics — populated as a side-effect
 * of every successful [com.plcoding.foldio.externaledit.data.ExternalEditCoordinator.resolvePlaintext]
 * network leg, freely reclaimable by the OS under storage pressure, swept
 * by [EditEnvelopeSweeper] on three triggers (cold-start + daily background
 * task + opportunistic post-write).
 *
 * The contrast with `DownloadCacheStore`:
 *
 * | Cache | Storage | Populated by | Eviction |
 * |---|---|---|---|
 * | Persistent (`DownloadCacheStore`) | `filesDir/download_cipher_cache/` | Explicit Download action | User-only |
 * | **Warm (this interface)** | `cacheDir/edit_envelope_cache/` | Side-effect of resolvePlaintext network leg | OS auto-reclaim + sweeper + Settings "Clear cache" |
 *
 * The two caches are **intent-driven**, not implementation-driven. Persistent
 * stays put until the user explicitly evicts (or uninstalls). Warm is
 * re-derivable — if it disappears, the next Edit-open falls through to the
 * network leg and re-populates.
 *
 * Keyed by `(fileId, versionId)` — same shape as `DownloadCacheStore`. The
 * stored bytes are the already-encrypted ZK envelope (per-chunk
 * `nonce ‖ ciphertext ‖ tag`), never plaintext. The plaintext is produced on
 * access through `FileContentResolver` / `FileDecryptor`, never persisted.
 *
 * Production wiring:
 *  - Android — `AndroidEditEnvelopeCacheStore` under
 *    `Context.cacheDir/edit_envelope_cache/<fileId>_<versionId>.bin`.
 *  - iOS — `IosEditEnvelopeCacheStore` under
 *    `NSCachesDirectory/edit_envelope_cache/<fileId>_<versionId>.bin`.
 *
 * `cacheDir` / `NSCachesDirectory` (NOT `filesDir` / `NSDocumentDirectory`)
 * because:
 * - These bytes are re-derivable from the server's `/download-url` endpoint.
 *   Reclaim is safe — worst case the next Edit-open re-downloads.
 * - OS-managed low-storage reclaim sweep is the first line of eviction; the
 *   in-app sweeper (TTL + LRU) is a second line that runs on a daily cadence.
 *
 * Threat model — see ADR-026 §3 for why persisting `wrappedDek` alongside
 * `(fileId, versionId)` in the parallel Room table is safe (masterKey
 * threat boundary + SQLCipher + app-private filesystem).
 */
interface EditEnvelopeCacheStore {

    /**
     * Writes the full ciphertext [envelope] for `(fileId, versionId)`,
     * replacing any prior bytes for the same key. Atomic via temp-file
     * rename so a SAF-cancellation racing with the write can't leave a
     * truncated envelope on disk.
     *
     * Returns the opaque handle (absolute `file://…` path) — paired in Room
     * with the row at `edit_envelope_cache.fileId/versionId`.
     */
    suspend fun write(fileId: String, versionId: String, envelope: ByteArray): String

    /**
     * Reads the full cached envelope back. Returns null if nothing is
     * cached for `(fileId, versionId)` (never written, swept, or
     * OS-reclaimed). Callers MUST handle null by falling through to either
     * the persistent cache or the network leg.
     */
    suspend fun read(fileId: String, versionId: String): ByteArray?

    /** Fast existence check used by [EditEnvelopeSweeper] to find Room rows whose file is gone. */
    suspend fun existsOnDisk(fileId: String, versionId: String): Boolean

    /** Cached envelope size in bytes, or null if absent. */
    suspend fun size(fileId: String, versionId: String): Long?

    /** Deletes the cached envelope for `(fileId, versionId)`. Idempotent. */
    suspend fun delete(fileId: String, versionId: String)

    /**
     * Deletes every cached envelope for [fileId] across all versions.
     * Idempotent. Used by
     * [com.plcoding.foldio.externaledit.data.EditEnvelopeAligner.onItemDeleted]
     * when an item is removed server-side — every version-keyed file in
     * the warm cache dir for that fileId is dead weight.
     */
    suspend fun deleteByFileId(fileId: String)

    /**
     * Drops every cached envelope and the directory itself. Used by the
     * Settings "Clear cache" action — persistent downloads are untouched.
     * Idempotent.
     */
    suspend fun deleteAll()

    /**
     * Lists `(fileId, versionId)` keys for every file currently on disk in
     * the cache dir. Used by [EditEnvelopeSweeper] to find orphan files
     * whose Room row has been deleted (e.g. the OS reclaimed the file but
     * the Room row survived, or vice versa).
     */
    suspend fun listOnDiskKeys(): Set<EnvelopeKey>
}

/** Composite key for entries in [EditEnvelopeCacheStore]. */
data class EnvelopeKey(val fileId: String, val versionId: String)
