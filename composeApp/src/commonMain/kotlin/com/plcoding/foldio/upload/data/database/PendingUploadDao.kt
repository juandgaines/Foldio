package com.plcoding.foldio.upload.data.database

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert

@Dao
interface PendingUploadDao {

    @Upsert
    suspend fun upsert(entity: PendingUploadEntity)

    @Query("SELECT * FROM pending_uploads WHERE uploadId = :uploadId")
    suspend fun findById(uploadId: String): PendingUploadEntity?

    @Query("SELECT * FROM pending_uploads ORDER BY createdAt ASC")
    suspend fun findAll(): List<PendingUploadEntity>

    @Query("UPDATE pending_uploads SET lastSuccessfulChunk = :index WHERE uploadId = :uploadId")
    suspend fun setLastSuccessfulChunk(uploadId: String, index: Int)

    @Query("DELETE FROM pending_uploads WHERE uploadId = :uploadId")
    suspend fun delete(uploadId: String)
}
