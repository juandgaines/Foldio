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

    /**
     * W5' D2 path — look up the most recent in-flight upload session for a
     * given fileId. Used by `SyncEventDispatcher` to synthesize a
     * `DeletedElsewhere` conflict when a `FILE_DELETED` SSE event arrives for a
     * fileId with a queued update-upload (`baseVersionId != null`), and by
     * `ConflictRepositoryImpl.discardLocal` / `saveAsNew` to recover the
     * pending row's metadata. The `pending_uploads` table is indexed on
     * `fileId` already; this query is a single-row lookup in the typical
     * 0..1-row-per-fileId case.
     *
     * ORDER BY `createdAt DESC` so a (rare) double-queue race surfaces the
     * most-recent pending row — the older row's Worker is already cancelled
     * or about to terminate.
     */
    @Query(
        "SELECT * FROM pending_uploads WHERE fileId = :fileId " +
            "ORDER BY createdAt DESC LIMIT 1"
    )
    suspend fun findByFileId(fileId: String): PendingUploadEntity?

    @Query("SELECT * FROM pending_uploads ORDER BY createdAt ASC")
    suspend fun findAll(): List<PendingUploadEntity>

    /**
     * W5' D2 Path III — list every pending upload that is an UPDATE
     * (`baseVersionId != null`). Used by `SyncEventDispatcher.handleFullSync`
     * on `FULL_SYNC_REQUIRED` to probe each fileId server-side and
     * proactively synthesize a `DeletedElsewhere` conflict when the file is
     * gone (the user was offline past the SSE replay window).
     *
     * Typical N is 0-3 rows; no ORDER BY because the fan-out in the
     * reconcile pass is concurrent.
     */
    @Query("SELECT * FROM pending_uploads WHERE baseVersionId IS NOT NULL")
    suspend fun findAllWithBaseVersionId(): List<PendingUploadEntity>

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
}
