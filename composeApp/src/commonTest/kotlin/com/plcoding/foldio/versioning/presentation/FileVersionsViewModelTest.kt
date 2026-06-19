package com.plcoding.foldio.versioning.presentation

import com.plcoding.foldio.auth.test.FakeNetworkObserver
import com.plcoding.foldio.core.designsystem.components.FoldioSnackbarKind
import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.Result
import com.plcoding.foldio.core.domain.download.DownloadUrlInfo
import com.plcoding.foldio.downloads.domain.DownloadState
import com.plcoding.foldio.downloads.domain.DownloadStatus
import com.plcoding.foldio.externaledit.fakes.FakeExternalEditor
import com.plcoding.foldio.versioning.domain.Version
import com.plcoding.foldio.versioning.domain.VersionError
import com.plcoding.foldio.versioning.domain.VersionRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.toList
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
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.assertNotNull
import kotlin.time.Instant

/**
 * Presentation-layer tests for [FileVersionsViewModel] covering the AC-005
 * predicates the orchestrator's Phase 5 brief listed:
 *
 *  - initial state shape carried from the route
 *  - `observeVersions` is collected exactly once across StateFlow re-subscribes
 *    (the `observersStarted` guard mirroring the HomeViewModel reference)
 *  - optimistic pin toggle (PERF-002) with success snackbar + failure snackbar
 *  - rapid-tap debounce on pin via `pendingPinSwitchIds` (ERR-007)
 *  - first-load skeleton (Issue 1): empty emission keeps isLoading; first-fetch
 *    success populates; first-fetch failure surfaces banner (cache) /
 *    full-screen (no cache)
 *  - restore confirm dialog (Issue 2): OnRestoreVersion opens the dialog w/o
 *    network; ConfirmRestore fires the call; Dismiss clears; offline suppresses
 *  - View → read-only view: OnViewVersion calls externalEditor.view (NOT edit)
 *    with the SELECTED version's id for current AND past; OnRowClick opens the
 *    actions sheet
 *  - delete pre-flight guards (AC-005-023 / AC-005-024) suppress the network
 *    call AND emit the right blocked-reason snackbar without opening the dialog
 *  - delete confirm dialog (Issue 7): OnDeleteVersion opens the dialog w/o
 *    network; ConfirmDelete fires the call; Dismiss clears
 *  - cleanup confirm/dismiss + deletedCount routing + cleanupDeletableCount
 *  - offline gating (OFF-002) on every mutating action while observation
 *    still works
 *
 * Mirrors HomeViewModelTest's subscription pattern: a child coroutine collects
 * `vm.state` so the `_state.onStart {}.stateIn(...)` chain materialises, then
 * `advanceUntilIdle()` drains the dispatcher before assertions.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class FileVersionsViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun subscribe(vm: FileVersionsViewModel, scope: CoroutineScope): Job =
        scope.launch { vm.state.collect {} }

    // ----- initial state ------------------------------------------------------

    @Test
    fun initialStateCarriesRouteParamsAndIsLoading() = runTest {
        val vm = FileVersionsViewModel(
            fileId = FILE_ID,
            fileName = FILE_NAME,
            versionRepository = FakeVersionRepository(),
            networkObserver = FakeNetworkObserver(initial = true),
            externalEditor = FakeExternalEditor(),
            fileRepository = FakeFileVersionsFileRepository(),
            downloadRepository = com.plcoding.foldio.downloads.presentation.fakes.FakeDownloadRepository(),
            chooserActivityCoordinator = com.plcoding.foldio.auth.domain.ChooserActivityCoordinator(),
        )

        // No subscriber yet -> initial value of the underlying flow.
        val state = vm.state.value
        assertEquals(FILE_ID, state.fileId)
        assertEquals(FILE_NAME, state.fileName)
        assertTrue(state.rows.isEmpty())
        assertTrue(state.isLoading, "first-fetch loading flag")
        assertNull(state.errorBanner)
        assertNull(state.errorFullScreen)
        assertFalse(state.isOffline)
        assertFalse(state.showCleanupConfirm)
        assertFalse(state.isCleanupInflight)
        assertTrue(state.pendingPinSwitchIds.isEmpty())
        assertNull(state.selectedVersion)
    }

    // ----- observation lifecycle ---------------------------------------------

    @Test
    fun observeVersionsIsCollectedOnceAcrossStateResubscribes() = runTest {
        val repo = FakeVersionRepository(initialVersions = listOf(sampleVersion()))
        val vm = FileVersionsViewModel(
            fileId = FILE_ID,
            fileName = FILE_NAME,
            versionRepository = repo,
            networkObserver = FakeNetworkObserver(initial = true),
            externalEditor = FakeExternalEditor(),
            fileRepository = FakeFileVersionsFileRepository(),
            downloadRepository = com.plcoding.foldio.downloads.presentation.fakes.FakeDownloadRepository(),
            chooserActivityCoordinator = com.plcoding.foldio.auth.domain.ChooserActivityCoordinator(),
        )

        val first = subscribe(vm, this)
        advanceUntilIdle()
        assertEquals(
            1,
            repo.observeVersionsCallCount,
            "observeVersions must run once after first subscribe",
        )
        first.cancel()
        advanceUntilIdle()

        // Re-subscribe past the WhileSubscribed grace window -> onStart fires
        // again, but the observersStarted guard must prevent a second collect.
        val second = subscribe(vm, this)
        advanceUntilIdle()
        assertEquals(
            1,
            repo.observeVersionsCallCount,
            "observersStarted guard must suppress a second observeVersions call",
        )
        second.cancel()
    }

    @Test
    fun successfulVersionsEmissionClearsLoadingAndPopulatesRows() = runTest {
        val versions = listOf(
            sampleVersion(id = "v1", versionNumber = 2, isCurrent = true),
            sampleVersion(id = "v2", versionNumber = 1),
        )
        val vm = FileVersionsViewModel(
            fileId = FILE_ID,
            fileName = FILE_NAME,
            versionRepository = FakeVersionRepository(initialVersions = versions),
            networkObserver = FakeNetworkObserver(initial = true),
            externalEditor = FakeExternalEditor(),
            fileRepository = FakeFileVersionsFileRepository(),
            downloadRepository = com.plcoding.foldio.downloads.presentation.fakes.FakeDownloadRepository(),
            chooserActivityCoordinator = com.plcoding.foldio.auth.domain.ChooserActivityCoordinator(),
        )

        val job = subscribe(vm, this)
        advanceUntilIdle()

        val state = vm.state.value
        assertFalse(state.isLoading)
        assertEquals(2, state.rows.size)
        // The mapper preserves the underlying Version for action dispatch.
        assertEquals("v1", state.rows[0].version.id)
        job.cancel()
    }

    // ----- first-load skeleton (Issue 1) -------------------------------------

    @Test
    fun emptyFirstEmissionKeepsLoadingWhileFetchInFlight() = runTest {
        // AC-VHP-1-001 / 1-002: a cold cache emits `[]` immediately; the skeleton
        // must stay up (isLoading=true) while the initial refresh is in flight —
        // an empty emission must NOT flip isLoading false.
        val repo = FakeVersionRepository(initialVersions = emptyList(), suspendRefresh = true)
        val vm = FileVersionsViewModel(
            fileId = FILE_ID,
            fileName = FILE_NAME,
            versionRepository = repo,
            networkObserver = FakeNetworkObserver(initial = true),
            externalEditor = FakeExternalEditor(),
            fileRepository = FakeFileVersionsFileRepository(),
            downloadRepository = com.plcoding.foldio.downloads.presentation.fakes.FakeDownloadRepository(),
            chooserActivityCoordinator = com.plcoding.foldio.auth.domain.ChooserActivityCoordinator(),
        )

        val job = subscribe(vm, this)
        advanceUntilIdle()

        // observeVersions emitted `[]`; refresh() is suspended → skeleton holds.
        assertTrue(vm.state.value.isLoading, "empty emission keeps the skeleton up")
        assertTrue(vm.state.value.rows.isEmpty())
        assertNull(vm.state.value.errorFullScreen)

        job.cancel()
    }

    @Test
    fun firstFetchSuccessWithRowsClearsLoadingAndPopulates() = runTest {
        // AC-VHP-1-003: once the initial fetch succeeds and the DAO emits a
        // non-empty list, isLoading flips false and rows populate.
        val repo = FakeVersionRepository(initialVersions = emptyList(), suspendRefresh = true)
        val vm = FileVersionsViewModel(
            fileId = FILE_ID,
            fileName = FILE_NAME,
            versionRepository = repo,
            networkObserver = FakeNetworkObserver(initial = true),
            externalEditor = FakeExternalEditor(),
            fileRepository = FakeFileVersionsFileRepository(),
            downloadRepository = com.plcoding.foldio.downloads.presentation.fakes.FakeDownloadRepository(),
            chooserActivityCoordinator = com.plcoding.foldio.auth.domain.ChooserActivityCoordinator(),
        )

        val job = subscribe(vm, this)
        advanceUntilIdle()
        assertTrue(vm.state.value.isLoading, "skeleton up before the fetch settles")

        // Model the real ordering: the network write lands rows in the DAO, then
        // the refresh call returns success.
        repo.emitVersions(listOf(sampleVersion(id = "v1", versionNumber = 1)))
        repo.releaseRefresh(Result.Success(Unit))
        advanceUntilIdle()

        assertFalse(vm.state.value.isLoading, "non-empty emission clears the skeleton")
        assertEquals(1, vm.state.value.rows.size)
        assertNull(vm.state.value.errorFullScreen)

        job.cancel()
    }

    @Test
    fun firstFetchFailureWithNoRowsSetsFullScreenErrorAndClearsLoading() = runTest {
        // AC-VHP-1-004: first fetch fails with no cache → errorFullScreen is set,
        // isLoading is false (no infinite skeleton).
        val repo = FakeVersionRepository(initialVersions = emptyList()).apply {
            nextRefreshResult = Result.Failure(DataError.Remote.SERVER_ERROR)
        }
        val vm = FileVersionsViewModel(
            fileId = FILE_ID,
            fileName = FILE_NAME,
            versionRepository = repo,
            networkObserver = FakeNetworkObserver(initial = true),
            externalEditor = FakeExternalEditor(),
            fileRepository = FakeFileVersionsFileRepository(),
            downloadRepository = com.plcoding.foldio.downloads.presentation.fakes.FakeDownloadRepository(),
            chooserActivityCoordinator = com.plcoding.foldio.auth.domain.ChooserActivityCoordinator(),
        )

        val job = subscribe(vm, this)
        advanceUntilIdle()

        assertFalse(vm.state.value.isLoading, "failed first fetch clears the skeleton")
        assertNotNull(vm.state.value.errorFullScreen, "no-cache fetch failure surfaces full-screen error")
        assertTrue(vm.state.value.rows.isEmpty())

        job.cancel()
    }

    @Test
    fun firstFetchFailureWithCachedRowsSurfacesBannerNotSkeleton() = runTest {
        // AC-VHP-1-005: a refresh failure when the cache already holds rows keeps
        // the rows visible, sets errorBanner, and never re-shows the skeleton.
        val repo = FakeVersionRepository(
            initialVersions = listOf(sampleVersion(id = "v1", versionNumber = 1)),
        ).apply {
            nextRefreshResult = Result.Failure(DataError.Remote.SERVER_ERROR)
        }
        val vm = FileVersionsViewModel(
            fileId = FILE_ID,
            fileName = FILE_NAME,
            versionRepository = repo,
            networkObserver = FakeNetworkObserver(initial = true),
            externalEditor = FakeExternalEditor(),
            fileRepository = FakeFileVersionsFileRepository(),
            downloadRepository = com.plcoding.foldio.downloads.presentation.fakes.FakeDownloadRepository(),
            chooserActivityCoordinator = com.plcoding.foldio.auth.domain.ChooserActivityCoordinator(),
        )

        val job = subscribe(vm, this)
        advanceUntilIdle()

        assertFalse(vm.state.value.isLoading)
        assertEquals(1, vm.state.value.rows.size, "cached rows stay visible")
        assertNotNull(vm.state.value.errorBanner, "cache-present fetch failure surfaces the banner")
        assertNull(vm.state.value.errorFullScreen)

        job.cancel()
    }

    // ----- pin toggle: optimistic success + failure snackbar -----------------

    @Test
    fun pinSuccessEmitsSnackbarAndClearsInflight() = runTest {
        val target = sampleVersion(id = "vp", isPinned = false)
        val repo = FakeVersionRepository(initialVersions = listOf(target))
        val vm = FileVersionsViewModel(
            fileId = FILE_ID,
            fileName = FILE_NAME,
            versionRepository = repo,
            networkObserver = FakeNetworkObserver(initial = true),
            externalEditor = FakeExternalEditor(),
            fileRepository = FakeFileVersionsFileRepository(),
            downloadRepository = com.plcoding.foldio.downloads.presentation.fakes.FakeDownloadRepository(),
            chooserActivityCoordinator = com.plcoding.foldio.auth.domain.ChooserActivityCoordinator(),
        )

        val job = subscribe(vm, this)
        advanceUntilIdle()

        val events = mutableListOf<FileVersionsEvent>()
        val eventsJob = launch { vm.events.toList(events) }

        vm.onAction(FileVersionsAction.OnTogglePin(target))
        advanceUntilIdle()

        // PATCH was fired with the flipped boolean.
        assertEquals(1, repo.setPinnedCalls.size)
        val call = repo.setPinnedCalls.single()
        assertEquals(target.id, call.versionId)
        assertTrue(call.pinned, "OnTogglePin on an unpinned row must request pinned=true")
        // Inflight ID set was cleared.
        assertTrue(vm.state.value.pendingPinSwitchIds.isEmpty())
        // Snackbar event emitted.
        assertTrue(events.any { it is FileVersionsEvent.ShowSnackbar })

        eventsJob.cancel()
        job.cancel()
    }

    @Test
    fun pinFailureEmitsErrorSnackbarAndClearsInflight() = runTest {
        val target = sampleVersion(id = "vp", isPinned = false)
        val repo = FakeVersionRepository(initialVersions = listOf(target)).apply {
            nextSetPinnedResult = Result.Failure(DataError.Remote.SERVER_ERROR)
        }
        val vm = FileVersionsViewModel(
            fileId = FILE_ID,
            fileName = FILE_NAME,
            versionRepository = repo,
            networkObserver = FakeNetworkObserver(initial = true),
            externalEditor = FakeExternalEditor(),
            fileRepository = FakeFileVersionsFileRepository(),
            downloadRepository = com.plcoding.foldio.downloads.presentation.fakes.FakeDownloadRepository(),
            chooserActivityCoordinator = com.plcoding.foldio.auth.domain.ChooserActivityCoordinator(),
        )

        val job = subscribe(vm, this)
        advanceUntilIdle()
        val events = mutableListOf<FileVersionsEvent>()
        val eventsJob = launch { vm.events.toList(events) }

        vm.onAction(FileVersionsAction.OnTogglePin(target))
        advanceUntilIdle()

        assertEquals(1, repo.setPinnedCalls.size)
        assertTrue(vm.state.value.pendingPinSwitchIds.isEmpty(), "inflight cleared on failure")
        assertTrue(events.any { it is FileVersionsEvent.ShowSnackbar })

        eventsJob.cancel()
        job.cancel()
    }

    @Test
    fun rapidPinTapsAreDebouncedToOneApiCall() = runTest {
        // ERR-007: a second OnTogglePin while the first PATCH is in flight is a
        // no-op. The fake delays its setPinned result via a manual gate so we
        // can fire two actions before the first resolves.
        val target = sampleVersion(id = "vp", isPinned = false)
        val repo = FakeVersionRepository(initialVersions = listOf(target), suspendSetPinned = true)
        val vm = FileVersionsViewModel(
            fileId = FILE_ID,
            fileName = FILE_NAME,
            versionRepository = repo,
            networkObserver = FakeNetworkObserver(initial = true),
            externalEditor = FakeExternalEditor(),
            fileRepository = FakeFileVersionsFileRepository(),
            downloadRepository = com.plcoding.foldio.downloads.presentation.fakes.FakeDownloadRepository(),
            chooserActivityCoordinator = com.plcoding.foldio.auth.domain.ChooserActivityCoordinator(),
        )

        val job = subscribe(vm, this)
        advanceUntilIdle()

        vm.onAction(FileVersionsAction.OnTogglePin(target))
        // The first call is suspended — pendingPinSwitchIds must contain vp.
        advanceUntilIdle()
        assertTrue(target.id in vm.state.value.pendingPinSwitchIds, "first tap registers inflight")

        // Second tap while first is in flight — must be a no-op.
        vm.onAction(FileVersionsAction.OnTogglePin(target))
        advanceUntilIdle()
        assertEquals(
            1,
            repo.setPinnedCalls.size,
            "second tap during in-flight PATCH must be debounced (ERR-007)",
        )

        // Release the suspended call.
        repo.releaseSetPinned(Result.Success(Unit))
        advanceUntilIdle()
        assertTrue(vm.state.value.pendingPinSwitchIds.isEmpty(), "inflight cleared after release")

        job.cancel()
    }

    // ----- restore -----------------------------------------------------------

    @Test
    fun restoreRegistersAndClearsPendingIdOnSuccess() = runTest {
        // Device-test #2: while the restore POST is in flight, the version id
        // must appear in `pendingRestoreIds`; once the call returns success,
        // the id must be removed. Drives the per-row operating overlay.
        val target = sampleVersion(id = "vr", versionNumber = 3, isCurrent = false)
        val repo = FakeVersionRepository(initialVersions = listOf(target), suspendRestore = true)
        val vm = FileVersionsViewModel(
            fileId = FILE_ID,
            fileName = FILE_NAME,
            versionRepository = repo,
            networkObserver = FakeNetworkObserver(initial = true),
            externalEditor = FakeExternalEditor(),
            fileRepository = FakeFileVersionsFileRepository(),
            downloadRepository = com.plcoding.foldio.downloads.presentation.fakes.FakeDownloadRepository(),
            chooserActivityCoordinator = com.plcoding.foldio.auth.domain.ChooserActivityCoordinator(),
        )

        val job = subscribe(vm, this)
        advanceUntilIdle()

        // Issue 2 (NEW contract) — OnRestoreVersion opens the dialog; the
        // network fires on ConfirmRestore where the pending-id guard lives.
        vm.onAction(FileVersionsAction.OnRestoreVersion(target))
        vm.onAction(FileVersionsAction.ConfirmRestore)
        advanceUntilIdle()

        assertTrue(
            target.id in vm.state.value.pendingRestoreIds,
            "in-flight restore registers in pendingRestoreIds",
        )

        // Second confirm during in-flight must be debounced (no extra repo call).
        vm.onAction(FileVersionsAction.ConfirmRestore)
        advanceUntilIdle()
        assertEquals(1, repo.restoreCalls.size, "second confirm during in-flight is suppressed")

        repo.releaseRestore(Result.Success(Unit))
        advanceUntilIdle()
        assertTrue(
            vm.state.value.pendingRestoreIds.isEmpty(),
            "pendingRestoreIds cleared on success",
        )

        job.cancel()
    }

    @Test
    fun restoreClearsPendingIdOnFailure() = runTest {
        // Device-test #2: the finally-block must remove the id even when the
        // network call returns Failure, otherwise the row stays stuck in the
        // "operating" state forever.
        val target = sampleVersion(id = "vr", versionNumber = 3, isCurrent = false)
        val repo = FakeVersionRepository(initialVersions = listOf(target), suspendRestore = true)
        val vm = FileVersionsViewModel(
            fileId = FILE_ID,
            fileName = FILE_NAME,
            versionRepository = repo,
            networkObserver = FakeNetworkObserver(initial = true),
            externalEditor = FakeExternalEditor(),
            fileRepository = FakeFileVersionsFileRepository(),
            downloadRepository = com.plcoding.foldio.downloads.presentation.fakes.FakeDownloadRepository(),
            chooserActivityCoordinator = com.plcoding.foldio.auth.domain.ChooserActivityCoordinator(),
        )

        val job = subscribe(vm, this)
        advanceUntilIdle()

        // Issue 2 (NEW contract) — confirm to fire the network call.
        vm.onAction(FileVersionsAction.OnRestoreVersion(target))
        vm.onAction(FileVersionsAction.ConfirmRestore)
        advanceUntilIdle()
        assertTrue(target.id in vm.state.value.pendingRestoreIds)

        repo.releaseRestore(Result.Failure(DataError.Remote.SERVER_ERROR))
        advanceUntilIdle()
        assertTrue(
            vm.state.value.pendingRestoreIds.isEmpty(),
            "pendingRestoreIds cleared on failure too",
        )

        job.cancel()
    }

    @Test
    fun restoreSuccessEmitsSnackbar() = runTest {
        val target = sampleVersion(id = "vr", versionNumber = 3, isCurrent = false)
        val repo = FakeVersionRepository(initialVersions = listOf(target))
        val vm = FileVersionsViewModel(
            fileId = FILE_ID,
            fileName = FILE_NAME,
            versionRepository = repo,
            networkObserver = FakeNetworkObserver(initial = true),
            externalEditor = FakeExternalEditor(),
            fileRepository = FakeFileVersionsFileRepository(),
            downloadRepository = com.plcoding.foldio.downloads.presentation.fakes.FakeDownloadRepository(),
            chooserActivityCoordinator = com.plcoding.foldio.auth.domain.ChooserActivityCoordinator(),
        )

        val job = subscribe(vm, this)
        advanceUntilIdle()
        val events = mutableListOf<FileVersionsEvent>()
        val eventsJob = launch { vm.events.toList(events) }

        // Issue 2 (NEW contract) — OnRestoreVersion closes the sheet + opens the
        // confirm dialog. advanceUntilIdle() so the stateIn-derived vm.state
        // reflects the dialog-open snapshot BEFORE we confirm (the derived flow
        // lags _state until the dispatcher runs).
        vm.onAction(FileVersionsAction.OnRestoreVersion(target))
        advanceUntilIdle()
        assertNull(vm.state.value.selectedVersion, "sheet must close when the dialog opens")
        assertEquals(target, vm.state.value.restoreConfirmVersion, "restore dialog opens")

        // ConfirmRestore fires the network call AND clears the dialog.
        vm.onAction(FileVersionsAction.ConfirmRestore)
        advanceUntilIdle()

        assertEquals(1, repo.restoreCalls.size)
        assertEquals(target.id, repo.restoreCalls.single())
        assertNull(vm.state.value.restoreConfirmVersion, "dialog cleared after confirm")
        assertTrue(events.any { it is FileVersionsEvent.ShowSnackbar })

        eventsJob.cancel()
        job.cancel()
    }

    @Test
    fun restoreFailureEmitsErrorSnackbar() = runTest {
        val target = sampleVersion(id = "vr", versionNumber = 3, isCurrent = false)
        val repo = FakeVersionRepository(initialVersions = listOf(target)).apply {
            nextRestoreResult = Result.Failure(DataError.Remote.SERVER_ERROR)
        }
        val vm = FileVersionsViewModel(
            fileId = FILE_ID,
            fileName = FILE_NAME,
            versionRepository = repo,
            networkObserver = FakeNetworkObserver(initial = true),
            externalEditor = FakeExternalEditor(),
            fileRepository = FakeFileVersionsFileRepository(),
            downloadRepository = com.plcoding.foldio.downloads.presentation.fakes.FakeDownloadRepository(),
            chooserActivityCoordinator = com.plcoding.foldio.auth.domain.ChooserActivityCoordinator(),
        )

        val job = subscribe(vm, this)
        advanceUntilIdle()
        val events = mutableListOf<FileVersionsEvent>()
        val eventsJob = launch { vm.events.toList(events) }

        // Issue 2 (NEW contract) — confirm to fire the failing network call.
        vm.onAction(FileVersionsAction.OnRestoreVersion(target))
        vm.onAction(FileVersionsAction.ConfirmRestore)
        advanceUntilIdle()

        assertTrue(events.any { it is FileVersionsEvent.ShowSnackbar })

        eventsJob.cancel()
        job.cancel()
    }

    // ----- restore confirm dialog (Issue 2) ----------------------------------

    @Test
    fun onRestoreVersionOpensDialogWithoutNetwork() = runTest {
        // AC-VHP-2-001: tapping Restore closes the sheet and opens the confirm
        // dialog WITHOUT calling restoreVersion.
        val target = sampleVersion(id = "vr", versionNumber = 3, isCurrent = false)
        val repo = FakeVersionRepository(initialVersions = listOf(target))
        val vm = FileVersionsViewModel(
            fileId = FILE_ID,
            fileName = FILE_NAME,
            versionRepository = repo,
            networkObserver = FakeNetworkObserver(initial = true),
            externalEditor = FakeExternalEditor(),
            fileRepository = FakeFileVersionsFileRepository(),
            downloadRepository = com.plcoding.foldio.downloads.presentation.fakes.FakeDownloadRepository(),
            chooserActivityCoordinator = com.plcoding.foldio.auth.domain.ChooserActivityCoordinator(),
        )

        val job = subscribe(vm, this)
        advanceUntilIdle()

        // Open the sheet first so we can assert it closes.
        vm.onAction(FileVersionsAction.OnOpenActions(target))
        vm.onAction(FileVersionsAction.OnRestoreVersion(target))
        advanceUntilIdle()

        assertEquals(target, vm.state.value.restoreConfirmVersion, "dialog opens with the target")
        assertNull(vm.state.value.selectedVersion, "sheet closes")
        assertTrue(repo.restoreCalls.isEmpty(), "no restore network call until ConfirmRestore")

        job.cancel()
    }

    @Test
    fun dismissRestoreConfirmClearsWithoutNetwork() = runTest {
        // AC-VHP-2-003: Cancel clears the dialog and does not call restoreVersion.
        val target = sampleVersion(id = "vr", versionNumber = 3, isCurrent = false)
        val repo = FakeVersionRepository(initialVersions = listOf(target))
        val vm = FileVersionsViewModel(
            fileId = FILE_ID,
            fileName = FILE_NAME,
            versionRepository = repo,
            networkObserver = FakeNetworkObserver(initial = true),
            externalEditor = FakeExternalEditor(),
            fileRepository = FakeFileVersionsFileRepository(),
            downloadRepository = com.plcoding.foldio.downloads.presentation.fakes.FakeDownloadRepository(),
            chooserActivityCoordinator = com.plcoding.foldio.auth.domain.ChooserActivityCoordinator(),
        )

        val job = subscribe(vm, this)
        advanceUntilIdle()

        vm.onAction(FileVersionsAction.OnRestoreVersion(target))
        advanceUntilIdle()
        assertNotNull(vm.state.value.restoreConfirmVersion)

        vm.onAction(FileVersionsAction.DismissRestoreConfirm)
        advanceUntilIdle()

        assertNull(vm.state.value.restoreConfirmVersion, "dialog cleared on dismiss")
        assertTrue(repo.restoreCalls.isEmpty(), "dismiss must not call restoreVersion")

        job.cancel()
    }

    @Test
    fun onRestoreVersionWhileOfflineDoesNotOpenDialog() = runTest {
        // AC-VHP-2-008: the offline guard runs before showing the dialog.
        val target = sampleVersion(id = "vr", versionNumber = 3, isCurrent = false)
        val repo = FakeVersionRepository(initialVersions = listOf(target))
        val vm = FileVersionsViewModel(
            fileId = FILE_ID,
            fileName = FILE_NAME,
            versionRepository = repo,
            networkObserver = FakeNetworkObserver(initial = false),
            externalEditor = FakeExternalEditor(),
            fileRepository = FakeFileVersionsFileRepository(),
            downloadRepository = com.plcoding.foldio.downloads.presentation.fakes.FakeDownloadRepository(),
            chooserActivityCoordinator = com.plcoding.foldio.auth.domain.ChooserActivityCoordinator(),
        )

        val job = subscribe(vm, this)
        advanceUntilIdle()

        vm.onAction(FileVersionsAction.OnRestoreVersion(target))
        advanceUntilIdle()

        assertNull(vm.state.value.restoreConfirmVersion, "offline restore must not open the dialog")
        assertTrue(repo.restoreCalls.isEmpty())

        job.cancel()
    }

    // ----- View → read-only view of the SELECTED version ---------------------

    @Test
    fun onViewVersionPastVersionInvokesViewWithThatVersionId() = runTest {
        // "View this version" must open the SELECTED version read-only via
        // externalEditor.view (versioned doc URI), NOT edit() (fileId-only URI →
        // always the current version, which made every version "open the same
        // file").
        val past = sampleVersion(id = "past", versionNumber = 2, isCurrent = false)
        val fakeEditor = FakeExternalEditor()
        val vm = FileVersionsViewModel(
            fileId = FILE_ID,
            fileName = FILE_NAME,
            versionRepository = FakeVersionRepository(initialVersions = listOf(past)),
            networkObserver = FakeNetworkObserver(initial = true),
            externalEditor = fakeEditor,
            fileRepository = FakeFileVersionsFileRepository(),
            downloadRepository = com.plcoding.foldio.downloads.presentation.fakes.FakeDownloadRepository(),
            chooserActivityCoordinator = com.plcoding.foldio.auth.domain.ChooserActivityCoordinator(),
        )

        val job = subscribe(vm, this)
        advanceUntilIdle()

        vm.onAction(FileVersionsAction.OnViewVersion(past))
        advanceUntilIdle()

        assertEquals(1, fakeEditor.viewed.size, "view() invoked exactly once")
        assertEquals(past.id, fakeEditor.viewed.first().versionId)
        assertEquals(0, fakeEditor.edited.size, "edit() must not be invoked")

        job.cancel()
    }

    @Test
    fun onViewVersionCurrentVersionAlsoInvokesViewWithItsVersionId() = runTest {
        // View on the CURRENT version also goes through view() (with its own
        // versionId) — read-only preview is the affordance for every row.
        val current = sampleVersion(id = "cur", versionNumber = 4, isCurrent = true)
        val fakeEditor = FakeExternalEditor()
        val vm = FileVersionsViewModel(
            fileId = FILE_ID,
            fileName = FILE_NAME,
            versionRepository = FakeVersionRepository(initialVersions = listOf(current)),
            networkObserver = FakeNetworkObserver(initial = true),
            externalEditor = fakeEditor,
            fileRepository = FakeFileVersionsFileRepository(),
            downloadRepository = com.plcoding.foldio.downloads.presentation.fakes.FakeDownloadRepository(),
            chooserActivityCoordinator = com.plcoding.foldio.auth.domain.ChooserActivityCoordinator(),
        )

        val job = subscribe(vm, this)
        advanceUntilIdle()

        vm.onAction(FileVersionsAction.OnViewVersion(current))
        advanceUntilIdle()

        assertEquals(1, fakeEditor.viewed.size, "view() invoked for the current version too")
        assertEquals(current.id, fakeEditor.viewed.first().versionId)
        assertEquals(0, fakeEditor.edited.size)

        job.cancel()
    }

    // ----- large-version "download first" guard ------------------------------

    @Test
    fun onViewLargeNotDownloadedVersionShowsDownloadFirstGuardInsteadOfOpening() = runTest {
        // A big, not-yet-downloaded version must NOT be pulled whole into the
        // warm cache during open — show the "download first" dialog (parity with
        // the Files large-edit guard); confirming starts the download only.
        val big = sampleVersion(id = "big", versionNumber = 2, plaintextSize = 200L * 1024 * 1024)
        val fakeEditor = FakeExternalEditor()
        val downloads = com.plcoding.foldio.downloads.presentation.fakes.FakeDownloadRepository()
        val vm = FileVersionsViewModel(
            fileId = FILE_ID,
            fileName = FILE_NAME,
            versionRepository = FakeVersionRepository(initialVersions = listOf(big)),
            networkObserver = FakeNetworkObserver(initial = true),
            externalEditor = fakeEditor,
            fileRepository = FakeFileVersionsFileRepository(),
            downloadRepository = downloads,
            chooserActivityCoordinator = com.plcoding.foldio.auth.domain.ChooserActivityCoordinator(),
        )

        val job = subscribe(vm, this)
        advanceUntilIdle()

        vm.onAction(FileVersionsAction.OnViewVersion(big))
        advanceUntilIdle()

        assertEquals(big.id, vm.state.value.pendingLargeViewVersion?.id, "guard dialog shown")
        assertEquals(0, fakeEditor.viewed.size, "viewer must not launch for a large uncached version")
        assertEquals(0, downloads.queued.size, "no download until the user confirms")

        vm.onAction(FileVersionsAction.OnConfirmLargeViewDownload)
        advanceUntilIdle()

        assertEquals(null, vm.state.value.pendingLargeViewVersion, "dialog cleared after confirm")
        assertEquals(1, downloads.queued.size, "confirm starts the download")
        assertEquals(big.id, downloads.queued.first().second)
        assertEquals(0, fakeEditor.viewed.size, "confirm downloads only — does not auto-open")

        job.cancel()
    }

    @Test
    fun onViewLargeButDownloadedVersionOpensDirectly() = runTest {
        // A large version that's already cached skips the guard and opens.
        val big = sampleVersion(id = "big", versionNumber = 2, plaintextSize = 200L * 1024 * 1024)
        val fakeEditor = FakeExternalEditor()
        val downloads = com.plcoding.foldio.downloads.presentation.fakes.FakeDownloadRepository(
            initial = listOf(
                DownloadStatus(
                    fileId = FILE_ID,
                    versionId = "big",
                    displayName = FILE_NAME,
                    state = DownloadState.COMPLETED,
                ),
            ),
        )
        val vm = FileVersionsViewModel(
            fileId = FILE_ID,
            fileName = FILE_NAME,
            versionRepository = FakeVersionRepository(initialVersions = listOf(big)),
            networkObserver = FakeNetworkObserver(initial = true),
            externalEditor = fakeEditor,
            fileRepository = FakeFileVersionsFileRepository(),
            downloadRepository = downloads,
            chooserActivityCoordinator = com.plcoding.foldio.auth.domain.ChooserActivityCoordinator(),
        )

        val job = subscribe(vm, this)
        advanceUntilIdle()

        vm.onAction(FileVersionsAction.OnViewVersion(big))
        advanceUntilIdle()

        assertEquals(null, vm.state.value.pendingLargeViewVersion, "cached large version skips the guard")
        assertEquals(1, fakeEditor.viewed.size, "cached version opens directly")
        assertEquals(big.id, fakeEditor.viewed.first().versionId)

        job.cancel()
    }

    // ----- delete pre-flight guards ------------------------------------------

    @Test
    fun deleteCurrentVersionShortCircuitsBeforeNetwork() = runTest {
        // AC-005-023: the current version cannot be deleted; the VM must NOT
        // call the repository AND must emit the current-blocked snackbar.
        val current = sampleVersion(id = "cur", isCurrent = true)
        val repo = FakeVersionRepository(initialVersions = listOf(current))
        val vm = FileVersionsViewModel(
            fileId = FILE_ID,
            fileName = FILE_NAME,
            versionRepository = repo,
            networkObserver = FakeNetworkObserver(initial = true),
            externalEditor = FakeExternalEditor(),
            fileRepository = FakeFileVersionsFileRepository(),
            downloadRepository = com.plcoding.foldio.downloads.presentation.fakes.FakeDownloadRepository(),
            chooserActivityCoordinator = com.plcoding.foldio.auth.domain.ChooserActivityCoordinator(),
        )

        val job = subscribe(vm, this)
        advanceUntilIdle()
        val events = mutableListOf<FileVersionsEvent>()
        val eventsJob = launch { vm.events.toList(events) }

        vm.onAction(FileVersionsAction.OnDeleteVersion(current))
        advanceUntilIdle()

        assertTrue(repo.deleteCalls.isEmpty(), "current version delete must not hit network")
        // Issue 7 — the pre-flight block must NOT open the confirm dialog.
        assertNull(vm.state.value.deleteConfirmVersion, "current pre-flight must not open the dialog")
        assertTrue(events.any { it is FileVersionsEvent.ShowSnackbar })

        eventsJob.cancel()
        job.cancel()
    }

    @Test
    fun deletePinnedNonCurrentShortCircuitsBeforeNetwork() = runTest {
        // AC-005-024: pinned non-current versions are also blocked client-side.
        val pinned = sampleVersion(id = "pin", isPinned = true, isCurrent = false)
        val repo = FakeVersionRepository(initialVersions = listOf(pinned))
        val vm = FileVersionsViewModel(
            fileId = FILE_ID,
            fileName = FILE_NAME,
            versionRepository = repo,
            networkObserver = FakeNetworkObserver(initial = true),
            externalEditor = FakeExternalEditor(),
            fileRepository = FakeFileVersionsFileRepository(),
            downloadRepository = com.plcoding.foldio.downloads.presentation.fakes.FakeDownloadRepository(),
            chooserActivityCoordinator = com.plcoding.foldio.auth.domain.ChooserActivityCoordinator(),
        )

        val job = subscribe(vm, this)
        advanceUntilIdle()
        val events = mutableListOf<FileVersionsEvent>()
        val eventsJob = launch { vm.events.toList(events) }

        vm.onAction(FileVersionsAction.OnDeleteVersion(pinned))
        advanceUntilIdle()

        assertTrue(repo.deleteCalls.isEmpty(), "pinned-version delete must not hit network")
        // Issue 7 — the pre-flight block must NOT open the confirm dialog.
        assertNull(vm.state.value.deleteConfirmVersion, "pinned pre-flight must not open the dialog")
        assertTrue(events.any { it is FileVersionsEvent.ShowSnackbar })

        eventsJob.cancel()
        job.cancel()
    }

    @Test
    fun deleteRegistersAndClearsPendingIdOnSuccess() = runTest {
        // Device-test #2: while the delete is in flight, the version id must
        // appear in `pendingDeleteIds`; once the call returns success, the id
        // must be removed. Drives the per-row operating overlay.
        val target = sampleVersion(id = "vd", versionNumber = 2, isCurrent = false, isPinned = false)
        val repo = FakeVersionRepository(initialVersions = listOf(target), suspendDelete = true)
        val vm = FileVersionsViewModel(
            fileId = FILE_ID,
            fileName = FILE_NAME,
            versionRepository = repo,
            networkObserver = FakeNetworkObserver(initial = true),
            externalEditor = FakeExternalEditor(),
            fileRepository = FakeFileVersionsFileRepository(),
            downloadRepository = com.plcoding.foldio.downloads.presentation.fakes.FakeDownloadRepository(),
            chooserActivityCoordinator = com.plcoding.foldio.auth.domain.ChooserActivityCoordinator(),
        )

        val job = subscribe(vm, this)
        advanceUntilIdle()

        // Issue 7 (NEW contract) — OnDeleteVersion opens the dialog; the network
        // fires on ConfirmDelete where the pending-id guard lives.
        vm.onAction(FileVersionsAction.OnDeleteVersion(target))
        vm.onAction(FileVersionsAction.ConfirmDelete)
        advanceUntilIdle()
        assertTrue(target.id in vm.state.value.pendingDeleteIds, "in-flight delete registers id")

        // Debounce: second confirm during in-flight must NOT fire a second call.
        vm.onAction(FileVersionsAction.ConfirmDelete)
        advanceUntilIdle()
        assertEquals(1, repo.deleteCalls.size, "second confirm during in-flight is suppressed")

        repo.releaseDelete(Result.Success(Unit))
        advanceUntilIdle()
        assertTrue(vm.state.value.pendingDeleteIds.isEmpty(), "pendingDeleteIds cleared on success")

        job.cancel()
    }

    @Test
    fun deleteClearsPendingIdOnFailure() = runTest {
        // Device-test #2: finally-block must remove the id even when the call
        // returns Failure, otherwise the row stays stuck operating forever.
        val target = sampleVersion(id = "vd", versionNumber = 2, isCurrent = false, isPinned = false)
        val repo = FakeVersionRepository(initialVersions = listOf(target), suspendDelete = true)
        val vm = FileVersionsViewModel(
            fileId = FILE_ID,
            fileName = FILE_NAME,
            versionRepository = repo,
            networkObserver = FakeNetworkObserver(initial = true),
            externalEditor = FakeExternalEditor(),
            fileRepository = FakeFileVersionsFileRepository(),
            downloadRepository = com.plcoding.foldio.downloads.presentation.fakes.FakeDownloadRepository(),
            chooserActivityCoordinator = com.plcoding.foldio.auth.domain.ChooserActivityCoordinator(),
        )

        val job = subscribe(vm, this)
        advanceUntilIdle()

        // Issue 7 (NEW contract) — confirm to fire the network call.
        vm.onAction(FileVersionsAction.OnDeleteVersion(target))
        vm.onAction(FileVersionsAction.ConfirmDelete)
        advanceUntilIdle()
        assertTrue(target.id in vm.state.value.pendingDeleteIds)

        repo.releaseDelete(Result.Failure(DataError.Remote.SERVER_ERROR))
        advanceUntilIdle()
        assertTrue(vm.state.value.pendingDeleteIds.isEmpty(), "pendingDeleteIds cleared on failure")

        job.cancel()
    }

    @Test
    fun deleteDeletableVersionCallsRepoAndEmitsSuccessSnackbar() = runTest {
        val target = sampleVersion(id = "vd", versionNumber = 2, isCurrent = false, isPinned = false)
        val repo = FakeVersionRepository(initialVersions = listOf(target))
        val vm = FileVersionsViewModel(
            fileId = FILE_ID,
            fileName = FILE_NAME,
            versionRepository = repo,
            networkObserver = FakeNetworkObserver(initial = true),
            externalEditor = FakeExternalEditor(),
            fileRepository = FakeFileVersionsFileRepository(),
            downloadRepository = com.plcoding.foldio.downloads.presentation.fakes.FakeDownloadRepository(),
            chooserActivityCoordinator = com.plcoding.foldio.auth.domain.ChooserActivityCoordinator(),
        )

        val job = subscribe(vm, this)
        advanceUntilIdle()
        val events = mutableListOf<FileVersionsEvent>()
        val eventsJob = launch { vm.events.toList(events) }

        // Issue 7 (NEW contract) — OnDeleteVersion opens the dialog (no network).
        // advanceUntilIdle() so the stateIn-derived vm.state reflects the
        // dialog-open snapshot BEFORE we confirm.
        vm.onAction(FileVersionsAction.OnDeleteVersion(target))
        advanceUntilIdle()
        assertEquals(target, vm.state.value.deleteConfirmVersion, "delete dialog opens")
        assertTrue(repo.deleteCalls.isEmpty(), "no network until ConfirmDelete")

        // ConfirmDelete fires the DELETE call AND clears the dialog.
        vm.onAction(FileVersionsAction.ConfirmDelete)
        advanceUntilIdle()

        assertEquals(1, repo.deleteCalls.size)
        assertEquals(target.id, repo.deleteCalls.single())
        assertNull(vm.state.value.deleteConfirmVersion, "dialog cleared after confirm")
        assertTrue(events.any { it is FileVersionsEvent.ShowSnackbar })

        eventsJob.cancel()
        job.cancel()
    }

    @Test
    fun deleteDefensive409VersionIsPinnedMapsToBlockedSnackbar() = runTest {
        // AC-005-025: even after the local row's state changed the defensive
        // 409 returns VersionIsPinned -> the same blocked-reason copy.
        val target = sampleVersion(id = "vd", isPinned = false, isCurrent = false)
        val repo = FakeVersionRepository(initialVersions = listOf(target)).apply {
            nextDeleteResult = Result.Failure(VersionError.VersionIsPinned)
        }
        val vm = FileVersionsViewModel(
            fileId = FILE_ID,
            fileName = FILE_NAME,
            versionRepository = repo,
            networkObserver = FakeNetworkObserver(initial = true),
            externalEditor = FakeExternalEditor(),
            fileRepository = FakeFileVersionsFileRepository(),
            downloadRepository = com.plcoding.foldio.downloads.presentation.fakes.FakeDownloadRepository(),
            chooserActivityCoordinator = com.plcoding.foldio.auth.domain.ChooserActivityCoordinator(),
        )

        val job = subscribe(vm, this)
        advanceUntilIdle()
        val events = mutableListOf<FileVersionsEvent>()
        val eventsJob = launch { vm.events.toList(events) }

        // Issue 7 (NEW contract) — confirm to fire the network call.
        vm.onAction(FileVersionsAction.OnDeleteVersion(target))
        vm.onAction(FileVersionsAction.ConfirmDelete)
        advanceUntilIdle()

        assertEquals(1, repo.deleteCalls.size)
        assertTrue(events.any { it is FileVersionsEvent.ShowSnackbar })

        eventsJob.cancel()
        job.cancel()
    }

    @Test
    fun onDeleteVersionDeletableOpensDialogWithoutNetwork() = runTest {
        // AC-VHP-7-001: a deletable version's Delete tap opens the confirm dialog
        // and does NOT call deleteVersion.
        val target = sampleVersion(id = "vd", versionNumber = 2, isCurrent = false, isPinned = false)
        val repo = FakeVersionRepository(initialVersions = listOf(target))
        val vm = FileVersionsViewModel(
            fileId = FILE_ID,
            fileName = FILE_NAME,
            versionRepository = repo,
            networkObserver = FakeNetworkObserver(initial = true),
            externalEditor = FakeExternalEditor(),
            fileRepository = FakeFileVersionsFileRepository(),
            downloadRepository = com.plcoding.foldio.downloads.presentation.fakes.FakeDownloadRepository(),
            chooserActivityCoordinator = com.plcoding.foldio.auth.domain.ChooserActivityCoordinator(),
        )

        val job = subscribe(vm, this)
        advanceUntilIdle()

        vm.onAction(FileVersionsAction.OnOpenActions(target))
        vm.onAction(FileVersionsAction.OnDeleteVersion(target))
        advanceUntilIdle()

        assertEquals(target, vm.state.value.deleteConfirmVersion, "dialog opens with the target")
        assertNull(vm.state.value.selectedVersion, "sheet closes")
        assertTrue(repo.deleteCalls.isEmpty(), "no delete network call until ConfirmDelete")

        job.cancel()
    }

    @Test
    fun dismissDeleteConfirmClearsWithoutNetwork() = runTest {
        // AC-VHP-7-003: Cancel clears the dialog and does not call deleteVersion.
        val target = sampleVersion(id = "vd", versionNumber = 2, isCurrent = false, isPinned = false)
        val repo = FakeVersionRepository(initialVersions = listOf(target))
        val vm = FileVersionsViewModel(
            fileId = FILE_ID,
            fileName = FILE_NAME,
            versionRepository = repo,
            networkObserver = FakeNetworkObserver(initial = true),
            externalEditor = FakeExternalEditor(),
            fileRepository = FakeFileVersionsFileRepository(),
            downloadRepository = com.plcoding.foldio.downloads.presentation.fakes.FakeDownloadRepository(),
            chooserActivityCoordinator = com.plcoding.foldio.auth.domain.ChooserActivityCoordinator(),
        )

        val job = subscribe(vm, this)
        advanceUntilIdle()

        vm.onAction(FileVersionsAction.OnDeleteVersion(target))
        advanceUntilIdle()
        assertNotNull(vm.state.value.deleteConfirmVersion)

        vm.onAction(FileVersionsAction.DismissDeleteConfirm)
        advanceUntilIdle()

        assertNull(vm.state.value.deleteConfirmVersion, "dialog cleared on dismiss")
        assertTrue(repo.deleteCalls.isEmpty(), "dismiss must not call deleteVersion")

        job.cancel()
    }

    // ----- bulk cleanup -------------------------------------------------------

    @Test
    fun cleanupDeletableCountExcludesCurrentAndPinned() = runTest {
        // AC-VHP-6-004: cleanupDeletableCount = count of non-current, non-pinned
        // rows. Mix current + pinned + plain → only the plain ones count.
        val rows = listOf(
            sampleVersion(id = "cur", versionNumber = 4, isCurrent = true),
            sampleVersion(id = "pin", versionNumber = 3, isPinned = true),
            sampleVersion(id = "p1", versionNumber = 2),
            sampleVersion(id = "p2", versionNumber = 1),
        )
        val vm = FileVersionsViewModel(
            fileId = FILE_ID,
            fileName = FILE_NAME,
            versionRepository = FakeVersionRepository(initialVersions = rows),
            networkObserver = FakeNetworkObserver(initial = true),
            externalEditor = FakeExternalEditor(),
            fileRepository = FakeFileVersionsFileRepository(),
            downloadRepository = com.plcoding.foldio.downloads.presentation.fakes.FakeDownloadRepository(),
            chooserActivityCoordinator = com.plcoding.foldio.auth.domain.ChooserActivityCoordinator(),
        )

        val job = subscribe(vm, this)
        advanceUntilIdle()

        assertEquals(
            2,
            vm.state.value.cleanupDeletableCount,
            "only non-current, non-pinned rows are counted",
        )

        job.cancel()
    }

    @Test
    fun confirmBulkCleanupSuccessEmitsSnackbarAndCloasesDialog() = runTest {
        val repo = FakeVersionRepository(initialVersions = listOf(sampleVersion())).apply {
            nextCleanupResult = Result.Success(3)
        }
        val vm = FileVersionsViewModel(
            fileId = FILE_ID,
            fileName = FILE_NAME,
            versionRepository = repo,
            networkObserver = FakeNetworkObserver(initial = true),
            externalEditor = FakeExternalEditor(),
            fileRepository = FakeFileVersionsFileRepository(),
            downloadRepository = com.plcoding.foldio.downloads.presentation.fakes.FakeDownloadRepository(),
            chooserActivityCoordinator = com.plcoding.foldio.auth.domain.ChooserActivityCoordinator(),
        )

        val job = subscribe(vm, this)
        advanceUntilIdle()
        val events = mutableListOf<FileVersionsEvent>()
        val eventsJob = launch { vm.events.toList(events) }

        // User taps overflow → dialog opens.
        vm.onAction(FileVersionsAction.OnBulkCleanupClick)
        advanceUntilIdle()
        assertTrue(vm.state.value.showCleanupConfirm, "overflow tap opens cleanup dialog")

        vm.onAction(FileVersionsAction.ConfirmBulkCleanup)
        advanceUntilIdle()

        assertEquals(1, repo.cleanupCallCount)
        assertFalse(vm.state.value.showCleanupConfirm, "dialog closes on success")
        assertFalse(vm.state.value.isCleanupInflight)
        assertTrue(events.any { it is FileVersionsEvent.ShowSnackbar })

        eventsJob.cancel()
        job.cancel()
    }

    @Test
    fun dismissCleanupConfirmDoesNotFireNetworkCall() = runTest {
        // AC-005-026 / OOS-001: cancel on the cleanup dialog must not call the
        // repo.
        val repo = FakeVersionRepository(initialVersions = listOf(sampleVersion()))
        val vm = FileVersionsViewModel(
            fileId = FILE_ID,
            fileName = FILE_NAME,
            versionRepository = repo,
            networkObserver = FakeNetworkObserver(initial = true),
            externalEditor = FakeExternalEditor(),
            fileRepository = FakeFileVersionsFileRepository(),
            downloadRepository = com.plcoding.foldio.downloads.presentation.fakes.FakeDownloadRepository(),
            chooserActivityCoordinator = com.plcoding.foldio.auth.domain.ChooserActivityCoordinator(),
        )

        val job = subscribe(vm, this)
        advanceUntilIdle()

        vm.onAction(FileVersionsAction.OnBulkCleanupClick)
        advanceUntilIdle()
        assertTrue(vm.state.value.showCleanupConfirm)

        vm.onAction(FileVersionsAction.DismissCleanupConfirm)
        advanceUntilIdle()

        assertFalse(vm.state.value.showCleanupConfirm)
        assertEquals(0, repo.cleanupCallCount, "cancel must not call cleanupNonPinnedVersions")

        job.cancel()
    }

    // ----- offline gating (OFF-002) ------------------------------------------

    @Test
    fun offlineBlocksPinRestoreAndDeleteButObservationStillWorks() = runTest {
        val target = sampleVersion(id = "vt", isCurrent = false, isPinned = false)
        val repo = FakeVersionRepository(initialVersions = listOf(target))
        val networkObserver = FakeNetworkObserver(initial = false)
        val vm = FileVersionsViewModel(
            fileId = FILE_ID,
            fileName = FILE_NAME,
            versionRepository = repo,
            networkObserver = networkObserver,
            externalEditor = FakeExternalEditor(),
            fileRepository = FakeFileVersionsFileRepository(),
            downloadRepository = com.plcoding.foldio.downloads.presentation.fakes.FakeDownloadRepository(),
            chooserActivityCoordinator = com.plcoding.foldio.auth.domain.ChooserActivityCoordinator(),
        )

        val job = subscribe(vm, this)
        advanceUntilIdle()
        assertTrue(vm.state.value.isOffline)
        // Observation still ran — rows populated from the Room snapshot.
        assertEquals(1, vm.state.value.rows.size)

        vm.onAction(FileVersionsAction.OnTogglePin(target))
        vm.onAction(FileVersionsAction.OnRestoreVersion(target))
        vm.onAction(FileVersionsAction.OnDeleteVersion(target))
        vm.onAction(FileVersionsAction.OnBulkCleanupClick)
        // The bulk-cleanup confirm dialog opens regardless (user-confirmable
        // gesture) but pressing Confirm while offline must NOT hit the network.
        vm.onAction(FileVersionsAction.ConfirmBulkCleanup)
        advanceUntilIdle()

        assertTrue(repo.setPinnedCalls.isEmpty(), "offline pin tap suppressed")
        assertTrue(repo.restoreCalls.isEmpty(), "offline restore suppressed")
        assertTrue(repo.deleteCalls.isEmpty(), "offline delete suppressed")
        assertEquals(0, repo.cleanupCallCount, "offline cleanup confirm suppressed")

        job.cancel()
    }

    // ----- row tap → actions sheet (Issue 3) -------------------------------

    @Test
    fun onRowClickPastVersionOpensActionsSheet() = runTest {
        // Issue 3 (NEW contract) — a row-body tap opens the per-version actions
        // sheet (sets selectedVersion), the same as the kebab. It no longer
        // launches the external viewer. Migrated from
        // onRowClickPastVersionInvokesExternalEditorView.
        val past = sampleVersion(id = "past", versionNumber = 2, isCurrent = false)
        val fakeEditor = FakeExternalEditor()
        val vm = FileVersionsViewModel(
            fileId = FILE_ID,
            fileName = FILE_NAME,
            versionRepository = FakeVersionRepository(initialVersions = listOf(past)),
            networkObserver = FakeNetworkObserver(initial = true),
            externalEditor = fakeEditor,
            fileRepository = FakeFileVersionsFileRepository(),
            downloadRepository = com.plcoding.foldio.downloads.presentation.fakes.FakeDownloadRepository(),
            chooserActivityCoordinator = com.plcoding.foldio.auth.domain.ChooserActivityCoordinator(),
        )

        val job = subscribe(vm, this)
        advanceUntilIdle()

        vm.onAction(FileVersionsAction.OnRowClick(past))
        advanceUntilIdle()

        assertEquals(past, vm.state.value.selectedVersion, "row tap opens the actions sheet")
        // The viewer/editor must NOT launch from a body tap.
        assertEquals(0, fakeEditor.viewed.size, "view() not invoked from row tap")
        assertEquals(0, fakeEditor.edited.size, "edit() not invoked from row tap")

        job.cancel()
    }

    @Test
    fun onDownloadVersionInvokesExternalEditorDownload() = runTest {
        // #298 — download tap invokes ExternalEditor.download, which now places
        // the file directly into Download/Foldio/ (no SAF picker, background
        // Worker). On LAUNCHED the VM acks with an INFO "queued" snackbar; the
        // completion notification owns the final "Saved to Downloads" message.
        val past = sampleVersion(id = "past", versionNumber = 2, isCurrent = false)
        val fakeEditor = FakeExternalEditor() // default LAUNCHED
        val vm = FileVersionsViewModel(
            fileId = FILE_ID,
            fileName = FILE_NAME,
            versionRepository = FakeVersionRepository(initialVersions = listOf(past)),
            networkObserver = FakeNetworkObserver(initial = true),
            externalEditor = fakeEditor,
            fileRepository = FakeFileVersionsFileRepository(),
            downloadRepository = com.plcoding.foldio.downloads.presentation.fakes.FakeDownloadRepository(),
            chooserActivityCoordinator = com.plcoding.foldio.auth.domain.ChooserActivityCoordinator(),
        )

        val events = mutableListOf<FileVersionsEvent>()
        val job = subscribe(vm, this)
        val eventJob = launch { vm.events.toList(events) }
        advanceUntilIdle()

        vm.onAction(FileVersionsAction.OnDownloadVersion(past))
        advanceUntilIdle()

        assertEquals(1, fakeEditor.downloaded.size, "download() invoked exactly once")
        val call = fakeEditor.downloaded.first()
        assertEquals(FILE_ID, call.fileId)
        assertEquals(past.id, call.versionId)
        // The version-suffixed name (`-v<N>`) keeps multiple historical versions
        // distinct in the user's Downloads folder. FILE_NAME = "Report.pdf";
        // past = v2.
        assertEquals("Report-v2.pdf", call.displayName)

        // #298: LAUNCHED surfaces an INFO "queued" snackbar (completion
        // notification owns the final "Saved to Downloads" confirmation).
        val snackbar = events.filterIsInstance<FileVersionsEvent.ShowSnackbar>().single()
        assertEquals(FoldioSnackbarKind.INFO, snackbar.kind)

        eventJob.cancel()
        job.cancel()
    }

    @Test
    fun versionedDisplayNameAppliesSuffixBeforeExtension() {
        // Pure unit test of the file-level `versionedDisplayName` helper backing
        // device-test 2.4. Independent of the VM lifecycle — covers the
        // filename-shape edge cases the helper's KDoc enumerates.
        assertEquals("Markdown-v1.md", versionedDisplayName("Markdown.md", 1))
        assertEquals("Markdown-v3.md", versionedDisplayName("Markdown.md", 3))
        assertEquals(
            "Makefile-v1",
            versionedDisplayName("Makefile", 1),
            "no extension → suffix at end",
        )
        assertEquals(
            "archive.tar-v1.gz",
            versionedDisplayName("archive.tar.gz", 1),
            "multi-dot → last dot wins (Unix convention)",
        )
        assertEquals(
            ".bashrc-v1",
            versionedDisplayName(".bashrc", 1),
            "leading-dot dotfile → treated as no-extension (preserves dot)",
        )
    }

    @Test
    fun onRowClickCurrentVersionOpensActionsSheet() = runTest {
        // Issue 3 (NEW contract) — tapping the CURRENT row is no longer a no-op;
        // it opens the actions sheet (sets selectedVersion). Migrated from
        // onRowClickCurrentVersionIsNoop.
        val current = sampleVersion(id = "cur", isCurrent = true)
        val fakeEditor = FakeExternalEditor()
        val vm = FileVersionsViewModel(
            fileId = FILE_ID,
            fileName = FILE_NAME,
            versionRepository = FakeVersionRepository(initialVersions = listOf(current)),
            networkObserver = FakeNetworkObserver(initial = true),
            externalEditor = fakeEditor,
            fileRepository = FakeFileVersionsFileRepository(),
            downloadRepository = com.plcoding.foldio.downloads.presentation.fakes.FakeDownloadRepository(),
            chooserActivityCoordinator = com.plcoding.foldio.auth.domain.ChooserActivityCoordinator(),
        )

        val job = subscribe(vm, this)
        advanceUntilIdle()

        vm.onAction(FileVersionsAction.OnRowClick(current))
        advanceUntilIdle()

        assertEquals(current, vm.state.value.selectedVersion, "current row tap opens the sheet")
        assertEquals(0, fakeEditor.viewed.size, "row tap must not invoke ExternalEditor.view")
        assertEquals(0, fakeEditor.edited.size, "row tap must not invoke ExternalEditor.edit")

        job.cancel()
    }

    @Test
    fun onRowClickWhileOfflineStillOpensActionsSheet() = runTest {
        // Issue 3 (NEW contract) — the row tap merely opens the sheet (no
        // network), so being offline does not block it. The offline gating now
        // lives on the individual sheet write actions, not the row tap.
        // Migrated from onRowClickWhileOfflineSurfacesCachedBytesRationale.
        val past = sampleVersion(id = "past", versionNumber = 2, isCurrent = false)
        val fakeEditor = FakeExternalEditor()
        val vm = FileVersionsViewModel(
            fileId = FILE_ID,
            fileName = FILE_NAME,
            versionRepository = FakeVersionRepository(initialVersions = listOf(past)),
            networkObserver = FakeNetworkObserver(initial = false),
            externalEditor = fakeEditor,
            fileRepository = FakeFileVersionsFileRepository(),
            downloadRepository = com.plcoding.foldio.downloads.presentation.fakes.FakeDownloadRepository(),
            chooserActivityCoordinator = com.plcoding.foldio.auth.domain.ChooserActivityCoordinator(),
        )

        val job = subscribe(vm, this)
        advanceUntilIdle()

        vm.onAction(FileVersionsAction.OnRowClick(past))
        advanceUntilIdle()

        assertEquals(past, vm.state.value.selectedVersion, "offline row tap still opens the sheet")
        assertEquals(0, fakeEditor.viewed.size, "row tap must not launch the viewer")
        assertEquals(0, fakeEditor.edited.size, "row tap must not launch the editor")

        job.cancel()
    }

    // ----- error banner dismiss ----------------------------------------------

    @Test
    fun dismissErrorBannerClearsBannerWithoutRefresh() = runTest {
        // Item L (ext-review): the error banner's dismiss tap must clear
        // `errorBanner` without firing a refresh — otherwise a persistent
        // network failure would immediately re-set the banner on retry,
        // leaving the user no way to hide it.
        val target = sampleVersion(id = "v1")
        val repo = FakeVersionRepository(initialVersions = listOf(target)).apply {
            nextRefreshResult = Result.Failure(DataError.Remote.SERVER_ERROR)
        }
        val vm = FileVersionsViewModel(
            fileId = FILE_ID,
            fileName = FILE_NAME,
            versionRepository = repo,
            networkObserver = FakeNetworkObserver(initial = true),
            externalEditor = FakeExternalEditor(),
            fileRepository = FakeFileVersionsFileRepository(),
            downloadRepository = com.plcoding.foldio.downloads.presentation.fakes.FakeDownloadRepository(),
            chooserActivityCoordinator = com.plcoding.foldio.auth.domain.ChooserActivityCoordinator(),
        )

        val job = subscribe(vm, this)
        advanceUntilIdle()

        // Drive a refresh failure so the banner is set (rows are present so
        // the failure projects into errorBanner, not errorFullScreen).
        vm.onAction(FileVersionsAction.Refresh)
        advanceUntilIdle()
        assertNotNull(vm.state.value.errorBanner, "banner set after failed refresh")
        val refreshesBefore = repo.refreshCalls

        vm.onAction(FileVersionsAction.DismissErrorBanner)
        advanceUntilIdle()

        assertNull(vm.state.value.errorBanner, "banner cleared by dismiss")
        assertEquals(
            refreshesBefore,
            repo.refreshCalls,
            "DismissErrorBanner must not call refreshVersions",
        )

        job.cancel()
    }

    @Test
    fun dismissErrorBannerKeepsBannerHiddenOnPersistentFailure() = runTest {
        // Item L scenario verbatim: on a persistent failure, Retry continues
        // to surface the banner, but Dismiss must let the user acknowledge
        // and hide it — and the banner must stay hidden until the user
        // taps Retry again.
        val target = sampleVersion(id = "v1")
        val repo = FakeVersionRepository(initialVersions = listOf(target)).apply {
            nextRefreshResult = Result.Failure(DataError.Remote.SERVER_ERROR)
        }
        val vm = FileVersionsViewModel(
            fileId = FILE_ID,
            fileName = FILE_NAME,
            versionRepository = repo,
            networkObserver = FakeNetworkObserver(initial = true),
            externalEditor = FakeExternalEditor(),
            fileRepository = FakeFileVersionsFileRepository(),
            downloadRepository = com.plcoding.foldio.downloads.presentation.fakes.FakeDownloadRepository(),
            chooserActivityCoordinator = com.plcoding.foldio.auth.domain.ChooserActivityCoordinator(),
        )

        val job = subscribe(vm, this)
        advanceUntilIdle()

        // First failure surfaces the banner.
        vm.onAction(FileVersionsAction.Refresh)
        advanceUntilIdle()
        assertNotNull(vm.state.value.errorBanner)

        // User dismisses; banner clears.
        vm.onAction(FileVersionsAction.DismissErrorBanner)
        advanceUntilIdle()
        assertNull(vm.state.value.errorBanner)

        // No automatic re-emit because nothing fires refresh between the two
        // taps — even if the network is still down. The banner stays null
        // until the user explicitly taps Retry again.
        assertNull(
            vm.state.value.errorBanner,
            "banner stays null after dismiss until explicit Retry",
        )

        job.cancel()
    }

    // ----- snackbar kind classification (Item Q) ------------------------------

    @Test
    fun restoreSuccessSnackbarCarriesSuccessKind() = runTest {
        val target = sampleVersion(id = "vr", versionNumber = 3, isCurrent = false)
        val repo = FakeVersionRepository(initialVersions = listOf(target))
        val vm = FileVersionsViewModel(
            fileId = FILE_ID,
            fileName = FILE_NAME,
            versionRepository = repo,
            networkObserver = FakeNetworkObserver(initial = true),
            externalEditor = FakeExternalEditor(),
            fileRepository = FakeFileVersionsFileRepository(),
            downloadRepository = com.plcoding.foldio.downloads.presentation.fakes.FakeDownloadRepository(),
            chooserActivityCoordinator = com.plcoding.foldio.auth.domain.ChooserActivityCoordinator(),
        )

        val job = subscribe(vm, this)
        advanceUntilIdle()
        val events = mutableListOf<FileVersionsEvent>()
        val eventsJob = launch { vm.events.toList(events) }

        // Issue 2 (NEW contract) — confirm to fire the network call.
        vm.onAction(FileVersionsAction.OnRestoreVersion(target))
        vm.onAction(FileVersionsAction.ConfirmRestore)
        advanceUntilIdle()

        val snackbar = events.filterIsInstance<FileVersionsEvent.ShowSnackbar>().single()
        assertEquals(FoldioSnackbarKind.SUCCESS, snackbar.kind)

        eventsJob.cancel()
        job.cancel()
    }

    @Test
    fun restoreFailureSnackbarCarriesErrorKind() = runTest {
        val target = sampleVersion(id = "vr", versionNumber = 3, isCurrent = false)
        val repo = FakeVersionRepository(initialVersions = listOf(target)).apply {
            nextRestoreResult = Result.Failure(DataError.Remote.SERVER_ERROR)
        }
        val vm = FileVersionsViewModel(
            fileId = FILE_ID,
            fileName = FILE_NAME,
            versionRepository = repo,
            networkObserver = FakeNetworkObserver(initial = true),
            externalEditor = FakeExternalEditor(),
            fileRepository = FakeFileVersionsFileRepository(),
            downloadRepository = com.plcoding.foldio.downloads.presentation.fakes.FakeDownloadRepository(),
            chooserActivityCoordinator = com.plcoding.foldio.auth.domain.ChooserActivityCoordinator(),
        )

        val job = subscribe(vm, this)
        advanceUntilIdle()
        val events = mutableListOf<FileVersionsEvent>()
        val eventsJob = launch { vm.events.toList(events) }

        // Issue 2 (NEW contract) — confirm to fire the failing network call.
        vm.onAction(FileVersionsAction.OnRestoreVersion(target))
        vm.onAction(FileVersionsAction.ConfirmRestore)
        advanceUntilIdle()

        val snackbar = events.filterIsInstance<FileVersionsEvent.ShowSnackbar>().single()
        assertEquals(FoldioSnackbarKind.ERROR, snackbar.kind)

        eventsJob.cancel()
        job.cancel()
    }

    @Test
    fun deletePreFlightBlockSnackbarCarriesInfoKind() = runTest {
        // AC-005-023: deleting current short-circuits with a blocked-reason
        // snackbar. Pre-flight blocks are informational, not destructive
        // failures — Item Q classifies them as INFO.
        val current = sampleVersion(id = "cur", isCurrent = true)
        val repo = FakeVersionRepository(initialVersions = listOf(current))
        val vm = FileVersionsViewModel(
            fileId = FILE_ID,
            fileName = FILE_NAME,
            versionRepository = repo,
            networkObserver = FakeNetworkObserver(initial = true),
            externalEditor = FakeExternalEditor(),
            fileRepository = FakeFileVersionsFileRepository(),
            downloadRepository = com.plcoding.foldio.downloads.presentation.fakes.FakeDownloadRepository(),
            chooserActivityCoordinator = com.plcoding.foldio.auth.domain.ChooserActivityCoordinator(),
        )

        val job = subscribe(vm, this)
        advanceUntilIdle()
        val events = mutableListOf<FileVersionsEvent>()
        val eventsJob = launch { vm.events.toList(events) }

        vm.onAction(FileVersionsAction.OnDeleteVersion(current))
        advanceUntilIdle()

        val snackbar = events.filterIsInstance<FileVersionsEvent.ShowSnackbar>().single()
        assertEquals(FoldioSnackbarKind.INFO, snackbar.kind)

        eventsJob.cancel()
        job.cancel()
    }

    @Test
    fun offlineViewSnackbarCarriesInfoKind() = runTest {
        // Issue 3 (NEW contract) — "View this version" while offline surfaces an
        // informational rationale (editing needs the network on save-back), not
        // a failure — Item Q classifies as INFO. Migrated from
        // offlinePreviewSnackbarCarriesInfoKind (which tested OnRowClick; the
        // offline gate now lives on OnViewVersion).
        val past = sampleVersion(id = "vp", versionNumber = 2, isCurrent = false)
        val fakeEditor = FakeExternalEditor()
        val repo = FakeVersionRepository(initialVersions = listOf(past))
        val vm = FileVersionsViewModel(
            fileId = FILE_ID,
            fileName = FILE_NAME,
            versionRepository = repo,
            networkObserver = FakeNetworkObserver(initial = false),
            externalEditor = fakeEditor,
            fileRepository = FakeFileVersionsFileRepository(),
            downloadRepository = com.plcoding.foldio.downloads.presentation.fakes.FakeDownloadRepository(),
            chooserActivityCoordinator = com.plcoding.foldio.auth.domain.ChooserActivityCoordinator(),
        )

        val job = subscribe(vm, this)
        advanceUntilIdle()
        val events = mutableListOf<FileVersionsEvent>()
        val eventsJob = launch { vm.events.toList(events) }

        vm.onAction(FileVersionsAction.OnViewVersion(past))
        advanceUntilIdle()

        assertEquals(0, fakeEditor.viewed.size, "offline View must not launch the viewer")
        assertEquals(0, fakeEditor.edited.size, "offline View must not launch the editor")
        val snackbar = events.filterIsInstance<FileVersionsEvent.ShowSnackbar>().single()
        assertEquals(FoldioSnackbarKind.INFO, snackbar.kind)

        eventsJob.cancel()
        job.cancel()
    }

    // ----- back nav -----------------------------------------------------------

    @Test
    fun onBackClickEmitsNavigateBack() = runTest {
        val vm = FileVersionsViewModel(
            fileId = FILE_ID,
            fileName = FILE_NAME,
            versionRepository = FakeVersionRepository(),
            networkObserver = FakeNetworkObserver(initial = true),
            externalEditor = FakeExternalEditor(),
            fileRepository = FakeFileVersionsFileRepository(),
            downloadRepository = com.plcoding.foldio.downloads.presentation.fakes.FakeDownloadRepository(),
            chooserActivityCoordinator = com.plcoding.foldio.auth.domain.ChooserActivityCoordinator(),
        )

        val job = subscribe(vm, this)
        advanceUntilIdle()
        val events = mutableListOf<FileVersionsEvent>()
        val eventsJob = launch { vm.events.toList(events) }

        vm.onAction(FileVersionsAction.OnBackClick)
        advanceUntilIdle()

        assertTrue(events.any { it == FileVersionsEvent.NavigateBack })

        eventsJob.cancel()
        job.cancel()
    }

    private companion object {
        const val FILE_ID = "file-1"
        const val FILE_NAME = "Report.pdf"
    }
}

// -------------------------------------------------------------------------
// Fakes
// -------------------------------------------------------------------------

private fun sampleVersion(
    id: String = "v-default",
    versionNumber: Int = 1,
    isCurrent: Boolean = false,
    isPinned: Boolean = false,
    deviceName: String? = "MacBook Pro",
    plaintextSize: Long = 1_024L,
): Version = Version(
    id = id,
    fileId = "file-1",
    versionNumber = versionNumber,
    sizeBytes = plaintextSize,
    plaintextSize = plaintextSize,
    chunkSize = 1_024,
    chunkCount = 1,
    createdAt = Instant.fromEpochSeconds(1_700_000_000L),
    deviceName = deviceName,
    isPinned = isPinned,
    isCurrent = isCurrent,
    wrappedDek = "QUJDRA==",
)

/**
 * Hand-rolled [VersionRepository] fake — MockK / Mockito are not KMP-compatible
 * (`feedback_presentation_patterns`). Tracks call args/counts for every method
 * the VM reaches and lets a test stall `setPinned` via [suspendSetPinned] to
 * exercise the rapid-tap debounce path.
 */
private class FakeVersionRepository(
    initialVersions: List<Version> = emptyList(),
    private val suspendSetPinned: Boolean = false,
    private val suspendRestore: Boolean = false,
    private val suspendDelete: Boolean = false,
    private val suspendRefresh: Boolean = false,
) : VersionRepository {

    data class SetPinnedCall(val versionId: String, val pinned: Boolean)

    private val versionsFlow = MutableStateFlow(initialVersions)
    var observeVersionsCallCount: Int = 0
        private set

    /**
     * Push a new emission onto the observed flow — lets a loading-state test
     * (Issue 1) start with `[]` and emit rows only once `refreshVersions`
     * "completes", modelling the real Room cache-then-network ordering.
     */
    fun emitVersions(versions: List<Version>) {
        versionsFlow.value = versions
    }

    private var refreshGate: kotlinx.coroutines.CompletableDeferred<Result<Unit, DataError>>? = null

    /** Release a suspended [refreshVersions] (started with `suspendRefresh = true`). */
    fun releaseRefresh(result: Result<Unit, DataError>) {
        refreshGate?.complete(result)
        refreshGate = null
    }

    val setPinnedCalls = mutableListOf<SetPinnedCall>()
    val restoreCalls = mutableListOf<String>()
    val deleteCalls = mutableListOf<String>()
    var cleanupCallCount: Int = 0
        private set
    var refreshCalls: Int = 0
        private set

    var nextSetPinnedResult: Result<Unit, DataError> = Result.Success(Unit)
    var nextRestoreResult: Result<Unit, DataError> = Result.Success(Unit)
    var nextDeleteResult: Result<Unit, DataError> = Result.Success(Unit)
    var nextCleanupResult: Result<Int, DataError> = Result.Success(0)
    var nextRefreshResult: Result<Unit, DataError> = Result.Success(Unit)

    private var setPinnedGate: kotlinx.coroutines.CompletableDeferred<Result<Unit, DataError>>? = null
    private var restoreGate: kotlinx.coroutines.CompletableDeferred<Result<Unit, DataError>>? = null
    private var deleteGate: kotlinx.coroutines.CompletableDeferred<Result<Unit, DataError>>? = null

    fun releaseSetPinned(result: Result<Unit, DataError>) {
        setPinnedGate?.complete(result)
        setPinnedGate = null
    }

    fun releaseRestore(result: Result<Unit, DataError>) {
        restoreGate?.complete(result)
        restoreGate = null
    }

    fun releaseDelete(result: Result<Unit, DataError>) {
        deleteGate?.complete(result)
        deleteGate = null
    }

    override fun observeVersions(fileId: String): Flow<List<Version>> {
        observeVersionsCallCount++
        return versionsFlow
    }

    override suspend fun getCachedVersions(fileId: String): List<Version> = versionsFlow.value

    override suspend fun refreshVersions(fileId: String): Result<Unit, DataError> {
        refreshCalls++
        return if (suspendRefresh) {
            val gate = kotlinx.coroutines.CompletableDeferred<Result<Unit, DataError>>()
            refreshGate = gate
            gate.await()
        } else {
            nextRefreshResult
        }
    }

    override suspend fun onItemUpdated(fileId: String) = Unit

    override suspend fun getDownloadUrl(
        fileId: String,
        versionId: String,
    ): Result<DownloadUrlInfo, DataError> = Result.Failure(DataError.Remote.UNKNOWN)

    override suspend fun restoreVersion(
        fileId: String,
        versionId: String,
    ): Result<Unit, DataError> {
        restoreCalls += versionId
        return if (suspendRestore) {
            val gate = kotlinx.coroutines.CompletableDeferred<Result<Unit, DataError>>()
            restoreGate = gate
            gate.await()
        } else {
            nextRestoreResult
        }
    }

    override suspend fun setPinned(
        fileId: String,
        versionId: String,
        pinned: Boolean,
    ): Result<Unit, DataError> {
        setPinnedCalls += SetPinnedCall(versionId, pinned)
        return if (suspendSetPinned) {
            val gate = kotlinx.coroutines.CompletableDeferred<Result<Unit, DataError>>()
            setPinnedGate = gate
            gate.await()
        } else {
            nextSetPinnedResult
        }
    }

    override suspend fun deleteVersion(
        fileId: String,
        versionId: String,
    ): Result<Unit, DataError> {
        deleteCalls += versionId
        return if (suspendDelete) {
            val gate = kotlinx.coroutines.CompletableDeferred<Result<Unit, DataError>>()
            deleteGate = gate
            gate.await()
        } else {
            nextDeleteResult
        }
    }

    override suspend fun cleanupNonPinnedVersions(fileId: String): Result<Int, DataError> {
        cleanupCallCount++
        return nextCleanupResult
    }
}
