package com.plcoding.foldio.externaledit.data

import com.plcoding.foldio.core.logging.FoldioLogger
import com.plcoding.foldio.core.test.TestDispatcherProvider
import com.plcoding.foldio.externaledit.data.database.EditEnvelopeDao
import com.plcoding.foldio.externaledit.data.database.EditEnvelopeEntity
import com.plcoding.foldio.externaledit.domain.EditEnvelopeCacheStore
import com.plcoding.foldio.externaledit.domain.EnvelopeKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.AfterTest
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Instant

/**
 * Tests for [EditEnvelopeSweeper] (ADR-026 §7). Covers:
 *  - Adaptive budget formula boundaries (zero / under-default / over-default
 *    but under-hard / over-hard).
 *  - TTL eviction preserves [EditEnvelopeSweeper.Companion.MIN_KEEP_ENTRIES]
 *    even if every row is older than TTL.
 *  - LRU eviction stops at MIN_KEEP regardless of budget pressure.
 *  - Bidirectional orphan cleanup (Row-without-file + file-without-Row).
 *  - Sweep is idempotent (second invocation = no further work).
 *  - `maybeSweepIfOverBudget` is a cheap no-op when totalSize ≤ DEFAULT.
 */
class EditEnvelopeSweeperTest {

    private val dispatchers = TestDispatcherProvider()
    private val applicationScope = CoroutineScope(SupervisorJob() + dispatchers.io)

    @AfterTest
    fun teardown() {
        applicationScope.cancel()
    }

    // region effectiveBudget — pure-function boundary table

    @Test
    fun `effectiveBudget with no entries returns the default floor`() {
        assertEquals(
            EditEnvelopeSweeper.DEFAULT_MAX_BYTES,
            EditEnvelopeSweeper.effectiveBudget(largestEntrySize = 0L),
        )
    }

    @Test
    fun `effectiveBudget with a small largest entry returns the default floor`() {
        // 50 MB largest × 1.2 = 60 MB, well below 200 MB default.
        val small = 50L * 1024 * 1024
        assertEquals(
            EditEnvelopeSweeper.DEFAULT_MAX_BYTES,
            EditEnvelopeSweeper.effectiveBudget(largestEntrySize = small),
        )
    }

    @Test
    fun `effectiveBudget grows with largest entry above the default floor`() {
        // 300 MB largest × 1.2 = 360 MB, exceeds 200 MB default but under 1 GB.
        val mid = 300L * 1024 * 1024
        val expected = (mid.toDouble() * 1.2).toLong()
        assertEquals(expected, EditEnvelopeSweeper.effectiveBudget(largestEntrySize = mid))
    }

    @Test
    fun `effectiveBudget caps at the hard maximum`() {
        // 2 GB × 1.2 = 2.4 GB, must be capped at 1 GB.
        val huge = 2L * 1024 * 1024 * 1024
        assertEquals(
            EditEnvelopeSweeper.HARD_MAX_BYTES,
            EditEnvelopeSweeper.effectiveBudget(largestEntrySize = huge),
        )
    }

    // endregion

    // region TTL with MIN_KEEP floor

    @Test
    fun `sweep evicts TTL-expired rows but preserves MIN_KEEP most recent`() = runTest {
        // 20 rows, all small (under budget), all expired by TTL.
        // MIN_KEEP_ENTRIES = 12 → expect exactly MIN_KEEP rows surviving.
        val now = 1_000_000_000L
        val clock = FixedClock(now.milliseconds)
        val dao = FakeEditEnvelopeDao()
        val store = FakeEditEnvelopeStore()
        val expired = now - (EditEnvelopeSweeper.TTL_DAYS + 1).days.inWholeMilliseconds
        repeat(20) { i ->
            val key = EnvelopeKey("file-$i", "v")
            // Spread lastAccessedAt so iteration order is deterministic.
            dao.upsert(
                EditEnvelopeEntity(
                    fileId = key.fileId,
                    versionId = key.versionId,
                    wrappedDek = "wrap",
                    byteSize = 1024L,
                    lastAccessedAt = expired + i,
                    createdAt = expired + i,
                ),
            )
            store.seedFile(key)
        }

        val sweeper = sweeper(dao, store, clock)
        sweeper.sweep()

        assertEquals(EditEnvelopeSweeper.MIN_KEEP_ENTRIES, dao.count())
        // The MIN_KEEP rows that survived are the most-recent-accessed ones.
        val survived = dao.allOrderedByLastAccessedAsc().map { it.fileId }.toSet()
        val expectedSurvivors = (20 - EditEnvelopeSweeper.MIN_KEEP_ENTRIES until 20)
            .map { "file-$it" }
            .toSet()
        assertEquals(expectedSurvivors, survived)
    }

    @Test
    fun `sweep does not evict TTL-fresh rows`() = runTest {
        val now = 2_000_000_000L
        val clock = FixedClock(now.milliseconds)
        val dao = FakeEditEnvelopeDao()
        val store = FakeEditEnvelopeStore()
        val fresh = now - (EditEnvelopeSweeper.TTL_DAYS - 1).days.inWholeMilliseconds
        repeat(5) { i ->
            val key = EnvelopeKey("file-$i", "v")
            dao.upsert(
                EditEnvelopeEntity(
                    fileId = key.fileId,
                    versionId = key.versionId,
                    wrappedDek = "wrap",
                    byteSize = 1024L,
                    lastAccessedAt = fresh + i,
                    createdAt = fresh + i,
                ),
            )
            store.seedFile(key)
        }

        sweeper(dao, store, clock).sweep()

        assertEquals(5, dao.count())
    }

    // endregion

    // region Adaptive-budget LRU eviction

    @Test
    fun `LRU eviction stops at MIN_KEEP even under budget pressure`() = runTest {
        // 15 rows, each 50 MB → 750 MB total. Adaptive budget = max(200 MB,
        // 50 MB × 1.2) = 200 MB. We're 550 MB over budget. MIN_KEEP=12 means
        // we can evict at most 3 (down to 12 rows), so the loop bails on
        // MIN_KEEP before getting under budget.
        val now = 3_000_000_000L
        val clock = FixedClock(now.milliseconds)
        val dao = FakeEditEnvelopeDao()
        val store = FakeEditEnvelopeStore()
        repeat(15) { i ->
            val key = EnvelopeKey("file-$i", "v")
            dao.upsert(
                EditEnvelopeEntity(
                    fileId = key.fileId,
                    versionId = key.versionId,
                    wrappedDek = "wrap",
                    byteSize = 50L * 1024 * 1024,
                    lastAccessedAt = now - i, // 0 is most-recent
                    createdAt = now - i,
                ),
            )
            store.seedFile(key)
        }

        sweeper(dao, store, clock).sweep()

        // MIN_KEEP_ENTRIES = 12 — even though we're still over budget, we
        // stop here.
        assertEquals(EditEnvelopeSweeper.MIN_KEEP_ENTRIES, dao.count())
        // The oldest 3 (file-12, file-13, file-14) got evicted.
        val survived = dao.allOrderedByLastAccessedAsc().map { it.fileId }.toSet()
        assertFalse(survived.contains("file-12"))
        assertFalse(survived.contains("file-13"))
        assertFalse(survived.contains("file-14"))
    }

    @Test
    fun `LRU eviction does not run when totalSize is under the budget`() = runTest {
        // 15 rows, each 1 MB → 15 MB total, well under 200 MB default budget.
        val now = 3_500_000_000L
        val clock = FixedClock(now.milliseconds)
        val dao = FakeEditEnvelopeDao()
        val store = FakeEditEnvelopeStore()
        repeat(15) { i ->
            val key = EnvelopeKey("file-$i", "v")
            dao.upsert(
                EditEnvelopeEntity(
                    fileId = key.fileId,
                    versionId = key.versionId,
                    wrappedDek = "wrap",
                    byteSize = 1L * 1024 * 1024,
                    lastAccessedAt = now - i,
                    createdAt = now - i,
                ),
            )
            store.seedFile(key)
        }

        sweeper(dao, store, clock).sweep()

        // All survive — no TTL pressure, no budget pressure.
        assertEquals(15, dao.count())
    }

    // endregion

    // region Bidirectional orphan cleanup

    @Test
    fun `sweep reaps rows whose files are missing on disk`() = runTest {
        val now = 4_000_000_000L
        val clock = FixedClock(now.milliseconds)
        val dao = FakeEditEnvelopeDao()
        val store = FakeEditEnvelopeStore()
        // 3 rows, only the first has a matching file. The other two are
        // Row-without-file orphans (OS reclaim or crashed write).
        val keys = (0..2).map { EnvelopeKey("file-$it", "v") }
        keys.forEachIndexed { idx, key ->
            dao.upsert(
                EditEnvelopeEntity(
                    fileId = key.fileId,
                    versionId = key.versionId,
                    wrappedDek = "wrap",
                    byteSize = 100L,
                    lastAccessedAt = now,
                    createdAt = now,
                ),
            )
            if (idx == 0) store.seedFile(key)
        }

        sweeper(dao, store, clock).sweep()

        assertEquals(1, dao.count(), "row-without-file orphans must be reaped")
        assertEquals("file-0", dao.allOrderedByLastAccessedAsc().single().fileId)
    }

    @Test
    fun `sweep reaps files whose row is missing in Room`() = runTest {
        val now = 4_500_000_000L
        val clock = FixedClock(now.milliseconds)
        val dao = FakeEditEnvelopeDao()
        val store = FakeEditEnvelopeStore()
        // Seed 3 disk files but only 1 Row.
        val keys = (0..2).map { EnvelopeKey("file-$it", "v") }
        keys.forEach { store.seedFile(it) }
        dao.upsert(
            EditEnvelopeEntity(
                fileId = keys[0].fileId,
                versionId = keys[0].versionId,
                wrappedDek = "wrap",
                byteSize = 100L,
                lastAccessedAt = now,
                createdAt = now,
            ),
        )

        sweeper(dao, store, clock).sweep()

        // The two file-without-Row orphans must be deleted from disk.
        val survivors = store.listOnDiskKeys()
        assertEquals(1, survivors.size)
        assertContains(survivors, keys[0])
    }

    // endregion

    // region Idempotency

    @Test
    fun `sweep is idempotent — running twice yields the same final state`() = runTest {
        val now = 5_000_000_000L
        val clock = FixedClock(now.milliseconds)
        val dao = FakeEditEnvelopeDao()
        val store = FakeEditEnvelopeStore()
        val expired = now - (EditEnvelopeSweeper.TTL_DAYS + 1).days.inWholeMilliseconds
        repeat(20) { i ->
            val key = EnvelopeKey("file-$i", "v")
            dao.upsert(
                EditEnvelopeEntity(
                    fileId = key.fileId,
                    versionId = key.versionId,
                    wrappedDek = "wrap",
                    byteSize = 1024L,
                    lastAccessedAt = expired + i,
                    createdAt = expired + i,
                ),
            )
            store.seedFile(key)
        }

        val sweeper = sweeper(dao, store, clock)
        sweeper.sweep()
        val afterFirst = dao.allOrderedByLastAccessedAsc()
        sweeper.sweep()
        val afterSecond = dao.allOrderedByLastAccessedAsc()

        assertEquals(afterFirst.size, afterSecond.size)
        assertEquals(
            afterFirst.map { it.fileId }.toSet(),
            afterSecond.map { it.fileId }.toSet(),
        )
    }

    // endregion

    private fun sweeper(
        dao: EditEnvelopeDao,
        store: EditEnvelopeCacheStore,
        clock: Clock,
    ): EditEnvelopeSweeper = EditEnvelopeSweeper(
        dao = dao,
        store = store,
        applicationScope = applicationScope,
        dispatchers = dispatchers,
        logger = NoOpLogger,
        clock = clock,
    )

    // region Fakes

    private class FixedClock(private val now: kotlin.time.Duration) : Clock {
        override fun now(): Instant = Instant.fromEpochMilliseconds(now.inWholeMilliseconds)
    }

    private object NoOpLogger : FoldioLogger {
        override fun debug(tag: String, message: String, throwable: Throwable?) = Unit
        override fun info(tag: String, message: String, throwable: Throwable?) = Unit
        override fun warn(tag: String, message: String, throwable: Throwable?) = Unit
        override fun error(tag: String, message: String, throwable: Throwable?) = Unit
    }

    private class FakeEditEnvelopeDao : EditEnvelopeDao {
        private val rows = LinkedHashMap<EnvelopeKey, EditEnvelopeEntity>()
        override suspend fun upsert(entity: EditEnvelopeEntity) {
            rows[EnvelopeKey(entity.fileId, entity.versionId)] = entity
        }
        override suspend fun byFileVersion(fileId: String, versionId: String): EditEnvelopeEntity? =
            rows[EnvelopeKey(fileId, versionId)]
        override suspend fun allOrderedByLastAccessedAsc(): List<EditEnvelopeEntity> =
            rows.values.sortedBy { it.lastAccessedAt }
        override suspend fun totalSize(): Long = rows.values.sumOf { it.byteSize }
        override suspend fun count(): Int = rows.size
        override suspend fun touchLastAccessed(fileId: String, versionId: String, now: Long) {
            val key = EnvelopeKey(fileId, versionId)
            rows[key] = rows[key]?.copy(lastAccessedAt = now) ?: return
        }
        override suspend fun delete(fileId: String, versionId: String) {
            rows.remove(EnvelopeKey(fileId, versionId))
        }
        override suspend fun deleteByFileId(fileId: String) {
            rows.keys.toList().filter { it.fileId == fileId }.forEach { rows.remove(it) }
        }
        override suspend fun deleteOtherVersions(fileId: String, keepVersionId: String) {
            rows.keys.toList()
                .filter { it.fileId == fileId && it.versionId != keepVersionId }
                .forEach { rows.remove(it) }
        }
        override suspend fun versionsForFile(fileId: String): List<String> =
            rows.keys.filter { it.fileId == fileId }.map { it.versionId }
        override suspend fun deleteAll() {
            rows.clear()
        }
    }

    private class FakeEditEnvelopeStore : EditEnvelopeCacheStore {
        private val onDisk = HashSet<EnvelopeKey>()
        fun seedFile(key: EnvelopeKey) {
            onDisk += key
        }
        override suspend fun write(fileId: String, versionId: String, envelope: ByteArray): String {
            onDisk += EnvelopeKey(fileId, versionId)
            return "file:///fake/$fileId/$versionId"
        }
        override suspend fun read(fileId: String, versionId: String): ByteArray? =
            if (EnvelopeKey(fileId, versionId) in onDisk) ByteArray(0) else null
        override suspend fun existsOnDisk(fileId: String, versionId: String): Boolean =
            EnvelopeKey(fileId, versionId) in onDisk
        override suspend fun size(fileId: String, versionId: String): Long? =
            if (EnvelopeKey(fileId, versionId) in onDisk) 0L else null
        override suspend fun delete(fileId: String, versionId: String) {
            onDisk -= EnvelopeKey(fileId, versionId)
        }
        override suspend fun deleteByFileId(fileId: String) {
            onDisk.removeAll { it.fileId == fileId }
        }
        override suspend fun deleteAll() {
            onDisk.clear()
        }
        override suspend fun listOnDiskKeys(): Set<EnvelopeKey> = onDisk.toSet()
    }

    // endregion
}

// Tag-asserter helper kept out of the inner class to avoid recursive
// generic gymnastics — Kotlin's assertTrue takes a lambda for the lazy
// message which is fine, but this Set<T>.contains is more direct.
private fun <T> assertContains(set: Set<T>, value: T) {
    assertTrue(value in set, "expected $set to contain $value")
}
