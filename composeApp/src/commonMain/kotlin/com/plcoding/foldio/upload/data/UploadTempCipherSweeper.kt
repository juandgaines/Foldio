package com.plcoding.foldio.upload.data

import com.plcoding.foldio.conflicts.domain.ConflictRepository
import com.plcoding.foldio.core.domain.coroutines.DispatcherProvider
import com.plcoding.foldio.core.logging.FoldioLogger
import com.plcoding.foldio.upload.data.database.PendingUploadDao
import com.plcoding.foldio.upload.data.database.PendingUploadEntity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant

/**
 * Cold-start orphan sweep for `upload_temp_cipher/` (ADR-013 §Consequences,
 * Gap C). The upload temp store has no automatic reaper, so two kinds of
 * garbage accumulate forever:
 *
 *  1. **Orphan blobs** — a `.bin` whose `pending_uploads` row vanished (a
 *     crash between `tempCipherStore.allocate` and the row upsert, or a
 *     `dao.delete` that succeeded while `tempCipherStore.delete` threw).
 *  2. **Expired conflict rows** — `AWAITING_CONFLICT_RESOLUTION` rows past
 *     their 30-day `expiresAt` (ADR-025) whose blob + row + `conflicts` row
 *     are never cleaned because the user walked away from the decision.
 *
 * Mirrors `EditEnvelopeSweeper`: a single `createdAtStart` Koin binding fires
 * the cold-start sweep once per process launch on both platforms; everything
 * is best-effort and never throws (a failed reap just leaves the garbage for
 * the next boot). Eviction runs under [NonCancellable] so a process teardown
 * racing the sweep can't tear a delete half-way.
 */
internal class UploadTempCipherSweeper(
    private val pendingUploadDao: PendingUploadDao,
    // Touch the conflicts feature through its domain interface (ConflictRepository),
    // not its DAO. Safe to inject directly despite this being a `createdAtStart`
    // single: the only back-edge is ConflictRepository -> UploadRepository, and
    // UploadRepository takes ITS ConflictRepository as a `{ get() }` provider, so
    // no construction cycle forms.
    private val conflictRepository: ConflictRepository,
    private val tempCipherStore: TempCipherStore,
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

    suspend fun sweep() {
        sweepMutex.withLock {
            withContext(dispatchers.io) {
                // The two passes operate on DISJOINT sets — orphan blobs have NO
                // pending_uploads row; expired-AWAITING blobs always have one — so
                // there is no double-delete hazard. Run them concurrently; a
                // structured `coroutineScope` cancels the sibling + propagates if
                // either throws.
                coroutineScope {
                    val orphans = async { sweepOrphanBlobs() }
                    val expired = async { sweepExpiredAwaiting() }
                    logger.info(
                        tag = TAG,
                        message = "sweep done: orphanBlobs=${orphans.await()} " +
                            "expiredAwaiting=${expired.await()}",
                    )
                }
            }
        }
    }

    /**
     * Deletes blobs on disk whose handle is not referenced by ANY
     * `pending_uploads` row, but only once they are older than [SAFETY_FLOOR]
     * — a blob written by an in-flight `allocate()` whose row upsert hasn't
     * committed yet is not an orphan, just young.
     */
    private suspend fun sweepOrphanBlobs(): Int {
        val now = clock.now().toEpochMilliseconds()
        // Match on temporaryCipherFilePath, NOT uploadId: the temp file is
        // named tmp-<fileId>.bin while the pending_uploads PK is the server
        // uploadId — the only reliable link is the stored handle.
        val activeHandles = pendingUploadDao.findAll()
            .map { it.temporaryCipherFilePath }
            .toHashSet()
        var count = 0
        for (handle in tempCipherStore.listHandles()) {
            if (handle in activeHandles) continue
            val lastModified = tempCipherStore.lastModifiedEpochMs(handle) ?: continue
            if (now - lastModified < SAFETY_FLOOR.inWholeMilliseconds) continue
            withContext(NonCancellable) {
                try {
                    tempCipherStore.delete(handle)
                    count++
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    logger.warn(tag = TAG, message = "orphan blob delete failed: $handle", throwable = e)
                }
            }
        }
        return count
    }

    /**
     * Enforces the 30-day TTL on `AWAITING_CONFLICT_RESOLUTION` rows
     * (`expiresAt` is the absolute deadline stamped at quarantine time). Past
     * the deadline, wipe the preserved blob + the row + the matching
     * `conflicts` row (joined by fileId). Purely local — no server call (the
     * session is long gone).
     */
    private suspend fun sweepExpiredAwaiting(): Int {
        val now = clock.now()
        var count = 0
        val awaiting = pendingUploadDao.findAllByStatus(
            PendingUploadEntity.STATUS_AWAITING_CONFLICT_RESOLUTION,
        )
        for (row in awaiting) {
            val expiresAt = parseInstantOrNull(row.expiresAt) ?: continue
            if (expiresAt >= now) continue
            withContext(NonCancellable) {
                try {
                    tempCipherStore.delete(row.temporaryCipherFilePath)
                    pendingUploadDao.delete(row.uploadId)
                    conflictRepository.deleteConflict(row.fileId)
                    count++
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    logger.warn(
                        tag = TAG,
                        message = "expired AWAITING cleanup failed: ${row.uploadId}",
                        throwable = e,
                    )
                }
            }
        }
        return count
    }

    private fun parseInstantOrNull(value: String): Instant? =
        try {
            Instant.parse(value)
        } catch (e: IllegalArgumentException) {
            logger.warn(tag = TAG, message = "unparseable expiresAt: $value", throwable = e)
            null
        }

    private companion object {
        const val TAG = "UploadTempSweeper"

        /**
         * A blob younger than this is never treated as an orphan — it covers
         * the window between `allocate()` and the `pending_uploads` upsert.
         */
        val SAFETY_FLOOR = 1.hours
    }
}
