package com.plcoding.foldio.conflicts.presentation.fakes

import com.plcoding.foldio.conflicts.domain.ConflictRecord
import com.plcoding.foldio.conflicts.domain.ConflictRepository
import com.plcoding.foldio.conflicts.domain.ConflictResolutionError
import com.plcoding.foldio.conflicts.domain.ConflictStatus
import com.plcoding.foldio.core.domain.util.Result
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Test double for [ConflictRepository]. Only the [observeConflicts] feed is
 * meaningful for the badge-resolution tests (#277-B item 4) — tests drive it
 * via [emit]. The resolution suspend methods return [Result.Success] / no-op so
 * a VM under test never blocks on them.
 */
class FakeConflictRepository(
    initial: List<ConflictRecord> = emptyList(),
) : ConflictRepository {

    private val conflicts = MutableStateFlow(initial)

    /** Push a new conflict-feed snapshot to all collectors. */
    fun emit(records: List<ConflictRecord>) {
        conflicts.value = records
    }

    override fun observeConflicts(): Flow<List<ConflictRecord>> = conflicts.asStateFlow()

    override suspend fun upsertConflict(conflict: ConflictRecord) = Unit

    override suspend fun deleteConflict(fileId: String) = Unit

    override suspend fun keepMine(fileId: String): Result<Unit, ConflictResolutionError> =
        Result.Success(Unit)

    override suspend fun saveAsNew(fileId: String): Result<Unit, ConflictResolutionError> =
        Result.Success(Unit)

    override suspend fun discardLocal(fileId: String): Result<Unit, ConflictResolutionError> =
        Result.Success(Unit)

    override suspend fun synthesizeDeletedElsewhere(
        fileId: String,
    ): Result<ConflictStatus, ConflictResolutionError> = Result.Success(ConflictStatus.NO_CONFLICT)

    override suspend fun recordEditEditConflict(
        fileId: String,
        theirsVersionId: String,
        mineVersionId: String?,
        mineDeviceName: String?,
        theirsDeviceName: String?,
        mineSizeBytes: Long?,
        theirsSizeBytes: Long?,
    ): Result<Unit, ConflictResolutionError> = Result.Success(Unit)
}
