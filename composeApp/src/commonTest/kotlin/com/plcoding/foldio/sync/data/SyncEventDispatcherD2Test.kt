package com.plcoding.foldio.sync.data

import androidx.paging.PagingData
import com.plcoding.foldio.conflicts.domain.ConflictRecord
import com.plcoding.foldio.conflicts.domain.ConflictRepository
import com.plcoding.foldio.core.domain.storage.StorageUsage
import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.EmptyResult
import com.plcoding.foldio.core.domain.util.Result
import com.plcoding.foldio.core.test.TestDispatcherProvider
import com.plcoding.foldio.filemanagement.domain.BatchOperationHandle
import com.plcoding.foldio.filemanagement.domain.BatchOperationStatus
import com.plcoding.foldio.filemanagement.domain.CopyOutcome
import com.plcoding.foldio.filemanagement.domain.FileKind
import com.plcoding.foldio.filemanagement.domain.FileRepository
import com.plcoding.foldio.filemanagement.domain.FolderCopyStatus
import com.plcoding.foldio.filemanagement.domain.Item
import com.plcoding.foldio.filemanagement.domain.PaginatedItems
import com.plcoding.foldio.filemanagement.domain.SortBy
import com.plcoding.foldio.filemanagement.domain.SortOrder
import com.plcoding.foldio.sync.data.fakes.FakeSessionManager
import com.plcoding.foldio.sync.data.fakes.FakeSyncPreferences
import com.plcoding.foldio.sync.data.fakes.NoOpLogger
import com.plcoding.foldio.sync.domain.SyncEvent
import com.plcoding.foldio.sync.domain.SyncRepository
import com.plcoding.foldio.sync.domain.SyncStatus
import com.plcoding.foldio.upload.data.database.PendingUploadDao
import com.plcoding.foldio.upload.data.database.PendingUploadEntity
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Pins the W5' D2 (DeletedElsewhere) client-side synthesis (Path X).
 *
 * On `FILE_DELETED` SSE events the dispatcher cross-references
 * [PendingUploadDao.findByFileId]:
 *  - If a pending row exists AND `baseVersionId != null` (a queued or failed
 *    UPDATE upload) → synthesize a `DeletedElsewhere` conflict.
 *  - If no row OR `baseVersionId == null` (brand-new file) → no synthesis;
 *    the normal `invalidateItem` path still runs.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SyncEventDispatcherD2Test {

    @Test
    fun `ItemDeleted with pending update-upload synthesizes DeletedElsewhere conflict`() = runTest {
        val pending = pendingRow(
            uploadId = "u-1",
            fileId = "file-1",
            baseVersionId = "v-base",
            plaintextSize = 12_345L,
        )
        val conflictRepo = D2RecordingConflictRepository()
        val events = MutableSharedFlow<SyncEvent>(extraBufferCapacity = 4)
        buildDispatcher(
            events = events,
            conflictRepository = conflictRepo,
            pendingUploadDao = StubPendingUploadDao(byFileId = mapOf("file-1" to pending)),
            scope = CoroutineScope(UnconfinedTestDispatcher(testScheduler)),
        )

        events.emit(SyncEvent.ItemDeleted(itemId = "file-1", eventId = "1"))

        assertEquals(1, conflictRepo.upsertCalls.size, "expected one synthesis upsert")
        val record = conflictRepo.upsertCalls.single()
        assertEquals("file-1", record.fileId)
        assertEquals("v-base", record.mineVersionId)
        assertIs<ConflictRecord.Detection.DeletedElsewhere>(record.detection)
        assertNull(record.theirsVersionId, "DeletedElsewhere has no remote version")
        assertEquals(ConflictRecord.STATUS_DETECTED, record.status)
        assertEquals(12_345L, record.mineSizeBytes)
        assertNull(record.theirsSizeBytes, "no `theirs` side in a DeletedElsewhere conflict")
        assertTrue(
            record.mineDeviceName?.contains("device", ignoreCase = true) == true,
            "device label should be set, got: ${record.mineDeviceName}",
        )
    }

    @Test
    fun `ItemDeleted with no pending upload skips synthesis`() = runTest {
        val conflictRepo = D2RecordingConflictRepository()
        val events = MutableSharedFlow<SyncEvent>(extraBufferCapacity = 4)
        buildDispatcher(
            events = events,
            conflictRepository = conflictRepo,
            pendingUploadDao = StubPendingUploadDao(byFileId = emptyMap()),
            scope = CoroutineScope(UnconfinedTestDispatcher(testScheduler)),
        )

        events.emit(SyncEvent.ItemDeleted(itemId = "file-1", eventId = "1"))

        assertEquals(0, conflictRepo.upsertCalls.size, "no pending → no synthesis")
    }

    @Test
    fun `ItemDeleted with pending NEW-file upload skips synthesis`() = runTest {
        // baseVersionId == null means the pending upload is a brand-new file,
        // not an update — there's nothing to conflict against.
        val pending = pendingRow(
            uploadId = "u-1",
            fileId = "file-1",
            baseVersionId = null,
            plaintextSize = 1L,
        )
        val conflictRepo = D2RecordingConflictRepository()
        val events = MutableSharedFlow<SyncEvent>(extraBufferCapacity = 4)
        buildDispatcher(
            events = events,
            conflictRepository = conflictRepo,
            pendingUploadDao = StubPendingUploadDao(byFileId = mapOf("file-1" to pending)),
            scope = CoroutineScope(UnconfinedTestDispatcher(testScheduler)),
        )

        events.emit(SyncEvent.ItemDeleted(itemId = "file-1", eventId = "1"))

        assertEquals(
            0, conflictRepo.upsertCalls.size,
            "brand-new file upload + remote delete must not synthesize D2",
        )
    }

    // region helpers --------------------------------------------------------------

    private fun buildDispatcher(
        events: Flow<SyncEvent>,
        conflictRepository: ConflictRepository,
        pendingUploadDao: PendingUploadDao,
        scope: CoroutineScope,
    ): SyncEventDispatcher = SyncEventDispatcher(
        syncRepository = D2FakeSyncRepository(events),
        syncApiService = SyncApiService(
            httpClient = HttpClient(
                MockEngine { _ -> respond("", HttpStatusCode.OK, headersOf()) },
            ),
        ),
        syncPreferences = FakeSyncPreferences(),
        fileRepository = D2NoOpFileRepository,
        sessionManager = FakeSessionManager(loggedIn = true),
        conflictRepository = conflictRepository,
        downloadsAligner = com.plcoding.foldio.downloads.data.DownloadsAligner(
            downloadDao = NoOpDownloadDao,
            downloadRepository = NoOpDownloadRepository,
        ),
        versionRepository = NoOpVersionRepository,
        pendingUploadDao = pendingUploadDao,
        deviceIdProvider = FakeDeviceIdProvider,
        applicationScope = scope,
        dispatchers = TestDispatcherProvider(),
        logger = NoOpLogger,
    )

    private fun pendingRow(
        uploadId: String,
        fileId: String,
        baseVersionId: String?,
        plaintextSize: Long,
    ): PendingUploadEntity = PendingUploadEntity(
        uploadId = uploadId,
        fileId = fileId,
        versionId = "v-new",
        plaintextSize = plaintextSize,
        chunkSize = 1024,
        chunkCount = 1,
        lastSuccessfulChunk = -1,
        temporaryCipherFilePath = "/tmp/x",
        displayName = "x.txt",
        mimeType = "text/plain",
        parentId = null,
        baseVersionId = baseVersionId,
        keepBothToken = null,
        expectedCiphertextSha256 = "sha",
        expiresAt = "2099",
        createdAt = 1L,
        wrappedDek = "wrapped",
    )

    // endregion
}

/** PendingUploadDao stub that returns rows from a precomputed map. */
private class StubPendingUploadDao(
    private val byFileId: Map<String, PendingUploadEntity>,
) : PendingUploadDao {
    override suspend fun upsert(entity: PendingUploadEntity) = Unit
    override suspend fun findById(uploadId: String): PendingUploadEntity? = null
    override suspend fun findByFileId(fileId: String): PendingUploadEntity? = byFileId[fileId]
    override suspend fun findAll(): List<PendingUploadEntity> = byFileId.values.toList()
    override fun observeAll(): Flow<List<PendingUploadEntity>> = flowOf(byFileId.values.toList())
    override suspend fun setLastSuccessfulChunk(uploadId: String, index: Int) = Unit
    override suspend fun setLastErrorCode(uploadId: String, code: String?) = Unit
    override suspend fun delete(uploadId: String) = Unit
}

/** Records upsertConflict + deleteConflict calls in order. */
private class D2RecordingConflictRepository : ConflictRepository {
    val upsertCalls = mutableListOf<ConflictRecord>()
    val deleteCalls = mutableListOf<String>()
    override suspend fun upsertConflict(conflict: ConflictRecord) { upsertCalls += conflict }
    override suspend fun deleteConflict(fileId: String) { deleteCalls += fileId }
    override fun observeConflicts(): Flow<List<ConflictRecord>> = flowOf(emptyList())
    override suspend fun keepMine(fileId: String, baseVersionId: String, mineVersionId: String) =
        Result.Success(Unit)
    override suspend fun keepTheirs(fileId: String, baseVersionId: String) =
        Result.Success(Unit)
    override suspend fun keepBoth(fileId: String, baseVersionId: String, mineVersionId: String) =
        Result.Success(Unit)
    override suspend fun discardLocal(fileId: String) = Result.Success(Unit)
    override suspend fun saveAsNew(fileId: String) = Result.Success(Unit)
}

private class D2FakeSyncRepository(
    private val source: Flow<SyncEvent>,
) : SyncRepository {
    override val events: Flow<SyncEvent> = source
    override val status = MutableStateFlow(SyncStatus.SYNCED).asStateFlow()
    override val lastEventId: Flow<String?> = flowOf(null)
    override fun retry() = Unit
}

/** Minimal FileRepository — every method returns harmless defaults / fails.
 *  invalidateItem on the ItemDeleted path is the only thing the dispatcher
 *  exercises here, and it's a Unit no-op. */
private object D2NoOpFileRepository : FileRepository {
    override fun pagedItems(
        parentId: String?,
        sortBy: SortBy,
        sortOrder: SortOrder,
        kindFilter: FileKind?,
        filesOnly: Boolean,
    ): Flow<PagingData<Item>> = flowOf(PagingData.empty())
    override fun searchPaged(query: String, parentId: String?) = flowOf(PagingData.empty<Item>())
    override fun pagedRecents() = flowOf(PagingData.empty<Item>())
    override suspend fun getItems(parentId: String?, cursor: String?, limit: Int) =
        Result.Failure(DataError.Remote.UNKNOWN)
    override fun observeFolderChildren(parentId: String?) = flowOf(emptyList<Item>())
    override suspend fun getItem(id: String) = Result.Failure(DataError.Remote.UNKNOWN)
    override suspend fun getCachedItem(id: String): Item? = null
    override suspend fun getRecents(limit: Int) = Result.Failure(DataError.Remote.UNKNOWN)
    override suspend fun getStorageUsage(): Result<StorageUsage, DataError> =
        Result.Failure(DataError.Remote.UNKNOWN)
    override suspend fun createFolder(name: String, parentId: String?) =
        Result.Failure(DataError.Remote.UNKNOWN)
    override suspend fun renameItem(id: String, name: String, baseVersionId: String?) =
        Result.Failure(DataError.Remote.UNKNOWN)
    override suspend fun moveItem(id: String, targetParentId: String, baseVersionId: String?) =
        Result.Failure(DataError.Remote.UNKNOWN)
    override suspend fun deleteItem(id: String): EmptyResult<DataError> =
        Result.Failure(DataError.Remote.UNKNOWN)
    override suspend fun batchDeleteAsync(itemIds: List<String>) =
        Result.Failure(DataError.Remote.UNKNOWN)
    override suspend fun batchMoveAsync(itemIds: List<String>, targetParentId: String?) =
        Result.Failure(DataError.Remote.UNKNOWN)
    override suspend fun pollBatchDeleteStatus(operationId: String) =
        Result.Failure(DataError.Remote.UNKNOWN)
    override suspend fun pollBatchMoveStatus(operationId: String) =
        Result.Failure(DataError.Remote.UNKNOWN)
    override suspend fun copyFile(
        sourceFileId: String,
        sourceVersionId: String?,
        parentId: String?,
        name: String?,
    ): Result<CopyOutcome, DataError> = Result.Failure(DataError.Remote.UNKNOWN)
    override suspend fun pollCopyAsyncStatus(operationId: String):
        Result<FolderCopyStatus, DataError> = Result.Failure(DataError.Remote.UNKNOWN)
    override suspend fun countChildren(parentId: String) = 0
    override suspend fun invalidateItem(itemId: String) = Unit
    override suspend fun refreshItem(itemId: String) =
        Result.Failure(DataError.Remote.UNKNOWN)
    override suspend fun invalidateAll() = Unit
}
