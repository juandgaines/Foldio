package com.plcoding.foldio.filemanagement.data

import com.plcoding.foldio.filemanagement.data.database.RecentSearchEntity
import com.plcoding.foldio.filemanagement.data.database.RecentSearchesDao
import com.plcoding.foldio.filemanagement.domain.RecentSearch
import com.plcoding.foldio.filemanagement.domain.RecentSearchesRepository
import com.plcoding.foldio.filemanagement.domain.RecentSearchesRepository.Companion.MAX_RECENTS
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlin.time.Clock
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

internal class RecentSearchesRepositoryImpl(
    private val recentSearchesDao: RecentSearchesDao,
    private val clock: Clock = Clock.System,
) : RecentSearchesRepository {

    override fun observeRecent(limit: Int): Flow<List<RecentSearch>> =
        recentSearchesDao.observeRecent(limit).map { rows ->
            rows.map { it.toDomain() }
        }

    @OptIn(ExperimentalTime::class)
    override suspend fun save(query: String) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return
        recentSearchesDao.upsert(
            RecentSearchEntity(
                query = trimmed,
                lastUsedAt = clock.now().toEpochMilliseconds(),
            )
        )
        if (recentSearchesDao.count() > MAX_RECENTS) {
            recentSearchesDao.trimToSize(MAX_RECENTS)
        }
    }

    override suspend fun delete(query: String) {
        recentSearchesDao.delete(query)
    }

    override suspend fun clearAll() {
        recentSearchesDao.clearAll()
    }
}

@OptIn(ExperimentalTime::class)
private fun RecentSearchEntity.toDomain(): RecentSearch = RecentSearch(
    query = query,
    lastUsedAt = Instant.fromEpochMilliseconds(lastUsedAt),
)
