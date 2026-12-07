package com.plcoding.foldio.filemanagement.presentation.browser

import com.plcoding.foldio.upload.domain.UploadProgressObserver

import androidx.paging.PagingData
import com.plcoding.foldio.auth.test.FakeNetworkObserver
import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.EmptyResult
import com.plcoding.foldio.core.domain.util.Result
import com.plcoding.foldio.downloads.domain.DownloadState
import com.plcoding.foldio.downloads.domain.DownloadStatus
import com.plcoding.foldio.downloads.presentation.fakes.FakeDownloadRepository
import com.plcoding.foldio.externaledit.domain.EditLaunchResult
import com.plcoding.foldio.externaledit.fakes.FakeExternalEditor
import com.plcoding.foldio.filemanagement.domain.BatchOperationHandle
import com.plcoding.foldio.filemanagement.domain.BatchOperationStatus
import com.plcoding.foldio.filemanagement.domain.FileKind
import com.plcoding.foldio.filemanagement.domain.FileRepository
import com.plcoding.foldio.filemanagement.domain.Item
import com.plcoding.foldio.filemanagement.domain.FileType
import com.plcoding.foldio.filemanagement.domain.FolderCrumb
import com.plcoding.foldio.filemanagement.domain.PaginatedItems
import com.plcoding.foldio.filemanagement.domain.SortBy
import com.plcoding.foldio.filemanagement.domain.SortOrder
import com.plcoding.foldio.core.domain.storage.StorageUsage
import com.plcoding.foldio.sync.domain.SyncEvent
import com.plcoding.foldio.sync.domain.SyncRepository
import com.plcoding.foldio.sync.domain.SyncStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.time.Instant
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.test.assertFalse
import app.cash.turbine.test

/**
 * Presentation-layer tests for R3-introduced behavior on [FileBrowserViewModel]:
 * sort/filter state transitions + paging-flow restart (UPG-002-015 / -016 / -020 /
 * -022) and batch-operation routing by selection size (UPG-002-027 / -031).
 *
 * Pre-existing flows (move, rename, single delete, search, recents, sync pill) are
 * intentionally NOT exercised here per the Phase 5 scope cap.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class FileBrowserViewModelTest {

    private val dispatcher = UnconfinedTestDispatcher()

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun createViewModel(
        fileRepository: FakeFileRepository = FakeFileRepository(),
        networkObserver: FakeNetworkObserver = FakeNetworkObserver(initial = true),
        syncRepository: FakeSyncRepository = FakeSyncRepository(),
        uploadRepository: FakeUploadRepository = FakeUploadRepository(),
        sourceFileFactory: FakeSourceFileFactory = FakeSourceFileFactory(),
        uploadProgressObserver: FakeUploadProgressObserver = FakeUploadProgressObserver(),
        downloadRepository: FakeDownloadRepository = FakeDownloadRepository(),
        externalEditor: FakeExternalEditor = FakeExternalEditor(),
        copyClipboard: com.plcoding.foldio.filemanagement.domain.clipboard.CopyClipboard =
            com.plcoding.foldio.filemanagement.domain.clipboard.InMemoryCopyClipboard(),
        chooserActivityCoordinator: com.plcoding.foldio.auth.domain.ChooserActivityCoordinator =
            com.plcoding.foldio.auth.domain.ChooserActivityCoordinator(),
        conflictRepository: com.plcoding.foldio.conflicts.presentation.fakes.FakeConflictRepository =
            com.plcoding.foldio.conflicts.presentation.fakes.FakeConflictRepository(),
        settingsPreferences: com.plcoding.foldio.settings.fakes.FakeSettingsPreferences =
            com.plcoding.foldio.settings.fakes.FakeSettingsPreferences(),
    ) = FileBrowserViewModel(
        fileRepository = fileRepository,
        networkObserver = networkObserver,
        syncRepository = syncRepository,
        uploadRepository = uploadRepository,
        sourceFileFactory = sourceFileFactory,
        uploadProgressObserver = uploadProgressObserver.asObserver(),
        batchUploadAggregator = BatchUploadAggregator(),
        downloadRepository = downloadRepository,
        versionRepository = com.plcoding.foldio.versioning.presentation.fakes.FakeVersionRepository(),
        externalEditor = externalEditor,
        copyClipboard = copyClipboard,
        chooserActivityCoordinator = chooserActivityCoordinator,
        conflictRepository = conflictRepository,
        settingsPreferences = settingsPreferences,
        quotaRecoverySignal = com.plcoding.foldio.quotarecovery.presentation.QuotaRecoverySignal(),
            fileContentResolver = FakeFileContentResolver(),
            masterKeyVault = com.plcoding.foldio.auth.test.FakeMasterKeyVault(initial = com.plcoding.foldio.core.domain.crypto.MasterKey(ByteArray(com.plcoding.foldio.core.domain.crypto.MasterKey.BYTES) { 1 })),
    )

    // --- #106: server breadcrumb mirrored into state -------------------------

    @Test
    fun `navigating into a folder mirrors the server breadcrumb into state`() = runTest {
        val folder = sampleItems(1).first()
            .copy(id = "deep", name = "Q2", type = FileType.FOLDER, currentVersionId = null)
        val repo = FakeFileRepository().apply {
            breadcrumbByParent = mapOf(
                "deep" to listOf(FolderCrumb("a", "Projects"), FolderCrumb("deep", "Q2")),
            )
        }
        val viewModel = createViewModel(fileRepository = repo)
        val stateJob = launch { viewModel.state.collect {} }
        runCurrent()

        viewModel.onAction(FileBrowserAction.RailNavigateInto(folder))
        runCurrent()

        assertEquals(
            listOf("Projects", "Q2"),
            viewModel.state.value.serverBreadcrumb.map { it.name },
        )
        stateJob.cancel()
    }

    @Test
    fun `breadcrumb renders instantly from the cached parent chain`() = runTest {
        // Cached chain root(a) > b > deep, but NO server breadcrumb seeded —
        // the local walk alone must produce the full trail.
        fun folder(id: String, name: String, parent: String?) = sampleItems(1).first()
            .copy(id = id, name = name, type = FileType.FOLDER, parentId = parent, currentVersionId = null)
        val repo = FakeFileRepository().apply {
            cachedItems = mapOf(
                "a" to folder("a", "Projects", null),
                "b" to folder("b", "2026", "a"),
                "deep" to folder("deep", "Q2", "b"),
            )
            // breadcrumbByParent intentionally empty → server returns no trail.
        }
        val viewModel = createViewModel(fileRepository = repo)
        val stateJob = launch { viewModel.state.collect {} }
        runCurrent()

        viewModel.onAction(FileBrowserAction.RailNavigateInto(repo.cachedItems.getValue("deep")))
        runCurrent()

        assertEquals(
            listOf("Projects", "2026", "Q2"),
            viewModel.state.value.serverBreadcrumb.map { it.name },
        )
        stateJob.cancel()
    }

    @Test
    fun `openFolder failure restores the previous folder view`() = runTest {
        // getItem fails (FakeFileRepository returns NOT_FOUND) → the eager reset
        // must be rolled back so the user's current folder isn't blanked.
        val current = sampleItems(1).first()
            .copy(id = "cur", name = "Current", type = FileType.FOLDER, currentVersionId = null)
        val viewModel = createViewModel(fileRepository = FakeFileRepository())
        val stateJob = launch { viewModel.state.collect {} }
        runCurrent()
        viewModel.onAction(FileBrowserAction.RailNavigateInto(current))
        runCurrent()
        assertEquals("cur", viewModel.state.value.currentFolder?.id)

        viewModel.onAction(FileBrowserAction.OpenFolder("missing"))
        runCurrent()

        assertEquals("cur", viewModel.state.value.currentFolder?.id)
        stateJob.cancel()
    }

    @Test
    fun `offline navigation skips the breadcrumb fetch leaving the folderStack fallback`() = runTest {
        val folder = sampleItems(1).first()
            .copy(id = "deep", name = "Q2", type = FileType.FOLDER, currentVersionId = null)
        val repo = FakeFileRepository().apply {
            breadcrumbByParent = mapOf(
                "deep" to listOf(FolderCrumb("a", "Projects"), FolderCrumb("deep", "Q2")),
            )
        }
        val viewModel = createViewModel(
            fileRepository = repo,
            networkObserver = FakeNetworkObserver(initial = false),
        )
        val stateJob = launch { viewModel.state.collect {} }
        runCurrent()
        assertTrue(viewModel.state.value.isOffline)

        viewModel.onAction(FileBrowserAction.RailNavigateInto(folder))
        runCurrent()

        assertTrue(
            viewModel.state.value.serverBreadcrumb.isEmpty(),
            "offline must skip the fetch so the renderer falls back to folderStack",
        )
        stateJob.cancel()
    }

    @Test
    fun `reconnecting while staying in a folder fetches the server breadcrumb`() = runTest {
        val folder = sampleItems(1).first()
            .copy(id = "deep", name = "Q2", type = FileType.FOLDER, currentVersionId = null)
        val repo = FakeFileRepository().apply {
            breadcrumbByParent = mapOf(
                "deep" to listOf(FolderCrumb("a", "Projects"), FolderCrumb("deep", "Q2")),
            )
        }
        val network = FakeNetworkObserver(initial = false)
        val viewModel = createViewModel(fileRepository = repo, networkObserver = network)
        val stateJob = launch { viewModel.state.collect {} }
        runCurrent()

        viewModel.onAction(FileBrowserAction.RailNavigateInto(folder))
        runCurrent()
        assertTrue(viewModel.state.value.serverBreadcrumb.isEmpty(), "offline → no trail yet")

        // Reconnect without changing folder — the online edge must re-fetch.
        network.setConnected(true)
        runCurrent()

        assertEquals(
            listOf("Projects", "Q2"),
            viewModel.state.value.serverBreadcrumb.map { it.name },
        )
        stateJob.cancel()
    }

    // --- #289: Files grid/list view-mode persistence -------------------------

    @Test
    fun `ToggleViewMode flips the layout and persists it`() = runTest {
        val prefs = com.plcoding.foldio.settings.fakes.FakeSettingsPreferences(initialFilesGridView = false)
        val viewModel = createViewModel(settingsPreferences = prefs)
        // Subscribe so the WhileSubscribed state reflects _state updates.
        val stateJob = launch { viewModel.state.collect {} }
        runCurrent()
        assertEquals(ViewMode.LIST, viewModel.state.value.viewMode)

        viewModel.onAction(FileBrowserAction.ToggleViewMode)
        runCurrent()

        assertEquals(ViewMode.GRID, viewModel.state.value.viewMode)
        assertTrue(prefs.filesGridView.value)
        stateJob.cancel()
    }

    @Test
    fun `persisted grid layout is restored on screen entry`() = runTest {
        val prefs = com.plcoding.foldio.settings.fakes.FakeSettingsPreferences(initialFilesGridView = true)
        val viewModel = createViewModel(settingsPreferences = prefs)

        // Subscribing fires the .onStart observers, incl. the view-mode restore.
        val stateJob = launch { viewModel.state.collect {} }
        runCurrent()

        assertEquals(ViewMode.GRID, viewModel.state.value.viewMode)
        stateJob.cancel()
    }

    // --- UPG-002-015 / UPG-002-016: Sort state transitions -------------------

    @Test
    fun `default state has sortBy NAME sortOrder ASC and null kindFilter`() {
        val viewModel = createViewModel()

        val state = viewModel.state.value
        assertEquals(SortBy.NAME, state.sortBy)
        assertEquals(SortOrder.ASC, state.sortOrder)
        assertNull(state.kindFilter)
    }

    @Test
    fun `SetSort updates state and restarts paging flow with new params`() = runTest {
        val repository = FakeFileRepository()
        val viewModel = createViewModel(fileRepository = repository)

        // Activate the paging flow so combine() resolves and fileRepository.pagedItems is invoked.
        val pagingJob = launch { viewModel.pagedItems.toList(mutableListOf()) }

        viewModel.state.test {
            runCurrent()

            // Baseline: at least one pagedItems call with default params.
            assertTrue(repository.pagedItemsCalls.isNotEmpty(), "paging flow must materialize on subscribe")
            val initial = repository.pagedItemsCalls.last()
            assertEquals(SortBy.NAME, initial.sortBy)
            assertEquals(SortOrder.ASC, initial.sortOrder)

            viewModel.onAction(FileBrowserAction.SetSort(SortBy.DATE, SortOrder.DESC))
            runCurrent()

            assertEquals(SortBy.DATE, viewModel.state.value.sortBy)
            assertEquals(SortOrder.DESC, viewModel.state.value.sortOrder)

            // flatMapLatest must rebuild the upstream → fileRepository.pagedItems called again
            // with the new sort params (UPG-002-016).
            val latest = repository.pagedItemsCalls.last()
            assertEquals(SortBy.DATE, latest.sortBy)
            assertEquals(SortOrder.DESC, latest.sortOrder)
            assertTrue(
                repository.pagedItemsCalls.size >= 2,
                "paging flow must restart on sort change (got ${repository.pagedItemsCalls.size} calls)",
            )

            cancelAndIgnoreRemainingEvents()
        }

        pagingJob.cancel()
    }

    // --- UPG-002-016 / UPG-002-020: Kind filter state -------------------------

    @Test
    fun `SetKindFilter applies filter to state and restarts paging flow`() = runTest {
        val repository = FakeFileRepository()
        val viewModel = createViewModel(fileRepository = repository)

        val pagingJob = launch { viewModel.pagedItems.toList(mutableListOf()) }

        viewModel.state.test {
            runCurrent()
            val baselineCallCount = repository.pagedItemsCalls.size

            viewModel.onAction(FileBrowserAction.SetKindFilter(FileKind.IMAGE))
            runCurrent()

            assertEquals(FileKind.IMAGE, viewModel.state.value.kindFilter)
            val latest = repository.pagedItemsCalls.last()
            assertEquals(FileKind.IMAGE, latest.kindFilter)
            assertTrue(
                repository.pagedItemsCalls.size > baselineCallCount,
                "paging flow must restart on kind-filter change",
            )

            cancelAndIgnoreRemainingEvents()
        }

        pagingJob.cancel()
    }

    @Test
    fun `SetKindFilter null clears the filter and restarts paging flow with no kind`() = runTest {
        val repository = FakeFileRepository()
        val viewModel = createViewModel(fileRepository = repository)

        val pagingJob = launch { viewModel.pagedItems.toList(mutableListOf()) }

        viewModel.state.test {
            runCurrent()

            // First apply a filter, then clear it.
            viewModel.onAction(FileBrowserAction.SetKindFilter(FileKind.VIDEO))
            runCurrent()
            assertEquals(FileKind.VIDEO, viewModel.state.value.kindFilter)
            val countAfterApply = repository.pagedItemsCalls.size

            viewModel.onAction(FileBrowserAction.SetKindFilter(null))
            runCurrent()

            assertNull(viewModel.state.value.kindFilter)
            val latest = repository.pagedItemsCalls.last()
            assertNull(latest.kindFilter)
            assertTrue(
                repository.pagedItemsCalls.size > countAfterApply,
                "paging flow must restart on clearing kind filter",
            )

            cancelAndIgnoreRemainingEvents()
        }

        pagingJob.cancel()
    }

    // --- UPG-002-022: Offline gating on sort-filter sheet --------------------

    @Test
    fun `SetSortFilterSheetOpen while offline does not open sheet`() = runTest {
        val networkObserver = FakeNetworkObserver(initial = false)
        val viewModel = createViewModel(networkObserver = networkObserver)

        viewModel.state.test {
            runCurrent() // let .onStart{} observers start so isOffline mirrors in
            assertTrue(viewModel.state.value.isOffline, "VM must reflect offline after observer emits")

            viewModel.onAction(FileBrowserAction.SetSortFilterSheetOpen(open = true))
            runCurrent()

            assertFalse(
                viewModel.state.value.showSortFilterSheet,
                "Sort/filter sheet must stay closed while offline (UPG-002-022)",
            )
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `SetSortFilterSheetOpen while online opens sheet`() = runTest {
        val viewModel = createViewModel()

        viewModel.state.test {
            runCurrent()

            viewModel.onAction(FileBrowserAction.SetSortFilterSheetOpen(open = true))
            runCurrent()

            assertTrue(viewModel.state.value.showSortFilterSheet)
            cancelAndIgnoreRemainingEvents()
        }
    }

    // --- fix-loop-1b: Above-threshold routing to async -----------------------
    //
    // Replaces the prior `over 100 emits error` tests (Rule-11 contract-change
    // exception per fix-loop-1b brief): external-review finding #3 confirmed
    // the backend's async endpoints don't enforce `@Valid`, so the VM now routes
    // selections > 100 to the async path instead of rejecting.

    @Test
    fun `batchDelete over threshold routes to async batchDeleteAsync and stores progress`() = runTest {
        val repository = FakeFileRepository().apply {
            nextBatchDeleteAsyncResult = Result.Success(
                BatchOperationHandle(operationId = "op-del-1", totalItems = 101),
            )
        }
        val viewModel = createViewModel(fileRepository = repository)
        val stateJob = launch { viewModel.state.collect {} }
        val events = mutableListOf<FileBrowserEvent>()
        val eventJob = launch { viewModel.events.toList(events) }
        runCurrent()

        val items = sampleItems(count = 101)
        enterSelectionWith(viewModel, items)
        runCurrent()

        viewModel.onAction(FileBrowserAction.ConfirmBatchDelete)
        advanceUntilIdle()

        assertTrue(
            repository.batchDeleteCalls.isEmpty(),
            "must NOT call sync batchDelete above threshold",
        )
        assertEquals(
            1,
            repository.batchDeleteAsyncCalls.size,
            "must call async batchDeleteAsync above threshold (server has no cap)",
        )
        assertEquals(items.map { it.id }.toSet(), repository.batchDeleteAsyncCalls.single().toSet())

        // VM clears selection and acks with an in-flight snackbar; batch progress
        // is driven by SSE OPERATION_* events, not mirrored into state.
        val state = viewModel.state.value
        assertFalse(state.isSelectionMode, "must exit selection mode on async accept")
        assertTrue(state.selectedIds.isEmpty())
        assertEquals(
            FileBrowserEvent.ShowDeleteInflightSnackbar(count = 101),
            events.filterIsInstance<FileBrowserEvent.ShowDeleteInflightSnackbar>().single(),
        )
        stateJob.cancel()
        eventJob.cancel()
    }

    @Test
    fun `batchMove over threshold routes to async batchMoveAsync and stores progress`() = runTest {
        val repository = FakeFileRepository().apply {
            nextBatchMoveAsyncResult = Result.Success(
                BatchOperationHandle(operationId = "op-mv-1", totalItems = 250),
            )
        }
        val viewModel = createViewModel(fileRepository = repository)
        val stateJob = launch { viewModel.state.collect {} }
        val events = mutableListOf<FileBrowserEvent>()
        val eventJob = launch { viewModel.events.toList(events) }
        runCurrent()

        val items = sampleItems(count = 250)
        enterSelectionWith(viewModel, items)
        runCurrent()

        viewModel.onAction(FileBrowserAction.ConfirmBatchMove(targetParentId = "target-folder"))
        advanceUntilIdle()

        assertTrue(
            repository.batchMoveCalls.isEmpty(),
            "must NOT call sync batchMove above threshold",
        )
        assertEquals(
            1,
            repository.batchMoveAsyncCalls.size,
            "must call async batchMoveAsync above threshold (server has no cap)",
        )
        val (ids, target) = repository.batchMoveAsyncCalls.single()
        assertEquals(items.map { it.id }.toSet(), ids.toSet())
        assertEquals("target-folder", target)

        // VM clears selection and acks with an in-flight move snackbar; progress
        // is driven by SSE OPERATION_* events, not mirrored into state.
        val state = viewModel.state.value
        assertFalse(state.isSelectionMode)
        assertTrue(state.selectedIds.isEmpty())
        assertEquals(
            1,
            events.filterIsInstance<FileBrowserEvent.ShowMoveInflightSnackbar>().size,
        )
        assertEquals(
            250,
            events.filterIsInstance<FileBrowserEvent.ShowMoveInflightSnackbar>().single().count,
        )
        stateJob.cancel()
        eventJob.cancel()
    }

    // --- Track D (ADR-020): external-edit download-gating --------------------

    @Test
    fun `edit when already downloaded goes straight to the editor without queueing`() = runTest {
        val item = sampleItems(1).first() // id=item-0, version=v-0
        val downloads = FakeDownloadRepository(
            initial = listOf(
                DownloadStatus(
                    fileId = item.id,
                    versionId = item.currentVersionId!!,
                    displayName = item.name,
                    state = DownloadState.COMPLETED,
                ),
            ),
        )
        val editor = FakeExternalEditor()
        val viewModel = createViewModel(downloadRepository = downloads, externalEditor = editor)

        viewModel.onAction(FileBrowserAction.OnEditClick(item))
        runCurrent()

        assertTrue(downloads.queued.isEmpty(), "already-downloaded file must not be re-queued")
        assertEquals(1, editor.edited.size)
        val call = editor.edited.single()
        assertEquals(item.id, call.fileId)
        assertEquals(item.currentVersionId, call.versionId)
        assertEquals(item.name, call.displayName)
        // Gating cleared after launch.
        assertNull(viewModel.state.value.editGatingItemId)
    }

    // --- Defect 2 (Unit 5): edit-open must NOT pin a persistent download ------
    //
    // The Offline list is the set of COMPLETED `downloads` rows. Before the
    // reroute, FileBrowserViewModel.onEditClick called
    // `downloadRepository.queueDownload(...)` (a PERSISTENT pin) as a pre-open
    // download-gate for a non-cached file, so merely tapping Edit wrongly added
    // the file to the Offline list with the "Available offline" badge. The
    // reroute removes that gate: ExternalEditCoordinator.resolvePlaintext
    // already fetches to the OS-evictable WARM cache (ADR-026 §2) on a miss, so
    // edit-open works online WITHOUT a `downloads` row. The explicit
    // "Available offline" action (OnAvailableOfflineClick → queueDownload) stays
    // the ONLY persistent-pin entry point.
    //
    // Regression guard (Bugfix rule 10): editing a non-pinned ONLINE file must
    // leave the downloads feed empty AND launch the editor directly (no await on
    // a terminal download row).

    @Test
    fun `edit-open of a non-pinned online file never creates a downloads row and edits directly`() = runTest {
        val item = sampleItems(1).first() // not in any downloads feed → non-pinned
        val downloads = FakeDownloadRepository() // empty feed
        val editor = FakeExternalEditor()
        val viewModel = createViewModel(
            networkObserver = FakeNetworkObserver(initial = true),
            downloadRepository = downloads,
            externalEditor = editor,
        )

        viewModel.onAction(FileBrowserAction.OnEditClick(item))
        runCurrent()

        // The bug: a persistent pin was created on edit-open. The fix: no pin.
        assertTrue(
            downloads.queued.isEmpty(),
            "edit-open must NOT call queueDownload (no persistent pin / Offline-list entry)",
        )
        // The editor launches straight away — no await on a terminal download row.
        assertEquals(1, editor.edited.size, "edit-open must launch the editor directly via the warm-cache path")
        val call = editor.edited.single()
        assertEquals(item.id, call.fileId)
        assertEquals(item.currentVersionId, call.versionId)
        // Gating affordance cleared after launch.
        assertNull(viewModel.state.value.editGatingItemId)
    }

    @Test
    fun `explicit Available offline pin DOES create a downloads row - only persistent-pin entry point`() = runTest {
        // Counterpart to the edit-open test: confirm the explicit pin path still
        // pins, so the reroute didn't disable the legitimate offline-pin action.
        val item = sampleItems(1).first()
        val downloads = FakeDownloadRepository()
        val editor = FakeExternalEditor()
        val viewModel = createViewModel(downloadRepository = downloads, externalEditor = editor)

        viewModel.onAction(FileBrowserAction.OnAvailableOfflineClick(item))
        runCurrent()

        assertEquals(1, downloads.queued.size, "explicit Available offline must queue a persistent download")
        assertEquals(
            Triple(item.id, item.currentVersionId!!, item.name),
            downloads.queued.single(),
        )
        // The pin path must not touch the editor.
        assertTrue(editor.edited.isEmpty())
        assertTrue(editor.downloaded.isEmpty())
    }

    @Test
    fun `state downloadedFileIds reflects every COMPLETED row in the downloads feed`() = runTest {
        val items = sampleItems(3)
        // Start with item-0 COMPLETED, item-1 IN_PROGRESS, item-2 absent.
        val downloads = FakeDownloadRepository(
            initial = listOf(
                DownloadStatus(
                    fileId = items[0].id,
                    versionId = items[0].currentVersionId!!,
                    displayName = items[0].name,
                    state = DownloadState.COMPLETED,
                ),
                DownloadStatus(
                    fileId = items[1].id,
                    versionId = items[1].currentVersionId!!,
                    displayName = items[1].name,
                    state = DownloadState.DOWNLOADING,
                ),
            ),
        )
        val viewModel = createViewModel(downloadRepository = downloads)

        // Subscribe to state to trigger onStart {} (observersStarted gate).
        val collector = launch { viewModel.state.toList(mutableListOf()) }
        runCurrent()

        // Only the COMPLETED row surfaces in the set.
        assertEquals(setOf(items[0].id), viewModel.state.value.downloadedFileIds)

        // item-1 transitions COMPLETED → set grows. item-2 stays absent.
        downloads.emit(
            listOf(
                DownloadStatus(
                    fileId = items[0].id,
                    versionId = items[0].currentVersionId!!,
                    displayName = items[0].name,
                    state = DownloadState.COMPLETED,
                ),
                DownloadStatus(
                    fileId = items[1].id,
                    versionId = items[1].currentVersionId!!,
                    displayName = items[1].name,
                    state = DownloadState.COMPLETED,
                ),
            ),
        )
        runCurrent()
        assertEquals(setOf(items[0].id, items[1].id), viewModel.state.value.downloadedFileIds)

        // item-0 evicted (drops out of the feed) — set shrinks back.
        downloads.emit(
            listOf(
                DownloadStatus(
                    fileId = items[1].id,
                    versionId = items[1].currentVersionId!!,
                    displayName = items[1].name,
                    state = DownloadState.COMPLETED,
                ),
            ),
        )
        runCurrent()
        assertEquals(setOf(items[1].id), viewModel.state.value.downloadedFileIds)

        collector.cancel()
    }

    @Test
    fun `conflict feed maps the affected fileId to a CONFLICT badge`() = runTest {
        // #277-B item 4: a live conflict row → CONFLICT badge in syncStatusByItemId.
        val items = sampleItems(2)
        val conflicts = com.plcoding.foldio.conflicts.presentation.fakes.FakeConflictRepository()
        val viewModel = createViewModel(conflictRepository = conflicts)

        val collector = launch { viewModel.state.toList(mutableListOf()) }
        runCurrent()

        // No conflicts yet — no CONFLICT badge.
        assertNull(viewModel.state.value.syncStatusByItemId[items[0].id])

        conflicts.emit(
            listOf(
                com.plcoding.foldio.conflicts.domain.ConflictRecord(
                    fileId = items[0].id,
                    mineVersionId = null,
                    detection = com.plcoding.foldio.conflicts.domain.ConflictRecord.Detection
                        .EditEdit(theirsVersionId = "v-server"),
                    kind = null,
                    status = com.plcoding.foldio.conflicts.domain.ConflictRecord.STATUS_DETECTED,
                    detectedAt = "2026-06-12T10:00:00Z",
                    mineDeviceName = "Pixel",
                    theirsDeviceName = "MacBook",
                    mineSizeBytes = 1L,
                    theirsSizeBytes = 2L,
                ),
            ),
        )
        runCurrent()

        assertEquals(
            com.plcoding.foldio.core.designsystem.components.ItemSyncStatus.CONFLICT,
            viewModel.state.value.syncStatusByItemId[items[0].id],
        )
        // The other item is unaffected.
        assertNull(viewModel.state.value.syncStatusByItemId[items[1].id])

        collector.cancel()
    }

    @Test
    fun `a pending pinned refresh maps the fileId to a SYNCING badge`() = runTest {
        // #281: a pinned file refreshing to a new version keeps its downloads row
        // COMPLETED (old version readable offline) and tracks the refresh in
        // refresh_budget. observeRefreshingFileIds surfaces that otherwise-invisible
        // window so the VM resolves a SYNCING (Activity-tier) badge that wins over
        // COMPLETED→AVAILABLE: Available → (refresh enqueued) Syncing → (done) Available.
        val items = sampleItems(2)
        val downloads = FakeDownloadRepository()
        val viewModel = createViewModel(downloadRepository = downloads)

        val collector = launch { viewModel.state.toList(mutableListOf()) }
        runCurrent()

        // No refresh in flight — no SYNCING badge.
        assertNull(viewModel.state.value.syncStatusByItemId[items[0].id])

        downloads.emitRefreshing(setOf(items[0].id))
        runCurrent()

        assertEquals(
            com.plcoding.foldio.core.designsystem.components.ItemSyncStatus.SYNCING,
            viewModel.state.value.syncStatusByItemId[items[0].id],
        )
        // The other item is unaffected.
        assertNull(viewModel.state.value.syncStatusByItemId[items[1].id])

        // Refresh completes → drops out of the set → badge clears.
        downloads.emitRefreshing(emptySet())
        runCurrent()
        assertNull(viewModel.state.value.syncStatusByItemId[items[0].id])

        collector.cancel()
    }

    @Test
    fun `edit is a no-op for a folder`() = runTest {
        val folder = sampleItems(1).first().copy(type = FileType.FOLDER, currentVersionId = null)
        val downloads = FakeDownloadRepository()
        val editor = FakeExternalEditor()
        val viewModel = createViewModel(downloadRepository = downloads, externalEditor = editor)

        viewModel.onAction(FileBrowserAction.OnEditClick(folder))
        runCurrent()

        assertTrue(downloads.queued.isEmpty())
        assertTrue(editor.edited.isEmpty())
        assertNull(viewModel.state.value.editGatingItemId)
    }

    @Test
    fun `edit is a no-op for a file with no current version`() = runTest {
        val versionless = sampleItems(1).first().copy(currentVersionId = null)
        val downloads = FakeDownloadRepository()
        val editor = FakeExternalEditor()
        val viewModel = createViewModel(downloadRepository = downloads, externalEditor = editor)

        viewModel.onAction(FileBrowserAction.OnEditClick(versionless))
        runCurrent()

        assertTrue(downloads.queued.isEmpty())
        assertTrue(editor.edited.isEmpty())
        assertNull(viewModel.state.value.editGatingItemId)
    }

    @Test
    fun `edit while offline AND not downloaded surfaces an error and never queues or edits`() = runTest {
        val item = sampleItems(1).first()
        val downloads = FakeDownloadRepository() // empty feed → not downloaded
        val editor = FakeExternalEditor()
        val viewModel = createViewModel(
            networkObserver = FakeNetworkObserver(initial = false),
            downloadRepository = downloads,
            externalEditor = editor,
        )
        // A live state subscriber starts the onStart network observer so
        // isOffline is mirrored into state (same pattern as the UPG-010-017
        // offline-gate test).
        viewModel.state.test {
            runCurrent()
            assertTrue(viewModel.state.value.isOffline, "precondition: VM must be offline")

            viewModel.onAction(FileBrowserAction.OnEditClick(item))
            runCurrent()

            assertTrue(downloads.queued.isEmpty())
            assertTrue(editor.edited.isEmpty())
            assertNull(viewModel.state.value.editGatingItemId)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `edit while offline AND downloaded proceeds straight to the editor`() = runTest {
        // Issue #190 follow-up: a downloaded file is offline-editable.
        // Save-back goes through BackgroundUploadScheduler (Worker retries
        // until network returns).
        val item = sampleItems(1).first()
        val downloads = FakeDownloadRepository(
            initial = listOf(
                DownloadStatus(
                    fileId = item.id,
                    versionId = item.currentVersionId!!,
                    displayName = item.name,
                    state = DownloadState.COMPLETED,
                ),
            ),
        )
        val editor = FakeExternalEditor()
        val viewModel = createViewModel(
            networkObserver = FakeNetworkObserver(initial = false),
            downloadRepository = downloads,
            externalEditor = editor,
        )
        viewModel.state.test {
            runCurrent()
            assertTrue(viewModel.state.value.isOffline, "precondition: VM must be offline")
            assertTrue(
                item.id in viewModel.state.value.downloadedFileIds,
                "precondition: VM must observe the downloaded file",
            )

            viewModel.onAction(FileBrowserAction.OnEditClick(item))
            runCurrent()

            // No download queued (already cached). No error event. Editor invoked
            // exactly once with the canonical args.
            assertTrue(downloads.queued.isEmpty(), "downloaded file must not be re-queued")
            assertEquals(1, editor.edited.size)
            assertEquals(item.id, editor.edited.single().fileId)
            assertNull(viewModel.state.value.editGatingItemId)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `edit fires a no-app error when no editor is installed`() = runTest {
        // Review S2: the editor reports NO_APP (no installed app handles the MIME)
        // → VM emits a ShowError so the user isn't left with a silent no-op.
        val item = sampleItems(1).first()
        val downloads = FakeDownloadRepository(
            initial = listOf(
                DownloadStatus(
                    fileId = item.id,
                    versionId = item.currentVersionId!!,
                    displayName = item.name,
                    state = DownloadState.COMPLETED,
                ),
            ),
        )
        val editor = FakeExternalEditor().apply { result = EditLaunchResult.NO_APP }
        val viewModel = createViewModel(downloadRepository = downloads, externalEditor = editor)

        val events = mutableListOf<FileBrowserEvent>()
        val job = launch { viewModel.events.toList(events) }

        viewModel.onAction(FileBrowserAction.OnEditClick(item))
        runCurrent()

        // The editor WAS invoked (gating passed) but reported NO_APP.
        assertEquals(1, editor.edited.size)
        assertTrue(events.any { it is FileBrowserEvent.ShowError }, "expected a ShowError for NO_APP")
        assertNull(viewModel.state.value.editGatingItemId)
        job.cancel()
    }

    @Test
    fun `edit fires a generic error when the launch fails`() = runTest {
        // Review S2: EditLaunchResult.FAILED (e.g. SecurityException on the
        // grant) → VM emits a ShowError carrying the generic edit-failed copy.
        val item = sampleItems(1).first()
        val downloads = FakeDownloadRepository(
            initial = listOf(
                DownloadStatus(
                    fileId = item.id,
                    versionId = item.currentVersionId!!,
                    displayName = item.name,
                    state = DownloadState.COMPLETED,
                ),
            ),
        )
        val editor = FakeExternalEditor().apply { result = EditLaunchResult.FAILED }
        val viewModel = createViewModel(downloadRepository = downloads, externalEditor = editor)

        val events = mutableListOf<FileBrowserEvent>()
        val job = launch { viewModel.events.toList(events) }

        viewModel.onAction(FileBrowserAction.OnEditClick(item))
        runCurrent()

        assertEquals(1, editor.edited.size)
        assertTrue(events.any { it is FileBrowserEvent.ShowError }, "expected a ShowError for FAILED")
        assertNull(viewModel.state.value.editGatingItemId)
        job.cancel()
    }

    @Test
    fun `edit that does not hand off lowers the chooser-in-flight flag`() = runTest {
        // #279 review: the call site raises the chooser flag BEFORE externalEditor
        // .edit, but a NO_APP launch never backgrounds the app — so the one-shot
        // onForeground clear never fires. The call site must lower the flag itself
        // on any non-LAUNCHED result, or a later real background bypasses the lock.
        val item = sampleItems(1).first()
        val downloads = FakeDownloadRepository(
            initial = listOf(
                DownloadStatus(
                    fileId = item.id,
                    versionId = item.currentVersionId!!,
                    displayName = item.name,
                    state = DownloadState.COMPLETED,
                ),
            ),
        )
        val editor = FakeExternalEditor().apply { result = EditLaunchResult.NO_APP }
        val coordinator = com.plcoding.foldio.auth.domain.ChooserActivityCoordinator()
        val viewModel = createViewModel(
            downloadRepository = downloads,
            externalEditor = editor,
            chooserActivityCoordinator = coordinator,
        )

        viewModel.onAction(FileBrowserAction.OnEditClick(item))
        runCurrent()

        assertEquals(1, editor.edited.size)
        // The flag was raised then lowered — no stale flag left to bypass the lock.
        assertFalse(coordinator.isChooserInFlight, "NO_APP launch must lower the chooser flag")
    }

    @Test
    fun `edit that hands off keeps the chooser-in-flight flag raised for the real background`() = runTest {
        // #279 review: a genuine LAUNCHED hand-off DOES background the app, so the
        // flag must stay raised — the one-shot onForeground clear lowers it on
        // return. Lowering it prematurely here would re-lock and drop the round-trip.
        val item = sampleItems(1).first()
        val downloads = FakeDownloadRepository(
            initial = listOf(
                DownloadStatus(
                    fileId = item.id,
                    versionId = item.currentVersionId!!,
                    displayName = item.name,
                    state = DownloadState.COMPLETED,
                ),
            ),
        )
        val editor = FakeExternalEditor().apply { result = EditLaunchResult.LAUNCHED }
        val coordinator = com.plcoding.foldio.auth.domain.ChooserActivityCoordinator()
        val viewModel = createViewModel(
            downloadRepository = downloads,
            externalEditor = editor,
            chooserActivityCoordinator = coordinator,
        )

        viewModel.onAction(FileBrowserAction.OnEditClick(item))
        runCurrent()

        assertEquals(1, editor.edited.size)
        assertTrue(coordinator.isChooserInFlight, "LAUNCHED hand-off must keep the chooser flag raised")
    }

    // --- #288: Remove-from-offline toggle ------------------------------------

    @Test
    fun `OnRemoveOfflineClick evicts the cached download`() = runTest {
        val item = sampleItems(1).first() // FileType.REGULAR
        val downloads = FakeDownloadRepository()
        val viewModel = createViewModel(downloadRepository = downloads)

        viewModel.onAction(FileBrowserAction.OnRemoveOfflineClick(item))
        runCurrent()

        assertEquals(listOf(item.id), downloads.evicted)
    }

    // --- AC-005-003: Versions entry routes through the browser VM ------------

    @Test
    fun `OnShowVersionsClick on a File item emits NavigateToVersions with id and name`() = runTest {
        val item = sampleItems(1).first() // FileType.REGULAR
        val viewModel = createViewModel()
        val events = mutableListOf<FileBrowserEvent>()
        val job = launch { viewModel.events.toList(events) }

        viewModel.onAction(FileBrowserAction.OnShowVersionsClick(item))
        runCurrent()

        val navigate = events.filterIsInstance<FileBrowserEvent.NavigateToVersions>().firstOrNull()
        assertEquals(item.id, navigate?.itemId)
        assertEquals(item.name, navigate?.itemName)

        job.cancel()
    }

    @Test
    fun `OnShowVersionsClick on a Folder item is a noop`() = runTest {
        // The actions sheet hides the "Versions" entry for Kind=Folder; this is
        // the defensive guard in the VM (FileType.FOLDER short-circuits the
        // dispatch).
        val folder = sampleItems(1).first().copy(type = FileType.FOLDER, currentVersionId = null)
        val viewModel = createViewModel()
        val events = mutableListOf<FileBrowserEvent>()
        val job = launch { viewModel.events.toList(events) }

        viewModel.onAction(FileBrowserAction.OnShowVersionsClick(folder))
        runCurrent()

        assertTrue(
            events.none { it is FileBrowserEvent.NavigateToVersions },
            "folder rows must not navigate to Version History",
        )

        job.cancel()
    }

    // --- #179/#200: single-tap → externalEditor.edit() (writable open) -------
    //
    // 2026-06-11 triage: tapping a REGULAR file now opens it directly in the
    // external editor with a WRITABLE grant — the same path as the kebab
    // "Edit" action (download-gating + offline guard + save-back). The prior
    // read-only view() path let editors like QuickEdit type into a
    // non-writable SAF URI and then throw SecurityException on save (#200);
    // opening writable from the start removes that failure mode. A FOLDER tap
    // still navigates into the browser.

    @Test
    fun `OnItemClick on a regular file edits it and does not navigate`() = runTest {
        val item = sampleItems(1).first() // FileType.REGULAR
        // Seed the file as already-downloaded so the edit path reaches the
        // editor synchronously (no queue/await).
        val downloads = FakeDownloadRepository(
            initial = listOf(
                DownloadStatus(
                    fileId = item.id,
                    versionId = item.currentVersionId!!,
                    displayName = item.name,
                    state = DownloadState.COMPLETED,
                ),
            ),
        )
        val editor = FakeExternalEditor()
        val viewModel = createViewModel(downloadRepository = downloads, externalEditor = editor)
        runCurrent()
        // Precondition: not in a folder yet — `currentFolder` is null so we can
        // detect a (wrong) folder-style navigation if the regular-file branch
        // misroutes.
        assertNull(viewModel.state.value.currentFolder)

        viewModel.onAction(FileBrowserAction.OnItemClick(item))
        runCurrent()

        assertTrue(editor.viewed.isEmpty(), "single-tap must NOT use the read-only viewer")
        assertEquals(1, editor.edited.size, "regular-file tap must launch the writable editor")
        val call = editor.edited.single()
        assertEquals(item.id, call.fileId)
        assertEquals(item.currentVersionId, call.versionId)
        assertEquals(item.name, call.displayName)
        // No folder navigation should have happened.
        assertNull(viewModel.state.value.currentFolder)
    }

    @Test
    fun `OnItemClick on a folder navigates into it and does not edit`() = runTest {
        val folder = sampleItems(1).first().copy(
            id = "folder-0",
            name = "Folder 0",
            type = FileType.FOLDER,
            currentVersionId = null,
        )
        val editor = FakeExternalEditor()
        val viewModel = createViewModel(externalEditor = editor)

        viewModel.state.test {
            runCurrent()

            viewModel.onAction(FileBrowserAction.OnItemClick(folder))
            runCurrent()

            assertTrue(editor.edited.isEmpty(), "folder tap must NOT launch the editor")
            assertTrue(editor.viewed.isEmpty(), "folder tap must NOT launch the viewer")
            assertEquals(folder.id, viewModel.state.value.currentFolder?.id)
            cancelAndIgnoreRemainingEvents()
        }
    }

    // --- Issue #194: Copy clipboard + Paste here flow (Figma 1173:5025) ------
    //
    // Semantics change vs PR #190 / Issue #149: OnCopyClick no longer fires
    // the network. It STAGES the clipboard. OnPasteHereClick is the new
    // action that fires `copyFile(parentId = currentFolder?.id, ...)`.
    // These tests pin the new contract so we don't regress back to
    // immediate-fire on the next refactor.

    @Test
    fun `OnCopyClick on a file stages clipboard and does NOT call the repo`() = runTest {
        val item = sampleItems(1).first()
        val repository = FakeFileRepository()
        val viewModel = createViewModel(fileRepository = repository)

        viewModel.state.test {
            // Skip the initial empty state.
            assertNull(awaitItem().clipboardItem)

            viewModel.onAction(FileBrowserAction.OnCopyClick(item))

            val staged = awaitItem()
            assertEquals(item.id, staged.clipboardItem?.fileId)
            assertEquals(item.name, staged.clipboardItem?.displayName)
            assertEquals(FileType.REGULAR, staged.clipboardItem?.kind)
            cancelAndIgnoreRemainingEvents()
        }

        // Network must not have been touched yet — that's the regression site.
        assertEquals(0, repository.copyFileCalls.size)
    }

    @Test
    fun `OnCopyClick emits ShowClipboardStagedSnackbar with the display name`() = runTest {
        // Issue #194 polish-1: stage-time Info snackbar is the user-facing
        // confirmation that the clipboard armed. The snackbar must fire on
        // EVERY Copy surface (Files / Home / Recents); this asserts the
        // Files-side emission.
        val item = sampleItems(1).first().copy(name = "contract.pdf")
        val viewModel = createViewModel()

        viewModel.events.test {
            viewModel.onAction(FileBrowserAction.OnCopyClick(item))
            val event = awaitItem()
            assertIs<FileBrowserEvent.ShowClipboardStagedSnackbar>(event)
            assertEquals("contract.pdf", event.displayName)
            expectNoEvents()
        }
    }

    @Test
    fun `OnCopyClick on a folder stages the clipboard the same way`() = runTest {
        val folder = sampleItems(1).first().copy(type = FileType.FOLDER, currentVersionId = null)
        val repository = FakeFileRepository()
        val viewModel = createViewModel(fileRepository = repository)

        viewModel.state.test {
            assertNull(awaitItem().clipboardItem)
            viewModel.onAction(FileBrowserAction.OnCopyClick(folder))
            val staged = awaitItem()
            assertEquals(folder.id, staged.clipboardItem?.fileId)
            assertEquals(FileType.FOLDER, staged.clipboardItem?.kind)
            cancelAndIgnoreRemainingEvents()
        }

        assertEquals(0, repository.copyFileCalls.size)
    }

    @Test
    fun `OnPasteHereClick with empty clipboard is a no-op`() = runTest {
        val repository = FakeFileRepository()
        val viewModel = createViewModel(fileRepository = repository)

        viewModel.events.test {
            viewModel.onAction(FileBrowserAction.OnPasteHereClick)
            expectNoEvents()
        }
        assertEquals(0, repository.copyFileCalls.size)
    }

    @Test
    fun `OnPasteHereClick fires copyFile with current folder id as parentId`() = runTest {
        val item = sampleItems(1).first()
        val destinationFolder = sampleItems(1).first().copy(
            id = "destination-folder",
            name = "Destination",
            type = FileType.FOLDER,
        )
        val repository = FakeFileRepository().apply {
            nextCopyFileResult = Result.Success(
                com.plcoding.foldio.filemanagement.domain.CopyOutcome.SyncFileCopy(
                    fileId = "item-0-copy",
                    newVersionId = "v-new",
                    createdAt = "2026-06-02T12:00:00Z",
                ),
            )
        }
        val viewModel = createViewModel(fileRepository = repository)

        viewModel.events.test {
            // Stage clipboard — fires polish-1 ShowClipboardStagedSnackbar.
            viewModel.onAction(FileBrowserAction.OnCopyClick(item))
            assertIs<FileBrowserEvent.ShowClipboardStagedSnackbar>(awaitItem())
            // Navigate into destination folder (no event).
            viewModel.onAction(FileBrowserAction.NavigateToFolder(destinationFolder))
            // polish-5: paste fires the upfront "Copying…" inflight snackbar
            // synchronously with the pasteInFlight flag flipping on. There is
            // no terminal success snackbar (policy) — the copied row appears in
            // the pager on its own.
            viewModel.onAction(FileBrowserAction.OnPasteHereClick)
            assertIs<FileBrowserEvent.ShowCopyInflightSnackbar>(awaitItem())
            expectNoEvents()
        }

        assertEquals(1, repository.copyFileCalls.size)
        val call = repository.copyFileCalls.first()
        assertEquals(item.id, call.sourceFileId)
        assertNull(call.sourceVersionId)
        assertEquals(destinationFolder.id, call.parentId)
        assertNull(call.name)
    }

    @Test
    fun `OnPasteHereClick on a file success fires inflight then success and clears clipboard`() = runTest {
        val item = sampleItems(1).first()
        val repository = FakeFileRepository().apply {
            nextCopyFileResult = Result.Success(
                com.plcoding.foldio.filemanagement.domain.CopyOutcome.SyncFileCopy(
                    fileId = "item-0-copy",
                    newVersionId = "v-new",
                    createdAt = "2026-06-02T12:00:00Z",
                ),
            )
        }
        val viewModel = createViewModel(fileRepository = repository)
        backgroundScope.launch { viewModel.state.collect {} }
        runCurrent()

        viewModel.events.test {
            viewModel.onAction(FileBrowserAction.OnCopyClick(item))
            // polish-1 staged snackbar first.
            assertIs<FileBrowserEvent.ShowClipboardStagedSnackbar>(awaitItem())
            assertEquals(item.id, viewModel.state.value.clipboardItem?.fileId)
            assertFalse(viewModel.state.value.pasteInFlight)

            viewModel.onAction(FileBrowserAction.OnPasteHereClick)
            // polish-5: inflight snackbar fires AND pasteInFlight flips to
            // true before copyFile returns; the eager state update is what
            // the screen reads to hide the Paste here pill mid-call. No success
            // snackbar (policy) — the copied row appears on its own; pasteInFlight
            // still flips back to false on the success branch.
            assertIs<FileBrowserEvent.ShowCopyInflightSnackbar>(awaitItem())
            expectNoEvents()
        }

        // Auto-clear on success — user has to re-Copy to paste again.
        assertNull(viewModel.state.value.clipboardItem)
        assertFalse(viewModel.state.value.pasteInFlight)
    }

    @Test
    fun `OnPasteHereClick on a folder success fires inflight only and clears clipboard`() = runTest {
        val folder = sampleItems(1).first().copy(type = FileType.FOLDER, currentVersionId = null)
        val repository = FakeFileRepository().apply {
            nextCopyFileResult = Result.Success(
                com.plcoding.foldio.filemanagement.domain.CopyOutcome.AsyncFolderCopy(
                    handle = BatchOperationHandle(operationId = "op-cp-1", totalItems = 25),
                ),
            )
        }
        val viewModel = createViewModel(fileRepository = repository)

        viewModel.events.test {
            viewModel.onAction(FileBrowserAction.OnCopyClick(folder))
            // polish-1 staged snackbar.
            assertIs<FileBrowserEvent.ShowClipboardStagedSnackbar>(awaitItem())
            viewModel.onAction(FileBrowserAction.OnPasteHereClick)
            // polish-5: folder 202 path emits ONLY the upfront inflight
            // "Copying…" snackbar. The Sync feed (ADR-018) surfaces the
            // async operation's progress + completion separately via
            // operationType="COPY" SSE events.
            assertIs<FileBrowserEvent.ShowCopyInflightSnackbar>(awaitItem())
            expectNoEvents()
        }

        assertEquals(1, repository.copyFileCalls.size)
        assertEquals(folder.id, repository.copyFileCalls.first().sourceFileId)
        // Clipboard cleared + pasteInFlight reset (the 202 accepted is a
        // terminal in-app outcome; the Sync feed owns the actual progress).
        assertNull(viewModel.state.value.clipboardItem)
        assertFalse(viewModel.state.value.pasteInFlight)
    }

    @Test
    fun `OnPasteHereClick failure with DuplicateName fires inflight then ShowError and KEEPS clipboard armed`() = runTest {
        val item = sampleItems(1).first()
        val repository = FakeFileRepository().apply {
            nextCopyFileResult = Result.Failure(
                com.plcoding.foldio.filemanagement.domain.FileManagementError.DuplicateName(),
            )
        }
        val viewModel = createViewModel(fileRepository = repository)
        backgroundScope.launch { viewModel.state.collect {} }
        runCurrent()

        viewModel.events.test {
            viewModel.onAction(FileBrowserAction.OnCopyClick(item))
            assertIs<FileBrowserEvent.ShowClipboardStagedSnackbar>(awaitItem())
            assertEquals(item.id, viewModel.state.value.clipboardItem?.fileId)

            viewModel.onAction(FileBrowserAction.OnPasteHereClick)
            // polish-5: inflight fires first, then the typed error replaces
            // it once the failure resolves.
            assertIs<FileBrowserEvent.ShowCopyInflightSnackbar>(awaitItem())
            assertIs<FileBrowserEvent.ShowError>(awaitItem())
            expectNoEvents()
        }

        // Clipboard intentionally preserved so the user can navigate elsewhere
        // and retry the paste — the canonical DUPLICATE_NAME case is "user
        // pasted into the source folder, try a different destination."
        assertEquals(item.id, viewModel.state.value.clipboardItem?.fileId)
        // pasteInFlight reset so the Paste here pill re-appears.
        assertFalse(viewModel.state.value.pasteInFlight)
    }

    @Test
    fun `OnPasteHereClick failure with StorageQuotaExceeded surfaces ShowError and keeps clipboard`() = runTest {
        val item = sampleItems(1).first()
        val repository = FakeFileRepository().apply {
            nextCopyFileResult = Result.Failure(
                com.plcoding.foldio.filemanagement.domain.FileManagementError.StorageQuotaExceeded,
            )
        }
        val viewModel = createViewModel(fileRepository = repository)
        backgroundScope.launch { viewModel.state.collect {} }
        runCurrent()

        viewModel.events.test {
            viewModel.onAction(FileBrowserAction.OnCopyClick(item))
            assertIs<FileBrowserEvent.ShowClipboardStagedSnackbar>(awaitItem())
            viewModel.onAction(FileBrowserAction.OnPasteHereClick)
            // polish-5: inflight first, then error.
            assertIs<FileBrowserEvent.ShowCopyInflightSnackbar>(awaitItem())
            assertIs<FileBrowserEvent.ShowError>(awaitItem())
            expectNoEvents()
        }
        assertEquals(item.id, viewModel.state.value.clipboardItem?.fileId)
        assertFalse(viewModel.state.value.pasteInFlight)
    }

    @Test
    fun `OnPasteHereClick failure with NOT_FOUND falls back to core mapping via ShowError`() = runTest {
        val item = sampleItems(1).first()
        val repository = FakeFileRepository().apply {
            nextCopyFileResult = Result.Failure(DataError.Remote.NOT_FOUND)
        }
        val viewModel = createViewModel(fileRepository = repository)
        backgroundScope.launch { viewModel.state.collect {} }
        runCurrent()

        viewModel.events.test {
            viewModel.onAction(FileBrowserAction.OnCopyClick(item))
            assertIs<FileBrowserEvent.ShowClipboardStagedSnackbar>(awaitItem())
            viewModel.onAction(FileBrowserAction.OnPasteHereClick)
            // 404 routes through the core DataError mapping (the source file
            // was deleted between Copy and Paste — typical scenario).
            // polish-5: inflight fires before the failure resolves.
            assertIs<FileBrowserEvent.ShowCopyInflightSnackbar>(awaitItem())
            assertIs<FileBrowserEvent.ShowError>(awaitItem())
            expectNoEvents()
        }
        // Source-was-deleted case: clipboard still armed; user can clear
        // manually by re-copying a different item, or wait for v1.1 X gesture.
        assertEquals(item.id, viewModel.state.value.clipboardItem?.fileId)
        assertFalse(viewModel.state.value.pasteInFlight)
    }

    @Test
    fun `external stage via shared CopyClipboard surfaces Paste here on Files`() = runTest {
        // Simulates the cross-VM flow: Home / Recents call CopyClipboard.stage
        // directly (no FileBrowser action involved) → the FileBrowser VM's
        // observeClipboard mirror fires → state.clipboardItem reflects it →
        // OnPasteHereClick fires copyFile with current folder.
        val clipboard = com.plcoding.foldio.filemanagement.domain.clipboard.InMemoryCopyClipboard()
        val sourceItem = sampleItems(1).first()
        val destinationFolder = sampleItems(1).first().copy(
            id = "destination",
            name = "Inbox",
            type = FileType.FOLDER,
        )
        val repository = FakeFileRepository().apply {
            nextCopyFileResult = Result.Success(
                com.plcoding.foldio.filemanagement.domain.CopyOutcome.SyncFileCopy(
                    fileId = "src-copy",
                    newVersionId = "v-new",
                    createdAt = "2026-06-02T12:00:00Z",
                ),
            )
        }
        val viewModel = createViewModel(
            fileRepository = repository,
            copyClipboard = clipboard,
        )

        // External stage — emulating Home or Recents.
        clipboard.stage(
            com.plcoding.foldio.filemanagement.presentation.browser.ClipboardItem(
                fileId = sourceItem.id,
                displayName = sourceItem.name,
                kind = sourceItem.type,
            ),
        )
        // Navigate inside Files to a destination folder.
        viewModel.onAction(FileBrowserAction.NavigateToFolder(destinationFolder))

        viewModel.events.test {
            viewModel.onAction(FileBrowserAction.OnPasteHereClick)
            // polish-5: inflight only — no success snackbar (policy); the copied
            // row appears in the pager on its own.
            assertIs<FileBrowserEvent.ShowCopyInflightSnackbar>(awaitItem())
            expectNoEvents()
        }

        // Single API call, with parentId = the folder the user paste-ed into.
        assertEquals(1, repository.copyFileCalls.size)
        val call = repository.copyFileCalls.first()
        assertEquals(sourceItem.id, call.sourceFileId)
        assertEquals(destinationFolder.id, call.parentId)
        // Clipboard auto-cleared on success.
        assertNull(clipboard.clipboard.value)
    }

    @Test
    fun `ClearClipboard action clears the clipboard and OnPasteHereClick becomes a no-op`() = runTest {
        val item = sampleItems(1).first()
        val clipboard = com.plcoding.foldio.filemanagement.domain.clipboard.InMemoryCopyClipboard()
        val repository = FakeFileRepository()
        val viewModel = createViewModel(
            fileRepository = repository,
            copyClipboard = clipboard,
        )
        backgroundScope.launch { viewModel.state.collect {} }
        runCurrent()

        viewModel.events.test {
            viewModel.onAction(FileBrowserAction.OnCopyClick(item))
            // Drain the polish-1 staged snackbar so the channel doesn't back
            // up during the rest of the test.
            assertIs<FileBrowserEvent.ShowClipboardStagedSnackbar>(awaitItem())
            assertEquals(item.id, viewModel.state.value.clipboardItem?.fileId)
            assertEquals(item.id, clipboard.clipboard.value?.fileId)

            // polish-2 X clear gesture: ClearClipboard fires CopyClipboard.clear()
            // (the singleton), which drains the mirror back to null on the next
            // observeClipboard tick.
            viewModel.onAction(FileBrowserAction.ClearClipboard)
            assertNull(viewModel.state.value.clipboardItem)
            assertNull(clipboard.clipboard.value)

            // OnPasteHereClick after the clipboard is empty must be a no-op —
            // no network call, no events emitted.
            viewModel.onAction(FileBrowserAction.OnPasteHereClick)
            expectNoEvents()
        }

        assertEquals(0, repository.copyFileCalls.size)
    }

    // --- W5' preview pivot: kebab Download vs Available offline --------------

    @Test
    fun `OnDownloadClick dispatches externalEditor download and does not queue offline pin`() = runTest {
        // #298 — kebab Download is a direct-to-Downloads export
        // (ExternalEditor.download). The internal-cache pin (the old behavior)
        // moved to OnAvailableOfflineClick.
        val item = sampleItems(1).first()
        val downloads = FakeDownloadRepository()
        val editor = FakeExternalEditor() // default LAUNCHED
        val viewModel = createViewModel(downloadRepository = downloads, externalEditor = editor)

        val events = mutableListOf<FileBrowserEvent>()
        val job = launch { viewModel.events.toList(events) }

        viewModel.onAction(FileBrowserAction.OnDownloadClick(item))
        runCurrent()

        // Export fired with the right ids + name + mime + size.
        assertEquals(1, editor.downloaded.size)
        val call = editor.downloaded.single()
        assertEquals(item.id, call.fileId)
        assertEquals(item.currentVersionId, call.versionId)
        assertEquals(item.name, call.displayName)
        assertEquals(item.mimeType, call.mimeType)
        assertEquals(item.sizeBytes, call.plaintextSize)

        // #298: LAUNCHED now surfaces a success "Saved to Downloads" snackbar.
        assertTrue(
            events.any {
                it is FileBrowserEvent.ShowDownloadSavedSnackbar && it.displayName == item.name
            },
            "expected a ShowDownloadSavedSnackbar on LAUNCHED",
        )

        // The internal-cache pin path must NOT have been touched.
        assertTrue(downloads.queued.isEmpty(), "kebab Download must not call queueDownload")
        job.cancel()
    }

    @Test
    fun `OnDownloadClick surfaces an error snackbar when the export fails`() = runTest {
        // #298 — FAILED (e.g. MediaStore insert failed / copy blew up) → the VM
        // raises a ShowError; no offline pin is created.
        val item = sampleItems(1).first()
        val downloads = FakeDownloadRepository()
        val editor = FakeExternalEditor().apply {
            downloadResult = com.plcoding.foldio.externaledit.domain.DownloadLaunchResult.FAILED
        }
        val viewModel = createViewModel(downloadRepository = downloads, externalEditor = editor)

        val events = mutableListOf<FileBrowserEvent>()
        val job = launch { viewModel.events.toList(events) }

        viewModel.onAction(FileBrowserAction.OnDownloadClick(item))
        runCurrent()

        assertEquals(1, editor.downloaded.size)
        assertTrue(
            events.any { it is FileBrowserEvent.ShowError },
            "expected a ShowError on FAILED",
        )
        assertTrue(downloads.queued.isEmpty())
        job.cancel()
    }

    @Test
    fun `OnAvailableOfflineClick dispatches queueDownload and does not invoke externalEditor`() = runTest {
        // W5' preview pivot — Available offline preserves pre-pivot Download semantics.
        val item = sampleItems(1).first()
        val downloads = FakeDownloadRepository()
        val editor = FakeExternalEditor()
        val viewModel = createViewModel(downloadRepository = downloads, externalEditor = editor)

        viewModel.onAction(FileBrowserAction.OnAvailableOfflineClick(item))
        runCurrent()

        // queueDownload fired with the right ids + name.
        assertEquals(1, downloads.queued.size)
        val (fileId, versionId, displayName) = downloads.queued.single()
        assertEquals(item.id, fileId)
        assertEquals(item.currentVersionId, versionId)
        assertEquals(item.name, displayName)

        // The SAF path must NOT have been touched.
        assertTrue(editor.downloaded.isEmpty(), "Available offline must not call ExternalEditor.download")
    }

    // --- helpers --------------------------------------------------------------

    private fun enterSelectionWith(viewModel: FileBrowserViewModel, items: List<Item>) {
        require(items.isNotEmpty())
        viewModel.onAction(FileBrowserAction.EnterSelectionMode(items.first()))
        items.drop(1).forEach { viewModel.onAction(FileBrowserAction.ToggleItemSelected(it)) }
    }

    // region Rename name-collision (Replace / Keep both / Skip) -----------------

    @Test
    fun `rename to a taken name shows the Replace KeepBoth Skip dialog not a generic error`() = runTest {
        val item = sampleItems(1).first()
        val repo = FakeFileRepository().apply {
            renameHandler = { _, name, _ ->
                if (name == "taken.txt") {
                    Result.Failure(
                        com.plcoding.foldio.filemanagement.domain.FileManagementError.DuplicateName(
                            existingFileId = "existing-1",
                        ),
                    )
                } else {
                    Result.Success(item)
                }
            }
        }
        val viewModel = createViewModel(fileRepository = repo)
        // state is stateIn(WhileSubscribed) — keep a live subscriber so state.value reflects updates.
        backgroundScope.launch { viewModel.state.collect {} }
        runCurrent()

        viewModel.onAction(FileBrowserAction.ShowRenameDialog(item))
        viewModel.onAction(FileBrowserAction.RenameItem("taken.txt"))
        runCurrent()

        assertTrue(viewModel.state.value.renameCollision != null, "collision dialog shown")
        assertNull(viewModel.state.value.dialogError, "no generic inline error for a name collision")
    }

    @Test
    fun `rename Keep both renames to the next free name`() = runTest {
        val item = sampleItems(1).first()
        val repo = FakeFileRepository().apply {
            renameHandler = { _, name, _ ->
                if (name == "taken.txt") {
                    Result.Failure(
                        com.plcoding.foldio.filemanagement.domain.FileManagementError.DuplicateName(
                            existingFileId = "existing-1",
                        ),
                    )
                } else {
                    Result.Success(item)
                }
            }
        }
        val viewModel = createViewModel(fileRepository = repo)
        runCurrent()

        viewModel.onAction(FileBrowserAction.ShowRenameDialog(item))
        viewModel.onAction(FileBrowserAction.RenameItem("taken.txt"))
        runCurrent()
        viewModel.onAction(FileBrowserAction.OnKeepBothRenameCollision)
        runCurrent()

        assertEquals("item-0" to "taken (1).txt", repo.renameCalls.last())
        assertNull(viewModel.state.value.renameCollision, "dialog cleared after success")
    }

    @Test
    fun `rename Replace migrates content as a new version then deletes the renamed file on completion`() = runTest {
        val item = sampleItems(1).first() // id=item-0, currentVersionId=v-0
        val repo = FakeFileRepository().apply {
            renameHandler = { _, name, _ ->
                if (name == "taken.txt") {
                    Result.Failure(
                        com.plcoding.foldio.filemanagement.domain.FileManagementError.DuplicateName(
                            existingFileId = "existing-1",
                            currentVersionId = "b-v1",
                        ),
                    )
                } else {
                    Result.Success(item)
                }
            }
        }
        val upload = FakeUploadRepository()
        val progress = FakeUploadProgressObserver()
        val viewModel = createViewModel(
            fileRepository = repo,
            uploadRepository = upload,
            uploadProgressObserver = progress,
        )
        backgroundScope.launch { viewModel.state.collect {} } // activate onStart observers
        // Drain the rendezvous uploadEvents channel so UploadStarted's send() doesn't park.
        backgroundScope.launch { viewModel.uploadEvents.collect {} }
        runCurrent()

        viewModel.onAction(FileBrowserAction.ShowRenameDialog(item))
        viewModel.onAction(FileBrowserAction.RenameItem("taken.txt"))
        runCurrent()
        viewModel.onAction(FileBrowserAction.OnReplaceRenameCollision)
        runCurrent()

        // Migrated as a NEW VERSION of the existing file (not delete-then-rename), via the
        // foreground upload (ADR-038: uploadExternalEdit is the background save-back only).
        assertTrue(upload.externalEditCalls.isEmpty(), "foreground migration must not use the save-back entry point")
        val call = upload.uploadCalls.single()
        assertEquals("existing-1", call.existingFileId, "uploads as a new version of the existing file")
        assertEquals("b-v1", call.baseVersionId, "OCC base = existing file's head version")
        assertTrue("item-0" !in repo.deletedIds, "renamed file is NOT deleted until migration completes")

        // Once the migration upload completes, the renamed file is removed.
        progress.emitCompleted(uploadId = "uploaded-item-id", displayName = "taken.txt")
        runCurrent()
        assertTrue("item-0" in repo.deletedIds, "renamed file deleted after migration completes")
        assertNull(viewModel.state.value.renameCollision)
    }

    private fun sampleItems(count: Int): List<Item> = (0 until count).map { idx ->
        Item(
            id = "item-$idx",
            name = "Item $idx",
            type = FileType.REGULAR,
            parentId = null,
            mimeType = "application/octet-stream",
            sizeBytes = 1024L,
            currentVersionId = "v-$idx",
            createdAt = Instant.fromEpochMilliseconds(0L),
            updatedAt = Instant.fromEpochMilliseconds(0L),
        )
    }
}

// region FakeFileRepository ----------------------------------------------------

/**
 * Minimal hand-rolled [FileRepository] fake recording the call args we assert on
 * in this test file. Only the methods reachable from [FileBrowserViewModel] under
 * the scenarios above are meaningfully implemented; the rest return safe defaults.
 *
 * MockK / Mockito are NOT KMP-compatible, so this stays a plain class
 * (per `feedback_presentation_patterns` and Phase 5 dispatch rules).
 */
internal class FakeFileRepository : FileRepository {

    data class PagedItemsCall(
        val parentId: String?,
        val sortBy: SortBy,
        val sortOrder: SortOrder,
        val kindFilter: FileKind?,
        val filesOnly: Boolean,
    )

    val pagedItemsCalls = mutableListOf<PagedItemsCall>()
    val batchDeleteCalls = mutableListOf<List<String>>()
    val batchMoveCalls = mutableListOf<Pair<List<String>, String?>>()
    val batchDeleteAsyncCalls = mutableListOf<List<String>>()
    val batchMoveAsyncCalls = mutableListOf<Pair<List<String>, String?>>()

    data class CopyFileCall(
        val sourceFileId: String,
        val sourceVersionId: String?,
        val parentId: String?,
        val name: String?,
    )
    val copyFileCalls = mutableListOf<CopyFileCall>()

    var nextBatchDeleteResult: EmptyResult<DataError> = Result.Success(Unit)
    var nextBatchMoveResult: EmptyResult<DataError> = Result.Success(Unit)
    var nextBatchDeleteAsyncResult: Result<BatchOperationHandle, DataError> =
        Result.Success(BatchOperationHandle("op-1", 0))
    var nextBatchMoveAsyncResult: Result<BatchOperationHandle, DataError> =
        Result.Success(BatchOperationHandle("op-1", 0))
    var nextCopyFileResult: Result<com.plcoding.foldio.filemanagement.domain.CopyOutcome, DataError> =
        Result.Failure(DataError.Remote.UNKNOWN)

    override fun pagedItems(
        parentId: String?,
        sortBy: SortBy,
        sortOrder: SortOrder,
        kindFilter: FileKind?,
        filesOnly: Boolean,
    ): Flow<PagingData<Item>> {
        pagedItemsCalls += PagedItemsCall(parentId, sortBy, sortOrder, kindFilter, filesOnly)
        return flowOf(PagingData.empty())
    }

    override fun searchPaged(query: String, parentId: String?): Flow<PagingData<Item>> = flowOf(PagingData.empty())
    override fun pagedRecents(): Flow<PagingData<Item>> = flowOf(PagingData.empty())
    // Seedable so name-collision keep-both tests can supply the folder's
    // existing names that `nextAvailableName` dedups against. `folderChildren`
    // backs BOTH observeFolderChildren and getCachedChildren for convenience.
    var folderChildren: List<Item> = emptyList()
    override fun observeFolderChildren(parentId: String?): Flow<List<Item>> = flowOf(folderChildren)
    override suspend fun getCachedChildren(parentId: String?): List<Item> = folderChildren

    // #106: per-parent breadcrumb trail the fake returns from getItems.
    var breadcrumbByParent: Map<String, List<FolderCrumb>> = emptyMap()

    override suspend fun getItems(
        parentId: String?,
        cursor: String?,
        limit: Int,
    ): Result<PaginatedItems, DataError> =
        Result.Success(
            PaginatedItems(
                items = emptyList(),
                nextCursor = null,
                hasMore = false,
                breadcrumb = parentId?.let { breadcrumbByParent[it] }.orEmpty(),
            ),
        )

    override suspend fun getItem(id: String): Result<Item, DataError> =
        Result.Failure(DataError.Remote.NOT_FOUND)

    // #181: Room cache for the local breadcrumb parent-chain walk.
    var cachedItems: Map<String, Item> = emptyMap()
    override suspend fun getCachedItem(id: String): Item? = cachedItems[id]

    override suspend fun getRecents(limit: Int): Result<List<Item>, DataError> =
        Result.Success(emptyList())

    override suspend fun getStorageUsage(): Result<StorageUsage, DataError> =
        Result.Success(StorageUsage(totalBytes = 0L, usedBytes = 0L, versionHistoryBytes = 0L))

    override suspend fun createFolder(name: String, parentId: String?): Result<Item, DataError> =
        Result.Failure(DataError.Remote.UNKNOWN)

    // Scriptable so rename name-collision tests can return DuplicateName then
    // success. Records (id, name) per call. Default preserves prior behaviour.
    val renameCalls = mutableListOf<Pair<String, String>>()
    var renameHandler: (String, String, String?) -> Result<Item, DataError> =
        { _, _, _ -> Result.Failure(DataError.Remote.UNKNOWN) }

    override suspend fun renameItem(
        id: String,
        name: String,
        baseVersionId: String?,
    ): Result<Item, DataError> {
        renameCalls += id to name
        return renameHandler(id, name, baseVersionId)
    }

    override suspend fun moveItem(
        id: String,
        targetParentId: String,
        baseVersionId: String?,
    ): Result<Item, DataError> = Result.Failure(DataError.Remote.UNKNOWN)

    val deletedIds = mutableListOf<String>()
    override suspend fun deleteItem(id: String): EmptyResult<DataError> {
        deletedIds += id
        return Result.Success(Unit)
    }

    override suspend fun batchDeleteAsync(
        itemIds: List<String>,
    ): Result<BatchOperationHandle, DataError> {
        batchDeleteAsyncCalls += itemIds
        return nextBatchDeleteAsyncResult
    }

    override suspend fun batchMoveAsync(
        itemIds: List<String>,
        targetParentId: String?,
    ): Result<BatchOperationHandle, DataError> {
        batchMoveAsyncCalls += itemIds to targetParentId
        return nextBatchMoveAsyncResult
    }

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
    ): Result<com.plcoding.foldio.filemanagement.domain.CopyOutcome, DataError> {
        copyFileCalls += CopyFileCall(sourceFileId, sourceVersionId, parentId, name)
        return nextCopyFileResult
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

// endregion

// region FakeSyncRepository ----------------------------------------------------

internal class FakeSyncRepository : SyncRepository {
    private val _status = MutableStateFlow(SyncStatus.SYNCED)
    override val events: Flow<SyncEvent> = emptyFlow()
    override val status: StateFlow<SyncStatus> = _status.asStateFlow()
    override val lastEventId: Flow<String?> = flowOf(null)

    var retryCallCount: Int = 0
        private set

    override fun retry() {
        retryCallCount++
    }
}

// endregion
