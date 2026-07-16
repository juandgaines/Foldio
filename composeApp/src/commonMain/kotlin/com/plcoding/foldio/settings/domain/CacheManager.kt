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
 * Only transient, regenerable artifacts:
 * - **Warm edit-envelope cache** (ADR-026) — ciphertext of a version the user
 *   recently opened, plus its Room rows. Under an OS-reclaimable cache dir
 *   (`Context.cacheDir` / `NSCachesDirectory`) precisely because losing it is
 *   harmless — the next open re-fetches and re-decrypts.
 * - **Edit temp** (`noBackupFilesDir/edit_temp`, ADR-020, Android) — the
 *   decrypted working copy left behind by an external editor.
 * - **Orphaned export staging ciphertext** (`export_cipher`) — blobs whose
 *   export died with the process; reaped via `ExportCipherSweeper`.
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
 * - **In-flight export staging ciphertext** — same reasoning: an `export_cipher`
 *   blob a live export job still owns is that export's only copy, so the reap
 *   spares it and only orphans go.
 * - **The encrypted Room database / session tokens** — durable app state.
 */
interface CacheManager {

    /**
     * Reactive size in bytes of the evictable cache, for the
     * "Clear cache (X MB)" row. Emits the current size on collection and a
     * freshly measured size after [clearCache] succeeds, so the row updates
     * without the ViewModel re-querying. Emits `0` when the cache dirs are
     * absent or empty.
     *
     * Backed by an internally-refreshed state rather than a live filesystem
     * watcher: cache writes aren't observed, so the value is a snapshot taken on
     * first collection and re-taken after each clear. A passive cache row does
     * not warrant an inotify / FSEvents watcher.
     */
    val cacheSizeBytes: Flow<Long>

    /**
     * Re-snapshots the on-disk cache size and re-emits it on [cacheSizeBytes].
     * Because warm-cache / export writes aren't observed by a filesystem watcher,
     * the [cacheSizeBytes] snapshot goes stale after a file is opened/edited; the
     * Settings host calls this on screen resume so the "Clear cache (X)" row and
     * the storage breakdown reflect the current footprint. Best-effort: a failed
     * read leaves the last value in place rather than throwing.
     */
    suspend fun refreshSize()

    /**
     * Reaps the evictable cache content and re-emits the resulting size on
     * [cacheSizeBytes] — typically `0`, but may retain bytes owned by an
     * in-flight export (see above). Idempotent — clearing an empty cache succeeds.
     *
     * Returns [EmptyResult]: the clear itself is best-effort (a partial delete
     * still frees space and the next attempt finishes the job), so the failure
     * arm is reserved for the genuinely unexpected (e.g. an IO error walking the
     * tree) to let the ViewModel surface a recoverable snackbar.
     */
    suspend fun clearCache(): EmptyResult<DataError>
}
