package com.plcoding.foldio.filemanagement.data

import com.plcoding.foldio.filemanagement.data.database.RecentSearchEntity
import com.plcoding.foldio.filemanagement.data.database.RecentSearchesDao
import com.plcoding.foldio.filemanagement.domain.RecentSearchesRepository.Companion.MAX_RECENTS
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

@OptIn(ExperimentalTime::class)
class RecentSearchesRepositoryImplTest {

    @Test
    fun `save inserts a new query observable via observeRecent`() = runTest {
        val dao = FakeRecentSearchesDao()
        val repo = RecentSearchesRepositoryImpl(dao, FixedClock(1_000L))

        repo.save("invoices")

        val rows = repo.observeRecent(limit = 10).first()
        assertEquals(listOf("invoices"), rows.map { it.query })
        assertEquals(Instant.fromEpochMilliseconds(1_000L), rows.single().lastUsedAt)
    }

    @Test
    fun `save refreshes lastUsedAt for an existing query bumping it to the front`() = runTest {
        val dao = FakeRecentSearchesDao()
        val clock = MutableClock(1_000L)
        val repo = RecentSearchesRepositoryImpl(dao, clock)

        repo.save("alpha")
        clock.advanceTo(2_000L)
        repo.save("beta")
        clock.advanceTo(3_000L)
        repo.save("alpha")

        val rows = repo.observeRecent(limit = 10).first()
        assertEquals(listOf("alpha", "beta"), rows.map { it.query })
        assertEquals(Instant.fromEpochMilliseconds(3_000L), rows.first().lastUsedAt)
    }

    @Test
    fun `observeRecent honours the limit and returns DESC by lastUsedAt`() = runTest {
        val dao = FakeRecentSearchesDao()
        val clock = MutableClock(1_000L)
        val repo = RecentSearchesRepositoryImpl(dao, clock)

        repeat(5) { i ->
            clock.advanceTo(1_000L + i.toLong())
            repo.save("q$i")
        }

        val rows = repo.observeRecent(limit = 3).first()
        assertEquals(listOf("q4", "q3", "q2"), rows.map { it.query })
    }

    @Test
    fun `delete removes a single query and leaves others intact`() = runTest {
        val dao = FakeRecentSearchesDao()
        val clock = MutableClock(1_000L)
        val repo = RecentSearchesRepositoryImpl(dao, clock)
        repo.save("alpha")
        clock.advanceTo(2_000L); repo.save("beta")

        repo.delete("alpha")

        assertEquals(listOf("beta"), repo.observeRecent(limit = 10).first().map { it.query })
    }

    @Test
    fun `clearAll empties the table`() = runTest {
        val dao = FakeRecentSearchesDao()
        val clock = MutableClock(1_000L)
        val repo = RecentSearchesRepositoryImpl(dao, clock)
        repo.save("a")
        clock.advanceTo(2_000L); repo.save("b")

        repo.clearAll()

        assertEquals(emptyList(), repo.observeRecent(limit = 10).first())
    }

    @Test
    fun `save ignores blank and whitespace-only queries`() = runTest {
        val dao = FakeRecentSearchesDao()
        val repo = RecentSearchesRepositoryImpl(dao, FixedClock(1L))

        repo.save("")
        repo.save("   ")

        assertEquals(emptyList(), repo.observeRecent(limit = 10).first())
    }

    @Test
    fun `save trims surrounding whitespace before persisting`() = runTest {
        val dao = FakeRecentSearchesDao()
        val repo = RecentSearchesRepositoryImpl(dao, FixedClock(1L))

        repo.save("  invoices  ")

        assertEquals(listOf("invoices"), repo.observeRecent(limit = 10).first().map { it.query })
    }

    @Test
    fun `save trims the table to MAX_RECENTS dropping the oldest`() = runTest {
        val dao = FakeRecentSearchesDao()
        val clock = MutableClock(1L)
        val repo = RecentSearchesRepositoryImpl(dao, clock)

        // Save MAX_RECENTS + 5 distinct queries with strictly increasing timestamps
        // so the oldest 5 are dropped after the cap kicks in.
        val total = MAX_RECENTS + 5
        repeat(total) { i ->
            clock.advanceTo(i.toLong() + 1L)
            repo.save("q$i")
        }

        assertEquals(MAX_RECENTS, dao.count())
        val newest = repo.observeRecent(limit = MAX_RECENTS).first().map { it.query }
        // Expect q5..q24 (q0..q4 dropped) — verify endpoints rather than full list.
        assertEquals("q${total - 1}", newest.first())
        assertTrue("q0" !in newest && "q4" !in newest, "oldest entries should be evicted: $newest")
        assertTrue("q5" in newest && "q${total - 1}" in newest)
    }
}

private class FakeRecentSearchesDao : RecentSearchesDao {
    private val state = MutableStateFlow<List<RecentSearchEntity>>(emptyList())

    override fun observeRecent(limit: Int): Flow<List<RecentSearchEntity>> =
        state.map { rows -> rows.sortedByDescending { it.lastUsedAt }.take(limit) }

    override suspend fun upsert(entity: RecentSearchEntity) {
        state.value = state.value.filterNot { it.query == entity.query } + entity
    }

    override suspend fun delete(query: String) {
        state.value = state.value.filterNot { it.query == query }
    }

    override suspend fun clearAll() {
        state.value = emptyList()
    }

    override suspend fun count(): Int = state.value.size

    override suspend fun trimToSize(maxRows: Int) {
        val keep = state.value.sortedByDescending { it.lastUsedAt }.take(maxRows)
        state.value = keep
    }
}

@OptIn(ExperimentalTime::class)
private class FixedClock(private val nowMs: Long) : Clock {
    override fun now(): Instant = Instant.fromEpochMilliseconds(nowMs)
}

@OptIn(ExperimentalTime::class)
private class MutableClock(initialMs: Long) : Clock {
    private var nowMs: Long = initialMs
    fun advanceTo(ms: Long) { nowMs = ms }
    override fun now(): Instant = Instant.fromEpochMilliseconds(nowMs)
}
