package com.plcoding.foldio.conflicts.domain

import kotlinx.coroutines.flow.Flow

/**
 * Domain interface for the conflict store. R4 scope is the data-layer stub —
 * the SSE dispatcher upserts on `FILE_VERSION_CONFLICT_DETECTED` and deletes
 * on `FILE_VERSION_CONFLICT_RESOLVED`. The W5' resolution UI will bind to
 * [observeConflicts] without further interface changes.
 */
interface ConflictRepository {
    suspend fun upsertConflict(conflict: ConflictRecord)

    suspend fun deleteConflict(fileId: String)

    fun observeConflicts(): Flow<List<ConflictRecord>>
}
