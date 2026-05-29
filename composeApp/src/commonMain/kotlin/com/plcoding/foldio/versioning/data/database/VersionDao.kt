package com.plcoding.foldio.versioning.data.database

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

/**
 * Room access to the `versions` table. Backs the cache-first
 * `VersionRepository.observeVersions(fileId)` flow.
 *
 * The single-write methods are `@Upsert` so SSE bursts (multiple
 * VERSION_PINNED / VERSION_UNPINNED events for the same row) are idempotent.
 * [replaceFor] runs in a single transaction so the UI never observes the
 * intermediate "empty list" state between delete and insert when the
 * repository refetches a full page.
 */
@Dao
interface VersionDao {

    /**
     * Reactive view of every cached version for [fileId], sorted DESC by
     * version number. The current version (`isCurrent = true`) is always at
     * position 0 because it has the highest version number per the server
     * contract. Index-backed via [VersionEntity]'s `fileId` index.
     */
    @Query("SELECT * FROM versions WHERE fileId = :fileId ORDER BY versionNumber DESC")
    fun observeForFile(fileId: String): Flow<List<VersionEntity>>

    /** One-shot lookup for synchronous pre-flight (delete guards). */
    @Query("SELECT * FROM versions WHERE fileId = :fileId ORDER BY versionNumber DESC")
    suspend fun getForFile(fileId: String): List<VersionEntity>

    /** Single-row lookup for the pre-flight delete check. */
    @Query("SELECT * FROM versions WHERE versionId = :versionId LIMIT 1")
    suspend fun getById(versionId: String): VersionEntity?

    @Upsert
    suspend fun upsert(entity: VersionEntity)

    @Upsert
    suspend fun upsertAll(entities: List<VersionEntity>)

    @Query("DELETE FROM versions WHERE fileId = :fileId")
    suspend fun deleteByFileId(fileId: String)

    @Query("DELETE FROM versions WHERE versionId = :versionId")
    suspend fun deleteByVersionId(versionId: String)

    /**
     * Atomic replace for a full refetch — drops every row for [fileId] and
     * re-inserts the freshly fetched list inside one transaction so the
     * `observeForFile` flow only emits the final state, never the
     * intermediate empty list (REL-001).
     */
    @Transaction
    suspend fun replaceFor(fileId: String, entities: List<VersionEntity>) {
        deleteByFileId(fileId)
        upsertAll(entities)
    }
}
