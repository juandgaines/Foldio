package com.plcoding.foldio.downloads.data.database

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface DownloadDao {

    @Upsert
    suspend fun upsert(entity: DownloadEntity)

    /**
     * Reactive view of every tracked download, oldest first. Backs both
     * `DownloadRepository.observeDownloads()` (durable across restart) and the
     * Sync activity feed projection.
     */
    @Query("SELECT * FROM downloads ORDER BY createdAt ASC")
    fun observeAll(): Flow<List<DownloadEntity>>

    /**
     * One-shot lookup by file. Used by `queueDownload` for the idempotency
     * check (skip if already COMPLETED / DOWNLOADING) and by the External-Edit
     * download-gate. Indexed via [DownloadEntity]'s `fileId` index.
     */
    @Query("SELECT * FROM downloads WHERE fileId = :fileId LIMIT 1")
    suspend fun byFileId(fileId: String): DownloadEntity?

    @Query("UPDATE downloads SET lastAccessedAt = :timestamp WHERE fileId = :fileId")
    suspend fun touchLastAccessed(fileId: String, timestamp: Long)

    @Query("DELETE FROM downloads WHERE fileId = :fileId")
    suspend fun delete(fileId: String)
}
