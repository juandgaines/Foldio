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

    override fun observeDownloads(): Flow<List<DownloadStatus>> = emptyFlow()

    override suspend fun queueDownload(
        fileId: String,
        versionId: String,
        displayName: String,
    ): DomainResult<Unit, DataError> = DomainResult.Success(Unit)

    override suspend fun refreshDownload(
        fileId: String,
        newVersionId: String,
    ): DomainResult<Unit, DataError> = DomainResult.Success(Unit)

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
