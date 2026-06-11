package com.plcoding.foldio.core.database.offline

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

/**
 * Cross-entity reads that span the `items` and `downloads` tables. Lives in
 * `core/database` (the shared config that owns both entities) rather than in a
 * single feature's DAO, so neither feature couples to the other's table.
 */
@Dao
interface OfflineFilesDao {

    /**
     * The user's offline-available items — the COMPLETED downloads — each joined
     * to its full cached item metadata via the typed [OfflineAvailableItem]
     * `@Relation`, newest pinned first, capped at [limit].
     *
     * The query itself touches only the `downloads` table (where `state` /
     * `createdAt` live), so the filter / order / limit need no cross-table SQL;
     * the [ItemEntity] is hydrated through the relation. `'COMPLETED'` matches
     * `DownloadState.COMPLETED.name`. `@Transaction` keeps the parent + relation
     * reads consistent.
     */
    @Transaction
    @Query("SELECT * FROM downloads WHERE state = 'COMPLETED' ORDER BY createdAt DESC LIMIT :limit")
    fun observeOfflineAvailableItems(limit: Int): Flow<List<OfflineAvailableItem>>
}
