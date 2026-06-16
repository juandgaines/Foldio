package com.plcoding.foldio.filemanagement.presentation.recents

import androidx.paging.PagingData
import com.plcoding.foldio.auth.test.FakeNetworkObserver
import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.EmptyResult
import com.plcoding.foldio.core.domain.util.Result
import com.plcoding.foldio.downloads.domain.DownloadRepository
import com.plcoding.foldio.downloads.domain.DownloadStatus
import com.plcoding.foldio.filemanagement.domain.BatchOperationHandle
import com.plcoding.foldio.filemanagement.domain.BatchOperationStatus
import com.plcoding.foldio.filemanagement.domain.CopyOutcome
import com.plcoding.foldio.filemanagement.domain.FileKind
import com.plcoding.foldio.filemanagement.domain.FileRepository
import com.plcoding.foldio.filemanagement.domain.FileType
import com.plcoding.foldio.core.designsystem.components.ItemSyncStatus
import com.plcoding.foldio.filemanagement.domain.Item
import com.plcoding.foldio.filemanagement.domain.PaginatedItems
import com.plcoding.foldio.filemanagement.domain.SortBy
import com.plcoding.foldio.filemanagement.domain.SortOrder
import com.plcoding.foldio.core.domain.storage.StorageUsage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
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
import kotlin.test.assertFalse
import kotlin.test.assertNull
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
        downloadRepository: FakeDownloadRepositoryForRecents = FakeDownloadRepositoryForRecents(),
        copyClipboard: com.plcoding.foldio.filemanagement.domain.clipboard.CopyClipboard =
            com.plcoding.foldio.filemanagement.domain.clipboard.InMemoryCopyClipboard(),
        externalEditor: com.plcoding.foldio.externaledit.fakes.FakeExternalEditor =
            com.plcoding.foldio.externaledit.fakes.FakeExternalEditor(),
        uploadRepository: com.plcoding.foldio.filemanagement.presentation.browser.FakeUploadRepository =
            com.plcoding.foldio.filemanagement.presentation.browser.FakeUploadRepository(),
    ): Triple<RecentsViewModel, RecordingFileRepository, FakeDownloadRepositoryForRecents> {
        val vm = RecentsViewModel(
            fileRepository = repository,
            networkObserver = networkObserver,
            downloadRepository = downloadRepository,
            versionRepository = com.plcoding.foldio.versioning.presentation.fakes.FakeVersionRepository(),
            copyClipboard = copyClipboard,
            externalEditor = externalEditor,
            conflictRepository = com.plcoding.foldio.conflicts.presentation.fakes.FakeConflictRepository(),
            chooserActivityCoordinator = com.plcoding.foldio.auth.domain.ChooserActivityCoordinator(),
            uploadRepository = uploadRepository,
        )
        return Triple(vm, repository, downloadRepository)
    }

    @Test
    fun `onStart is idempotent across multiple calls`() {
        val (vm, _, _) = viewModel()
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
        val (vm, repo, _) = viewModel()
        val pagingJob = launch { vm.pagedItems.toList(mutableListOf()) }
        dispatcher.scheduler.advanceUntilIdle()
        assertEquals(1, repo.pagedRecentsCallCount, "pagedItems must subscribe to pagedRecents once")
        pagingJob.cancel()
    }

    @Test
    fun `OnItemClick on a file navigates to its parent folder in Files`() = runTest(dispatcher) {
        // #181 — file taps navigate to where the file lives (its parent folder)
        // via NavigateToItem instead of opening ExternalEditor.view.
        val fakeEditor = com.plcoding.foldio.externaledit.fakes.FakeExternalEditor()
        val vm = RecentsViewModel(
            fileRepository = RecordingFileRepository(),
            networkObserver = FakeNetworkObserver(initial = true),
            downloadRepository = FakeDownloadRepositoryForRecents(),
            versionRepository = com.plcoding.foldio.versioning.presentation.fakes.FakeVersionRepository(),
            copyClipboard = com.plcoding.foldio.filemanagement.domain.clipboard.InMemoryCopyClipboard(),
            externalEditor = fakeEditor,
            conflictRepository = com.plcoding.foldio.conflicts.presentation.fakes.FakeConflictRepository(),
            chooserActivityCoordinator = com.plcoding.foldio.auth.domain.ChooserActivityCoordinator(),
            uploadRepository = com.plcoding.foldio.filemanagement.presentation.browser.FakeUploadRepository(),
        )
        val item = sampleItem(id = "id-1", parentId = "folder-abc")

        val eventDeferred = launch {
            val event = vm.events.first()
            assertTrue(event is RecentsEvent.NavigateToItem)
            assertEquals("id-1", (event as RecentsEvent.NavigateToItem).itemId)
            assertEquals("folder-abc", event.parentId)
        }

        vm.onAction(RecentsAction.OnItemClick(item))
        dispatcher.scheduler.advanceUntilIdle()
        eventDeferred.join()

        assertEquals(0, fakeEditor.viewed.size, "tap must not invoke ExternalEditor.view")
    }

    @Test
    fun `OnItemClick on a folder still emits NavigateToItem`() = runTest(dispatcher) {
        // W5' carry-over — folder taps in Recents (rare in practice) still
        // route to the legacy NavigateToItem event so the user has a path
        // forward. ExternalEditor.view is NOT invoked for folders.
        val fakeEditor = com.plcoding.foldio.externaledit.fakes.FakeExternalEditor()
        val vm = RecentsViewModel(
            fileRepository = RecordingFileRepository(),
            networkObserver = FakeNetworkObserver(initial = true),
            downloadRepository = FakeDownloadRepositoryForRecents(),
            versionRepository = com.plcoding.foldio.versioning.presentation.fakes.FakeVersionRepository(),
            copyClipboard = com.plcoding.foldio.filemanagement.domain.clipboard.InMemoryCopyClipboard(),
            externalEditor = fakeEditor,
            conflictRepository = com.plcoding.foldio.conflicts.presentation.fakes.FakeConflictRepository(),
            chooserActivityCoordinator = com.plcoding.foldio.auth.domain.ChooserActivityCoordinator(),
            uploadRepository = com.plcoding.foldio.filemanagement.presentation.browser.FakeUploadRepository(),
        )
        val folder = sampleItem(
            id = "folder-1",
            parentId = null,
            type = com.plcoding.foldio.filemanagement.domain.FileType.FOLDER,
        )

        val eventDeferred = launch {
            val event = vm.events.first()
            assertTrue(event is RecentsEvent.NavigateToItem)
            assertEquals("folder-1", event.itemId)
        }

        vm.onAction(RecentsAction.OnItemClick(folder))
        dispatcher.scheduler.advanceUntilIdle()
        eventDeferred.join()

        assertEquals(0, fakeEditor.viewed.size, "folder taps must not invoke ExternalEditor.view")
    }

    @Test
    fun `Refresh action emits on refreshSignal`() = runTest(dispatcher) {
        val (vm, _, _) = viewModel()
        val signalDeferred = launch {
            val tick = vm.refreshSignal.first()
            assertEquals(Unit, tick)
        }
        vm.onAction(RecentsAction.Refresh)
        dispatcher.scheduler.advanceUntilIdle()
        signalDeferred.join()
    }

    // --- Issue #182 — per-row action sheet wiring --------------------------

    @Test
    fun `OnItemLongPress populates selectedItemForActions`() = runTest(dispatcher) {
        val (vm, _, _) = viewModel()
        val item = sampleItem(id = "i1", parentId = "p1")

        vm.onAction(RecentsAction.OnItemLongPress(item))
        dispatcher.scheduler.advanceUntilIdle()

        assertEquals(item, vm.state.value.selectedItemForActions)
    }

    @Test
    fun `DismissItemActionsSheet clears selectedItemForActions`() = runTest(dispatcher) {
        val (vm, _, _) = viewModel()
        val item = sampleItem(id = "i1", parentId = "p1")
        vm.onAction(RecentsAction.OnItemLongPress(item))
        dispatcher.scheduler.advanceUntilIdle()
        assertEquals(item, vm.state.value.selectedItemForActions)

        vm.onAction(RecentsAction.DismissItemActionsSheet)
        dispatcher.scheduler.advanceUntilIdle()
        assertEquals(null, vm.state.value.selectedItemForActions)
    }

    @Test
    fun `OnItemCopyClick stages the clipboard and does NOT call copyFile`() = runTest(dispatcher) {
        val item = sampleItem(id = "i1", parentId = "p1")
        val repo = RecordingFileRepository().apply {
            copyResult = Result.Success(
                CopyOutcome.SyncFileCopy(
                    fileId = item.id,
                    newVersionId = "v-copy",
                    createdAt = "2026-06-02T12:00:00Z",
                ),
            )
        }
        val clipboard = com.plcoding.foldio.filemanagement.domain.clipboard.InMemoryCopyClipboard()
        val (vm, _, _) = viewModel(repository = repo, copyClipboard = clipboard)

        // Issue #194 polish-1: stage-time Info snackbar so the user knows the
        // clipboard armed. Drain it via Turbine — the channel is RENDEZVOUS
        // so the VM's send suspends until we collect.
        val eventDeferred = launch {
            val event = vm.events.first()
            assertTrue(
                event is RecentsEvent.ShowClipboardStagedSnackbar,
                "expected ShowClipboardStagedSnackbar; got $event",
            )
            assertEquals(
                item.name,
                (event as RecentsEvent.ShowClipboardStagedSnackbar).displayName,
            )
        }

        vm.onAction(RecentsAction.OnItemCopyClick(item))
        dispatcher.scheduler.advanceUntilIdle()
        eventDeferred.join()

        // Issue #194: Copy on Recents no longer fires the network — it stages
        // to the app-global clipboard. The Paste here button on Files (the
        // only surface with a meaningful currentFolder) is what fires copy.
        assertEquals(0, repo.copyCallCount, "Copy must NOT hit the API from Recents")
        val staged = clipboard.clipboard.value
        assertEquals(item.id, staged?.fileId)
        assertEquals(item.name, staged?.displayName)
        // Sheet dismisses on Copy tap.
        assertEquals(null, vm.state.value.selectedItemForActions)
    }

    @Test
    fun `OnItemDeleteClick opens the confirm dialog without deleting`() = runTest(dispatcher) {
        val item = sampleItem(id = "i1", parentId = "p1")
        val repo = RecordingFileRepository().apply {
            deleteResult = Result.Success(Unit)
        }
        val (vm, _, _) = viewModel(repository = repo)

        vm.onAction(RecentsAction.OnItemDeleteClick(item))
        dispatcher.scheduler.advanceUntilIdle()

        assertTrue(vm.state.value.showDeleteDialog)
        assertEquals(0, repo.deleteCallCount)
    }

    @Test
    fun `ConfirmDelete on Success emits no snackbar - row disappears`() = runTest(dispatcher) {
        val item = sampleItem(id = "i1", parentId = "p1")
        val repo = RecordingFileRepository().apply {
            deleteResult = Result.Success(Unit)
        }
        val (vm, _, _) = viewModel(repository = repo)

        val events = mutableListOf<RecentsEvent>()
        val eventJob = launch { vm.events.collect { events.add(it) } }
        vm.onAction(RecentsAction.ConfirmDelete(item))
        dispatcher.scheduler.advanceUntilIdle()

        assertEquals(1, repo.deleteCallCount)
        assertEquals(item.id, repo.lastDeleteId)
        // Policy: delete success is silent — the row disappears on refresh.
        assertTrue(events.isEmpty(), "delete success must not emit a snackbar")
        eventJob.cancel()
    }

    @Test
    fun `ConfirmDelete on NOT_FOUND is treated as success - no snackbar`() = runTest(dispatcher) {
        val item = sampleItem(id = "i1", parentId = "p1")
        val repo = RecordingFileRepository().apply {
            deleteResult = Result.Failure(DataError.Remote.NOT_FOUND)
        }
        val (vm, _, _) = viewModel(repository = repo)

        val events = mutableListOf<RecentsEvent>()
        val eventJob = launch { vm.events.collect { events.add(it) } }
        vm.onAction(RecentsAction.ConfirmDelete(item))
        dispatcher.scheduler.advanceUntilIdle()

        assertTrue(events.isEmpty(), "NOT_FOUND delete must not emit a snackbar")
        eventJob.cancel()
    }

    @Test
    fun `OnMovePickerResult moved emits ShowMoveSuccessSnackbar`() = runTest(dispatcher) {
        val repo = RecordingFileRepository()
        val (vm, _, _) = viewModel(repository = repo)

        val eventDeferred = launch {
            val event = vm.events.first()
            assertEquals(RecentsEvent.ShowMoveSuccessSnackbar("Documents"), event)
        }
        vm.onAction(RecentsAction.OnMovePickerResult(moved = true, folderName = "Documents"))
        dispatcher.scheduler.advanceUntilIdle()
        eventDeferred.join()
    }

    @Test
    fun `OnItemDownloadClick dispatches externalEditor download and does not queue offline pin`() = runTest(dispatcher) {
        // W5' preview pivot — kebab Download is SAF export now.
        val item = sampleItem(id = "i1", parentId = "p1")
        val downloadRepo = FakeDownloadRepositoryForRecents()
        val externalEditor = com.plcoding.foldio.externaledit.fakes.FakeExternalEditor()
        val (vm, _, _) = viewModel(downloadRepository = downloadRepo, externalEditor = externalEditor)

        vm.onAction(RecentsAction.OnItemDownloadClick(item))
        dispatcher.scheduler.advanceUntilIdle()

        // SAF export fired with the right ids + name + mime + size.
        assertEquals(1, externalEditor.downloaded.size)
        val call = externalEditor.downloaded.single()
        assertEquals(item.id, call.fileId)
        assertEquals("v1", call.versionId)
        assertEquals(item.name, call.displayName)
        assertEquals("application/pdf", call.mimeType)
        assertEquals(1_000L, call.plaintextSize)

        // The internal-cache pin path must NOT have been touched.
        assertEquals(0, downloadRepo.queueCallCount)
    }

    @Test
    fun `OnItemAvailableOfflineClick dispatches queueDownload and emits ShowAvailableOfflineStartedSnackbar`() = runTest(dispatcher) {
        // W5' preview pivot — Available offline preserves pre-pivot Download semantics.
        val item = sampleItem(id = "i1", parentId = "p1")
        val downloadRepo = FakeDownloadRepositoryForRecents()
        val externalEditor = com.plcoding.foldio.externaledit.fakes.FakeExternalEditor()
        val (vm, _, _) = viewModel(downloadRepository = downloadRepo, externalEditor = externalEditor)

        val eventDeferred = launch {
            val event = vm.events.first()
            assertTrue(event is RecentsEvent.ShowAvailableOfflineStartedSnackbar)
            assertEquals(item.name, event.displayName)
        }
        vm.onAction(RecentsAction.OnItemAvailableOfflineClick(item))
        dispatcher.scheduler.advanceUntilIdle()
        eventDeferred.join()

        assertEquals(1, downloadRepo.queueCallCount)
        assertEquals(item.id, downloadRepo.lastQueuedFileId)
        // SAF path must NOT fire.
        assertEquals(0, externalEditor.downloaded.size)
    }

    @Test
    fun `a pending pinned refresh maps the item to a SYNCING badge`() = runTest(dispatcher) {
        // #281 — a pinned file refreshing to a new version keeps its downloads row
        // COMPLETED (old version readable offline) and tracks the refresh in
        // refresh_budget. observeRefreshingFileIds surfaces that window so the VM
        // resolves SYNCING (Activity-tier), winning over COMPLETED→AVAILABLE.
        val downloadRepo = FakeDownloadRepositoryForRecents()
        val (vm, _, _) = viewModel(downloadRepository = downloadRepo)
        vm.onStart()
        dispatcher.scheduler.advanceUntilIdle()

        // Initially no refresh in flight → no badge for the file.
        assertEquals(null, vm.state.value.syncStatusByItemId["i1"])

        downloadRepo.emitRefreshing(setOf("i1"))
        dispatcher.scheduler.advanceUntilIdle()
        assertEquals(ItemSyncStatus.SYNCING, vm.state.value.syncStatusByItemId["i1"])

        // Refresh completes → drops out of the refreshing set → SYNCING clears.
        downloadRepo.emitRefreshing(emptySet())
        dispatcher.scheduler.advanceUntilIdle()
        assertEquals(null, vm.state.value.syncStatusByItemId["i1"])
    }

    @Test
    fun `a new-version upload of an existing file maps the row to an upload badge`() = runTest(dispatcher) {
        // #280 — uploading a new version of an already-listed file shows in-row
        // activity. observeUploadsByFileId feeds the badge map; Uploading → the
        // UPLOADING badge, a failure → ERROR, and clearing drops the badge.
        val uploads = com.plcoding.foldio.filemanagement.presentation.browser.FakeUploadRepository()
        val (vm, _, _) = viewModel(uploadRepository = uploads)
        vm.onStart()
        dispatcher.scheduler.advanceUntilIdle()

        assertEquals(null, vm.state.value.syncStatusByItemId["i1"])

        uploads.emitUploadActivity(mapOf("i1" to com.plcoding.foldio.upload.domain.UploadActivityStatus.Uploading))
        dispatcher.scheduler.advanceUntilIdle()
        assertEquals(ItemSyncStatus.UPLOADING, vm.state.value.syncStatusByItemId["i1"])

        uploads.emitUploadActivity(mapOf("i1" to com.plcoding.foldio.upload.domain.UploadActivityStatus.Failed))
        dispatcher.scheduler.advanceUntilIdle()
        assertEquals(ItemSyncStatus.ERROR, vm.state.value.syncStatusByItemId["i1"])

        uploads.emitUploadActivity(emptyMap())
        dispatcher.scheduler.advanceUntilIdle()
        assertEquals(null, vm.state.value.syncStatusByItemId["i1"])
    }

    @Test
    fun `OnItemShowVersionsClick emits NavigateToVersions for a file`() = runTest(dispatcher) {
        val item = sampleItem(id = "i1", parentId = "p1")
        val (vm, _, _) = viewModel()

        val eventDeferred = launch {
            val event = vm.events.first()
            assertTrue(event is RecentsEvent.NavigateToVersions)
            assertEquals(item.id, event.itemId)
            assertEquals(item.name, event.itemName)
        }
        vm.onAction(RecentsAction.OnItemShowVersionsClick(item))
        dispatcher.scheduler.advanceUntilIdle()
        eventDeferred.join()
    }

    @Test
    fun `OnItemRenameClick opens the rename dialog then ConfirmRename renames inline`() = runTest(dispatcher) {
        val item = sampleItem(id = "i1", parentId = "p1")
        val repo = RecordingFileRepository().apply {
            renameResult = Result.Success(item.copy(name = "renamed.txt"))
        }
        val (vm, _, _) = viewModel(repository = repo)

        // Parity with Files: rename is an inline dialog, not a deflect to Files.
        vm.onAction(RecentsAction.OnItemRenameClick(item))
        dispatcher.scheduler.advanceUntilIdle()
        assertTrue(vm.state.value.showRenameDialog)
        assertEquals(0, repo.renameCallCount)

        vm.onAction(RecentsAction.ConfirmRename("renamed.txt"))
        dispatcher.scheduler.advanceUntilIdle()

        assertEquals(1, repo.renameCallCount)
        assertEquals(item.id, repo.lastRenameId)
        assertEquals("renamed.txt", repo.lastRenameName)
        assertFalse(vm.state.value.showRenameDialog)
        assertNull(vm.state.value.selectedItemForActions)
    }

    // #262 — the Share row + OnItemShareClick action were removed from the
    // Recents action sheet (future-wave no-op everywhere; not in the Figma
    // sheet). The previous `OnItemShareClick emits ShowShareNotYetSnackbar`
    // test was deleted along with the action.

    @Test
    fun `isOffline mirrors network observer transitions`() = runTest(dispatcher) {
        val observer = FakeNetworkObserver(initial = true)
        val (vm, _, _) = viewModel(networkObserver = observer)
        // onStart() is what subscribes the network observer (matches the screen
        // contract); without it isOffline never tracks the observer transitions.
        vm.onStart()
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
    type: com.plcoding.foldio.filemanagement.domain.FileType =
        com.plcoding.foldio.filemanagement.domain.FileType.REGULAR,
): Item = Item(
    id = id,
    name = "$id.pdf",
    type = type,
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

    // Issue #182 — Copy + Delete are the per-row action handlers; expose
    // mutable result vars + call recorders so tests can drive both branches.
    var copyResult: Result<CopyOutcome, DataError> = Result.Failure(DataError.Remote.UNKNOWN)
    var deleteResult: EmptyResult<DataError> = Result.Success(Unit)
    var renameResult: Result<Item, DataError> = Result.Failure(DataError.Remote.UNKNOWN)
    var copyCallCount: Int = 0
        private set
    var deleteCallCount: Int = 0
        private set
    var lastCopySourceFileId: String? = null
        private set
    var lastDeleteId: String? = null
        private set
    var renameCallCount: Int = 0
        private set
    var lastRenameId: String? = null
        private set
    var lastRenameName: String? = null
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
    ): Result<Item, DataError> {
        renameCallCount += 1
        lastRenameId = id
        lastRenameName = name
        return renameResult
    }

    override suspend fun moveItem(
        id: String,
        targetParentId: String,
        baseVersionId: String?,
    ): Result<Item, DataError> = Result.Failure(DataError.Remote.UNKNOWN)

    override suspend fun deleteItem(id: String): EmptyResult<DataError> {
        deleteCallCount += 1
        lastDeleteId = id
        return deleteResult
    }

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
    ): Result<com.plcoding.foldio.filemanagement.domain.CopyOutcome, DataError> {
        copyCallCount += 1
        lastCopySourceFileId = sourceFileId
        return copyResult
    }

    override suspend fun pollCopyAsyncStatus(
        operationId: String,
    ): Result<com.plcoding.foldio.filemanagement.domain.FolderCopyStatus, DataError> =
        Result.Failure(DataError.Remote.UNKNOWN)

    override suspend fun countChildren(parentId: String): Int = 0
    override suspend fun invalidateItem(itemId: String) = Unit
    override suspend fun refreshItem(itemId: String): com.plcoding.foldio.core.domain.util.Result<com.plcoding.foldio.filemanagement.domain.Item, com.plcoding.foldio.core.domain.util.DataError> = com.plcoding.foldio.core.domain.util.Result.Failure(com.plcoding.foldio.core.domain.util.DataError.Remote.NOT_FOUND)
    override suspend fun invalidateAll() = Unit
}

internal class FakeDownloadRepositoryForRecents(
    var queueResult: Result<Unit, DataError> = Result.Success(Unit),
) : DownloadRepository {
    var queueCallCount: Int = 0
        private set
    var lastQueuedFileId: String? = null
        private set

    override suspend fun queueDownload(
        fileId: String,
        versionId: String,
        displayName: String,
        versionNumber: Int?,
    ): Result<Unit, DataError> {
        queueCallCount += 1
        lastQueuedFileId = fileId
        return queueResult
    }

    override suspend fun refreshDownload(
        fileId: String,
        newVersionId: String,
    ): Result<Unit, DataError> = Result.Success(Unit)
    override suspend fun resumeDownload(fileId: String): Result<Unit, DataError> = Result.Success(Unit)
    override suspend fun pauseDownload(fileId: String): Result<Unit, DataError> = Result.Success(Unit)
    override suspend fun cancelDownload(fileId: String) = Unit
    override suspend fun evictDownload(fileId: String) = Unit
    override fun observeDownloads(): Flow<List<DownloadStatus>> = flowOf(emptyList())

    /** #281 — in-flight pinned-refresh fileIds; tests drive via [emitRefreshing]. */
    private val refreshingIds = MutableStateFlow<Set<String>>(emptySet())
    fun emitRefreshing(fileIds: Set<String>) { refreshingIds.value = fileIds }
    override fun observeRefreshingFileIds(): Flow<Set<String>> = refreshingIds.asStateFlow()
}

// endregion
