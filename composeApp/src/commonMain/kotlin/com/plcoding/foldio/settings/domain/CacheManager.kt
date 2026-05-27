package com.plcoding.foldio.settings.domain

/**
 * Computes and clears the app's *evictable* on-device cache for the Settings →
 * Storage · "Clear cache" action.
 *
 * ## What counts as evictable cache
 *
 * Only transient, regenerable artifacts: the decrypt-on-access plaintext /
 * preview cache (R5.4 / ADR-019) produced when opening or previewing an
 * encrypted file. These live under an OS-reclaimable cache directory
 * (`Context.cacheDir` / `NSCachesDirectory`) precisely because losing them is
 * harmless — the next open re-fetches the ciphertext and re-decrypts.
 *
 * ## What is explicitly NOT touched
 *
 * - **Offline downloads** — user-pinned files for offline access. These are
 *   managed (and evicted) from the Offline Files screen, never by Clear Cache,
 *   so a clear-cache tap can't silently break offline availability
 *   (CLAUDE.md §Offline / §Data Durability).
 * - **In-flight upload temp ciphertext** — the resumable
 *   [com.plcoding.foldio.upload.data.TempCipherStore] lives under `filesDir` /
 *   `NSDocumentDirectory` specifically so the OS can't reclaim it mid-upload;
 *   clearing it would corrupt an active upload.
 * - **The encrypted Room database / session tokens** — durable app state.
 *
 * Both methods dispatch their blocking file IO onto an IO dispatcher internally,
 * so callers (the Settings ViewModel) may invoke them from any context.
 */
interface CacheManager {

    /**
     * Total size in bytes of the evictable cache. `0` when the cache directory
     * is absent or empty. Cheap enough to call on screen load to render the
     * "Clear cache (X MB)" label.
     */
    suspend fun evictableCacheSize(): Long

    /**
     * Deletes all evictable cache content. Idempotent — clearing an
     * already-empty cache is a no-op success. Returns the number of bytes
     * reclaimed so the ViewModel can confirm the freed amount to the user.
     */
    suspend fun clearCache(): Long
}
