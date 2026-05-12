package com.plcoding.foldio.conflicts.data

import com.plcoding.foldio.conflicts.data.database.ConflictDao
import com.plcoding.foldio.conflicts.domain.ConflictRecord
import com.plcoding.foldio.conflicts.domain.ConflictRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

internal class ConflictRepositoryImpl(
    private val dao: ConflictDao,
) : ConflictRepository {

    override suspend fun upsertConflict(conflict: ConflictRecord) {
        dao.upsert(conflict.toEntity())
    }

    override suspend fun deleteConflict(fileId: String) {
        dao.delete(fileId)
    }

    override fun observeConflicts(): Flow<List<ConflictRecord>> =
        dao.observeAll().map { rows -> rows.map { it.toDomain() } }
}
