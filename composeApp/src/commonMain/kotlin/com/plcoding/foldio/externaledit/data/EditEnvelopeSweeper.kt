package com.plcoding.foldio.externaledit.data

import com.plcoding.foldio.core.domain.coroutines.DispatcherProvider
import com.plcoding.foldio.core.logging.FoldioLogger
import com.plcoding.foldio.externaledit.data.database.EditEnvelopeDao
import com.plcoding.foldio.externaledit.data.database.EditEnvelopeEntity
import com.plcoding.foldio.externaledit.domain.EditEnvelopeCacheStore
import com.plcoding.foldio.externaledit.domain.EnvelopeKey
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.min
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days

/**
 * Three-trigger eviction loop for the [EditEnvelopeCacheStore] warm cache
 * (ADR-026 §7). Sibling to [EditTempSweeper] but with a richer policy: orphan
 * cleanup + TTL with min-keep + adaptive-budget LRU.
 *
 * ## Triggers
 *
 *  1. **Cold-start** — bound as a Koin `createdAtStart` single (mirrors
 *     [EditTempSweeper]). `init` fires a fire-and-forget [applicationScope]
 *     `launch` on [DispatcherProvider.io], so app boot is never blocked.
 *
 *  2. **Daily background task** — platform-specific Worker (`PeriodicWorkRequest`
 *     on Android, `BGAppRefreshTask` on iOS) calls [sweep] on a ~24 h cadence
 *     so the cache shrinks even between app launches.
 *
 *  3. **Opportunistic post-write** — every cache write call site SHOULD invoke
 *     [maybeSweepIfOverBudget] on `applicationScope`. The check is cheap (a
 *     single `SELECT COALESCE(SUM(byteSize), 0)`) and runs the full sweep only
 *     when budget is exceeded, so the cache self-corrects between the daily
 *     triggers without holding up the write path.
 *
 * A process-wide [sweepMutex] serialises invocations so concurrent triggers
 * (cold-start racing the opportunistic check on first write, or two
 * background fires landing close together) don't fight over the same rows.
 *
 * ## Policy
 *
 * | Knob | Value | Why |
 * |---|---|---|
 * | DEFAULT_MAX_BYTES | 200 MB | Covers ~50 typical text/PDF/image files |
 * | HARD_MAX_BYTES | 1 GB | Hard ceiling — even one huge file can't blow it out |
 * | MIN_KEEP_ENTRIES | 12 | Floor — recently-used survive even if all are old |
 * | TTL_DAYS | 15 | Idle entries expire; min-keep prevents starving |
 * | Adaptive budget | min(HARD, max(DEFAULT, largest × 1.2)) | A large file pushes the budget upward so it doesn't get re-evicted next sweep |
 *
 * The 1.2 multiplier leaves ~20% headroom around the largest single entry so
 * the cache can still hold at least one other small file alongside the
 * dominant one. A 500 MB file → effective budget ~600 MB; a 1 GB+ file caps
 * at the hard max.
 *
 * ## Sweep algorithm
 *
 *  1. **Orphan cleanup** — Room rows whose file is gone (OS reclaim,
 *     manual delete, crash mid-write) and files whose Room row is gone (DAO
 *     deleteAll succeeded but the store side failed, or vice versa).
 *
 *  2. **TTL eviction** — drop entries idle for more than [TTL_DAYS] days, but
 *     never below [MIN_KEEP_ENTRIES] — the user's most-recently-used files
 *     survive even if they're all individually older than the TTL.
 *
 *  3. **Adaptive-budget LRU eviction** — after TTL, if `totalSize` still
 *     exceeds the [effectiveBudget] derived from the current largest entry,
 *     drop oldest-by-`lastAccessedAt` until we're under budget OR we hit
 *     MIN_KEEP_ENTRIES.
 *
 * Eviction is atomic per-row (delete the Room row inside a `NonCancellable`
 * block, then delete the file via the cache store which also uses
 * `NonCancellable`). On half-failure the next sweep's orphan pass cleans up.
 */
internal class EditEnvelopeSweeper(
    private val dao: EditEnvelopeDao,
    private val store: EditEnvelopeCacheStore,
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
                logger.warn(
                    tag = TAG,
                    message = "cold-start sweep failed",
                    throwable = e,
                )
            }
        }
    }

    /**
     * Full sweep pass. Safe to call concurrently — the [sweepMutex] serialises
     * invocations. Failures are caught and logged; the sweep is best-effort.
     */
    suspend fun sweep() {
        sweepMutex.withLock {
            withContext(dispatchers.io) {
                val now = clock.now().toEpochMilliseconds()
                val ttlCutoff = now - TTL_DAYS.days.inWholeMilliseconds

                val orphanCount = sweepOrphans()

                val afterOrphan = dao.allOrderedByLastAccessedAsc()
                val ttlEvicted = evictTtl(afterOrphan, ttlCutoff)

                val afterTtl = dao.allOrderedByLastAccessedAsc()
                val largest = afterTtl.maxOfOrNull { it.byteSize } ?: 0L
                val budget = effectiveBudget(largest)
                val budgetEvicted = evictUntilUnderBudget(afterTtl, budget)

                val finalRows = dao.count()
                val finalSize = dao.totalSize()
                logger.info(
                    tag = TAG,
                    message = "sweep done: rows=$finalRows totalSize=$finalSize budget=$budget " +
                        "orphans=$orphanCount ttl=$ttlEvicted lru=$budgetEvicted (ttlDays=$TTL_DAYS)",
                )
            }
        }
    }

    /**
     * Cheap-check trigger for write sites: if `totalSize > effectiveBudget`
     * given the current largest row, launch a full sweep on
     * [applicationScope]. Fire-and-forget; the caller's coroutine is not
     * held by the sweep work.
     */
    fun maybeSweepIfOverBudget() {
        applicationScope.launch(dispatchers.io) {
            try {
                val total = dao.totalSize()
                if (total <= DEFAULT_MAX_BYTES) {
                    // Below the floor — no need to compute adaptive budget.
                    return@launch
                }
                val largest = dao.allOrderedByLastAccessedAsc()
                    .maxOfOrNull { it.byteSize } ?: 0L
                val budget = effectiveBudget(largest)
                if (total > budget) {
                    logger.info(
                        tag = TAG,
                        message = "opportunistic sweep: total=$total > budget=$budget — running",
                    )
                    sweep()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                logger.warn(
                    tag = TAG,
                    message = "opportunistic sweep check failed",
                    throwable = e,
                )
            }
        }
    }

    /**
     * Bidirectional orphan cleanup. Returns the total number of orphan
     * entries reaped (files + rows).
     *
     *  - **Row without file** — Room row exists but `existsOnDisk` returns
     *    false. Either the OS reclaimed the file under storage pressure or
     *    a write crashed mid-rename. Drop the row; the entry is no longer
     *    useful.
     *  - **File without row** — file exists on disk but no matching Room
     *    row. Either `deleteAll()` succeeded on the DAO but the store
     *    failed, or vice versa, or a write committed the file but crashed
     *    before the row insert. Delete the file; without metadata we
     *    can't decrypt it anyway.
     */
    private suspend fun sweepOrphans(): Int {
        var count = 0
        val rows = dao.allOrderedByLastAccessedAsc()
        val rowKeys = HashSet<EnvelopeKey>(rows.size)
        for (row in rows) {
            rowKeys += EnvelopeKey(row.fileId, row.versionId)
            if (!store.existsOnDisk(row.fileId, row.versionId)) {
                withContext(NonCancellable) {
                    dao.delete(row.fileId, row.versionId)
                }
                count++
            }
        }
        val diskKeys = store.listOnDiskKeys()
        for (key in diskKeys) {
            if (key !in rowKeys) {
                withContext(NonCancellable) {
                    store.delete(key.fileId, key.versionId)
                }
                count++
            }
        }
        return count
    }

    /**
     * Drop entries older than [ttlCutoff] but preserve [MIN_KEEP_ENTRIES] most
     * recent rows even if they too are older. Iteration order is
     * oldest-first; the floor stops the loop once `rowsRemaining` reaches
     * MIN_KEEP.
     */
    private suspend fun evictTtl(rows: List<EditEnvelopeEntity>, ttlCutoff: Long): Int {
        if (rows.size <= MIN_KEEP_ENTRIES) return 0
        var remaining = rows.size
        var evicted = 0
        for (row in rows) {
            if (remaining <= MIN_KEEP_ENTRIES) break
            if (row.lastAccessedAt >= ttlCutoff) break // ordered ASC; rest are newer
            evictEntry(row)
            remaining--
            evicted++
        }
        return evicted
    }

    /**
     * After TTL, if `sum(byteSize)` still exceeds [budget], drop oldest-by-
     * lastAccessedAt rows until we're under OR until we hit MIN_KEEP.
     */
    private suspend fun evictUntilUnderBudget(
        rows: List<EditEnvelopeEntity>,
        budget: Long,
    ): Int {
        var total = rows.sumOf { it.byteSize }
        if (total <= budget) return 0
        var remaining = rows.size
        var evicted = 0
        for (row in rows) {
            if (total <= budget || remaining <= MIN_KEEP_ENTRIES) break
            evictEntry(row)
            total -= row.byteSize
            remaining--
            evicted++
        }
        return evicted
    }

    /**
     * Single-row eviction: drop the Room row first, then the file. Both
     * sides run in [NonCancellable] so a cancellation racing the eviction
     * can't leave the cache in a half-evicted state — orphans are still
     * possible if the second side throws, but the next orphan sweep will
     * clean up.
     */
    private suspend fun evictEntry(row: EditEnvelopeEntity) {
        withContext(NonCancellable) {
            try {
                dao.delete(row.fileId, row.versionId)
                store.delete(row.fileId, row.versionId)
            } catch (e: CancellationException) {
                // NonCancellable absorbs caller cancellation; defensive.
                throw e
            } catch (e: Throwable) {
                logger.warn(
                    tag = TAG,
                    message = "evict ${row.fileId}/${row.versionId} failed",
                    throwable = e,
                )
            }
        }
    }

    internal companion object {
        const val TAG: String = "EditEnvelopeSweeper"

        /** Lower bound on the effective budget. */
        const val DEFAULT_MAX_BYTES: Long = 200L * 1024 * 1024 // 200 MB

        /** Upper bound — even a single huge file can't push the budget past this. */
        const val HARD_MAX_BYTES: Long = 1L * 1024 * 1024 * 1024 // 1 GB

        /** Floor — never evict below this many entries (preserves MRU). */
        const val MIN_KEEP_ENTRIES: Int = 12

        /** Idle-time TTL in days. */
        const val TTL_DAYS: Long = 15L

        /**
         * Adaptive budget formula — the budget grows to accommodate a
         * recently-cached large file (so a single 300 MB entry doesn't get
         * re-evicted on the next sweep), capped by [HARD_MAX_BYTES].
         *
         * 1.2× multiplier on the largest entry leaves ~20% headroom so the
         * cache can hold at least one other small file alongside the
         * dominant one.
         */
        fun effectiveBudget(largestEntrySize: Long): Long =
            min(
                HARD_MAX_BYTES,
                max(DEFAULT_MAX_BYTES, (largestEntrySize.toDouble() * 1.2).toLong()),
            )
    }
}
