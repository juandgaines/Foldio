package com.plcoding.foldio.home.presentation

import androidx.paging.PagingData
import com.plcoding.foldio.auth.domain.AuthInfo
import com.plcoding.foldio.auth.domain.SessionManager
import com.plcoding.foldio.core.data.network.NetworkObserver
import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.EmptyResult
import com.plcoding.foldio.core.domain.util.Result
import com.plcoding.foldio.downloads.domain.DownloadRepository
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
import com.plcoding.foldio.core.domain.storage.StorageUsage
import com.plcoding.foldio.home.domain.HomeRepository
import com.plcoding.foldio.sync.domain.SyncEvent
import com.plcoding.foldio.sync.domain.SyncRepository
import com.plcoding.foldio.sync.domain.SyncStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    /**
     * Subscribe to the VM's StateFlow inside [scope] so the
     * `_state.onStart {}.stateIn(...)` chain fires. Tests then
     * `advanceUntilIdle()` and read `vm.state.value`. PR #63 fix-loop-2
     * superseded the imperative `vm.onStart()` trigger.
     */
    private fun subscribe(vm: HomeViewModel, scope: CoroutineScope): Job =
        scope.launch { vm.state.collect {} }

    @Test
    fun `subscribe transitions loading to loaded with storage + recents`() = runTest {
        val storage = sampleStorage()
        val recents = listOf(sampleItem())
        val vm = homeVm(
            homeRepository = FakeHomeRepository(
                storageResult = Result.Success(storage),
                recentsResult = Result.Success(recents),
            ),
            networkObserver = FakeNetworkObserver(connected = true),
            syncRepository = FakeSyncRepository(SyncStatus.SYNCED),
            sessionManager = FakeSessionManager(email = "jane@example.com"),
        )

        val job = subscribe(vm, this)
        advanceUntilIdle()

        val state = vm.state.value
        assertFalse(state.isLoading)
        assertEquals(storage, state.storageSummary)
        assertEquals(recents, state.recentFiles)
        assertNull(state.inlineError)
        assertFalse(state.isFullErrorNoCache)
        assertEquals("J", state.userInitial)
        job.cancel()
    }

    @Test
    fun `single load failure with the other succeeding populates inlineError + keeps body`() = runTest {
        val vm = homeVm(
            homeRepository = FakeHomeRepository(
                storageResult = Result.Failure(DataError.Remote.SERVER_ERROR),
                recentsResult = Result.Success(emptyList()),
            ),
            networkObserver = FakeNetworkObserver(connected = true),
            syncRepository = FakeSyncRepository(SyncStatus.SYNCED),
            sessionManager = FakeSessionManager(email = "jane@example.com"),
        )

        val job = subscribe(vm, this)
        advanceUntilIdle()

        val state = vm.state.value
        assertFalse(state.isLoading)
        assertNotNull(state.inlineError)
        assertFalse(state.isFullErrorNoCache)
        job.cancel()
    }

    @Test
    fun `both loads failing with no cache flips to full-error state`() = runTest {
        val vm = homeVm(
            homeRepository = FakeHomeRepository(
                storageResult = Result.Failure(DataError.Remote.SERVER_ERROR),
                recentsResult = Result.Failure(DataError.Remote.NO_INTERNET),
            ),
            networkObserver = FakeNetworkObserver(connected = true),
            syncRepository = FakeSyncRepository(SyncStatus.SYNCED),
            sessionManager = FakeSessionManager(email = "jane@example.com"),
        )

        val job = subscribe(vm, this)
        advanceUntilIdle()

        val state = vm.state.value
        assertFalse(state.isLoading)
        assertTrue(state.isFullErrorNoCache)
        // Full-error state owns the messaging; inline error is suppressed.
        assertNull(state.inlineError)
        job.cancel()
    }

    @Test
    fun `offline network state propagates to state isOffline`() = runTest {
        val networkObserver = FakeNetworkObserver(connected = false)
        val vm = homeVm(
            homeRepository = FakeHomeRepository(
                storageResult = Result.Success(sampleStorage()),
                recentsResult = Result.Success(emptyList()),
            ),
            networkObserver = networkObserver,
            syncRepository = FakeSyncRepository(SyncStatus.OFFLINE),
            sessionManager = FakeSessionManager(email = "jane@example.com"),
        )

        val job = subscribe(vm, this)
        advanceUntilIdle()

        assertTrue(vm.state.value.isOffline)
        job.cancel()
    }

    @Test
    fun `OnSeeAllRecentsClick emits NavigateToRecents event`() = runTest {
        val vm = homeVm(
            homeRepository = FakeHomeRepository(
                storageResult = Result.Success(sampleStorage()),
                recentsResult = Result.Success(emptyList()),
            ),
            networkObserver = FakeNetworkObserver(connected = true),
            syncRepository = FakeSyncRepository(SyncStatus.SYNCED),
            sessionManager = FakeSessionManager(email = "jane@example.com"),
        )

        val job = subscribe(vm, this)
        advanceUntilIdle()
        vm.onAction(HomeAction.OnSeeAllRecentsClick)
        advanceUntilIdle()

        val event = vm.events.first()
        assertEquals(HomeEvent.NavigateToRecents, event)
        job.cancel()
    }

    @Test
    fun `OnAccountClick emits NavigateToAccount event`() = runTest {
        val vm = homeVm(
            homeRepository = FakeHomeRepository(
                storageResult = Result.Success(sampleStorage()),
                recentsResult = Result.Success(emptyList()),
            ),
            networkObserver = FakeNetworkObserver(connected = true),
            syncRepository = FakeSyncRepository(SyncStatus.SYNCED),
            sessionManager = FakeSessionManager(email = "jane@example.com"),
        )

        val job = subscribe(vm, this)
        advanceUntilIdle()
        vm.onAction(HomeAction.OnAccountClick)
        advanceUntilIdle()

        assertEquals(HomeEvent.NavigateToAccount, vm.events.first())
        job.cancel()
    }

    @Test
    fun `isStorageCritical flips when used over 95 percent`() = runTest {
        val vm = homeVm(
            homeRepository = FakeHomeRepository(
                storageResult = Result.Success(
                    StorageUsage(
                        totalBytes = 10_000L,
                        usedBytes = 9_700L,
                        versionHistoryBytes = 0L,
                    )
                ),
                recentsResult = Result.Success(emptyList()),
            ),
            networkObserver = FakeNetworkObserver(connected = true),
            syncRepository = FakeSyncRepository(SyncStatus.SYNCED),
            sessionManager = FakeSessionManager(email = "jane@example.com"),
        )

        val job = subscribe(vm, this)
        advanceUntilIdle()

        assertTrue(vm.state.value.isStorageCritical)
        job.cancel()
    }

    // --- pull-to-refresh ---------------------------------------------------

    @Test
    fun `OnPullToRefresh toggles isRefreshing and re-fetches storage plus recents`() = runTest {
        val repo = FakeHomeRepository(
            storageResult = Result.Success(sampleStorage()),
            recentsResult = Result.Success(listOf(sampleItem())),
        )
        val vm = homeVm(
            homeRepository = repo,
            networkObserver = FakeNetworkObserver(connected = true),
            syncRepository = FakeSyncRepository(SyncStatus.SYNCED),
            sessionManager = FakeSessionManager(email = "jane@example.com"),
        )

        val job = subscribe(vm, this)
        advanceUntilIdle()

        // Baseline — initial load consumed one call per leg.
        val baselineStorage = repo.storageCallCount
        val baselineRecents = repo.recentsCallCount
        assertEquals(1, baselineStorage)
        assertEquals(1, baselineRecents)
        assertFalse(vm.state.value.isRefreshing)

        vm.onAction(HomeAction.OnPullToRefresh)
        advanceUntilIdle()

        // Both legs re-ran in parallel.
        assertEquals(
            baselineStorage + 1,
            repo.storageCallCount,
            "OnPullToRefresh must re-fetch storage usage",
        )
        assertEquals(
            baselineRecents + 1,
            repo.recentsCallCount,
            "OnPullToRefresh must re-fetch recents",
        )
        // isRefreshing flipped back to false after the refresh completed.
        assertFalse(
            vm.state.value.isRefreshing,
            "isRefreshing must clear after refresh completes",
        )
        assertNull(
            vm.state.value.inlineError,
            "successful refresh must not surface an inline error",
        )
        job.cancel()
    }

    @Test
    fun `OnPullToRefresh failure surfaces inlineError without clearing cached body`() = runTest {
        // Initial load succeeds, populating cached storage + recents.
        val repo = SwitchableFakeHomeRepository(
            storageResult = Result.Success(sampleStorage()),
            recentsResult = Result.Success(listOf(sampleItem())),
        )
        val vm = homeVm(
            homeRepository = repo,
            networkObserver = FakeNetworkObserver(connected = true),
            syncRepository = FakeSyncRepository(SyncStatus.SYNCED),
            sessionManager = FakeSessionManager(email = "jane@example.com"),
        )

        val job = subscribe(vm, this)
        advanceUntilIdle()
        val cachedStorage = vm.state.value.storageSummary
        val cachedRecents = vm.state.value.recentFiles
        assertNotNull(cachedStorage)
        assertTrue(cachedRecents.isNotEmpty())

        // Flip the repo to fail on the next refresh.
        repo.storageResult = Result.Failure(DataError.Remote.SERVER_ERROR)
        repo.recentsResult = Result.Success(cachedRecents)

        vm.onAction(HomeAction.OnPullToRefresh)
        advanceUntilIdle()

        val state = vm.state.value
        assertFalse(state.isRefreshing, "isRefreshing must clear even on failure")
        assertNotNull(state.inlineError, "single-leg failure during refresh must surface inlineError")
        assertFalse(
            state.isFullErrorNoCache,
            "cached body is intact — must NOT escalate to the full-error state",
        )
        // Cached storage is retained because the recents leg still succeeded
        // and the failure-projection path keeps prior storage data.
        assertEquals(cachedStorage, state.storageSummary)
        job.cancel()
    }

    @Test
    fun `userInitial defaults to null when session has no email`() = runTest {
        val vm = homeVm(
            homeRepository = FakeHomeRepository(
                storageResult = Result.Success(sampleStorage()),
                recentsResult = Result.Success(emptyList()),
            ),
            networkObserver = FakeNetworkObserver(connected = true),
            syncRepository = FakeSyncRepository(SyncStatus.SYNCED),
            sessionManager = FakeSessionManager(email = null),
        )

        val job = subscribe(vm, this)
        advanceUntilIdle()

        assertNull(vm.state.value.userInitial)
        job.cancel()
    }

    // --- Issue #182 — per-row action sheet wiring --------------------------
    //
    // Long-press / overflow set `selectedItemForActions`; Dismiss clears it;
    // Copy / Delete / Download / ShowVersions fire the matching outcome
    // event and clear the gate; Rename / Move / Edit emit the deferred
    // OpenInFilesFor* event so the host nav graph routes to FileBrowser.

    @Test
    fun `OnItemLongPress populates selectedItemForActions`() = runTest {
        val item = sampleItem()
        val vm = homeVm(
            homeRepository = FakeHomeRepository(
                storageResult = Result.Success(sampleStorage()),
                recentsResult = Result.Success(listOf(item)),
            ),
            networkObserver = FakeNetworkObserver(connected = true),
            syncRepository = FakeSyncRepository(SyncStatus.SYNCED),
            sessionManager = FakeSessionManager(email = "jane@example.com"),
        )
        val job = subscribe(vm, this)
        advanceUntilIdle()

        vm.onAction(HomeAction.OnItemLongPress(item))
        advanceUntilIdle()

        assertEquals(item, vm.state.value.selectedItemForActions)
        job.cancel()
    }

    @Test
    fun `DismissItemActionsSheet clears selectedItemForActions`() = runTest {
        val item = sampleItem()
        val vm = homeVm(
            homeRepository = FakeHomeRepository(
                storageResult = Result.Success(sampleStorage()),
                recentsResult = Result.Success(listOf(item)),
            ),
            networkObserver = FakeNetworkObserver(connected = true),
            syncRepository = FakeSyncRepository(SyncStatus.SYNCED),
            sessionManager = FakeSessionManager(email = "jane@example.com"),
        )
        val job = subscribe(vm, this)
        advanceUntilIdle()
        vm.onAction(HomeAction.OnItemLongPress(item))
        advanceUntilIdle()
        assertNotNull(vm.state.value.selectedItemForActions)

        vm.onAction(HomeAction.DismissItemActionsSheet)
        advanceUntilIdle()
        assertNull(vm.state.value.selectedItemForActions)
        job.cancel()
    }

    @Test
    fun `OnItemCopyClick stages the clipboard and does NOT call copyFile`() = runTest {
        val item = sampleItem()
        val fileRepo = FakeFileRepositoryForHome()
        val clipboard = com.plcoding.foldio.filemanagement.domain.clipboard.InMemoryCopyClipboard()
        val vm = homeVm(
            homeRepository = FakeHomeRepository(
                storageResult = Result.Success(sampleStorage()),
                recentsResult = Result.Success(listOf(item)),
            ),
            networkObserver = FakeNetworkObserver(connected = true),
            syncRepository = FakeSyncRepository(SyncStatus.SYNCED),
            sessionManager = FakeSessionManager(email = "jane@example.com"),
            fileRepository = fileRepo,
            copyClipboard = clipboard,
        )
        val job = subscribe(vm, this)
        advanceUntilIdle()

        vm.onAction(HomeAction.OnItemCopyClick(item))
        advanceUntilIdle()

        // Issue #194: Copy on Home no longer fires the network — it stages to
        // the app-global clipboard. The Paste here button on Files (the only
        // surface with a meaningful currentFolder) is what fires copy.
        assertEquals(0, fileRepo.copyCallCount, "Copy must NOT hit the API from Home")
        val staged = clipboard.clipboard.value
        assertEquals(item.id, staged?.fileId)
        assertEquals(item.name, staged?.displayName)
        assertNull(vm.state.value.selectedItemForActions, "sheet must dismiss on action")
        // Issue #194 polish-1: stage-time Info snackbar so the user knows the
        // clipboard armed.
        val event = vm.events.first()
        assertTrue(
            event is HomeEvent.ShowClipboardStagedSnackbar,
            "expected ShowClipboardStagedSnackbar; got $event",
        )
        assertEquals(item.name, (event as HomeEvent.ShowClipboardStagedSnackbar).displayName)
        job.cancel()
    }

    @Test
    fun `OnItemDeleteClick opens the confirm dialog without deleting`() = runTest {
        val item = sampleItem()
        val fileRepo = FakeFileRepositoryForHome(deleteResult = Result.Success(Unit))
        val vm = homeVm(
            homeRepository = FakeHomeRepository(
                storageResult = Result.Success(sampleStorage()),
                recentsResult = Result.Success(listOf(item)),
            ),
            networkObserver = FakeNetworkObserver(connected = true),
            syncRepository = FakeSyncRepository(SyncStatus.SYNCED),
            sessionManager = FakeSessionManager(email = "jane@example.com"),
            fileRepository = fileRepo,
        )
        val job = subscribe(vm, this)
        advanceUntilIdle()

        vm.onAction(HomeAction.OnItemDeleteClick(item))
        advanceUntilIdle()

        // Parity with Files: the row tap only opens the confirmation dialog.
        assertTrue(vm.state.value.showDeleteDialog)
        assertEquals(0, fileRepo.deleteCallCount)
        job.cancel()
    }

    @Test
    fun `ConfirmDelete on Success emits no snackbar - row disappears`() = runTest {
        val item = sampleItem()
        val fileRepo = FakeFileRepositoryForHome(
            deleteResult = Result.Success(Unit),
        )
        val vm = homeVm(
            homeRepository = FakeHomeRepository(
                storageResult = Result.Success(sampleStorage()),
                recentsResult = Result.Success(listOf(item)),
            ),
            networkObserver = FakeNetworkObserver(connected = true),
            syncRepository = FakeSyncRepository(SyncStatus.SYNCED),
            sessionManager = FakeSessionManager(email = "jane@example.com"),
            fileRepository = fileRepo,
        )
        val job = subscribe(vm, this)
        val events = mutableListOf<HomeEvent>()
        val eventJob = launch { vm.events.collect { events.add(it) } }
        advanceUntilIdle()

        vm.onAction(HomeAction.OnItemDeleteClick(item))
        vm.onAction(HomeAction.ConfirmDelete(item))
        advanceUntilIdle()

        assertEquals(1, fileRepo.deleteCallCount)
        assertEquals(item.id, fileRepo.lastDeleteId)
        // Policy: delete success is silent — the row disappears on reload.
        assertTrue(events.isEmpty(), "delete success must not emit a snackbar")
        eventJob.cancel()
        job.cancel()
    }

    @Test
    fun `ConfirmDelete on NOT_FOUND is treated as success - no snackbar`() = runTest {
        val item = sampleItem()
        val fileRepo = FakeFileRepositoryForHome(
            deleteResult = Result.Failure(DataError.Remote.NOT_FOUND),
        )
        val vm = homeVm(
            homeRepository = FakeHomeRepository(
                storageResult = Result.Success(sampleStorage()),
                recentsResult = Result.Success(listOf(item)),
            ),
            networkObserver = FakeNetworkObserver(connected = true),
            syncRepository = FakeSyncRepository(SyncStatus.SYNCED),
            sessionManager = FakeSessionManager(email = "jane@example.com"),
            fileRepository = fileRepo,
        )
        val job = subscribe(vm, this)
        val events = mutableListOf<HomeEvent>()
        val eventJob = launch { vm.events.collect { events.add(it) } }
        advanceUntilIdle()

        vm.onAction(HomeAction.ConfirmDelete(item))
        advanceUntilIdle()

        // NOT_FOUND is treated as success — no error and no success snackbar.
        assertTrue(events.isEmpty(), "NOT_FOUND delete must not emit a snackbar")
        eventJob.cancel()
        job.cancel()
    }

    @Test
    fun `OnMovePickerResult moved emits ShowMoveSuccessSnackbar with folder name`() = runTest {
        val item = sampleItem()
        val vm = homeVm(
            homeRepository = FakeHomeRepository(
                storageResult = Result.Success(sampleStorage()),
                recentsResult = Result.Success(listOf(item)),
            ),
            networkObserver = FakeNetworkObserver(connected = true),
            syncRepository = FakeSyncRepository(SyncStatus.SYNCED),
            sessionManager = FakeSessionManager(email = "jane@example.com"),
            fileRepository = FakeFileRepositoryForHome(),
        )
        val job = subscribe(vm, this)
        advanceUntilIdle()

        vm.onAction(HomeAction.OnMovePickerResult(moved = true, folderName = "Documents"))

        assertEquals(HomeEvent.ShowMoveSuccessSnackbar("Documents"), vm.events.first())
        job.cancel()
    }

    @Test
    fun `OnMovePickerResult cancelled emits no snackbar`() = runTest {
        val item = sampleItem()
        val vm = homeVm(
            homeRepository = FakeHomeRepository(
                storageResult = Result.Success(sampleStorage()),
                recentsResult = Result.Success(listOf(item)),
            ),
            networkObserver = FakeNetworkObserver(connected = true),
            syncRepository = FakeSyncRepository(SyncStatus.SYNCED),
            sessionManager = FakeSessionManager(email = "jane@example.com"),
            fileRepository = FakeFileRepositoryForHome(),
        )
        val job = subscribe(vm, this)
        val events = mutableListOf<HomeEvent>()
        val eventJob = launch { vm.events.collect { events.add(it) } }
        advanceUntilIdle()

        vm.onAction(HomeAction.OnMovePickerResult(moved = false))
        advanceUntilIdle()

        assertTrue(events.isEmpty(), "cancelled move must not emit a snackbar")
        eventJob.cancel()
        job.cancel()
    }

    @Test
    fun `OnItemDownloadClick dispatches externalEditor download and does not queue offline pin`() = runTest {
        // W5' preview pivot — kebab Download is now SAF export. The internal-cache
        // pin (the old behavior) moved to OnItemAvailableOfflineClick.
        val item = sampleItem()  // currentVersionId = "v1", mimeType = "application/pdf"
        val downloadRepo = FakeDownloadRepositoryForHome()
        val externalEditor = com.plcoding.foldio.externaledit.fakes.FakeExternalEditor()
        val vm = homeVm(
            homeRepository = FakeHomeRepository(
                storageResult = Result.Success(sampleStorage()),
                recentsResult = Result.Success(listOf(item)),
            ),
            networkObserver = FakeNetworkObserver(connected = true),
            syncRepository = FakeSyncRepository(SyncStatus.SYNCED),
            sessionManager = FakeSessionManager(email = "jane@example.com"),
            downloadRepository = downloadRepo,
            externalEditor = externalEditor,
        )
        val job = subscribe(vm, this)
        advanceUntilIdle()

        vm.onAction(HomeAction.OnItemDownloadClick(item))
        advanceUntilIdle()

        // SAF export fired with the right ids + name + mime.
        assertEquals(1, externalEditor.downloaded.size)
        val call = externalEditor.downloaded.single()
        assertEquals(item.id, call.fileId)
        assertEquals("v1", call.versionId)
        assertEquals(item.name, call.displayName)
        assertEquals("application/pdf", call.mimeType)
        assertEquals(1_024L, call.plaintextSize)

        // The internal-cache pin path must NOT have been touched.
        assertEquals(0, downloadRepo.queueCallCount)
        job.cancel()
    }

    @Test
    fun `offlineFiles mirrors the repository offline-available items flow`() = runTest {
        // The "Available offline" Home section is fed by the single reactive
        // items-JOIN-downloads query (FileRepository.observeOfflineAvailableItems),
        // which already returns real, ordered, capped Items. The VM just mirrors
        // it into state — no client-side filtering/synthesizing.
        val a = sampleItem().copy(id = "a", name = "Alpha.pdf", currentVersionId = "va")
        val b = sampleItem().copy(id = "b", name = "Bravo.pdf", currentVersionId = "vb")
        val vm = homeVm(
            homeRepository = FakeHomeRepository(
                storageResult = Result.Success(sampleStorage()),
                recentsResult = Result.Success(emptyList()),
            ),
            networkObserver = FakeNetworkObserver(connected = false),
            syncRepository = FakeSyncRepository(SyncStatus.OFFLINE),
            sessionManager = FakeSessionManager(email = "jane@example.com"),
            fileRepository = FakeFileRepositoryForHome(offlineAvailableItems = listOf(a, b)),
        )
        val job = subscribe(vm, this)
        advanceUntilIdle()

        val offline = vm.state.value.offlineFiles
        assertEquals(listOf("a", "b"), offline.map { it.id })
        // Real Items carry full metadata (no synthesizing).
        assertEquals("Alpha.pdf", offline.first { it.id == "a" }.name)
        assertEquals("va", offline.first { it.id == "a" }.currentVersionId)
        job.cancel()
    }

    @Test
    fun `OnItemAvailableOfflineClick dispatches queueDownload and emits ShowAvailableOfflineStartedSnackbar`() = runTest {
        // W5' preview pivot — Available offline preserves the pre-pivot Download
        // semantics: pin to download_cipher_cache/ + up-front snackbar.
        val item = sampleItem()
        val downloadRepo = FakeDownloadRepositoryForHome()
        val externalEditor = com.plcoding.foldio.externaledit.fakes.FakeExternalEditor()
        val vm = homeVm(
            homeRepository = FakeHomeRepository(
                storageResult = Result.Success(sampleStorage()),
                recentsResult = Result.Success(listOf(item)),
            ),
            networkObserver = FakeNetworkObserver(connected = true),
            syncRepository = FakeSyncRepository(SyncStatus.SYNCED),
            sessionManager = FakeSessionManager(email = "jane@example.com"),
            downloadRepository = downloadRepo,
            externalEditor = externalEditor,
        )
        val job = subscribe(vm, this)
        advanceUntilIdle()

        vm.onAction(HomeAction.OnItemAvailableOfflineClick(item))
        advanceUntilIdle()

        assertEquals(1, downloadRepo.queueCallCount)
        assertEquals(item.id, downloadRepo.lastQueuedFileId)
        val event = vm.events.first()
        assertTrue(event is HomeEvent.ShowAvailableOfflineStartedSnackbar)
        assertEquals(item.name, event.displayName)

        // The SAF path must NOT have been touched.
        assertEquals(0, externalEditor.downloaded.size)
        job.cancel()
    }

    @Test
    fun `OnItemShowVersionsClick on a file emits NavigateToVersions`() = runTest {
        val item = sampleItem()
        val vm = homeVm(
            homeRepository = FakeHomeRepository(
                storageResult = Result.Success(sampleStorage()),
                recentsResult = Result.Success(listOf(item)),
            ),
            networkObserver = FakeNetworkObserver(connected = true),
            syncRepository = FakeSyncRepository(SyncStatus.SYNCED),
            sessionManager = FakeSessionManager(email = "jane@example.com"),
        )
        val job = subscribe(vm, this)
        advanceUntilIdle()

        vm.onAction(HomeAction.OnItemShowVersionsClick(item))
        advanceUntilIdle()

        val event = vm.events.first()
        assertTrue(event is HomeEvent.NavigateToVersions)
        assertEquals(item.id, event.itemId)
        assertEquals(item.name, event.itemName)
        job.cancel()
    }

    @Test
    fun `OnFileClick navigates to the file's parent folder in Files`() = runTest {
        // #181 — tap navigates to where the file lives instead of opening it
        // externally.
        val item = sampleItem()  // parentId = "p1"
        val vm = homeVm(
            homeRepository = FakeHomeRepository(
                storageResult = Result.Success(sampleStorage()),
                recentsResult = Result.Success(listOf(item)),
            ),
            networkObserver = FakeNetworkObserver(connected = true),
            syncRepository = FakeSyncRepository(SyncStatus.SYNCED),
            sessionManager = FakeSessionManager(email = "jane@example.com"),
        )
        val job = subscribe(vm, this)
        advanceUntilIdle()

        vm.onAction(HomeAction.OnFileClick(item))
        advanceUntilIdle()

        val event = vm.events.first()
        assertTrue(event is HomeEvent.NavigateToFile)
        assertEquals(item.id, event.itemId)
        assertEquals(item.parentId, event.parentId)
        job.cancel()
    }

    @Test
    fun `OnItemRenameClick opens the rename dialog then ConfirmRename renames inline`() = runTest {
        val item = sampleItem()
        val renamed = item.copy(name = "renamed.txt")
        val fileRepo = FakeFileRepositoryForHome(renameResult = Result.Success(renamed))
        val vm = homeVm(
            homeRepository = FakeHomeRepository(
                storageResult = Result.Success(sampleStorage()),
                recentsResult = Result.Success(listOf(item)),
            ),
            networkObserver = FakeNetworkObserver(connected = true),
            syncRepository = FakeSyncRepository(SyncStatus.SYNCED),
            sessionManager = FakeSessionManager(email = "jane@example.com"),
            fileRepository = fileRepo,
        )
        val job = subscribe(vm, this)
        advanceUntilIdle()

        // Parity with Files: rename is now an inline dialog, not a deflect to Files.
        vm.onAction(HomeAction.OnItemRenameClick(item))
        advanceUntilIdle()
        assertTrue(vm.state.value.showRenameDialog)
        assertEquals(0, fileRepo.renameCallCount)

        vm.onAction(HomeAction.ConfirmRename("renamed.txt"))
        advanceUntilIdle()

        assertEquals(1, fileRepo.renameCallCount)
        assertEquals(item.id, fileRepo.lastRenameId)
        assertEquals("renamed.txt", fileRepo.lastRenameName)
        assertFalse(vm.state.value.showRenameDialog)
        assertNull(vm.state.value.selectedItemForActions)
        job.cancel()
    }

    // #262 — the Share row + OnItemShareClick action were removed from the
    // Home action sheet (future-wave no-op everywhere; not in the Figma sheet).
    // The previous `OnItemShareClick emits ShowShareNotYetSnackbar` test was
    // deleted along with the action.

    // --- Phase 6c device triage — issue #3 ----------------------------------
    //
    // REGRESSION: HomeViewModel's `_state.onStart {}` block was unguarded
    // (no `observersStarted` flag like FileBrowserViewModel uses), so every
    // re-subscription past the `WhileSubscribed(5s)` grace window re-launched
    // every observer with `.launchIn(viewModelScope)` and re-ran the one-shot
    // loads. After N navigations there were N collectors stacked on each
    // observed flow, N one-shot getStorageSummary/getRecentFiles calls, and
    // a single upstream emission would trigger N state updates. The fix adds
    // the canonical observersStarted guard (matches FileBrowserViewModel).

    @Test
    fun `re-subscribing to state does not re-run onStart observers or one-shot loads`() = runTest {
        val repo = FakeHomeRepository(
            storageResult = Result.Success(sampleStorage()),
            recentsResult = Result.Success(listOf(sampleItem())),
        )
        val vm = homeVm(
            homeRepository = repo,
            networkObserver = FakeNetworkObserver(connected = true),
            syncRepository = FakeSyncRepository(SyncStatus.SYNCED),
            sessionManager = FakeSessionManager(email = "jane@example.com"),
        )

        // First subscription: onStart fires, observers launch, loads run.
        val first = subscribe(vm, this)
        advanceUntilIdle()
        val firstStorageCalls = repo.storageCallCount
        val firstRecentsCalls = repo.recentsCallCount
        assertEquals(1, firstStorageCalls, "getStorageSummary must be called exactly once after first subscribe")
        assertEquals(1, firstRecentsCalls, "getRecentFiles must be called exactly once after first subscribe")
        first.cancel()
        advanceUntilIdle()

        // Wait past the WhileSubscribed grace window (5_000ms in HomeViewModel)
        // so the stateIn pipeline tears down its upstream and the next subscribe
        // re-runs onStart.
        advanceTimeBy(6_000L)

        // Second subscription: onStart fires again — but the guard must prevent
        // re-launching observers and re-issuing the one-shot loads.
        val second = subscribe(vm, this)
        advanceUntilIdle()
        assertEquals(
            firstStorageCalls,
            repo.storageCallCount,
            "getStorageSummary must NOT be called a second time on re-subscribe (observersStarted guard)",
        )
        assertEquals(
            firstRecentsCalls,
            repo.recentsCallCount,
            "getRecentFiles must NOT be called a second time on re-subscribe (observersStarted guard)",
        )
        second.cancel()
    }

    // --- Home PR4 — debounced auto-refresh on sync events -------------------
    //
    // Home shows Recents across all folders + global storage usage, so it must
    // react to multi-device SSE events (another device created / edited /
    // deleted an item, or a batch operation completed) by re-fetching. A burst
    // of events that arrive close together must coalesce into EXACTLY ONE
    // refresh after the stream goes quiet (the 800ms debounce window in
    // HomeViewModel.SYNC_REFRESH_DEBOUNCE). Events spaced further apart than
    // the window each trigger their own refresh.

    @Test
    fun `a burst of sync events within the debounce window triggers exactly one refresh`() = runTest {
        val repo = FakeHomeRepository(
            storageResult = Result.Success(sampleStorage()),
            recentsResult = Result.Success(listOf(sampleItem())),
        )
        val sync = FakeSyncRepository(SyncStatus.SYNCED)
        val vm = homeVm(
            homeRepository = repo,
            networkObserver = FakeNetworkObserver(connected = true),
            syncRepository = sync,
            sessionManager = FakeSessionManager(email = "jane@example.com"),
        )

        val job = subscribe(vm, this)
        advanceUntilIdle()

        // Initial subscribe ran loadAll() once per leg.
        assertEquals(1, repo.storageCallCount)
        assertEquals(1, repo.recentsCallCount)

        // Fire 5 relevant events in rapid succession, each < the 800ms window
        // apart so they all fall inside one debounce window.
        repeat(5) { i ->
            sync.eventsFlow.emit(SyncEvent.ItemCreated(itemId = "i$i", parentId = null, eventId = "e$i"))
            advanceTimeBy(100L) // well under SYNC_REFRESH_DEBOUNCE (800ms)
        }
        // Stream is now quiet — let the debounce window elapse + the refresh run.
        advanceUntilIdle()

        // Exactly ONE coalesced refresh fired (call count 1 -> 2), not five.
        assertEquals(
            2,
            repo.storageCallCount,
            "a burst of sync events must coalesce into exactly one storage re-fetch",
        )
        assertEquals(
            2,
            repo.recentsCallCount,
            "a burst of sync events must coalesce into exactly one recents re-fetch",
        )
        // The SSE-driven refresh is SILENT — it never pops the pull-to-refresh
        // spinner (that affordance is reserved for the user's own gesture).
        assertFalse(
            vm.state.value.isRefreshing,
            "SSE auto-refresh must not toggle the pull-to-refresh spinner",
        )
        job.cancel()
    }

    @Test
    fun `sync events spaced further apart than the window each trigger their own refresh`() = runTest {
        val repo = FakeHomeRepository(
            storageResult = Result.Success(sampleStorage()),
            recentsResult = Result.Success(listOf(sampleItem())),
        )
        val sync = FakeSyncRepository(SyncStatus.SYNCED)
        val vm = homeVm(
            homeRepository = repo,
            networkObserver = FakeNetworkObserver(connected = true),
            syncRepository = sync,
            sessionManager = FakeSessionManager(email = "jane@example.com"),
        )

        val job = subscribe(vm, this)
        advanceUntilIdle()
        assertEquals(1, repo.recentsCallCount)

        // First event — let the full window elapse so it fires its own refresh.
        sync.eventsFlow.emit(SyncEvent.ItemUpdated(itemId = "a", parentId = null, eventId = "e1"))
        advanceTimeBy(1_000L) // > SYNC_REFRESH_DEBOUNCE
        advanceUntilIdle()
        assertEquals(2, repo.recentsCallCount, "first event must trigger a refresh")

        // Second event, well after the window — a separate refresh.
        sync.eventsFlow.emit(SyncEvent.ItemDeleted(itemId = "b", eventId = "e2"))
        advanceTimeBy(1_000L)
        advanceUntilIdle()
        assertEquals(2 + 1, repo.recentsCallCount, "a second well-spaced event must trigger another refresh")

        job.cancel()
    }

    @Test
    fun `irrelevant sync events do not trigger a refresh`() = runTest {
        val repo = FakeHomeRepository(
            storageResult = Result.Success(sampleStorage()),
            recentsResult = Result.Success(listOf(sampleItem())),
        )
        val sync = FakeSyncRepository(SyncStatus.SYNCED)
        val vm = homeVm(
            homeRepository = repo,
            networkObserver = FakeNetworkObserver(connected = true),
            syncRepository = sync,
            sessionManager = FakeSessionManager(email = "jane@example.com"),
        )

        val job = subscribe(vm, this)
        advanceUntilIdle()
        val baseline = repo.recentsCallCount
        assertEquals(1, baseline)

        // Events Home does not care about (no item create/update/delete and no
        // batch completion) must not provoke a refresh.
        sync.eventsFlow.emit(SyncEvent.UploadProgress(uploadId = "u", progress = 50, eventId = "e1"))
        sync.eventsFlow.emit(SyncEvent.OperationProgress(operationId = "o", progress = 10, eventId = "e2"))
        advanceTimeBy(1_000L)
        advanceUntilIdle()

        assertEquals(
            baseline,
            repo.recentsCallCount,
            "irrelevant sync events must not trigger an auto-refresh",
        )
        job.cancel()
    }

    // -----------------------------------------------------------------
    // Error-banner dismissal (syncErrorDismissed) — regression for the two
    // BLOCK-001 follow-up bugs caught in external review.
    // -----------------------------------------------------------------

    @Test
    fun `dismissing the banner while SYNCED does not suppress a later ERROR-driven banner`() = runTest {
        val sync = FakeSyncRepository(SyncStatus.SYNCED)
        val vm = homeVm(
            homeRepository = FakeHomeRepository(
                storageResult = Result.Success(sampleStorage()),
                recentsResult = Result.Success(listOf(sampleItem())),
            ),
            networkObserver = FakeNetworkObserver(connected = true),
            syncRepository = sync,
            sessionManager = FakeSessionManager(email = "jane@example.com"),
        )
        val job = subscribe(vm, this)
        advanceUntilIdle()

        // A failed refresh shows the banner via inlineError while sync is healthy.
        // Dismissing it must NOT arm the ERROR-suppression flag.
        vm.onAction(HomeAction.DismissError)
        advanceUntilIdle()
        assertFalse(
            vm.state.value.syncErrorDismissed,
            "dismissing an inlineError banner while SYNCED must not set syncErrorDismissed",
        )

        // The SSE connection later degrades — the banner must be eligible to show.
        sync.statusFlow.value = SyncStatus.ERROR
        advanceUntilIdle()
        assertFalse(
            vm.state.value.syncErrorDismissed,
            "a later ERROR must not be pre-suppressed by an earlier inlineError dismissal",
        )
        job.cancel()
    }

    @Test
    fun `dismissed ERROR banner stays dismissed while the outage flaps to CONNECTING`() = runTest {
        val sync = FakeSyncRepository(SyncStatus.SYNCED)
        val vm = homeVm(
            homeRepository = FakeHomeRepository(
                storageResult = Result.Success(sampleStorage()),
                recentsResult = Result.Success(listOf(sampleItem())),
            ),
            networkObserver = FakeNetworkObserver(connected = true),
            syncRepository = sync,
            sessionManager = FakeSessionManager(email = "jane@example.com"),
        )
        val job = subscribe(vm, this)
        advanceUntilIdle()

        // Degrade + user dismisses.
        sync.statusFlow.value = SyncStatus.ERROR
        advanceUntilIdle()
        vm.onAction(HomeAction.DismissError)
        advanceUntilIdle()
        assertTrue(
            vm.state.value.syncErrorDismissed,
            "dismiss during ERROR must persist the suppression",
        )

        // Reconnect backoff flaps CONNECTING -> ERROR within the same outage:
        // the dismissed banner must NOT reappear.
        sync.statusFlow.value = SyncStatus.CONNECTING
        advanceUntilIdle()
        assertTrue(
            vm.state.value.syncErrorDismissed,
            "a transient CONNECTING during the same outage must not re-arm the banner",
        )
        sync.statusFlow.value = SyncStatus.ERROR
        advanceUntilIdle()
        assertTrue(
            vm.state.value.syncErrorDismissed,
            "the dismissed banner must not re-appear on the next backoff cycle",
        )

        // A genuine recovery re-arms it for the next outage.
        sync.statusFlow.value = SyncStatus.SYNCED
        advanceUntilIdle()
        assertFalse(
            vm.state.value.syncErrorDismissed,
            "a genuine recovery (SYNCED) must re-arm the banner",
        )
        job.cancel()
    }
}

private fun sampleStorage(): StorageUsage = StorageUsage(
    totalBytes = 10_000_000_000L,
    usedBytes = 4_000_000_000L,
    versionHistoryBytes = 100_000_000L,
    breakdown = mapOf(
        // Wire-keyed (Phase 6c — StorageUsage moved to core/domain, so the
        // breakdown is now Map<String, Long> keyed by FileKind.wire).
        FileKind.IMAGE.wire to 2_000_000_000L,
        FileKind.VIDEO.wire to 1_500_000_000L,
        FileKind.DOCUMENT.wire to 500_000_000L,
    ),
)

private fun sampleItem(): Item = Item(
    id = "i1",
    name = "Report.pdf",
    type = FileType.REGULAR,
    parentId = "p1",
    mimeType = "application/pdf",
    sizeBytes = 1_024L,
    currentVersionId = "v1",
    createdAt = Instant.fromEpochSeconds(1_700_000_000L),
    updatedAt = Instant.fromEpochSeconds(1_700_000_000L),
)

private class FakeHomeRepository(
    private val storageResult: Result<StorageUsage, DataError>,
    private val recentsResult: Result<List<Item>, DataError>,
) : HomeRepository {
    var storageCallCount = 0
        private set
    var recentsCallCount = 0
        private set
    override suspend fun getStorageSummary(): Result<StorageUsage, DataError> {
        storageCallCount++
        return storageResult
    }
    override suspend fun getRecentFiles(limit: Int): Result<List<Item>, DataError> {
        recentsCallCount++
        return recentsResult
    }
}

/**
 * Variant of [FakeHomeRepository] whose results can be mutated between calls,
 * so a single test can model "initial load succeeds, refresh fails" without
 * standing up a stateful fake. Call counts are tracked separately for asserts.
 */
private class SwitchableFakeHomeRepository(
    var storageResult: Result<StorageUsage, DataError>,
    var recentsResult: Result<List<Item>, DataError>,
) : HomeRepository {
    var storageCallCount = 0
        private set
    var recentsCallCount = 0
        private set
    override suspend fun getStorageSummary(): Result<StorageUsage, DataError> {
        storageCallCount++
        return storageResult
    }
    override suspend fun getRecentFiles(limit: Int): Result<List<Item>, DataError> {
        recentsCallCount++
        return recentsResult
    }
}

private class FakeNetworkObserver(connected: Boolean) : NetworkObserver {
    override val isConnected: StateFlow<Boolean> = MutableStateFlow(connected)
}

/**
 * Controllable fake — tests drive [eventsFlow] to simulate SSE events
 * arriving on `/sync/events`. `extraBufferCapacity = 8` so a burst of
 * `tryEmit`s in a test body never drops a value before the VM's collector
 * subscribes / runs under virtual time. Defaults to no events for the
 * existing tests that don't care about the SSE path.
 */
private class FakeSyncRepository(
    status: SyncStatus,
    val eventsFlow: MutableSharedFlow<SyncEvent> = MutableSharedFlow(extraBufferCapacity = 8),
) : SyncRepository {
    override val events: Flow<SyncEvent> = eventsFlow
    val statusFlow: MutableStateFlow<SyncStatus> = MutableStateFlow(status)
    override val status: StateFlow<SyncStatus> = statusFlow
    override val lastEventId: Flow<String?> = emptyFlow()
    override fun retry() {}
}

private class FakeSessionManager(
    private val email: String?,
) : SessionManager {
    override val currentToken: StateFlow<String?> = MutableStateFlow(null)
    override val isLoggedIn: StateFlow<Boolean> = MutableStateFlow(email != null)
    override val isHydrated: StateFlow<Boolean> = MutableStateFlow(true)
    override suspend fun setSession(authInfo: AuthInfo, email: String?) = Unit
    override suspend fun clearSession() = Unit
    override suspend fun getAccessToken(): String? = null
    override suspend fun getRefreshToken(): String? = null
    override suspend fun getUserId(): String? = null
    override suspend fun getEmail(): String? = email
}

// Issue #182 — FileRepository + DownloadRepository fakes for the new
// per-row action handlers. Keep them minimal: only the methods Home calls
// have a recorder; everything else returns benign placeholders. Mirrors
// the `RecordingFileRepository` in RecentsViewModelTest.

internal class FakeFileRepositoryForHome(
    var copyResult: Result<CopyOutcome, DataError> =
        Result.Success(
            CopyOutcome.SyncFileCopy(
                fileId = "item-copy",
                newVersionId = "v-copy",
                createdAt = "2026-06-02T12:00:00Z",
            ),
        ),
    var deleteResult: EmptyResult<DataError> = Result.Success(Unit),
    var renameResult: Result<Item, DataError> = Result.Failure(DataError.Remote.UNKNOWN),
    /** Items emitted by [observeOfflineAvailableItems] — drives the Home "Available offline" list. */
    val offlineAvailableItems: List<Item> = emptyList(),
) : FileRepository {
    var copyCallCount: Int = 0
        private set
    var deleteCallCount: Int = 0
        private set
    var lastDeleteId: String? = null
        private set
    var lastCopySourceFileId: String? = null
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
    ) = flowOf(PagingData.empty<Item>())

    override fun searchPaged(query: String, parentId: String?) =
        flowOf(PagingData.empty<Item>())

    override fun pagedRecents() = flowOf(PagingData.empty<Item>())

    override fun observeFolderChildren(parentId: String?) = flowOf(emptyList<Item>())

    override suspend fun getItems(
        parentId: String?,
        cursor: String?,
        limit: Int,
    ): Result<PaginatedItems, DataError> =
        Result.Success(PaginatedItems(emptyList(), null, hasMore = false))

    override suspend fun getItem(id: String): Result<Item, DataError> =
        Result.Failure(DataError.Remote.NOT_FOUND)

    override suspend fun getCachedItem(id: String): Item? = null

    override fun observeOfflineAvailableItems(limit: Int) = flowOf(offlineAvailableItems.take(limit))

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
    ): Result<CopyOutcome, DataError> {
        copyCallCount += 1
        lastCopySourceFileId = sourceFileId
        return copyResult
    }

    override suspend fun pollCopyAsyncStatus(operationId: String): Result<FolderCopyStatus, DataError> =
        Result.Failure(DataError.Remote.UNKNOWN)

    override suspend fun countChildren(parentId: String): Int = 0
    override suspend fun invalidateItem(itemId: String) = Unit
    override suspend fun refreshItem(itemId: String): Result<Item, DataError> =
        Result.Failure(DataError.Remote.NOT_FOUND)
    override suspend fun invalidateAll() = Unit
}

internal class FakeDownloadRepositoryForHome(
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

    override suspend fun resumeDownload(fileId: String): Result<Unit, DataError> =
        Result.Success(Unit)

    override suspend fun pauseDownload(fileId: String): Result<Unit, DataError> =
        Result.Success(Unit)

    override suspend fun cancelDownload(fileId: String) = Unit

    override suspend fun evictDownload(fileId: String) = Unit

    override fun observeDownloads() = flowOf(emptyList<com.plcoding.foldio.downloads.domain.DownloadStatus>())

    /** #281 — in-flight pinned-refresh fileIds; tests drive via [emitRefreshing]. */
    private val refreshingIds =
        kotlinx.coroutines.flow.MutableStateFlow<Set<String>>(emptySet())
    fun emitRefreshing(fileIds: Set<String>) { refreshingIds.value = fileIds }
    override fun observeRefreshingFileIds() = refreshingIds.asStateFlow()
}

/**
 * Factory wrapping [HomeViewModel] construction so test bodies don't need to
 * spell out the new FileRepository / DownloadRepository params on every call.
 * Existing tests get benign defaults (Success("uploaded") copy etc.) so they
 * keep passing; new per-row tests pass custom fakes for the call-recorder.
 */
internal fun homeVm(
    homeRepository: HomeRepository,
    networkObserver: NetworkObserver,
    syncRepository: SyncRepository,
    sessionManager: SessionManager,
    fileRepository: FileRepository = FakeFileRepositoryForHome(),
    downloadRepository: DownloadRepository = FakeDownloadRepositoryForHome(),
    copyClipboard: com.plcoding.foldio.filemanagement.domain.clipboard.CopyClipboard =
        com.plcoding.foldio.filemanagement.domain.clipboard.InMemoryCopyClipboard(),
    externalEditor: com.plcoding.foldio.externaledit.domain.ExternalEditor =
        com.plcoding.foldio.externaledit.fakes.FakeExternalEditor(),
    conflictRepository: com.plcoding.foldio.conflicts.domain.ConflictRepository =
        com.plcoding.foldio.conflicts.presentation.fakes.FakeConflictRepository(),
    chooserActivityCoordinator: com.plcoding.foldio.auth.domain.ChooserActivityCoordinator =
        com.plcoding.foldio.auth.domain.ChooserActivityCoordinator(),
    uploadRepository: com.plcoding.foldio.upload.domain.UploadRepository =
        com.plcoding.foldio.filemanagement.presentation.browser.FakeUploadRepository(),
): HomeViewModel = HomeViewModel(
    homeRepository = homeRepository,
    networkObserver = networkObserver,
    syncRepository = syncRepository,
    sessionManager = sessionManager,
    fileRepository = fileRepository,
    downloadRepository = downloadRepository,
    versionRepository = com.plcoding.foldio.versioning.presentation.fakes.FakeVersionRepository(),
    copyClipboard = copyClipboard,
    externalEditor = externalEditor,
    conflictRepository = conflictRepository,
    chooserActivityCoordinator = chooserActivityCoordinator,
    uploadRepository = uploadRepository,
)
