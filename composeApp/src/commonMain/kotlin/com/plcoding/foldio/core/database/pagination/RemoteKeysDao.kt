package com.plcoding.foldio.core.database.pagination

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

@Dao
interface RemoteKeysDao {

    @Query("SELECT * FROM remote_keys WHERE itemId = :itemId")
    suspend fun getRemoteKeys(itemId: String): RemoteKeysEntity?

    /**
     * Returns the `nextCursor` for the most-recently-inserted remote-keys row whose
     * corresponding item belongs to the given [parentId]. Used by `ItemsRemoteMediator`
     * on APPEND to determine which page to fetch next.
     *
     * Uses a JOIN so we don't need to duplicate `parentId` into the remote-keys table.
     * `IS` handles both `parentId = '...'` and `parentId IS NULL` (root level).
     */
    @Query(
        "SELECT rk.nextCursor FROM remote_keys rk " +
            "JOIN items i ON rk.itemId = i.id " +
            "WHERE i.parentId IS :parentId " +
            "ORDER BY rk.rowid DESC LIMIT 1"
    )
    suspend fun getLastNextCursorForParent(parentId: String?): String?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(remoteKeys: List<RemoteKeysEntity>)

    @Query("DELETE FROM remote_keys")
    suspend fun clearAll()

    /**
     * Clears only the remote-keys rows for items at the given parent. Called
     * by `ItemsRemoteMediator.load(REFRESH)` before repopulating so we don't
     * wipe keys for sibling parent folders.
     */
    @Query(
        "DELETE FROM remote_keys WHERE itemId IN " +
            "(SELECT id FROM items WHERE parentId IS :parentId)"
    )
    suspend fun clearByParent(parentId: String?)
}
