package com.plcoding.foldio.sync.data

import com.plcoding.foldio.auth.data.token.testForcedSessionTeardown
import androidx.paging.PagingData
import com.plcoding.foldio.conflicts.domain.ConflictRecord
import com.plcoding.foldio.conflicts.domain.ConflictRepository
import com.plcoding.foldio.conflicts.domain.ConflictResolutionError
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
import com.plcoding.foldio.upload.domain.PendingUpload
import com.plcoding.foldio.upload.domain.PendingUploadQuery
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
 * [PendingUploadQuery.findByFileId]:
 *  - If a pending row exists AND `baseVersionId != null` (a queued or failed
 *    UPDATE upload) → synthesize a `DeletedElsewhere` conflict.
 *  - If no row OR `baseVersionId == null` (brand-new file) → no synthesis;
 *    the normal `invalidateItem` path still runs.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SyncEventDispatcherD2Test {

    @Test
    fun `ItemDeleted delegates to conflictRepository synthesizeDeletedElsewhere`() = runTest {
        // After the helper extraction, the dispatcher no longer reads from
        // PendingUploadQuery / builds the conflict record itself — it
        // delegates to ConflictRepository.synthesizeDeletedElsewhere, which
        // owns the precondition filter (no pending row → NO_CONFLICT;
        // baseVersionId == null → NO_CONFLICT). The dispatcher's job here is
        // just to forward the fileId.
        val conflictRepo = D2RecordingConflictRepository()
        val events = MutableSharedFlow<SyncEvent>(extraBufferCapacity = 4)
        buildDispatcher(
            events = events,
            conflictRepository = conflictRepo,
            // PendingUploadQuery is no longer consulted by the dispatcher
            // for Path X — irrelevant for this assertion but kept non-null.
            pendingUploads = StubPendingUploadQuery(byFileId = emptyMap()),
            scope = CoroutineScope(UnconfinedTestDispatcher(testScheduler)),
        )

        events.emit(SyncEvent.ItemDeleted(itemId = "file-1", eventId = "1"))

        assertEquals(
            listOf("file-1"),
            conflictRepo.synthesizeCalls,
            "dispatcher must forward ITEM_DELETED.itemId to synthesizeDeletedElsewhere",
        )
        // The dispatcher must NOT call the raw upsert directly — that's the
        // repository's responsibility now.
        assertEquals(0, conflictRepo.upsertCalls.size)
    }

    @Test
    fun `ItemDeleted synthesizeDeletedElsewhere returning NO_CONFLICT is absorbed`() = runTest {
        // Repository signals "skipped" via Result.Success(NO_CONFLICT). The
        // dispatcher must accept that as a normal outcome — no exception
        // bubbles, the invalidate(itemId) path still runs.
        val conflictRepo = D2RecordingConflictRepository().apply {
            nextSynthesizeResult = Result.Success(com.plcoding.foldio.conflicts.domain.ConflictStatus.NO_CONFLICT)
        }
        val events = MutableSharedFlow<SyncEvent>(extraBufferCapacity = 4)
        buildDispatcher(
            events = events,
            conflictRepository = conflictRepo,
            pendingUploads = StubPendingUploadQuery(byFileId = emptyMap()),
            scope = CoroutineScope(UnconfinedTestDispatcher(testScheduler)),
        )

        events.emit(SyncEvent.ItemDeleted(itemId = "file-1", eventId = "1"))

        assertEquals(listOf("file-1"), conflictRepo.synthesizeCalls)
        // No assertion on side effects beyond the call — the dispatcher's
        // contract is "delegate + absorb"; the invalidate path continues
        // either way.
    }

    @Test
    fun `ItemDeleted synthesizeDeletedElsewhere returning Failure is logged and absorbed`() = runTest {
        // A repository-level Failure must NOT propagate to the dispatcher
        // loop's catch (which would log it as a generic handler failure).
        // The Path X site swallows the Failure explicitly with a warn log.
        val conflictRepo = D2RecordingConflictRepository().apply {
            nextSynthesizeResult = Result.Failure(
                com.plcoding.foldio.conflicts.domain.ConflictResolutionError.Unknown("synthetic"),
            )
        }
        val events = MutableSharedFlow<SyncEvent>(extraBufferCapacity = 4)
        buildDispatcher(
            events = events,
            conflictRepository = conflictRepo,
            pendingUploads = StubPendingUploadQuery(byFileId = emptyMap()),
            scope = CoroutineScope(UnconfinedTestDispatcher(testScheduler)),
        )

        events.emit(SyncEvent.ItemDeleted(itemId = "file-1", eventId = "1"))

        assertEquals(listOf("file-1"), conflictRepo.synthesizeCalls)
        // No assertion needed beyond "didn't throw" — the dispatcher
        // structurally absorbs repository Failures.
    }

    // region helpers --------------------------------------------------------------

    private fun buildDispatcher(
        events: Flow<SyncEvent>,
        conflictRepository: ConflictRepository,
        pendingUploads: PendingUploadQuery,
        scope: CoroutineScope,
    ): SyncEventDispatcher = SyncEventDispatcher(
        syncRepository = D2FakeSyncRepository(events),
        syncApiService = SyncApiService(
            httpClient = HttpClient(
                MockEngine { _ -> respond("", HttpStatusCode.OK, headersOf()) },
            ),
        ),
        // Path X tests don't drive FULL_SYNC_REQUIRED reconcile — the
        // always-gone stub is a safety net (and the empty pending query
        // short-circuits before any probe runs anyway). Post-EXT-012 the
        // dispatcher consumes the narrow `FileItemChecker` domain interface.
        fileItemChecker = newAlwaysGoneFileItemChecker(),
        syncPreferences = FakeSyncPreferences(),
        fileRepository = D2NoOpFileRepository,
        forcedSessionTeardown = testForcedSessionTeardown(FakeSessionManager(loggedIn = true)),
        conflictRepository = conflictRepository,
        downloadsAligner = com.plcoding.foldio.downloads.data.DownloadsAligner(
            downloadDao = NoOpDownloadDao,
            downloadRepository = NoOpDownloadRepository,
            refreshBudgetDao = NoOpRefreshBudgetDao,
            openEditGuard = NoOpOpenEditGuard,
            pendingUploads = NoOpPendingUploadQuery,
            syncPreferences = FakeSyncPreferences(),
            scheduler = NoOpBackgroundRefreshScheduler,
            bandwidthStore = noOpRefreshBandwidthStore(),
            fileRepository = RecordingFileRepository(),
            logger = NoOpLogger,
        ),
        editEnvelopeAligner = com.plcoding.foldio.externaledit.data.noopEditEnvelopeAligner(NoOpLogger),
        versionRepository = NoOpVersionRepository,
        pendingUploads = pendingUploads,
        backgroundUploadScheduler = RecordingBackgroundUploadScheduler(),
        applicationScope = scope,
        dispatchers = TestDispatcherProvider(),
        logger = NoOpLogger,
    )

    private fun pendingRow(
        uploadId: String,
        fileId: String,
        baseVersionId: String?,
        plaintextSize: Long,
    ): PendingUpload = PendingUpload(
        uploadId = uploadId,
        fileId = fileId,
        baseVersionId = baseVersionId,
        parentId = null,
        displayName = "x.txt",
        mimeType = "text/plain",
        plaintextSize = plaintextSize,
        wrappedDek = "wrapped-dek-test",
        temporaryCipherFilePath = "/tmp/x.bin",
        chunkSize = 5_242_880,
        chunkCount = 1,
    )

    // endregion
}

/** PendingUploadQuery stub that returns rows from a precomputed map. */
private class StubPendingUploadQuery(
    private val byFileId: Map<String, PendingUpload>,
) : PendingUploadQuery {
    override suspend fun findByFileId(fileId: String): PendingUpload? = byFileId[fileId]
    override suspend fun findAllWithBaseVersionId(): List<PendingUpload> =
        byFileId.values.filter { it.baseVersionId != null }
    override suspend fun findByUploadId(uploadId: String): PendingUpload? =
        byFileId.values.firstOrNull { it.uploadId == uploadId }
}

/** Records upsertConflict + deleteConflict + synthesizeDeletedElsewhere calls
 *  in order. The synthesize call site is what the post-extraction dispatcher
 *  drives — upserts happen inside the repository now. */
private class D2RecordingConflictRepository : ConflictRepository {
    val upsertCalls = mutableListOf<ConflictRecord>()
    val deleteCalls = mutableListOf<String>()
    val synthesizeCalls = mutableListOf<String>()

    /** Tunable result for synthesizeDeletedElsewhere. Default: CONFLICT. */
    var nextSynthesizeResult: Result<com.plcoding.foldio.conflicts.domain.ConflictStatus, com.plcoding.foldio.conflicts.domain.ConflictResolutionError> =
        Result.Success(com.plcoding.foldio.conflicts.domain.ConflictStatus.CONFLICT)

    override suspend fun upsertConflict(conflict: ConflictRecord) { upsertCalls += conflict }
    override suspend fun deleteConflict(fileId: String) { deleteCalls += fileId }
    override fun observeConflicts(): Flow<List<ConflictRecord>> = flowOf(emptyList())
    override suspend fun keepMine(fileId: String) = Result.Success(Unit)
    override suspend fun discardLocal(fileId: String) = Result.Success(Unit)
    override suspend fun saveAsNew(fileId: String) = Result.Success(Unit)
    override suspend fun synthesizeDeletedElsewhere(fileId: String) =
        nextSynthesizeResult.also { synthesizeCalls += fileId }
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
 *  exercises here, and it's a Unit no-op. `internal` so the sibling
 *  [SyncEventDispatcherFullSyncReconcileTest] can reuse it. */
internal object D2NoOpFileRepository : FileRepository {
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
