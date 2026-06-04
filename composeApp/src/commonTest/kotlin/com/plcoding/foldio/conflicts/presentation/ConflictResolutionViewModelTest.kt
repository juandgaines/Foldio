package com.plcoding.foldio.conflicts.presentation

import androidx.paging.PagingData
import com.plcoding.foldio.conflicts.domain.ConflictRecord
import com.plcoding.foldio.conflicts.domain.ConflictRepository
import com.plcoding.foldio.conflicts.domain.ConflictResolutionError
import com.plcoding.foldio.conflicts.domain.ConflictStatus
import com.plcoding.foldio.core.data.network.NetworkObserver
import com.plcoding.foldio.core.domain.storage.StorageUsage
import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.EmptyResult
import com.plcoding.foldio.core.domain.util.Result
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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Phase C tests for ADR-025 — three-action collapse + canResolveAsMine removed.
 *
 * Verifies the [ConflictResolutionViewModel.onAction] dispatch table maps
 * each action to the right [ConflictRepository] method:
 *
 *  - OnKeepMine   → repository.keepMine
 *  - OnSaveAsNew  → repository.saveAsNew
 *  - OnKeepTheirs → repository.discardLocal
 *  - OnDiscard    → repository.discardLocal
 *  - OnDismiss    → emits ConflictResolutionEvent.Dismiss
 *
 * And that the offline guard short-circuits resolution actions to a
 * ShowError(error_no_internet) without touching the repository.
 *
 * Note — fun names use backticks but no parens, per
 * [[feedback_knative_backtick_paren_test_names]].
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ConflictResolutionViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun subscribe(vm: ConflictResolutionViewModel, scope: CoroutineScope): Job =
        scope.launch { vm.state.collect {} }

    @Test
    fun `OnKeepMine routes to repository keepMine`() = runTest {
        val repo = FakeConflictRepository(record = sampleEditEditRecord())
        val vm = makeVm(fileId = FILE_ID, conflictRepository = repo)
        val job = subscribe(vm, this)
        advanceUntilIdle()

        vm.onAction(ConflictResolutionAction.OnKeepMine)
        advanceUntilIdle()

        assertEquals(listOf(FILE_ID), repo.keepMineCalls)
        assertEquals(emptyList(), repo.saveAsNewCalls)
        assertEquals(emptyList(), repo.discardLocalCalls)
        job.cancel()
    }

    @Test
    fun `OnSaveAsNew routes to repository saveAsNew`() = runTest {
        val repo = FakeConflictRepository(record = sampleEditEditRecord())
        val vm = makeVm(fileId = FILE_ID, conflictRepository = repo)
        val job = subscribe(vm, this)
        advanceUntilIdle()

        vm.onAction(ConflictResolutionAction.OnSaveAsNew)
        advanceUntilIdle()

        assertEquals(emptyList(), repo.keepMineCalls)
        assertEquals(listOf(FILE_ID), repo.saveAsNewCalls)
        assertEquals(emptyList(), repo.discardLocalCalls)
        job.cancel()
    }

    @Test
    fun `OnKeepTheirs routes to repository discardLocal`() = runTest {
        val repo = FakeConflictRepository(record = sampleEditEditRecord())
        val vm = makeVm(fileId = FILE_ID, conflictRepository = repo)
        val job = subscribe(vm, this)
        advanceUntilIdle()

        vm.onAction(ConflictResolutionAction.OnKeepTheirs)
        advanceUntilIdle()

        assertEquals(emptyList(), repo.keepMineCalls)
        assertEquals(emptyList(), repo.saveAsNewCalls)
        assertEquals(listOf(FILE_ID), repo.discardLocalCalls)
        job.cancel()
    }

    @Test
    fun `OnDiscard routes to repository discardLocal`() = runTest {
        val repo = FakeConflictRepository(record = sampleDeletedElsewhereRecord())
        val vm = makeVm(fileId = FILE_ID, conflictRepository = repo)
        val job = subscribe(vm, this)
        advanceUntilIdle()

        vm.onAction(ConflictResolutionAction.OnDiscard)
        advanceUntilIdle()

        assertEquals(listOf(FILE_ID), repo.discardLocalCalls)
        job.cancel()
    }

    @Test
    fun `OnDismiss dispatches Dismiss event`() = runTest {
        val repo = FakeConflictRepository(record = sampleEditEditRecord())
        val vm = makeVm(fileId = FILE_ID, conflictRepository = repo)
        val job = subscribe(vm, this)
        advanceUntilIdle()

        // Collect the first emitted event.
        var captured: ConflictResolutionEvent? = null
        val eventsJob = launch { captured = vm.events.first() }

        vm.onAction(ConflictResolutionAction.OnDismiss)
        advanceUntilIdle()

        assertTrue(captured is ConflictResolutionEvent.Dismiss)
        // No repository call.
        assertEquals(emptyList(), repo.keepMineCalls)
        assertEquals(emptyList(), repo.saveAsNewCalls)
        assertEquals(emptyList(), repo.discardLocalCalls)
        eventsJob.cancel()
        job.cancel()
    }

    @Test
    fun `offline state blocks resolution and emits ShowError`() = runTest {
        val repo = FakeConflictRepository(record = sampleEditEditRecord())
        val vm = makeVm(
            fileId = FILE_ID,
            conflictRepository = repo,
            networkObserver = FakeNetworkObserver(connected = false),
        )
        val job = subscribe(vm, this)
        advanceUntilIdle()

        // Subscribe to the events channel before dispatching so we capture the
        // ShowError emission.
        var captured: ConflictResolutionEvent? = null
        val eventsJob = launch { captured = vm.events.first() }

        vm.onAction(ConflictResolutionAction.OnKeepMine)
        advanceUntilIdle()

        // Repository never touched while offline.
        assertEquals(emptyList(), repo.keepMineCalls)
        assertTrue(captured is ConflictResolutionEvent.ShowError)
        // State stays in non-loading because launchResolution short-circuited.
        assertEquals(false, vm.state.value.isLoading)
        assertEquals(true, vm.state.value.isOffline)
        eventsJob.cancel()
        job.cancel()
    }

    // ------------------------------------------------------------------------
    // Helpers
    // ------------------------------------------------------------------------

    private fun makeVm(
        fileId: String,
        conflictRepository: ConflictRepository,
        fileRepository: FileRepository = FakeFileRepository(),
        networkObserver: NetworkObserver = FakeNetworkObserver(connected = true),
    ): ConflictResolutionViewModel = ConflictResolutionViewModel(
        fileId = fileId,
        conflictRepository = conflictRepository,
        fileRepository = fileRepository,
        networkObserver = networkObserver,
    )

    private companion object {
        const val FILE_ID = "file-abc"
    }
}

// ---------------------------------------------------------------------------
// Fakes
// ---------------------------------------------------------------------------

private fun sampleEditEditRecord(): ConflictRecord = ConflictRecord(
    fileId = "file-abc",
    mineVersionId = null,
    detection = ConflictRecord.Detection.EditEdit(theirsVersionId = "v-server"),
    kind = null,
    status = ConflictRecord.STATUS_DETECTED,
    detectedAt = "2026-06-03T10:00:00Z",
    mineDeviceName = "Pixel 7 Pro",
    theirsDeviceName = "MacBook Pro",
    mineSizeBytes = 1024L,
    theirsSizeBytes = 2048L,
)

private fun sampleDeletedElsewhereRecord(): ConflictRecord = ConflictRecord(
    fileId = "file-abc",
    mineVersionId = null,
    detection = ConflictRecord.Detection.DeletedElsewhere,
    kind = null,
    status = ConflictRecord.STATUS_DETECTED,
    detectedAt = "2026-06-03T10:00:00Z",
    mineDeviceName = "Pixel 7 Pro",
    theirsDeviceName = null,
    mineSizeBytes = 1024L,
    theirsSizeBytes = null,
)

private class FakeConflictRepository(
    private val record: ConflictRecord?,
) : ConflictRepository {

    val keepMineCalls = mutableListOf<String>()
    val saveAsNewCalls = mutableListOf<String>()
    val discardLocalCalls = mutableListOf<String>()

    private val flow = MutableStateFlow(listOfNotNull(record))

    override suspend fun upsertConflict(conflict: ConflictRecord) {
        flow.value = listOf(conflict)
    }

    override suspend fun deleteConflict(fileId: String) {
        flow.value = flow.value.filterNot { it.fileId == fileId }
    }

    override fun observeConflicts(): Flow<List<ConflictRecord>> = flow

    override suspend fun keepMine(fileId: String): Result<Unit, ConflictResolutionError> {
        keepMineCalls += fileId
        return Result.Success(Unit)
    }

    override suspend fun saveAsNew(fileId: String): Result<Unit, ConflictResolutionError> {
        saveAsNewCalls += fileId
        return Result.Success(Unit)
    }

    override suspend fun discardLocal(fileId: String): Result<Unit, ConflictResolutionError> {
        discardLocalCalls += fileId
        return Result.Success(Unit)
    }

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

private class FakeNetworkObserver(connected: Boolean) : NetworkObserver {
    override val isConnected: StateFlow<Boolean> = MutableStateFlow(connected)
}

private class FakeFileRepository : FileRepository {

    private val items = mutableMapOf<String, Item>()

    override suspend fun getCachedItem(id: String): Item? = items[id]

    override suspend fun getItem(id: String): Result<Item, DataError> =
        items[id]?.let { Result.Success(it) }
            ?: Result.Failure(DataError.Remote.NOT_FOUND)

    override fun pagedItems(
        parentId: String?,
        sortBy: SortBy,
        sortOrder: SortOrder,
        kindFilter: FileKind?,
        filesOnly: Boolean,
    ): Flow<PagingData<Item>> = flowOf(PagingData.empty())

    override fun searchPaged(query: String, parentId: String?): Flow<PagingData<Item>> =
        flowOf(PagingData.empty())

    override fun pagedRecents(): Flow<PagingData<Item>> = flowOf(PagingData.empty())

    override fun observeFolderChildren(parentId: String?): Flow<List<Item>> = flowOf(emptyList())

    override suspend fun getItems(
        parentId: String?,
        cursor: String?,
        limit: Int,
    ): Result<PaginatedItems, DataError> =
        Result.Success(PaginatedItems(emptyList(), null, hasMore = false))

    override suspend fun getRecents(limit: Int): Result<List<Item>, DataError> =
        Result.Success(emptyList())

    override suspend fun getStorageUsage(): Result<StorageUsage, DataError> =
        Result.Success(StorageUsage(totalBytes = 0L, usedBytes = 0L, versionHistoryBytes = 0L))

    override suspend fun createFolder(name: String, parentId: String?): Result<Item, DataError> =
        Result.Failure(DataError.Remote.UNKNOWN)

    override suspend fun renameItem(
        id: String,
        name: String,
        baseVersionId: String?,
    ): Result<Item, DataError> = Result.Failure(DataError.Remote.UNKNOWN)

    override suspend fun moveItem(
        id: String,
        targetParentId: String,
        baseVersionId: String?,
    ): Result<Item, DataError> = Result.Failure(DataError.Remote.UNKNOWN)

    override suspend fun deleteItem(id: String): EmptyResult<DataError> = Result.Success(Unit)

    override suspend fun batchDeleteAsync(
        itemIds: List<String>,
    ): Result<BatchOperationHandle, DataError> = Result.Success(BatchOperationHandle("op-0", 0))

    override suspend fun batchMoveAsync(
        itemIds: List<String>,
        targetParentId: String?,
    ): Result<BatchOperationHandle, DataError> = Result.Success(BatchOperationHandle("op-0", 0))

    override suspend fun pollBatchDeleteStatus(
        operationId: String,
    ): Result<BatchOperationStatus, DataError> = Result.Failure(DataError.Remote.UNKNOWN)

    override suspend fun pollBatchMoveStatus(
        operationId: String,
    ): Result<BatchOperationStatus, DataError> = Result.Failure(DataError.Remote.UNKNOWN)

    override suspend fun copyFile(
        sourceFileId: String,
        sourceVersionId: String?,
        parentId: String?,
        name: String?,
    ): Result<CopyOutcome, DataError> = Result.Failure(DataError.Remote.UNKNOWN)

    override suspend fun pollCopyAsyncStatus(
        operationId: String,
    ): Result<FolderCopyStatus, DataError> = Result.Failure(DataError.Remote.UNKNOWN)

    override suspend fun countChildren(parentId: String): Int = 0

    override suspend fun invalidateItem(itemId: String) = Unit

    override suspend fun refreshItem(itemId: String): Result<Item, DataError> =
        Result.Failure(DataError.Remote.NOT_FOUND)

    override suspend fun invalidateAll() = Unit
}
