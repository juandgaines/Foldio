package com.plcoding.foldio.core.database

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert

/**
 * DAO for the iOS background-URLSession export queue (#298). Backs
 * `IosBackgroundExportScheduler` (enqueue), the URLSession delegate (look up by
 * the OS task id on completion / failure after a possible relaunch), and the
 * foreground resume scan (drain AWAITING_DECRYPT / re-enqueue AWAITING_BYTES).
 *
 * iOS-only consumer; the DAO lives in commonMain because Room's KMP code-gen is
 * common. Android never reads it (its export uses WorkManager's queue).
 */
@Dao
interface ExportJobDao {

    @Upsert
    suspend fun upsert(entity: ExportJobEntity)

    @Query("SELECT * FROM export_jobs WHERE jobId = :jobId LIMIT 1")
    suspend fun byJobId(jobId: String): ExportJobEntity?

    /**
     * Look up by the OS-assigned `NSURLSessionTask.taskIdentifier`. The
     * URLSession delegate uses this to resolve which export a finished /
     * failed download task belongs to — the only join key that survives an
     * out-of-process completion that relaunched the app.
     *
     * Excludes the `-1` sentinel so a cache-hit row (which stays `-1` forever)
     * or a network row not yet assigned its task id can't be matched in error.
     */
    @Query("SELECT * FROM export_jobs WHERE urlSessionTaskId = :taskId AND urlSessionTaskId != -1 LIMIT 1")
    suspend fun byTaskId(taskId: Long): ExportJobEntity?

    /**
     * Rows the foreground resume scan must finish, oldest-first:
     *  - AWAITING_DECRYPT — bytes already landed, decrypt was interrupted (e.g.
     *    background budget expired) → finish the decrypt + write now.
     *  - AWAITING_BYTES — the transfer was interrupted by force-quit/restart
     *    (background URLSession does NOT survive a user-initiated kill) → the
     *    scan re-enqueues a fresh download task.
     */
    @Query(
        "SELECT * FROM export_jobs WHERE state IN ('AWAITING_DECRYPT', 'AWAITING_BYTES') " +
            "ORDER BY createdAt ASC",
    )
    suspend fun pending(): List<ExportJobEntity>

    @Query("DELETE FROM export_jobs WHERE jobId = :jobId")
    suspend fun delete(jobId: String)

    /** Prune terminal rows on launch so the table doesn't grow unbounded. */
    @Query("DELETE FROM export_jobs WHERE state IN ('DONE', 'FAILED')")
    suspend fun deleteTerminal()
}
