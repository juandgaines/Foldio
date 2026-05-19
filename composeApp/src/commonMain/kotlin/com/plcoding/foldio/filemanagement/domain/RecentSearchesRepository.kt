package com.plcoding.foldio.filemanagement.domain

import kotlinx.coroutines.flow.Flow

interface RecentSearchesRepository {

    /**
     * Recent searches ordered by most-recent first. Emits an empty list when no
     * searches have been recorded — consumers should hide the recents row in
     * that case.
     */
    fun observeRecent(limit: Int = DEFAULT_LIMIT): Flow<List<RecentSearch>>

    /**
     * Records `query` as a recent search. Re-saving an existing query refreshes
     * its `lastUsedAt` (moving it to the front). Caller should pass the
     * already-trimmed query string; empty strings are ignored.
     *
     * After persistence, the table is trimmed to at most [MAX_RECENTS] rows by
     * deleting the oldest entries.
     */
    suspend fun save(query: String)

    suspend fun delete(query: String)

    suspend fun clearAll()

    companion object {
        const val DEFAULT_LIMIT: Int = 10
        const val MAX_RECENTS: Int = 20
    }
}
