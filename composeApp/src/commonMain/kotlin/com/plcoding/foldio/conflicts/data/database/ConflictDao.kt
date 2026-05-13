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
}
