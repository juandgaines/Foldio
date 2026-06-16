package com.plcoding.foldio.filemanagement.presentation.move

import androidx.paging.PagingData
import com.plcoding.foldio.auth.test.FakeNetworkObserver
import com.plcoding.foldio.core.domain.storage.StorageUsage
import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.EmptyResult
import com.plcoding.foldio.core.domain.util.Result
import com.plcoding.foldio.filemanagement.domain.BatchOperationHandle
import com.plcoding.foldio.filemanagement.domain.BatchOperationStatus
import com.plcoding.foldio.filemanagement.domain.CopyOutcome
import com.plcoding.foldio.filemanagement.domain.FileKind
import com.plcoding.foldio.filemanagement.domain.FileManagementError
import com.plcoding.foldio.filemanagement.domain.FileRepository
import com.plcoding.foldio.filemanagement.domain.FileType
import com.plcoding.foldio.filemanagement.domain.FolderCopyStatus
import com.plcoding.foldio.filemanagement.domain.Item
import com.plcoding.foldio.filemanagement.domain.PaginatedItems
import com.plcoding.foldio.filemanagement.domain.SortBy
import com.plcoding.foldio.filemanagement.domain.SortOrder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Single-item Move name-collision flow: a `409 FILE_DUPLICATE_NAME` surfaces a
 * Keep both / Cancel dialog (NOT a generic error), and Keep both retries the
 * move under a free `name (n)` via `moveItemRenamed`.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class MovePickerViewModelTest {

    private val dispatcher = UnconfinedTestDispatcher()

    @BeforeTest fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest fun tearDown() = Dispatchers.resetMain()

    private val itemToMove = item(id = "item1", name = "a.txt", type = FileType.REGULAR)
    private val target = item(id = "dst", name = "Dest", type = FileType.FOLDER)

    @Test
    fun `move duplicate surfaces Keep both dialog instead of a generic error`() = runTest {
        val repo = FakeMoveRepository(
            itemToMove = itemToMove,
            rootFolders = listOf(target),
            moveResult = Result.Failure(FileManagementError.DuplicateName()),
        )
        val vm = MovePickerViewModel(itemToMove.id, repo, FakeNetworkObserver(initial = true))
        vm.onStart()
        advanceUntilIdle()

        vm.onAction(MovePickerAction.DrillInto(target.id))
        advanceUntilIdle()
        vm.onAction(MovePickerAction.ConfirmMove)
        advanceUntilIdle()

        assertEquals("a.txt", vm.state.value.duplicateName, "Keep both / Cancel dialog shown")
        assertNull(vm.state.value.error, "no generic error for a name collision")
    }

    @Test
    fun `Keep both retries the move under the next free name`() = runTest {
        val repo = FakeMoveRepository(
            itemToMove = itemToMove,
            rootFolders = listOf(target),
            moveResult = Result.Failure(FileManagementError.DuplicateName()),
            renamedResult = Result.Success(itemToMove),
        )
        val vm = MovePickerViewModel(itemToMove.id, repo, FakeNetworkObserver(initial = true))
        val events = mutableListOf<MovePickerEvent>()
        val job = launch { vm.events.toList(events) }
        vm.onStart()
        advanceUntilIdle()

        vm.onAction(MovePickerAction.DrillInto(target.id))
        advanceUntilIdle()
        vm.onAction(MovePickerAction.ConfirmMove)
        advanceUntilIdle()
        assertEquals("a.txt", vm.state.value.duplicateName)

        vm.onAction(MovePickerAction.ConfirmKeepBoth)
        advanceUntilIdle()

        assertEquals(1, repo.renamedCalls.size, "Keep both issues exactly one move+rename")
        val call = repo.renamedCalls.single()
        assertEquals("item1", call.id)
        assertEquals("dst", call.targetParentId)
        assertEquals("a (1).txt", call.newName, "renamed to the next free name (suffix before extension)")
        assertTrue(events.any { it is MovePickerEvent.MoveSucceeded })
        assertNull(vm.state.value.duplicateName, "dialog cleared after success")
        job.cancel()
    }

    private fun item(id: String, name: String, type: FileType) = Item(
        id = id,
        name = name,
        type = type,
        parentId = "src",
        mimeType = if (type == FileType.FOLDER) null else "text/plain",
        sizeBytes = if (type == FileType.FOLDER) null else 10L,
        currentVersionId = if (type == FileType.FOLDER) null else "v1",
        createdAt = kotlin.time.Instant.fromEpochMilliseconds(0),
        updatedAt = kotlin.time.Instant.fromEpochMilliseconds(0),
    )
}

private class FakeMoveRepository(
    private val itemToMove: Item,
    private val rootFolders: List<Item>,
    private val moveResult: Result<Item, DataError>,
    private val renamedResult: Result<Item, DataError> = Result.Failure(DataError.Remote.UNKNOWN),
) : FileRepository {

    data class RenamedCall(val id: String, val targetParentId: String, val newName: String, val baseVersionId: String?)
    val renamedCalls = mutableListOf<RenamedCall>()

    override suspend fun getItem(id: String): Result<Item, DataError> = Result.Success(itemToMove)

    // Root level returns the target folder; deeper levels are empty.
    override suspend fun getItems(parentId: String?, cursor: String?, limit: Int): Result<PaginatedItems, DataError> =
        Result.Success(
            PaginatedItems(
                items = if (parentId == null) rootFolders else emptyList(),
                nextCursor = null,
                hasMore = false,
            ),
        )

    // Cache miss for the target's children — nextAvailableName seeds with the
    // colliding name itself, so it still resolves to "a.txt (1)".
    override suspend fun getCachedChildren(parentId: String?): List<Item> = emptyList()

    override suspend fun moveItem(id: String, targetParentId: String, baseVersionId: String?): Result<Item, DataError> =
        moveResult

    override suspend fun moveItemRenamed(
        id: String,
        targetParentId: String,
        newName: String,
        baseVersionId: String?,
    ): Result<Item, DataError> {
        renamedCalls += RenamedCall(id, targetParentId, newName, baseVersionId)
        return renamedResult
    }

    // --- benign stubs for the rest of the interface ---
    override fun pagedItems(parentId: String?, sortBy: SortBy, sortOrder: SortOrder, kindFilter: FileKind?, filesOnly: Boolean) =
        flowOf(PagingData.empty<Item>())
    override fun searchPaged(query: String, parentId: String?) = flowOf(PagingData.empty<Item>())
    override fun pagedRecents() = flowOf(PagingData.empty<Item>())
    override fun observeFolderChildren(parentId: String?) = flowOf(emptyList<Item>())
    override suspend fun getCachedItem(id: String): Item? = itemToMove
    override suspend fun getRecents(limit: Int): Result<List<Item>, DataError> = Result.Success(emptyList())
    override suspend fun getStorageUsage(): Result<StorageUsage, DataError> =
        Result.Success(StorageUsage(totalBytes = 0, usedBytes = 0, versionHistoryBytes = 0))
    override suspend fun createFolder(name: String, parentId: String?): Result<Item, DataError> =
        Result.Failure(DataError.Remote.UNKNOWN)
    override suspend fun renameItem(id: String, name: String, baseVersionId: String?): Result<Item, DataError> =
        Result.Failure(DataError.Remote.UNKNOWN)
    override suspend fun deleteItem(id: String): EmptyResult<DataError> = Result.Success(Unit)
    override suspend fun batchDeleteAsync(itemIds: List<String>): Result<BatchOperationHandle, DataError> =
        Result.Success(BatchOperationHandle("op", 0))
    override suspend fun batchMoveAsync(itemIds: List<String>, targetParentId: String?): Result<BatchOperationHandle, DataError> =
        Result.Success(BatchOperationHandle("op", 0))
    override suspend fun pollBatchDeleteStatus(operationId: String): Result<BatchOperationStatus, DataError> =
        Result.Failure(DataError.Remote.UNKNOWN)
    override suspend fun pollBatchMoveStatus(operationId: String): Result<BatchOperationStatus, DataError> =
        Result.Failure(DataError.Remote.UNKNOWN)
    override suspend fun copyFile(sourceFileId: String, sourceVersionId: String?, parentId: String?, name: String?): Result<CopyOutcome, DataError> =
        Result.Failure(DataError.Remote.UNKNOWN)
    override suspend fun pollCopyAsyncStatus(operationId: String): Result<FolderCopyStatus, DataError> =
        Result.Failure(DataError.Remote.UNKNOWN)
    override suspend fun countChildren(parentId: String): Int = 0
    override suspend fun invalidateItem(itemId: String) = Unit
    override suspend fun refreshItem(itemId: String): Result<Item, DataError> = Result.Failure(DataError.Remote.NOT_FOUND)
    override suspend fun invalidateAll() = Unit
}
