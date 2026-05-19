package com.plcoding.foldio.filemanagement.data.database

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface RecentSearchesDao {

    @Query("SELECT * FROM recent_searches ORDER BY lastUsedAt DESC LIMIT :limit")
    fun observeRecent(limit: Int): Flow<List<RecentSearchEntity>>

    @Upsert
    suspend fun upsert(entity: RecentSearchEntity)

    @Query("DELETE FROM recent_searches WHERE `query` = :query")
    suspend fun delete(query: String)

    @Query("DELETE FROM recent_searches")
    suspend fun clearAll()

    @Query("SELECT COUNT(*) FROM recent_searches")
    suspend fun count(): Int

    /**
     * Trims the table to the `maxRows` most-recent rows. Used by the
     * repository after `upsert` to cap unbounded growth — see
     * `RecentSearchesRepositoryImpl.MAX_RECENTS`.
     */
    @Query(
        "DELETE FROM recent_searches WHERE `query` IN (" +
            "SELECT `query` FROM recent_searches ORDER BY lastUsedAt DESC LIMIT -1 OFFSET :maxRows" +
            ")"
    )
    suspend fun trimToSize(maxRows: Int)
}
