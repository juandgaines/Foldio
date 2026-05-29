package com.plcoding.foldio.upload.data.database

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface PendingUploadDao {

    @Upsert
    suspend fun upsert(entity: PendingUploadEntity)

    @Query("SELECT * FROM pending_uploads WHERE uploadId = :uploadId")
    suspend fun findById(uploadId: String): PendingUploadEntity?

    @Query("SELECT * FROM pending_uploads ORDER BY createdAt ASC")
    suspend fun findAll(): List<PendingUploadEntity>

    /**
     * W5a (ADR-017) — reactive view of the durable upload sessions, oldest
     * first. Backs the Sync activity feed: each row is a Queued / Uploading /
     * Failed upload that survives process death (success deletes the row, so
     * a surviving row is never a completed upload). [findAll] stays for
     * one-shot cold-start resume discovery.
     */
    @Query("SELECT * FROM pending_uploads ORDER BY createdAt ASC")
    fun observeAll(): Flow<List<PendingUploadEntity>>

    @Query("UPDATE pending_uploads SET lastSuccessfulChunk = :index WHERE uploadId = :uploadId")
    suspend fun setLastSuccessfulChunk(uploadId: String, index: Int)

    /**
     * W5a (ADR-017) — persists the mapped [UploadError.toErrorCode] string for
     * a failed upload so a restored Failed row can show the real reason.
     * Called by the Worker / BGTask just before it returns a terminal
     * failure. Pass `null` to clear (e.g. on retry re-enqueue).
     */
    @Query("UPDATE pending_uploads SET lastErrorCode = :code WHERE uploadId = :uploadId")
    suspend fun setLastErrorCode(uploadId: String, code: String?)

    @Query("DELETE FROM pending_uploads WHERE uploadId = :uploadId")
    suspend fun delete(uploadId: String)

    /**
     * Fix-7 (Option A) — discard any pre-init placeholder rows still in the
     * table on cold start. A placeholder whose host process died before
     * `/uploads/initiate` returned is unrecoverable (no server session to
     * re-enter; the temp blob will be rewritten on the next encrypt pass) so
     * we delete it eagerly rather than letting the Sync feed show a stale
     * Queued row forever.
     */
    @Query("DELETE FROM pending_uploads WHERE preInit = 1")
    suspend fun deleteAllPreInit()
}
