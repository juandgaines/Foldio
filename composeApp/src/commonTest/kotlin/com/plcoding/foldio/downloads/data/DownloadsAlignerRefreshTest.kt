package com.plcoding.foldio.downloads.data

import androidx.paging.PagingData
import com.plcoding.foldio.core.domain.storage.StorageUsage
import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.EmptyResult
import com.plcoding.foldio.core.domain.util.Result
import com.plcoding.foldio.core.logging.FoldioLogger
import com.plcoding.foldio.core.database.DownloadDao
import com.plcoding.foldio.core.database.DownloadEntity
import com.plcoding.foldio.core.database.RefreshBudgetDao
import com.plcoding.foldio.core.database.RefreshBudgetEntity
import com.plcoding.foldio.core.database.RefreshBudgetStatus
import com.plcoding.foldio.downloads.domain.BackgroundRefreshScheduler
import com.plcoding.foldio.downloads.domain.DownloadState
import com.plcoding.foldio.downloads.domain.OpenEditGuard
import com.plcoding.foldio.downloads.presentation.fakes.FakeDownloadRepository
import com.plcoding.foldio.filemanagement.domain.BatchOperationHandle
import com.plcoding.foldio.filemanagement.domain.BatchOperationStatus
import com.plcoding.foldio.filemanagement.domain.CopyOutcome
import com.plcoding.foldio.filemanagement.domain.FileKind
import com.plcoding.foldio.filemanagement.domain.FileRepository
import com.plcoding.foldio.filemanagement.domain.FileType
import com.plcoding.foldio.filemanagement.domain.FolderCopyStatus
import com.plcoding.foldio.filemanagement.domain.Item
import com.plcoding.foldio.filemanagement.domain.PaginatedItems
import com.plcoding.foldio.filemanagement.domain.SortBy
import com.plcoding.foldio.filemanagement.domain.SortOrder
import com.plcoding.foldio.core.test.TestDispatcherProvider
import com.plcoding.foldio.settings.data.FakePreferencesDataStore
import com.plcoding.foldio.sync.domain.SyncPreferences
import com.plcoding.foldio.upload.domain.PendingUpload
import com.plcoding.foldio.upload.domain.PendingUploadQuery
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

/**
 * Phase J Slice 2 (issue #199) — budget-gate unit tests for [DownloadsAligner].
 *
 * NOTE: commonTest runs iOS-only here (`iosSimulatorArm64Test`), which the
 * libsodium link issue currently blocks at runtime locally; these are
 * compile-verified + CI/device-deferred for execution.
 */
@OptIn(ExperimentalCoroutinesApi::class, ExperimentalTime::class)
class DownloadsAlignerRefreshTest {

    private val downloadDao = RefreshTestDownloadDao()
    private val budgetDao = RefreshTestBudgetDao()
    private val openEditGuard = RefreshTestOpenEditGuard()
    private val pendingUploads = RefreshTestPendingUploadQuery()
    private val syncPrefs = RefreshTestSyncPreferences()
    private val scheduler = RefreshTestScheduler()
    private val fileRepository = RefreshTestFileRepository()
    private val clock = RefreshTestClock(NOW)
    private val dataStore = FakePreferencesDataStore()
    private val bandwidthStore = RefreshBandwidthStore(dataStore, clock)
    private val downloadRepository = FakeDownloadRepository()

    private fun aligner() = DownloadsAligner(
        downloadDao = downloadDao,
        downloadRepository = downloadRepository,
        refreshBudgetDao = budgetDao,
        openEditGuard = openEditGuard,
        pendingUploads = pendingUploads,
        syncPreferences = syncPrefs,
        scheduler = scheduler,
        bandwidthStore = bandwidthStore,
        fileRepository = fileRepository,
        logger = RefreshTestLogger,
        clock = clock,
    )

    @Test
    fun `storm coalesces to one row at latest target and enqueues`() = runTest {
        downloadDao.put(refreshCompletedRow(FILE, versionId = "v1"))
        val aligner = aligner()

        aligner.onItemUpdated(refreshItemOf(FILE, currentVersionId = "v2"))
        aligner.onItemUpdated(refreshItemOf(FILE, currentVersionId = "v3"))

        val pending = budgetDao.pending()
        assertEquals(1, pending.size)
        assertEquals("v3", pending.single().targetVersionId)
        assertEquals(RefreshBudgetStatus.PENDING.name, pending.single().status)
        assertEquals(listOf(FILE, FILE), scheduler.enqueued)
    }

    @Test
    fun `same version is a no-op`() = runTest {
        downloadDao.put(refreshCompletedRow(FILE, versionId = "v1"))

        aligner().onItemUpdated(refreshItemOf(FILE, currentVersionId = "v1"))

        assertTrue(budgetDao.pending().isEmpty())
        assertTrue(scheduler.enqueued.isEmpty())
    }

    @Test
    fun `null current version is a no-op`() = runTest {
        downloadDao.put(refreshCompletedRow(FILE, versionId = "v1"))

        aligner().onItemUpdated(refreshItemOf(FILE, currentVersionId = null))

        assertTrue(scheduler.enqueued.isEmpty())
    }

    @Test
    fun `not pinned is a no-op`() = runTest {
        // No downloads row for FILE.
        aligner().onItemUpdated(refreshItemOf(FILE, currentVersionId = "v2"))

        assertTrue(budgetDao.pending().isEmpty())
        assertTrue(scheduler.enqueued.isEmpty())
    }

    @Test
    fun `not completed is a no-op`() = runTest {
        downloadDao.put(refreshCompletedRow(FILE, versionId = "v1").copy(state = DownloadState.DOWNLOADING.name))

        aligner().onItemUpdated(refreshItemOf(FILE, currentVersionId = "v2"))

        assertTrue(scheduler.enqueued.isEmpty())
    }

    @Test
    fun `toggle off skips refresh`() = runTest {
        downloadDao.put(refreshCompletedRow(FILE, versionId = "v1"))
        syncPrefs.autoRefresh = false

        aligner().onItemUpdated(refreshItemOf(FILE, currentVersionId = "v2"))

        assertTrue(budgetDao.pending().isEmpty())
        assertTrue(scheduler.enqueued.isEmpty())
    }

    @Test
    fun `mid edit skips refresh`() = runTest {
        downloadDao.put(refreshCompletedRow(FILE, versionId = "v1"))
        openEditGuard.openFiles += FILE

        aligner().onItemUpdated(refreshItemOf(FILE, currentVersionId = "v2"))

        assertTrue(scheduler.enqueued.isEmpty())
    }

    @Test
    fun `unresolved local edit skips refresh`() = runTest {
        // Issue #1 — the file was edited offline (save-back queued, not yet
        // uploaded) but is NOT currently open in the editor, so openEditGuard
        // returns false. The pending-upload guard must still skip the refresh so
        // the Slice 3/4 runner doesn't swap the persistent bytes to the server's
        // version and discard the local edit before its Worker can 409.
        downloadDao.put(refreshCompletedRow(FILE, versionId = "v1"))
        pendingUploads.pendingFiles += FILE

        aligner().onItemUpdated(refreshItemOf(FILE, currentVersionId = "v2"))

        assertTrue(scheduler.enqueued.isEmpty())
    }

    @Test
    fun `recent refresh no longer blocks - no rate-limit window - latest wins`() = runTest {
        downloadDao.put(refreshCompletedRow(FILE, versionId = "v1"))
        // A refresh completed 1 minute ago. The 5-minute window was removed
        // (ADR-026 addendum 2026-06-10), so a fresh ITEM_UPDATED must STILL
        // enqueue immediately at the latest version — the scheduler REPLACEs any
        // in-flight worker. (Pre-fix this was silently rate-limited.)
        budgetDao.upsert(
            RefreshBudgetEntity(
                fileId = FILE,
                targetVersionId = "v1",
                status = RefreshBudgetStatus.DONE.name,
                lastRefreshAt = NOW - 60_000L,
                createdAt = NOW - 60_000L,
            ),
        )

        aligner().onItemUpdated(refreshItemOf(FILE, currentVersionId = "v2"))

        assertEquals(listOf(FILE), scheduler.enqueued)
        val row = budgetDao.byFileId(FILE)
        assertEquals("v2", row?.targetVersionId)
        assertEquals(RefreshBudgetStatus.PENDING.name, row?.status)
    }

    @Test
    fun `bandwidth cap over 500MB skips refresh`() = runTest {
        downloadDao.put(refreshCompletedRow(FILE, versionId = "v1", sizeBytes = 200L * 1024 * 1024))
        // Already used 400 MB today; 400 + 200 = 600 > 500 cap.
        bandwidthStore.add(400L * 1024 * 1024)

        aligner().onItemUpdated(refreshItemOf(FILE, currentVersionId = "v2"))

        assertTrue(scheduler.enqueued.isEmpty())
    }

    @Test
    fun `enqueue carries forward lastRefreshAt`() = runTest {
        downloadDao.put(refreshCompletedRow(FILE, versionId = "v1"))
        // Previous refresh 10 minutes ago (outside rate limit) — value must survive.
        budgetDao.upsert(
            RefreshBudgetEntity(
                fileId = FILE,
                targetVersionId = "v1",
                status = RefreshBudgetStatus.DONE.name,
                lastRefreshAt = NOW - 10L * 60_000L,
                createdAt = NOW - 10L * 60_000L,
            ),
        )

        aligner().onItemUpdated(refreshItemOf(FILE, currentVersionId = "v2"))

        val row = budgetDao.byFileId(FILE)
        assertEquals("v2", row?.targetVersionId)
        assertEquals(NOW - 10L * 60_000L, row?.lastRefreshAt)
        assertEquals(NOW, row?.createdAt)
    }

    @Test
    fun `reconcileAll enqueues only stale pins`() = runTest {
        downloadDao.put(refreshCompletedRow("stale", versionId = "v1"))
        downloadDao.put(refreshCompletedRow("fresh", versionId = "v5"))
        fileRepository.items["stale"] = refreshItemOf("stale", currentVersionId = "v2") // advanced
        fileRepository.items["fresh"] = refreshItemOf("fresh", currentVersionId = "v5") // unchanged

        aligner().reconcileAll()

        assertEquals(listOf("stale"), scheduler.enqueued)
        assertEquals("v2", budgetDao.byFileId("stale")?.targetVersionId)
        assertNull(budgetDao.byFileId("fresh"))
    }

    @Test
    fun `reconcileAll evicts a pin deleted on the server - 404`() = runTest {
        downloadDao.put(refreshCompletedRow("gone", versionId = "v1"))
        // No entry in fileRepository.items for "gone" -> refreshItem returns
        // Failure(NOT_FOUND) -> reconcile must evict the local pin (same as the
        // live ITEM_DELETED path), not just log it.
        aligner().reconcileAll()

        assertEquals(listOf("gone"), downloadRepository.evicted)
        assertTrue(scheduler.enqueued.isEmpty())
    }

    @Test
    fun `reconcileAll leaves the pin on a transient error`() = runTest {
        downloadDao.put(refreshCompletedRow("flaky", versionId = "v1"))
        fileRepository.failWith = DataError.Remote.SERVER_ERROR

        aligner().reconcileAll()

        // Transient (5xx) -> not a delete; pin stays, nothing enqueued.
        assertTrue(downloadRepository.evicted.isEmpty())
        assertTrue(scheduler.enqueued.isEmpty())
    }

    @Test
    fun `bandwidth store rolls over across day boundary`() = runTest {
        bandwidthStore.add(100L)
        assertEquals(100L, bandwidthStore.usedToday())

        clock.advanceTo(NOW + 86_400_000L) // next day
        assertEquals(0L, bandwidthStore.usedToday())
    }

    @Test
    fun `reconciler registers periodic cadence on construction`() = runTest {
        // No COMPLETED downloads → reconcileAll early-returns; assert the
        // recurring catch-up (Phase J+) is registered exactly once at cold start.
        DownloadRefreshReconciler(
            aligner = aligner(),
            scheduler = scheduler,
            applicationScope = backgroundScope,
            dispatchers = TestDispatcherProvider(),
        )
        advanceUntilIdle()

        assertEquals(1, scheduler.periodicCount)
        assertTrue(scheduler.enqueued.isEmpty())
    }

    private companion object {
        const val FILE = "file-1"
        const val NOW = 1_000_000_000_000L
    }
}

// --- helpers -------------------------------------------------------------

@OptIn(ExperimentalTime::class)
private fun refreshItemOf(id: String, currentVersionId: String?): Item = Item(
    id = id,
    name = id,
    type = FileType.REGULAR,
    parentId = null,
    mimeType = "text/plain",
    sizeBytes = 10L,
    currentVersionId = currentVersionId,
    createdAt = Instant.fromEpochMilliseconds(0),
    updatedAt = Instant.fromEpochMilliseconds(0),
)

private fun refreshCompletedRow(
    fileId: String,
    versionId: String,
    sizeBytes: Long = 1024L,
): DownloadEntity = DownloadEntity(
    downloadId = "dl-$fileId",
    fileId = fileId,
    versionId = versionId,
    displayName = fileId,
    state = DownloadState.COMPLETED.name,
    bytesDownloaded = sizeBytes,
    totalBytes = sizeBytes,
    localCiphertextPath = "file://$fileId",
    sizeBytes = sizeBytes,
    createdAt = 0L,
    lastAccessedAt = null,
    errorReason = null,
    wrappedDek = "dek",
    partialPath = null,
)

private class RefreshTestDownloadDao : DownloadDao {
    private val rows = MutableStateFlow<List<DownloadEntity>>(emptyList())
    fun put(row: DownloadEntity) {
        rows.value = rows.value.filterNot { it.fileId == row.fileId } + row
    }
    override suspend fun upsert(entity: DownloadEntity) = put(entity)
    override fun observeAll(): Flow<List<DownloadEntity>> = rows.asStateFlow()
    override suspend fun byFileId(fileId: String): DownloadEntity? =
        rows.value.firstOrNull { it.fileId == fileId }
    override suspend fun touchLastAccessed(fileId: String, timestamp: Long) = Unit
    override suspend fun completedSizeBytes(): Long =
        rows.value.filter { it.state == DownloadState.COMPLETED.name }.sumOf { it.sizeBytes ?: 0L }
    override suspend fun updateDisplayNameIfPresent(fileId: String, displayName: String) = Unit
    override suspend fun delete(fileId: String) {
        rows.value = rows.value.filterNot { it.fileId == fileId }
    }
}

private class RefreshTestBudgetDao : RefreshBudgetDao {
    private val rows = MutableStateFlow<Map<String, RefreshBudgetEntity>>(emptyMap())
    override suspend fun upsert(entity: RefreshBudgetEntity) {
        rows.value = rows.value + (entity.fileId to entity)
    }
    override suspend fun pending(): List<RefreshBudgetEntity> =
        rows.value.values.filter { it.status == RefreshBudgetStatus.PENDING.name }
    override fun observePending(): Flow<List<RefreshBudgetEntity>> = flowOf(emptyList())
    override suspend fun byFileId(fileId: String): RefreshBudgetEntity? = rows.value[fileId]
    override suspend fun markDone(fileId: String, lastRefreshAt: Long) {
        rows.value[fileId]?.let {
            rows.value = rows.value + (fileId to it.copy(
                status = RefreshBudgetStatus.DONE.name,
                lastRefreshAt = lastRefreshAt,
            ))
        }
    }
    override suspend fun delete(fileId: String) {
        rows.value = rows.value - fileId
    }
}

private class RefreshTestScheduler : BackgroundRefreshScheduler {
    val enqueued = mutableListOf<String>()
    var periodicCount = 0
    override suspend fun enqueueRefresh(fileId: String) { enqueued += fileId }
    override suspend fun schedulePeriodic() { periodicCount++ }
    override suspend fun cancelAll() = Unit
}

private class RefreshTestOpenEditGuard : OpenEditGuard {
    val openFiles = mutableSetOf<String>()
    override fun isOpenForEdit(fileId: String): Boolean = fileId in openFiles
}

private class RefreshTestPendingUploadQuery : PendingUploadQuery {
    val pendingFiles = mutableSetOf<String>()
    override suspend fun findByFileId(fileId: String): PendingUpload? =
        if (fileId in pendingFiles) pendingUploadRowFor(fileId) else null
    override suspend fun findAllWithBaseVersionId(): List<PendingUpload> =
        pendingFiles.map { pendingUploadRowFor(it) }
    override suspend fun findByUploadId(uploadId: String): PendingUpload? = null
}

private fun pendingUploadRowFor(fileId: String) = PendingUpload(
    uploadId = "upload-$fileId",
    fileId = fileId,
    baseVersionId = "v1",
    parentId = null,
    displayName = "f",
    mimeType = "text/plain",
    plaintextSize = 1L,
    wrappedDek = "",
    temporaryCipherFilePath = "/tmp/$fileId",
    chunkSize = 1,
    chunkCount = 1,
)

private class RefreshTestSyncPreferences : SyncPreferences {
    var autoRefresh: Boolean = true
    override val lastEventId: Flow<String?> = flowOf(null)
    override val syncWifiOnly: Flow<Boolean> = flowOf(false)
    override val autoRefreshOffline: Flow<Boolean> get() = flowOf(autoRefresh)
    override suspend fun setLastEventId(eventId: String) = Unit
    override suspend fun clearLastEventId() = Unit
    override suspend fun setSyncWifiOnly(enabled: Boolean) = Unit
    override suspend fun setAutoRefreshOffline(enabled: Boolean) = Unit
}

@OptIn(ExperimentalTime::class)
private class RefreshTestClock(initialMs: Long) : Clock {
    private var nowMs: Long = initialMs
    fun advanceTo(ms: Long) { nowMs = ms }
    override fun now(): Instant = Instant.fromEpochMilliseconds(nowMs)
}

private object RefreshTestLogger : FoldioLogger {
    override fun debug(tag: String, message: String, throwable: Throwable?) = Unit
    override fun info(tag: String, message: String, throwable: Throwable?) = Unit
    override fun warn(tag: String, message: String, throwable: Throwable?) = Unit
    override fun error(tag: String, message: String, throwable: Throwable?) = Unit
}

/** Minimal [FileRepository] fake: only [refreshItem] is exercised (reconcileAll). */
private class RefreshTestFileRepository : FileRepository {
    val items = mutableMapOf<String, Item>()
    /** When set, refreshItem fails with this error regardless of [items]. */
    var failWith: DataError? = null
    override suspend fun refreshItem(itemId: String): Result<Item, DataError> {
        failWith?.let { return Result.Failure(it) }
        return items[itemId]?.let { Result.Success(it) }
            ?: Result.Failure(DataError.Remote.NOT_FOUND)
    }

    override fun pagedItems(
        parentId: String?,
        sortBy: SortBy,
        sortOrder: SortOrder,
        kindFilter: FileKind?,
        filesOnly: Boolean,
    ): Flow<PagingData<Item>> = emptyFlow()
    override fun searchPaged(query: String, parentId: String?): Flow<PagingData<Item>> = emptyFlow()
    override fun pagedRecents(): Flow<PagingData<Item>> = emptyFlow()
    override suspend fun getItems(parentId: String?, cursor: String?, limit: Int): Result<PaginatedItems, DataError> =
        Result.Failure(DataError.Remote.UNKNOWN)
    override fun observeFolderChildren(parentId: String?): Flow<List<Item>> = emptyFlow()
    override suspend fun getItem(id: String): Result<Item, DataError> = Result.Failure(DataError.Remote.UNKNOWN)
    override suspend fun getCachedItem(id: String): Item? = null
    override suspend fun getRecents(limit: Int): Result<List<Item>, DataError> = Result.Success(emptyList())
    override suspend fun getStorageUsage(): Result<StorageUsage, DataError> = Result.Failure(DataError.Remote.UNKNOWN)
    override suspend fun createFolder(name: String, parentId: String?): Result<Item, DataError> = Result.Failure(DataError.Remote.UNKNOWN)
    override suspend fun renameItem(id: String, name: String, baseVersionId: String?): Result<Item, DataError> = Result.Failure(DataError.Remote.UNKNOWN)
    override suspend fun moveItem(id: String, targetParentId: String, baseVersionId: String?): Result<Item, DataError> = Result.Failure(DataError.Remote.UNKNOWN)
    override suspend fun deleteItem(id: String): EmptyResult<DataError> = Result.Failure(DataError.Remote.UNKNOWN)
    override suspend fun batchDeleteAsync(itemIds: List<String>): Result<BatchOperationHandle, DataError> = Result.Failure(DataError.Remote.UNKNOWN)
    override suspend fun batchMoveAsync(itemIds: List<String>, targetParentId: String?): Result<BatchOperationHandle, DataError> = Result.Failure(DataError.Remote.UNKNOWN)
    override suspend fun pollBatchDeleteStatus(operationId: String): Result<BatchOperationStatus, DataError> = Result.Failure(DataError.Remote.UNKNOWN)
    override suspend fun pollBatchMoveStatus(operationId: String): Result<BatchOperationStatus, DataError> = Result.Failure(DataError.Remote.UNKNOWN)
    override suspend fun copyFile(sourceFileId: String, sourceVersionId: String?, parentId: String?, name: String?): Result<CopyOutcome, DataError> = Result.Failure(DataError.Remote.UNKNOWN)
    override suspend fun pollCopyAsyncStatus(operationId: String): Result<FolderCopyStatus, DataError> = Result.Failure(DataError.Remote.UNKNOWN)
    override suspend fun countChildren(parentId: String): Int = 0
    override suspend fun invalidateItem(itemId: String) = Unit
    override suspend fun invalidateAll() = Unit
}
