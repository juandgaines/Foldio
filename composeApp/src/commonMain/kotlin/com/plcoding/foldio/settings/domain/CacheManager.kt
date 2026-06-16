package com.plcoding.foldio.settings.domain

import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.EmptyResult
import kotlinx.coroutines.flow.Flow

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
 */
interface CacheManager {

    /**
     * Reactive size in bytes of the evictable cache, for the
     * "Clear cache (X MB)" row. Emits the current size on collection and a fresh
     * `0` after [clearCache] succeeds, so the row updates without the ViewModel
     * re-querying. Emits `0` when the cache directory is absent or empty.
     *
     * Backed by an internally-refreshed state rather than a live filesystem
     * watcher: decrypt-on-access writes aren't observed, so the value is a
     * snapshot taken on first collection and re-taken after each clear. A
     * passive cache row does not warrant an inotify / FSEvents watcher.
     */
    val cacheSizeBytes: Flow<Long>

    /**
     * Re-snapshots the on-disk cache size and re-emits it on [cacheSizeBytes].
     * Because decrypt/warm-cache writes aren't observed by a filesystem watcher,
     * the [cacheSizeBytes] snapshot goes stale after a file is opened/edited; the
     * Settings host calls this on screen resume so the "Clear cache (X)" row and
     * the storage breakdown reflect the current footprint. Best-effort: a failed
     * read leaves the last value in place rather than throwing.
     */
    suspend fun refreshSize()

    /**
     * Deletes all evictable cache content and re-emits the new size (`0`) on
     * [cacheSizeBytes]. Idempotent — clearing an already-empty cache succeeds.
     *
     * Returns [EmptyResult]: the clear itself is best-effort (a partial delete
     * still frees space and the next attempt finishes the job), so the failure
     * arm is reserved for the genuinely unexpected (e.g. an IO error walking the
     * tree) to let the ViewModel surface a recoverable snackbar.
     */
    suspend fun clearCache(): EmptyResult<DataError>
}
