package com.plcoding.foldio.core.database

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert

/** DAO for [ExternalEditKeyEntity] (ADR-038): one save-back key per edited document. */
@Dao
interface ExternalEditKeyDao {

    @Upsert
    suspend fun upsert(entity: ExternalEditKeyEntity)

    @Query("SELECT * FROM external_edit_keys WHERE docId = :docId LIMIT 1")
    suspend fun get(docId: String): ExternalEditKeyEntity?

    @Query("DELETE FROM external_edit_keys WHERE docId = :docId")
    suspend fun delete(docId: String)

    /** Session cleanup: every `localDek` dies with the device key at logout. */
    @Query("DELETE FROM external_edit_keys")
    suspend fun clearAll()
}
