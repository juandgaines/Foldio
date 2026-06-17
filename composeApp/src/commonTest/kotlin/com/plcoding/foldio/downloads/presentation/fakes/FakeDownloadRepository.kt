package com.plcoding.foldio.downloads.presentation.fakes

import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.Result
import com.plcoding.foldio.downloads.domain.DownloadRepository
import com.plcoding.foldio.downloads.domain.DownloadStatus
import com.plcoding.foldio.downloads.domain.RefreshingDownload
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Test double for [DownloadRepository] used by the presentation-layer tests
 * (SyncViewModel download projection, FileBrowserViewModel download trigger,
 * OfflineFilesViewModel). The feed is a [MutableStateFlow] tests drive via
 * [emit]; the mutating calls record their args + return a configurable result so
 * a test can assert the VM forwarded the right ids and reacted to a failure.
 */
class FakeDownloadRepository(
    initial: List<DownloadStatus> = emptyList(),
) : DownloadRepository {

    private val downloads = MutableStateFlow(initial)

    /** #281 — set of fileIds with an in-flight pinned refresh; tests drive via [emitRefreshing]. */
    private val refreshingIds = MutableStateFlow<Set<String>>(emptySet())

    /** #282 — richer in-flight-refresh rows (name + version); tests drive via [emitRefreshingRows]. */
    private val refreshingRows = MutableStateFlow<List<RefreshingDownload>>(emptyList())

    /** Args of every [queueDownload] call, in order: (fileId, versionId, displayName). */
    val queued = mutableListOf<Triple<String, String, String>>()

    /** fileIds passed to [cancelDownload], in order. */
    val cancelled = mutableListOf<String>()

    /** fileIds passed to [evictDownload], in order. */
    val evicted = mutableListOf<String>()

    /** fileIds passed to [pauseDownload], in order. */
    val paused = mutableListOf<String>()

    /** (fileId, newVersionId) for every [refreshDownload] call. */
    val refreshed = mutableListOf<Pair<String, String>>()

    /** Result returned by [queueDownload] (override to exercise the failure path). */
    var queueResult: Result<Unit, DataError> = Result.Success(Unit)

    /** Result returned by [pauseDownload]. */
    var pauseResult: Result<Unit, DataError> = Result.Success(Unit)

    /** Result returned by [refreshDownload]. */
    var refreshResult: Result<Unit, DataError> = Result.Success(Unit)

    /** If non-null, [queueDownload] throws this instead of returning. */
    var queueThrowable: Throwable? = null

    /** Push a new feed snapshot to all collectors. */
    fun emit(statuses: List<DownloadStatus>) {
        downloads.value = statuses
    }

    /** #281 — push a new in-flight-refresh fileId set to all collectors. */
    fun emitRefreshing(fileIds: Set<String>) {
        refreshingIds.value = fileIds
    }

    /** #282 — push a new richer in-flight-refresh row list to all collectors. */
    fun emitRefreshingRows(rows: List<RefreshingDownload>) {
        refreshingRows.value = rows
    }

    override fun observeDownloads(): Flow<List<DownloadStatus>> = downloads.asStateFlow()

    override fun observeRefreshingFileIds(): Flow<Set<String>> = refreshingIds.asStateFlow()

    override fun observeRefreshing(): Flow<List<RefreshingDownload>> = refreshingRows.asStateFlow()

    override suspend fun queueDownload(
        fileId: String,
        versionId: String,
        displayName: String,
        versionNumber: Int?,
    ): Result<Unit, DataError> {
        queued += Triple(fileId, versionId, displayName)
        queueThrowable?.let { throw it }
        return queueResult
    }

    override suspend fun refreshDownload(
        fileId: String,
        newVersionId: String,
    ): Result<Unit, DataError> {
        refreshed += fileId to newVersionId
        return refreshResult
    }

    override suspend fun resumeDownload(fileId: String): Result<Unit, DataError> = Result.Success(Unit)

    override suspend fun pauseDownload(fileId: String): Result<Unit, DataError> {
        paused += fileId
        return pauseResult
    }

    override suspend fun cancelDownload(fileId: String) {
        cancelled += fileId
    }

    override suspend fun evictDownload(fileId: String) {
        evicted += fileId
    }
}
