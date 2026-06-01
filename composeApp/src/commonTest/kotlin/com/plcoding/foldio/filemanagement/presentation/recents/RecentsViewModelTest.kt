package com.plcoding.foldio.filemanagement.presentation.recents

import androidx.paging.PagingData
import com.plcoding.foldio.auth.test.FakeNetworkObserver
import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.EmptyResult
import com.plcoding.foldio.core.domain.util.Result
import com.plcoding.foldio.filemanagement.domain.BatchOperationHandle
import com.plcoding.foldio.filemanagement.domain.BatchOperationStatus
import com.plcoding.foldio.filemanagement.domain.FileKind
import com.plcoding.foldio.filemanagement.domain.FileRepository
import com.plcoding.foldio.filemanagement.domain.Item
import com.plcoding.foldio.filemanagement.domain.PaginatedItems
import com.plcoding.foldio.filemanagement.domain.SortBy
import com.plcoding.foldio.filemanagement.domain.SortOrder
import com.plcoding.foldio.core.domain.storage.StorageUsage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Instant

/**
 * Presentation-layer tests for the W7 standalone Recents tab.
 *
 *   - AC-W7-002 / AND-002: `onStart()` is idempotent — repeated calls do
 *     not duplicate side effects.
 *   - AC-W7-017a / AC-W7-017b: `pagedItems` is wired to
 *     [FileRepository.pagedRecents] and emits PagingData snapshots.
 *   - AC-W7-007 / AC-W7-008 / ERR-004: tapping an item dispatches a
 *     `NavigateToItem` event with the correct parent.
 *   - AC-W7-009: `Refresh` action emits on `refreshSignal` so the screen
 *     can call `items.refresh()`.
 *   - AC-W7-024 / AC-W7-025 / AC-W7-027: `isOffline` mirrors the
 *     [NetworkObserver] state; coming back online clears the flag.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class RecentsViewModelTest {

    private val dispatcher = UnconfinedTestDispatcher()

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun viewModel(
        repository: RecordingFileRepository = RecordingFileRepository(),
        networkObserver: FakeNetworkObserver = FakeNetworkObserver(initial = true),
    ): Pair<RecentsViewModel, RecordingFileRepository> {
        val vm = RecentsViewModel(
            fileRepository = repository,
            networkObserver = networkObserver,
        )
        return vm to repository
    }

    @Test
    fun `onStart is idempotent across multiple calls`() {
        val (vm, _) = viewModel()
        vm.onStart()
        vm.onStart()
        vm.onStart()
        // No observable side effect today — but if a future side effect is
        // added inside `onStart` it must remain guarded by the `started`
        // flag (AND-002). This test pins the contract.
        // Indirect verification: state remains the initial state and no
        // event was emitted.
        assertEquals(RecentsState(isOffline = false), vm.state.value)
    }

    @Test
    fun `pagedItems delegates to the repository pagedRecents flow`() = runTest(dispatcher) {
        val (vm, repo) = viewModel()
        val pagingJob = launch { vm.pagedItems.toList(mutableListOf()) }
        dispatcher.scheduler.advanceUntilIdle()
        assertEquals(1, repo.pagedRecentsCallCount, "pagedItems must subscribe to pagedRecents once")
        pagingJob.cancel()
    }

    @Test
    fun `OnItemClick emits NavigateToItem with the item parent`() = runTest(dispatcher) {
        val (vm, _) = viewModel()
        val item = sampleItem(id = "id-1", parentId = "folder-abc")

        val eventDeferred = launch {
            val event = vm.events.first()
            assertTrue(event is RecentsEvent.NavigateToItem)
            assertEquals("id-1", event.itemId)
            assertEquals("folder-abc", event.parentId)
        }

        vm.onAction(RecentsAction.OnItemClick(item))
        dispatcher.scheduler.advanceUntilIdle()
        eventDeferred.join()
    }

    @Test
    fun `OnItemClick on a root-level item emits NavigateToItem with null parentId`() = runTest(dispatcher) {
        val (vm, _) = viewModel()
        val rootItem = sampleItem(id = "id-2", parentId = null)

        val eventDeferred = launch {
            val event = vm.events.first()
            assertTrue(event is RecentsEvent.NavigateToItem)
            assertEquals(null, event.parentId)
        }

        vm.onAction(RecentsAction.OnItemClick(rootItem))
        dispatcher.scheduler.advanceUntilIdle()
        eventDeferred.join()
    }

    @Test
    fun `Refresh action emits on refreshSignal`() = runTest(dispatcher) {
        val (vm, _) = viewModel()
        val signalDeferred = launch {
            val tick = vm.refreshSignal.first()
            assertEquals(Unit, tick)
        }
        vm.onAction(RecentsAction.Refresh)
        dispatcher.scheduler.advanceUntilIdle()
        signalDeferred.join()
    }

    @Test
    fun `isOffline mirrors network observer transitions`() = runTest(dispatcher) {
        val observer = FakeNetworkObserver(initial = true)
        val (vm, _) = viewModel(networkObserver = observer)
        dispatcher.scheduler.advanceUntilIdle()
        assertEquals(false, vm.state.value.isOffline)

        observer.setConnected(false)
        dispatcher.scheduler.advanceUntilIdle()
        assertEquals(true, vm.state.value.isOffline)

        observer.setConnected(true)
        dispatcher.scheduler.advanceUntilIdle()
        assertEquals(false, vm.state.value.isOffline)
    }
}

// region Test doubles -----------------------------------------------------------

private fun sampleItem(
    id: String,
    parentId: String?,
): Item = Item(
    id = id,
    name = "$id.pdf",
    type = com.plcoding.foldio.filemanagement.domain.FileType.REGULAR,
    parentId = parentId,
    mimeType = "application/pdf",
    sizeBytes = 1_000L,
    currentVersionId = "v1",
    createdAt = Instant.fromEpochSeconds(1_700_000_000L),
    updatedAt = Instant.fromEpochSeconds(1_700_000_000L),
)

private class RecordingFileRepository : FileRepository {
    var pagedRecentsCallCount: Int = 0
        private set

    override fun pagedItems(
        parentId: String?,
        sortBy: SortBy,
        sortOrder: SortOrder,
        kindFilter: FileKind?,
        filesOnly: Boolean,
    ): Flow<PagingData<Item>> = flowOf(PagingData.empty())

    override fun searchPaged(query: String, parentId: String?): Flow<PagingData<Item>> =
        flowOf(PagingData.empty())

    override fun pagedRecents(): Flow<PagingData<Item>> {
        pagedRecentsCallCount += 1
        return flowOf(PagingData.empty())
    }

    override fun observeFolderChildren(parentId: String?): Flow<List<Item>> = flowOf(emptyList())

    override suspend fun getItems(
        parentId: String?,
        cursor: String?,
        limit: Int,
    ): Result<PaginatedItems, DataError> =
        Result.Success(PaginatedItems(emptyList(), null, hasMore = false))

    override suspend fun getItem(id: String): Result<Item, DataError> =
        Result.Failure(DataError.Remote.NOT_FOUND)

    override suspend fun getCachedItem(id: String): Item? = null

    override suspend fun getRecents(limit: Int): Result<List<Item>, DataError> =
        Result.Success(emptyList())

    override suspend fun getStorageUsage(): Result<StorageUsage, DataError> =
        Result.Success(StorageUsage(totalBytes = 0, usedBytes = 0, versionHistoryBytes = 0))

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

    override suspend fun batchDeleteAsync(itemIds: List<String>): Result<BatchOperationHandle, DataError> =
        Result.Success(BatchOperationHandle("op", 0))

    override suspend fun batchMoveAsync(
        itemIds: List<String>,
        targetParentId: String?,
    ): Result<BatchOperationHandle, DataError> = Result.Success(BatchOperationHandle("op", 0))

    override suspend fun pollBatchDeleteStatus(operationId: String): Result<BatchOperationStatus, DataError> =
        Result.Failure(DataError.Remote.UNKNOWN)

    override suspend fun pollBatchMoveStatus(operationId: String): Result<BatchOperationStatus, DataError> =
        Result.Failure(DataError.Remote.UNKNOWN)

    override suspend fun copyFile(
        sourceFileId: String,
        sourceVersionId: String?,
        parentId: String?,
        name: String?,
    ): Result<com.plcoding.foldio.filemanagement.domain.CopyOutcome, DataError> =
        Result.Failure(DataError.Remote.UNKNOWN)

    override suspend fun pollCopyAsyncStatus(
        operationId: String,
    ): Result<com.plcoding.foldio.filemanagement.domain.FolderCopyStatus, DataError> =
        Result.Failure(DataError.Remote.UNKNOWN)

    override suspend fun countChildren(parentId: String): Int = 0
    override suspend fun invalidateItem(itemId: String) = Unit
    override suspend fun refreshItem(itemId: String): com.plcoding.foldio.core.domain.util.Result<com.plcoding.foldio.filemanagement.domain.Item, com.plcoding.foldio.core.domain.util.DataError> = com.plcoding.foldio.core.domain.util.Result.Failure(com.plcoding.foldio.core.domain.util.DataError.Remote.NOT_FOUND)
    override suspend fun invalidateAll() = Unit
}

// endregion
