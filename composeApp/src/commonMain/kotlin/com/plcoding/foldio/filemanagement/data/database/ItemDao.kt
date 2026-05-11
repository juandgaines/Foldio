package com.plcoding.foldio.filemanagement.data.database

import androidx.paging.PagingSource
import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert

@Dao
interface ItemDao {

    /**
     * Paging 3 Room auto-generates a PagingSource implementation from this query.
     * The `Int` key = row offset, managed internally by Paging.
     * Folders ordered before files, then alphabetic (matches AC-002-002).
     *
     * IS :parentId handles NULL comparison for root-level items — Room translates
     * `parentId IS :parentId` to `parentId IS NULL` when parentId is null and to
     * `parentId = :parentId` otherwise.
     */
    @Query(
        "SELECT * FROM items WHERE parentId IS :parentId " +
            "ORDER BY CASE WHEN type='FOLDER' THEN 0 ELSE 1 END ASC, name ASC"
    )
    fun pagingSource(parentId: String?): PagingSource<Int, ItemEntity>

    @Query("SELECT * FROM items WHERE parentId IS :parentId ORDER BY CASE WHEN type='FOLDER' THEN 0 ELSE 1 END ASC, name ASC")
    suspend fun getByParentId(parentId: String?): List<ItemEntity>

    @Query("SELECT * FROM items WHERE id = :id")
    suspend fun getById(id: String): ItemEntity?

    @Query("SELECT * FROM items ORDER BY updatedAt DESC LIMIT :limit")
    suspend fun getRecents(limit: Int): List<ItemEntity>

    @Upsert
    suspend fun upsertAll(items: List<ItemEntity>)

    @Upsert
    suspend fun upsert(item: ItemEntity)

    @Query("DELETE FROM items WHERE id = :id")
    suspend fun deleteById(id: String)

    /**
     * Paging refresh helper — clears all items at the given parent level so
     * `FilesRemoteMediator.load(REFRESH)` can repopulate atomically without
     * stale entries leaking through. Handles root (NULL parentId) via IS comparison;
     * covers both root-level and nested-folder REFRESH scoping.
     */
    @Query("DELETE FROM items WHERE parentId IS :parentId")
    suspend fun clearByParent(parentId: String?)

    /**
     * Cache-presence probe used by `FilesRemoteMediator.initialize()` to decide
     * between LAUNCH_INITIAL_REFRESH (no cache) and SKIP_INITIAL_REFRESH (cache
     * already populated — user is back-navigating or coming up offline).
     * See AC-002-004 / -080 / -087.
     */
    @Query("SELECT COUNT(*) FROM items WHERE parentId IS :parentId")
    suspend fun countByParent(parentId: String?): Int

    /**
     * Wipes the entire items table. Called by `FileRepository.invalidateAll()` on an
     * SSE `FULL_SYNC_REQUIRED` (AC-006-080..084); the mediator will then re-populate
     * from the server.
     */
    @Query("DELETE FROM items")
    suspend fun clearAll()
}
