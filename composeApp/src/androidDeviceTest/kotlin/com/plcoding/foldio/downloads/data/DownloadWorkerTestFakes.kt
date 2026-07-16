package com.plcoding.foldio.downloads.data

import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.Result as DomainResult
import com.plcoding.foldio.downloads.domain.DownloadRepository
import com.plcoding.foldio.downloads.domain.DownloadStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

/**
 * Shared test doubles for the downloads `androidDeviceTest` source set. Mirrors
 * [com.plcoding.foldio.upload.data.UploadWorkerTestFakes] — fakes in their own
 * file so multiple test classes can share them and stay DRY (PR #105 review
 * precedent).
 *
 * [FakeDownloadRepository] records `resumeDownload` invocations and returns a
 * caller-set [resumeResult]. All other ops are no-op successes — the
 * [DownloadWorker] only ever calls `resumeDownload`.
 */
internal class FakeDownloadRepository : DownloadRepository {

    var resumeResult: DomainResult<Unit, DataError> =
        DomainResult.Failure(DataError.Remote.UNKNOWN)
    var lastResumedFileId: String? = null
    var resumeCallCount: Int = 0
        private set

    // Phase J — refresh runner doubles. The refresh Worker calls refreshDownload;
    // these record the (fileId, newVersionId) pair + return a caller-set result.
    var refreshResult: DomainResult<Unit, DataError> = DomainResult.Success(Unit)
    var lastRefreshedFileId: String? = null
    var lastRefreshedVersionId: String? = null
    var refreshCallCount: Int = 0
        private set

    override fun observeDownloads(): Flow<List<DownloadStatus>> = emptyFlow()

    override fun observeRefreshingFileIds(): Flow<Set<String>> = emptyFlow()

    override suspend fun queueDownload(
        fileId: String,
        versionId: String,
        displayName: String,
        versionNumber: Int?,
    ): DomainResult<Unit, DataError> = DomainResult.Success(Unit)

    override suspend fun refreshDownload(
        fileId: String,
        newVersionId: String,
    ): DomainResult<Unit, DataError> {
        lastRefreshedFileId = fileId
        lastRefreshedVersionId = newVersionId
        refreshCallCount++
        return refreshResult
    }

    override suspend fun resumeDownload(fileId: String): DomainResult<Unit, DataError> {
        lastResumedFileId = fileId
        resumeCallCount++
        return resumeResult
    }

    override suspend fun pauseDownload(fileId: String): DomainResult<Unit, DataError> =
        DomainResult.Success(Unit)

    override suspend fun cancelDownload(fileId: String) = Unit

    override suspend fun evictDownload(fileId: String) = Unit
}

/**
 * In-memory [RefreshBudgetDao] for [DownloadRefreshWorkerInstrumentedTest]. Backs
 * the durable queue the refresh Worker drains; records `markDone` so the test can
 * assert a drained row was stamped DONE.
 */
internal class FakeRefreshBudgetDao : com.plcoding.foldio.core.database.RefreshBudgetDao {
    private val rows = mutableMapOf<String, com.plcoding.foldio.core.database.RefreshBudgetEntity>()
    var markDoneCallCount: Int = 0
        private set
    var lastMarkedDoneFileId: String? = null

    override suspend fun upsert(entity: com.plcoding.foldio.core.database.RefreshBudgetEntity) {
        rows[entity.fileId] = entity
    }

    override suspend fun pending(): List<com.plcoding.foldio.core.database.RefreshBudgetEntity> =
        rows.values.filter { it.status == com.plcoding.foldio.core.database.RefreshBudgetStatus.PENDING.name }

    override fun observePending() = kotlinx.coroutines.flow.flowOf(
        rows.values.filter { it.status == com.plcoding.foldio.core.database.RefreshBudgetStatus.PENDING.name }
    )

    override suspend fun byFileId(fileId: String): com.plcoding.foldio.core.database.RefreshBudgetEntity? =
        rows[fileId]

    override suspend fun markDone(fileId: String, lastRefreshAt: Long) {
        markDoneCallCount++
        lastMarkedDoneFileId = fileId
        rows[fileId]?.let {
            rows[fileId] = it.copy(
                status = com.plcoding.foldio.core.database.RefreshBudgetStatus.DONE.name,
                lastRefreshAt = lastRefreshAt,
            )
        }
    }

    override suspend fun delete(fileId: String) {
        rows.remove(fileId)
    }
}

/**
 * In-memory [DownloadDao] for [DownloadRefreshWorkerInstrumentedTest]. The refresh
 * Worker reads `byFileId(...).sizeBytes` AFTER a successful refresh for the
 * bandwidth tally; every other op is a no-op.
 */
internal class FakeDownloadDao : com.plcoding.foldio.core.database.DownloadDao {
    private val rows = mutableMapOf<String, com.plcoding.foldio.core.database.DownloadEntity>()

    fun seed(entity: com.plcoding.foldio.core.database.DownloadEntity) {
        rows[entity.fileId] = entity
    }

    override suspend fun upsert(entity: com.plcoding.foldio.core.database.DownloadEntity) {
        rows[entity.fileId] = entity
    }

    override fun observeAll() = kotlinx.coroutines.flow.flowOf(rows.values.toList())

    override suspend fun byFileId(fileId: String): com.plcoding.foldio.core.database.DownloadEntity? =
        rows[fileId]

    override suspend fun completedSizeBytes(): Long = 0L

    override suspend fun touchLastAccessed(fileId: String, timestamp: Long) = Unit

    override suspend fun updateDisplayNameIfPresent(fileId: String, displayName: String) = Unit

    override suspend fun delete(fileId: String) {
        rows.remove(fileId)
    }
}
