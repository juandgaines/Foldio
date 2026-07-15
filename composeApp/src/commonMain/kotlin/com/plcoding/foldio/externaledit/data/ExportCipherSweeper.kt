package com.plcoding.foldio.externaledit.data

import com.plcoding.foldio.core.database.ExportJobDao
import com.plcoding.foldio.core.domain.coroutines.DispatcherProvider
import com.plcoding.foldio.core.logging.FoldioLogger
import com.plcoding.foldio.externaledit.domain.ExportCipherStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours

/**
 * Cold-start orphan sweep for `export_cipher/`, and the reaper behind Settings →
 * Clear cache. Mirrors `UploadTempCipherSweeper` (ADR-013 §Consequences, Gap C).
 *
 * Export staging had no reaper at all. Both engines delete their blob in a
 * `finally` on the happy path *and* on failure, but a `finally` cannot run
 * through hard process death (force-quit, OOM kill, reboot). The orphan that
 * leaves is ciphertext under a durable, non-evictable dir: the OS won't reclaim
 * it, no code path revisits it, and — before this change — Clear cache couldn't
 * see it either. It simply accumulated for the life of the install.
 *
 * ## Never delete a live export's ciphertext
 * The staged blob is the export's *only* copy of the bytes between "download
 * landed" and "decrypt finished"; reaping one strands a job the user is waiting
 * on. Two independent guards, because neither is sufficient alone:
 *
 *  1. **Live-row check** — skip any blob referenced by [ExportJobDao.pending]
 *     (`AWAITING_BYTES` / `AWAITING_DECRYPT`). Load-bearing on iOS, where the
 *     transfer runs in an out-of-process background `NSURLSession`: a job can sit
 *     `AWAITING_DECRYPT` across launches waiting for the foreground resume scan,
 *     so it can legitimately be *arbitrarily old* and age alone would eat it.
 *  2. **Age floor** ([SAFETY_FLOOR]) — covers the window between staging the file
 *     and committing its row, where a live blob has no row to find yet. This is
 *     the *only* guard on Android, which stages an anonymous `<uuid>.bin` and
 *     writes no `export_jobs` row (its queue is WorkManager's). That is safe
 *     because an Android export is Worker-bounded and cannot outlive the floor by
 *     an order of magnitude — but it is why the floor must not be tuned down.
 *
 * Consequence: a sub-[SAFETY_FLOOR] orphan survives one Clear cache. It is
 * indistinguishable from a live Android export at that moment, and the next
 * cold-start sweep collects it — the right trade against killing a running export.
 *
 * On Android `pending()` is always empty (Android never writes `export_jobs`), so
 * guard 1 degrades to a no-op there rather than to something unsafe.
 *
 * Everything is best-effort and never throws: a failed reap just leaves the
 * garbage for the next boot. Deletion runs under [NonCancellable] so a process
 * teardown racing the sweep can't tear a delete half-way.
 */
internal class ExportCipherSweeper(
    private val exportJobDao: ExportJobDao,
    private val exportCipherStore: ExportCipherStore,
    private val applicationScope: CoroutineScope,
    private val dispatchers: DispatcherProvider,
    private val logger: FoldioLogger,
    private val clock: Clock = Clock.System,
) {

    private val sweepMutex = Mutex()

    init {
        applicationScope.launch(dispatchers.io) {
            try {
                sweep()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                logger.warn(tag = TAG, message = "cold-start sweep failed", throwable = e)
            }
        }
    }

    /**
     * Reaps every staged blob that no live export job owns and that is older than
     * [SAFETY_FLOOR]. Returns the number deleted. The mutex makes a Clear cache
     * racing the cold-start sweep safe (both entry points land here).
     */
    suspend fun sweep(): Int = sweepMutex.withLock {
        withContext(dispatchers.io) {
            val now = clock.now().toEpochMilliseconds()
            // Match on cipherPath, not jobId: the blob is named <jobId>.bin on iOS
            // but <uuid>.bin on Android, so the stored path is the only shared link.
            val liveHandles = exportJobDao.pending()
                .mapNotNull { it.cipherPath }
                .toHashSet()
            var count = 0
            for (handle in exportCipherStore.listHandles()) {
                if (handle in liveHandles) continue
                val lastModified = exportCipherStore.lastModifiedEpochMs(handle) ?: continue
                if (now - lastModified < SAFETY_FLOOR.inWholeMilliseconds) continue
                withContext(NonCancellable) {
                    try {
                        exportCipherStore.delete(handle)
                        count++
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Throwable) {
                        // No file name in the log — it embeds a jobId (SEC-002).
                        logger.warn(tag = TAG, message = "orphan blob delete failed", throwable = e)
                    }
                }
            }
            logger.info(tag = TAG, message = "sweep done: orphanBlobs=$count")
            count
        }
    }

    private companion object {
        const val TAG = "ExportCipherSweeper"

        /**
         * A blob younger than this is never treated as an orphan — it covers the
         * window between staging and the `export_jobs` upsert, and on Android it
         * is the sole thing standing between the sweep and a live export.
         */
        val SAFETY_FLOOR = 1.hours
    }
}
