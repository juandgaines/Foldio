package com.plcoding.foldio.filemanagement.presentation.search

import androidx.paging.PagingData
import com.plcoding.foldio.auth.test.FakeNetworkObserver
import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.EmptyResult
import com.plcoding.foldio.core.domain.util.Result
import com.plcoding.foldio.filemanagement.domain.BatchOperationHandle
import com.plcoding.foldio.filemanagement.domain.BatchOperationStatus
import com.plcoding.foldio.filemanagement.domain.FileKind
import com.plcoding.foldio.filemanagement.domain.FileRepository
import com.plcoding.foldio.filemanagement.domain.FileType
import com.plcoding.foldio.filemanagement.domain.Item
import com.plcoding.foldio.filemanagement.domain.ItemPathResolver
import com.plcoding.foldio.filemanagement.domain.PaginatedItems
import com.plcoding.foldio.filemanagement.domain.RecentSearch
import com.plcoding.foldio.filemanagement.domain.RecentSearchesRepository
import com.plcoding.foldio.filemanagement.domain.SortBy
import com.plcoding.foldio.filemanagement.domain.SortOrder
import com.plcoding.foldio.core.domain.storage.StorageUsage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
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
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Presentation-layer tests for W6 Search scope plumbing (AC-W6-013 / AC-W6-030).
 *
 * Asserts that:
 *   - Default scope follows the launching folder context.
 *   - The paged flow re-keys (= calls `searchPaged` with new args) on scope
 *     change.
 *   - parentId routing matches the scope (Current → currentFolderId,
 *     Everywhere → null).
 *   - At root (no currentFolderId), Current still produces a null parentId
 *     so the data layer falls back to "Everywhere" safely.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SearchViewModelTest {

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
        currentFolderId: String? = null,
        repository: RecordingFileRepository = RecordingFileRepository(),
        networkObserver: FakeNetworkObserver = FakeNetworkObserver(initial = true),
        pathResolver: FakeItemPathResolver = FakeItemPathResolver(),
        recentSearchesRepository: RecordingRecentSearchesRepository = RecordingRecentSearchesRepository(),
    ): Pair<SearchViewModel, RecordingFileRepository> {
        val vm = SearchViewModel(
            fileRepository = repository,
            networkObserver = networkObserver,
            itemPathResolver = pathResolver,
            recentSearchesRepository = recentSearchesRepository,
            currentFolderId = currentFolderId,
        )
        return vm to repository
    }

    @Test
    fun `default scope is Current when launched inside a folder`() {
        val (vm, _) = viewModel(currentFolderId = "folder-abc")
        val state = vm.state.value
        assertEquals(SearchScope.Current, state.scope)
        assertEquals("folder-abc", state.currentFolderId)
    }

    @Test
    fun `default scope is Everywhere when launched from root`() {
        val (vm, _) = viewModel(currentFolderId = null)
        val state = vm.state.value
        assertEquals(SearchScope.Everywhere, state.scope)
        assertNull(state.currentFolderId)
    }

    @Test
    fun `SetScope changes scope in state`() {
        val (vm, _) = viewModel(currentFolderId = "folder-abc")
        vm.onAction(SearchAction.SetScope(SearchScope.Everywhere))
        assertEquals(SearchScope.Everywhere, vm.state.value.scope)
    }

    @Test
    fun `paged flow forwards parentId equal to currentFolderId when scope is Current`() = runTest(dispatcher) {
        val (vm, repo) = viewModel(currentFolderId = "folder-abc")

        val pagingJob = launch { vm.pagedResults.toList(mutableListOf()) }
        vm.onAction(SearchAction.OnQueryChange("report"))
        // Drain the 300ms debounce.
        dispatcher.scheduler.advanceUntilIdle()

        val matching = repo.searchPagedCalls.filter { it.query == "report" }
        assertTrue(matching.isNotEmpty(), "searchPaged should be invoked for the typed query")
        assertEquals("folder-abc", matching.last().parentId)

        pagingJob.cancel()
    }

    @Test
    fun `paged flow forwards null parentId when scope is Everywhere`() = runTest(dispatcher) {
        val (vm, repo) = viewModel(currentFolderId = "folder-abc")
        val pagingJob = launch { vm.pagedResults.toList(mutableListOf()) }

        vm.onAction(SearchAction.OnQueryChange("report"))
        vm.onAction(SearchAction.SetScope(SearchScope.Everywhere))
        dispatcher.scheduler.advanceUntilIdle()

        // Last invocation under Everywhere must omit parentId.
        val everywhereCalls = repo.searchPagedCalls.filter { it.parentId == null && it.query == "report" }
        assertTrue(
            everywhereCalls.isNotEmpty(),
            "Everywhere scope must call searchPaged with parentId=null; calls=${repo.searchPagedCalls}",
        )

        pagingJob.cancel()
    }

    @Test
    fun `at root Current scope still produces null parentId so server falls back to everywhere`() =
        runTest(dispatcher) {
            // currentFolderId = null but scope explicitly set to Current — defensive
            // path: the data layer should still get a null parentId.
            val (vm, repo) = viewModel(currentFolderId = null)
            val pagingJob = launch { vm.pagedResults.toList(mutableListOf()) }

            vm.onAction(SearchAction.SetScope(SearchScope.Current))
            vm.onAction(SearchAction.OnQueryChange("report"))
            dispatcher.scheduler.advanceUntilIdle()

            val matching = repo.searchPagedCalls.filter { it.query == "report" }
            assertTrue(matching.isNotEmpty())
            assertNull(matching.last().parentId)

            pagingJob.cancel()
        }

    @Test
    fun `blank query does not call searchPaged`() = runTest(dispatcher) {
        val (vm, repo) = viewModel(currentFolderId = "folder-abc")
        val pagingJob = launch { vm.pagedResults.toList(mutableListOf()) }

        vm.onAction(SearchAction.OnQueryChange("   "))
        dispatcher.scheduler.advanceUntilIdle()

        assertTrue(
            repo.searchPagedCalls.isEmpty(),
            "blank query must not invoke searchPaged; calls=${repo.searchPagedCalls}",
        )

        pagingJob.cancel()
    }

    @Test
    fun `SubmitQuery persists the trimmed query to the recents repo`() = runTest(dispatcher) {
        val recents = RecordingRecentSearchesRepository()
        val (vm, _) = viewModel(
            currentFolderId = "folder-abc",
            recentSearchesRepository = recents,
        )

        vm.onAction(SearchAction.OnQueryChange("  report  "))
        vm.onAction(SearchAction.SubmitQuery)
        dispatcher.scheduler.advanceUntilIdle()

        assertEquals(listOf("report"), recents.saved)
    }

    @Test
    fun `SubmitQuery with blank query does not call save`() = runTest(dispatcher) {
        val recents = RecordingRecentSearchesRepository()
        val (vm, _) = viewModel(recentSearchesRepository = recents)

        vm.onAction(SearchAction.SubmitQuery)
        dispatcher.scheduler.advanceUntilIdle()

        assertTrue(recents.saved.isEmpty())
    }

    @Test
    fun `OnResultClick persists the active trimmed query to recents`() = runTest(dispatcher) {
        // Regression for the empty-recents bug: search-as-you-type users tap a
        // result without ever pressing the IME Search key, so the recents table
        // stayed permanently empty. Tapping a result must seed recents too.
        val recents = RecordingRecentSearchesRepository()
        val (vm, _) = viewModel(recentSearchesRepository = recents)

        vm.onAction(SearchAction.OnQueryChange("  quarterly  "))
        vm.onAction(SearchAction.OnResultClick(searchResultItem(id = "item-1", parentId = "folder-1")))
        dispatcher.scheduler.advanceUntilIdle()

        assertEquals(listOf("quarterly"), recents.saved)
    }

    @Test
    fun `PickRecent populates query and re-saves to bump lastUsedAt`() = runTest(dispatcher) {
        val recents = RecordingRecentSearchesRepository()
        val (vm, _) = viewModel(recentSearchesRepository = recents)

        vm.onAction(SearchAction.PickRecent("budget"))
        dispatcher.scheduler.advanceUntilIdle()

        assertEquals("budget", vm.state.value.query)
        assertEquals(listOf("budget"), recents.saved)
    }

    @Test
    fun `RemoveRecent delegates to the repo`() = runTest(dispatcher) {
        val recents = RecordingRecentSearchesRepository()
        val (vm, _) = viewModel(recentSearchesRepository = recents)

        vm.onAction(SearchAction.RemoveRecent("invoices"))
        dispatcher.scheduler.advanceUntilIdle()

        assertEquals(listOf("invoices"), recents.deleted)
    }

    @Test
    fun `ClearAllRecents delegates to the repo`() = runTest(dispatcher) {
        val recents = RecordingRecentSearchesRepository()
        val (vm, _) = viewModel(recentSearchesRepository = recents)

        vm.onAction(SearchAction.ClearAllRecents)
        dispatcher.scheduler.advanceUntilIdle()

        assertEquals(1, recents.cleared)
    }

    @Test
    fun `scope toggle re-keys the paged flow with the new parentId`() = runTest(dispatcher) {
        val (vm, repo) = viewModel(currentFolderId = "folder-abc")
        val pagingJob = launch { vm.pagedResults.toList(mutableListOf()) }

        vm.onAction(SearchAction.OnQueryChange("report"))
        dispatcher.scheduler.advanceUntilIdle()
        val beforeToggle = repo.searchPagedCalls.size

        vm.onAction(SearchAction.SetScope(SearchScope.Everywhere))
        dispatcher.scheduler.advanceUntilIdle()
        val afterToggle = repo.searchPagedCalls.size

        assertTrue(
            afterToggle > beforeToggle,
            "scope change must re-key the flow; before=$beforeToggle after=$afterToggle",
        )

        pagingJob.cancel()
    }
}

// region Test doubles -----------------------------------------------------------

@OptIn(kotlin.time.ExperimentalTime::class)
private fun searchResultItem(id: String, parentId: String?): Item = Item(
    id = id,
    name = "result",
    type = FileType.REGULAR,
    parentId = parentId,
    mimeType = null,
    sizeBytes = null,
    currentVersionId = null,
    createdAt = kotlin.time.Instant.fromEpochMilliseconds(0),
    updatedAt = kotlin.time.Instant.fromEpochMilliseconds(0),
)

private class FakeItemPathResolver : ItemPathResolver {
    override suspend fun resolve(itemId: String): String = ItemPathResolver.ROOT_LABEL
    override suspend fun invalidate() = Unit
}

private class RecordingRecentSearchesRepository : RecentSearchesRepository {
    val saved = mutableListOf<String>()
    val deleted = mutableListOf<String>()
    var cleared = 0
    private val flow = MutableStateFlow<List<RecentSearch>>(emptyList())

    override fun observeRecent(limit: Int): Flow<List<RecentSearch>> = flow.asStateFlow()

    override suspend fun save(query: String) {
        saved += query
    }

    override suspend fun delete(query: String) {
        deleted += query
    }

    override suspend fun clearAll() {
        cleared += 1
    }
}

private class RecordingFileRepository : FileRepository {
    data class SearchCall(val query: String, val parentId: String?)

    val searchPagedCalls = mutableListOf<SearchCall>()

    override fun pagedItems(
        parentId: String?,
        sortBy: SortBy,
        sortOrder: SortOrder,
        kindFilter: FileKind?,
        filesOnly: Boolean,
    ): Flow<PagingData<Item>> = flowOf(PagingData.empty())

    override fun searchPaged(query: String, parentId: String?): Flow<PagingData<Item>> {
        searchPagedCalls += SearchCall(query, parentId)
        return flowOf(PagingData.empty())
    }

    override fun pagedRecents(): Flow<PagingData<Item>> = flowOf(PagingData.empty())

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
