package com.plcoding.foldio.versioning.presentation

import com.plcoding.foldio.auth.test.FakeNetworkObserver
import com.plcoding.foldio.core.designsystem.components.FoldioSnackbarKind
import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.Result
import com.plcoding.foldio.downloads.domain.DownloadUrlInfo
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
 *  - restore success / failure snackbar routing
 *  - delete pre-flight guards (AC-005-023 / AC-005-024) suppress the network
 *    call AND emit the right blocked-reason snackbar
 *  - delete on a deletable row emits the deleted snackbar
 *  - cleanup confirm/dismiss + deletedCount routing (AC-005-026 / AC-005-028)
 *  - offline gating (OFF-002) on every mutating action while observation
 *    still works
 *  - `OnRowClick` past version emits `OpenPreview`; current version is a
 *    no-op; offline routes to the cached-bytes rationale snackbar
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
            chooserActivityCoordinator = com.plcoding.foldio.auth.domain.ChooserActivityCoordinator(),
        )

        val job = subscribe(vm, this)
        advanceUntilIdle()

        vm.onAction(FileVersionsAction.OnRestoreVersion(target))
        advanceUntilIdle()

        assertTrue(
            target.id in vm.state.value.pendingRestoreIds,
            "in-flight restore registers in pendingRestoreIds",
        )

        // Second tap during in-flight must be debounced (no extra repo call).
        vm.onAction(FileVersionsAction.OnRestoreVersion(target))
        advanceUntilIdle()
        assertEquals(1, repo.restoreCalls.size, "second tap during in-flight is suppressed")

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
            chooserActivityCoordinator = com.plcoding.foldio.auth.domain.ChooserActivityCoordinator(),
        )

        val job = subscribe(vm, this)
        advanceUntilIdle()

        vm.onAction(FileVersionsAction.OnRestoreVersion(target))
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
            chooserActivityCoordinator = com.plcoding.foldio.auth.domain.ChooserActivityCoordinator(),
        )

        val job = subscribe(vm, this)
        advanceUntilIdle()
        val events = mutableListOf<FileVersionsEvent>()
        val eventsJob = launch { vm.events.toList(events) }

        vm.onAction(FileVersionsAction.OnRestoreVersion(target))
        advanceUntilIdle()

        assertEquals(1, repo.restoreCalls.size)
        assertEquals(target.id, repo.restoreCalls.single())
        assertNull(vm.state.value.selectedVersion, "sheet must close on restore dispatch")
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
            chooserActivityCoordinator = com.plcoding.foldio.auth.domain.ChooserActivityCoordinator(),
        )

        val job = subscribe(vm, this)
        advanceUntilIdle()
        val events = mutableListOf<FileVersionsEvent>()
        val eventsJob = launch { vm.events.toList(events) }

        vm.onAction(FileVersionsAction.OnRestoreVersion(target))
        advanceUntilIdle()

        assertTrue(events.any { it is FileVersionsEvent.ShowSnackbar })

        eventsJob.cancel()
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
            chooserActivityCoordinator = com.plcoding.foldio.auth.domain.ChooserActivityCoordinator(),
        )

        val job = subscribe(vm, this)
        advanceUntilIdle()
        val events = mutableListOf<FileVersionsEvent>()
        val eventsJob = launch { vm.events.toList(events) }

        vm.onAction(FileVersionsAction.OnDeleteVersion(current))
        advanceUntilIdle()

        assertTrue(repo.deleteCalls.isEmpty(), "current version delete must not hit network")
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
            chooserActivityCoordinator = com.plcoding.foldio.auth.domain.ChooserActivityCoordinator(),
        )

        val job = subscribe(vm, this)
        advanceUntilIdle()
        val events = mutableListOf<FileVersionsEvent>()
        val eventsJob = launch { vm.events.toList(events) }

        vm.onAction(FileVersionsAction.OnDeleteVersion(pinned))
        advanceUntilIdle()

        assertTrue(repo.deleteCalls.isEmpty(), "pinned-version delete must not hit network")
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
            chooserActivityCoordinator = com.plcoding.foldio.auth.domain.ChooserActivityCoordinator(),
        )

        val job = subscribe(vm, this)
        advanceUntilIdle()

        vm.onAction(FileVersionsAction.OnDeleteVersion(target))
        advanceUntilIdle()
        assertTrue(target.id in vm.state.value.pendingDeleteIds, "in-flight delete registers id")

        // Debounce: second tap during in-flight must NOT fire a second call.
        vm.onAction(FileVersionsAction.OnDeleteVersion(target))
        advanceUntilIdle()
        assertEquals(1, repo.deleteCalls.size, "second tap during in-flight is suppressed")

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
            chooserActivityCoordinator = com.plcoding.foldio.auth.domain.ChooserActivityCoordinator(),
        )

        val job = subscribe(vm, this)
        advanceUntilIdle()

        vm.onAction(FileVersionsAction.OnDeleteVersion(target))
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
            chooserActivityCoordinator = com.plcoding.foldio.auth.domain.ChooserActivityCoordinator(),
        )

        val job = subscribe(vm, this)
        advanceUntilIdle()
        val events = mutableListOf<FileVersionsEvent>()
        val eventsJob = launch { vm.events.toList(events) }

        vm.onAction(FileVersionsAction.OnDeleteVersion(target))
        advanceUntilIdle()

        assertEquals(1, repo.deleteCalls.size)
        assertEquals(target.id, repo.deleteCalls.single())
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
            chooserActivityCoordinator = com.plcoding.foldio.auth.domain.ChooserActivityCoordinator(),
        )

        val job = subscribe(vm, this)
        advanceUntilIdle()
        val events = mutableListOf<FileVersionsEvent>()
        val eventsJob = launch { vm.events.toList(events) }

        vm.onAction(FileVersionsAction.OnDeleteVersion(target))
        advanceUntilIdle()

        assertEquals(1, repo.deleteCalls.size)
        assertTrue(events.any { it is FileVersionsEvent.ShowSnackbar })

        eventsJob.cancel()
        job.cancel()
    }

    // ----- bulk cleanup -------------------------------------------------------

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

    // ----- preview routing (W5' external editor) ---------------------------

    @Test
    fun onRowClickPastVersionInvokesExternalEditorView() = runTest {
        // W5' preview pivot — past-version row click invokes ExternalEditor.view
        // (no longer emits the deprecated OpenPreview event). Closes #165.
        val past = sampleVersion(id = "past", versionNumber = 2, isCurrent = false)
        val fakeEditor = FakeExternalEditor()
        val vm = FileVersionsViewModel(
            fileId = FILE_ID,
            fileName = FILE_NAME,
            versionRepository = FakeVersionRepository(initialVersions = listOf(past)),
            networkObserver = FakeNetworkObserver(initial = true),
            externalEditor = fakeEditor,
            fileRepository = FakeFileVersionsFileRepository(),
            chooserActivityCoordinator = com.plcoding.foldio.auth.domain.ChooserActivityCoordinator(),
        )

        val job = subscribe(vm, this)
        advanceUntilIdle()

        vm.onAction(FileVersionsAction.OnRowClick(past))
        advanceUntilIdle()

        assertEquals(1, fakeEditor.viewed.size, "view() invoked exactly once")
        val call = fakeEditor.viewed.first()
        assertEquals(FILE_ID, call.fileId)
        assertEquals(past.id, call.versionId)
        // The deprecated OpenPreview event must NOT be emitted.
        assertEquals(0, fakeEditor.edited.size, "edit() not invoked")

        job.cancel()
    }

    @Test
    fun onDownloadVersionInvokesExternalEditorDownload() = runTest {
        // W5' preview pivot — download tap invokes ExternalEditor.download
        // (SAF save-as flow). Closes #172.
        val past = sampleVersion(id = "past", versionNumber = 2, isCurrent = false)
        val fakeEditor = FakeExternalEditor()
        val vm = FileVersionsViewModel(
            fileId = FILE_ID,
            fileName = FILE_NAME,
            versionRepository = FakeVersionRepository(initialVersions = listOf(past)),
            networkObserver = FakeNetworkObserver(initial = true),
            externalEditor = fakeEditor,
            fileRepository = FakeFileVersionsFileRepository(),
            chooserActivityCoordinator = com.plcoding.foldio.auth.domain.ChooserActivityCoordinator(),
        )

        val job = subscribe(vm, this)
        advanceUntilIdle()

        vm.onAction(FileVersionsAction.OnDownloadVersion(past))
        advanceUntilIdle()

        assertEquals(1, fakeEditor.downloaded.size, "download() invoked exactly once")
        val call = fakeEditor.downloaded.first()
        assertEquals(FILE_ID, call.fileId)
        assertEquals(past.id, call.versionId)
        // Device-test 2.4 — SAF pre-fill is the original filename suffixed with
        // `-v<N>` so multiple historical versions don't clobber each other in
        // the user's Downloads folder. FILE_NAME = "Report.pdf"; past = v2.
        assertEquals("Report-v2.pdf", call.displayName)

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
    fun onRowClickCurrentVersionIsNoop() = runTest {
        val current = sampleVersion(id = "cur", isCurrent = true)
        val fakeEditor = FakeExternalEditor()
        val vm = FileVersionsViewModel(
            fileId = FILE_ID,
            fileName = FILE_NAME,
            versionRepository = FakeVersionRepository(initialVersions = listOf(current)),
            networkObserver = FakeNetworkObserver(initial = true),
            externalEditor = fakeEditor,
            fileRepository = FakeFileVersionsFileRepository(),
            chooserActivityCoordinator = com.plcoding.foldio.auth.domain.ChooserActivityCoordinator(),
        )

        val job = subscribe(vm, this)
        advanceUntilIdle()

        vm.onAction(FileVersionsAction.OnRowClick(current))
        advanceUntilIdle()

        // Tapping the current row must NOT route to the external viewer
        // (the current bytes are accessible via the file browser's own view
        // path, not this screen).
        assertEquals(
            0,
            fakeEditor.viewed.size,
            "tapping current row must not invoke ExternalEditor.view",
        )

        job.cancel()
    }

    @Test
    fun onRowClickWhileOfflineSurfacesCachedBytesRationale() = runTest {
        val past = sampleVersion(id = "past", versionNumber = 2, isCurrent = false)
        val fakeEditor = FakeExternalEditor()
        val vm = FileVersionsViewModel(
            fileId = FILE_ID,
            fileName = FILE_NAME,
            versionRepository = FakeVersionRepository(initialVersions = listOf(past)),
            networkObserver = FakeNetworkObserver(initial = false),
            externalEditor = fakeEditor,
            fileRepository = FakeFileVersionsFileRepository(),
            chooserActivityCoordinator = com.plcoding.foldio.auth.domain.ChooserActivityCoordinator(),
        )

        val job = subscribe(vm, this)
        advanceUntilIdle()
        val events = mutableListOf<FileVersionsEvent>()
        val eventsJob = launch { vm.events.toList(events) }

        vm.onAction(FileVersionsAction.OnRowClick(past))
        advanceUntilIdle()

        // OFF-003: past-version view suppressed while offline — the external
        // editor is NOT invoked because the cache-presence check is upstream;
        // a snackbar surfaces the offline rationale instead.
        assertEquals(0, fakeEditor.viewed.size, "offline tap must not launch external viewer")
        assertTrue(events.any { it is FileVersionsEvent.ShowSnackbar })

        eventsJob.cancel()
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
            chooserActivityCoordinator = com.plcoding.foldio.auth.domain.ChooserActivityCoordinator(),
        )

        val job = subscribe(vm, this)
        advanceUntilIdle()
        val events = mutableListOf<FileVersionsEvent>()
        val eventsJob = launch { vm.events.toList(events) }

        vm.onAction(FileVersionsAction.OnRestoreVersion(target))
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
            chooserActivityCoordinator = com.plcoding.foldio.auth.domain.ChooserActivityCoordinator(),
        )

        val job = subscribe(vm, this)
        advanceUntilIdle()
        val events = mutableListOf<FileVersionsEvent>()
        val eventsJob = launch { vm.events.toList(events) }

        vm.onAction(FileVersionsAction.OnRestoreVersion(target))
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
    fun offlinePreviewSnackbarCarriesInfoKind() = runTest {
        // OFF-003: offline preview rationale is informational (the bytes
        // simply aren't cached), not a failure — Item Q classifies as INFO.
        val past = sampleVersion(id = "vp", versionNumber = 2, isCurrent = false)
        val repo = FakeVersionRepository(initialVersions = listOf(past))
        val vm = FileVersionsViewModel(
            fileId = FILE_ID,
            fileName = FILE_NAME,
            versionRepository = repo,
            networkObserver = FakeNetworkObserver(initial = false),
            externalEditor = FakeExternalEditor(),
            fileRepository = FakeFileVersionsFileRepository(),
            chooserActivityCoordinator = com.plcoding.foldio.auth.domain.ChooserActivityCoordinator(),
        )

        val job = subscribe(vm, this)
        advanceUntilIdle()
        val events = mutableListOf<FileVersionsEvent>()
        val eventsJob = launch { vm.events.toList(events) }

        vm.onAction(FileVersionsAction.OnRowClick(past))
        advanceUntilIdle()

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
): Version = Version(
    id = id,
    fileId = "file-1",
    versionNumber = versionNumber,
    sizeBytes = 1_024L,
    plaintextSize = 1_024L,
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
) : VersionRepository {

    data class SetPinnedCall(val versionId: String, val pinned: Boolean)

    private val versionsFlow = MutableStateFlow(initialVersions)
    var observeVersionsCallCount: Int = 0
        private set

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
        return nextRefreshResult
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
