package com.plcoding.foldio.conflicts.data.database

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface ConflictDao {

    @Upsert
    suspend fun upsert(entity: ConflictEntity)

    @Query("DELETE FROM conflicts WHERE fileId = :fileId")
    suspend fun delete(fileId: String)

    @Query("SELECT * FROM conflicts ORDER BY detectedAt DESC")
    fun observeAll(): Flow<List<ConflictEntity>>

    /**
     * Single-row lookup used by `ConflictRepositoryImpl.keepMine` to pull
     * the EditEdit `theirsVersionId` (server's current at conflict-detect
     * time) and thread it onto the recovery upload's `baseVersionId`.
     * Required per `docs/backend-api/04-upload-flow.md` — fix-loop 1r:
     * server's `/complete` rejects updates that omit `baseVersionId` for
     * existing files, even with `overwrite=true`.
     */
    @Query("SELECT * FROM conflicts WHERE fileId = :fileId LIMIT 1")
    suspend fun findByFileId(fileId: String): ConflictEntity?
}
