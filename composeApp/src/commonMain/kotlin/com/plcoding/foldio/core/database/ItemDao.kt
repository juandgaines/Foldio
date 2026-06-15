package com.plcoding.foldio.core.database

import androidx.paging.PagingSource
import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface ItemDao {

    /**
     * Paging 3 Room auto-generates a PagingSource per `(SortBy, SortOrder)`
     * combination below. `FileRepositoryImpl.pagedItems(...)` picks the right
     * method based on the current sort state — Room's `@Query` is compile-time
     * SQL, so dynamic ORDER BY isn't expressible without `@RawQuery`.
     *
     * Every variant keeps the folders-before-files invariant
     * (`CASE WHEN type='FOLDER' THEN 0 ELSE 1 END ASC`) as the primary sort,
     * matching the server contract in `docs/backend-api/03-items.md`. The
     * selected user sort is the secondary key.
     *
     * `parentId IS :parentId` handles NULL for root — Room translates this to
     * `parentId IS NULL` when null, `parentId = :parentId` otherwise.
     *
     * SIZE / TYPE quirks:
     *   - Folders have `sizeBytes = NULL` and no `mimeType`. Because folders
     *     are pinned first by the primary sort, the secondary sort only orders
     *     files — `NULLS LAST` is implicit.
     *   - TYPE sorting on the server groups by `FileKind` (IMAGE → VIDEO → …).
     *     Locally we sort by `mimeType` lexicographically, which is close enough.
     *
     * File-type filter (`kindFilter`): the cache is canonical (holds every
     * `FileKind` for a parent — REFRESH no longer scopes the fetch by kind), so
     * filtering happens here via `(:kindFilter IS NULL OR kind = :kindFilter)`.
     * A non-null `kindFilter` naturally drops folders (their `kind` is NULL),
     * matching "filtering by FileKind excludes folders"; null shows everything.
     *
     * UPG-016 Pattern A (`filesOnly` parameter):
     *   - `filesOnly = false` (default for phone single-pane) — folders +
     *     files, folders pinned first. Original behaviour.
     *   - `filesOnly = true` (tablet two-pane content stream) — folders
     *     filtered out via `type != 'FOLDER'`. The rail observes folders
     *     reactively from a separate query so the two panes don't duplicate
     *     the same entries. Room converts `Boolean` → INTEGER 0/1; the SQL
     *     short-circuits with `(:filesOnly = 0 OR ...)` so the predicate is
     *     a no-op when `false`. The `CASE WHEN type='FOLDER'` primary sort
     *     remains harmless when `filesOnly = true` (the FOLDER branch never
     *     matches, so the secondary ORDER BY dominates).
     */
    @Query(
        "SELECT * FROM items WHERE parentId IS :parentId " +
            "AND (:filesOnly = 0 OR type != 'FOLDER') " +
            "AND (:kindFilter IS NULL OR kind = :kindFilter) " +
            "ORDER BY CASE WHEN type='FOLDER' THEN 0 ELSE 1 END ASC, name ASC"
    )
    fun pagingSourceByNameAsc(parentId: String?, filesOnly: Boolean, kindFilter: String?): PagingSource<Int, ItemEntity>

    @Query(
        "SELECT * FROM items WHERE parentId IS :parentId " +
            "AND (:filesOnly = 0 OR type != 'FOLDER') " +
            "AND (:kindFilter IS NULL OR kind = :kindFilter) " +
            "ORDER BY CASE WHEN type='FOLDER' THEN 0 ELSE 1 END ASC, name DESC"
    )
    fun pagingSourceByNameDesc(parentId: String?, filesOnly: Boolean, kindFilter: String?): PagingSource<Int, ItemEntity>

    @Query(
        "SELECT * FROM items WHERE parentId IS :parentId " +
            "AND (:filesOnly = 0 OR type != 'FOLDER') " +
            "AND (:kindFilter IS NULL OR kind = :kindFilter) " +
            "ORDER BY CASE WHEN type='FOLDER' THEN 0 ELSE 1 END ASC, updatedAt ASC"
    )
    fun pagingSourceByDateAsc(parentId: String?, filesOnly: Boolean, kindFilter: String?): PagingSource<Int, ItemEntity>

    @Query(
        "SELECT * FROM items WHERE parentId IS :parentId " +
            "AND (:filesOnly = 0 OR type != 'FOLDER') " +
            "AND (:kindFilter IS NULL OR kind = :kindFilter) " +
            "ORDER BY CASE WHEN type='FOLDER' THEN 0 ELSE 1 END ASC, updatedAt DESC"
    )
    fun pagingSourceByDateDesc(parentId: String?, filesOnly: Boolean, kindFilter: String?): PagingSource<Int, ItemEntity>

    @Query(
        "SELECT * FROM items WHERE parentId IS :parentId " +
            "AND (:filesOnly = 0 OR type != 'FOLDER') " +
            "AND (:kindFilter IS NULL OR kind = :kindFilter) " +
            "ORDER BY CASE WHEN type='FOLDER' THEN 0 ELSE 1 END ASC, sizeBytes ASC"
    )
    fun pagingSourceBySizeAsc(parentId: String?, filesOnly: Boolean, kindFilter: String?): PagingSource<Int, ItemEntity>

    @Query(
        "SELECT * FROM items WHERE parentId IS :parentId " +
            "AND (:filesOnly = 0 OR type != 'FOLDER') " +
            "AND (:kindFilter IS NULL OR kind = :kindFilter) " +
            "ORDER BY CASE WHEN type='FOLDER' THEN 0 ELSE 1 END ASC, sizeBytes DESC"
    )
    fun pagingSourceBySizeDesc(parentId: String?, filesOnly: Boolean, kindFilter: String?): PagingSource<Int, ItemEntity>

    @Query(
        "SELECT * FROM items WHERE parentId IS :parentId " +
            "AND (:filesOnly = 0 OR type != 'FOLDER') " +
            "AND (:kindFilter IS NULL OR kind = :kindFilter) " +
            "ORDER BY CASE WHEN type='FOLDER' THEN 0 ELSE 1 END ASC, mimeType ASC, name ASC"
    )
    fun pagingSourceByTypeAsc(parentId: String?, filesOnly: Boolean, kindFilter: String?): PagingSource<Int, ItemEntity>

    @Query(
        "SELECT * FROM items WHERE parentId IS :parentId " +
            "AND (:filesOnly = 0 OR type != 'FOLDER') " +
            "AND (:kindFilter IS NULL OR kind = :kindFilter) " +
            "ORDER BY CASE WHEN type='FOLDER' THEN 0 ELSE 1 END ASC, mimeType DESC, name ASC"
    )
    fun pagingSourceByTypeDesc(parentId: String?, filesOnly: Boolean, kindFilter: String?): PagingSource<Int, ItemEntity>

    @Query("SELECT * FROM items WHERE parentId IS :parentId ORDER BY CASE WHEN type='FOLDER' THEN 0 ELSE 1 END ASC, name ASC")
    suspend fun getByParentId(parentId: String?): List<ItemEntity>

    /**
     * UPG-011 BUG FIX (rail/content same-source): emits a fresh list of FOLDER
     * children whenever Room's `items` table changes for the given parent.
     * Used by the tablet rail so it reacts at the same Room-tick as the
     * content paging — no more "rail lags behind content" misalignment.
     */
    @Query("SELECT * FROM items WHERE parentId IS :parentId AND type = 'FOLDER' ORDER BY name ASC")
    fun observeFoldersByParentId(parentId: String?): Flow<List<ItemEntity>>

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
     * Optimistic-UI helper for batch move on the initiating device. After
     * the server accepts a `/files/batch-move-async` request the repository
     * eagerly relocates each moved row to the target parent so the source
     * folder's PagingSource invalidates immediately — the user shouldn't
     * have to wait for the SSE `ITEM_UPDATED` round-trip just to see the
     * row leave the screen. `parentId` is nullable to model "move to root".
     */
    @Query("UPDATE items SET parentId = :newParentId WHERE id = :id")
    suspend fun updateParentId(id: String, newParentId: String?)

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
