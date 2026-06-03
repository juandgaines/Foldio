package com.plcoding.foldio.conflicts.presentation

import com.plcoding.foldio.conflicts.domain.ConflictRecord
import com.plcoding.foldio.conflicts.domain.ConflictRepository
import com.plcoding.foldio.conflicts.domain.ConflictResolutionError
import com.plcoding.foldio.core.data.network.NetworkObserver
import com.plcoding.foldio.core.domain.DevicePlatform
import com.plcoding.foldio.core.domain.storage.StorageUsage
import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.EmptyResult
import com.plcoding.foldio.core.domain.util.Result
import com.plcoding.foldio.core.presentation.util.UiText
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
import kotlin.time.Instant
import foldio.composeapp.generated.resources.Res
import foldio.composeapp.generated.resources.conflict_d2_discard_snackbar
import foldio.composeapp.generated.resources.conflict_d2_save_as_new_snackbar
import foldio.composeapp.generated.resources.conflict_keep_both_token_invalid_snackbar
import foldio.composeapp.generated.resources.conflict_resolution_generic_error
import foldio.composeapp.generated.resources.conflict_resolution_not_found
import foldio.composeapp.generated.resources.conflict_resolution_offline
import foldio.composeapp.generated.resources.conflict_resolved_keep_both_snackbar
import foldio.composeapp.generated.resources.conflict_resolved_keep_mine_snackbar
import foldio.composeapp.generated.resources.conflict_resolved_keep_theirs_snackbar
import foldio.composeapp.generated.resources.conflict_stale_retry_snackbar
import foldio.composeapp.generated.resources.device_label_android
import foldio.composeapp.generated.resources.device_label_ios
import foldio.composeapp.generated.resources.device_label_unknown
import foldio.composeapp.generated.resources.error_no_internet
import androidx.paging.PagingData
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.jetbrains.compose.resources.StringResource
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Presentation-layer tests for [ConflictResolutionViewModel] (AC-W5p-B-T-001).
 *
 * Covers:
 *  - Initial load: D1 EditEdit record populates both cells, D2 DeletedElsewhere
 *    populates only mineCell with theirsCell = null.
 *  - Resolution happy paths (D1: keepMine / keepTheirs / keepBoth; D2: discardLocal /
 *    saveAsNew) — each calls the right repository method, sets isLoading correctly,
 *    and emits a [ConflictResolutionEvent.DismissWithSuccess] carrying the expected
 *    snackbar string resource.
 *  - Error mapping: every [ConflictResolutionError] variant maps to its declared
 *    string resource via [ConflictResolutionEvent.ShowError]; the dialog stays open
 *    (no DismissWithSuccess emitted).
 *
 * Mirrors FileVersionsViewModelTest's subscribe-then-advanceUntilIdle pattern so
 * the `_state.onStart {}.stateIn(WhileSubscribed)` chain materialises before
 * assertions.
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

    // ----- initial load ------------------------------------------------------

    @Test
    fun initialStateBeforeSubscriberCarriesFileIdAndIsLoadingFalse() = runTest {
        val vm = ConflictResolutionViewModel(
            fileId = FILE_ID,
            conflictRepository = FakeConflictRepository(initial = listOf(editEditRecord(FILE_ID))),
            fileRepository = FakeFileRepo(),
            networkObserver = FakeNetworkObserver(),
        )

        val state = vm.state.value
        assertEquals(FILE_ID, state.fileId)
        assertFalse(state.isLoading, "isLoading only flips during resolution, not initial load")
        assertNull(state.detection)
        assertNull(state.mineCell)
        assertNull(state.theirsCell)
        assertFalse(state.isMissing)
        assertFalse(state.isOffline, "isOffline only flips after the NetworkObserver collector starts")
    }

    @Test
    fun editEditRecordPopulatesBothCellsOnSubscribe() = runTest {
        val record = editEditRecord(
            fileId = FILE_ID,
            mineDeviceName = "Pixel 8",
            theirsDeviceName = "MacBook Pro",
            mineSizeBytes = 1_024L,
            theirsSizeBytes = 2_048L,
        )
        val vm = ConflictResolutionViewModel(
            fileId = FILE_ID,
            conflictRepository = FakeConflictRepository(initial = listOf(record)),
            fileRepository = FakeFileRepo(cachedItem = sampleItem(FILE_ID, name = "Report.pdf")),
            networkObserver = FakeNetworkObserver(),
        )

        val job = subscribe(vm, this)
        advanceUntilIdle()

        val state = vm.state.value
        assertEquals("Report.pdf", state.fileName)
        assertTrue(
            state.detection is ConflictRecord.Detection.EditEdit,
            "D1 record must surface EditEdit detection",
        )
        assertTrue(state.isEditEdit)
        assertFalse(state.isDeletedElsewhere)
        assertNotNull(state.mineCell, "EditEdit must populate mineCell")
        assertNotNull(state.theirsCell, "EditEdit must populate theirsCell")
        assertFalse(state.isMissing)

        job.cancel()
    }

    @Test
    fun deletedElsewhereRecordPopulatesOnlyMineCell() = runTest {
        val record = deletedElsewhereRecord(
            fileId = FILE_ID,
            mineDeviceName = "Pixel 8",
            mineSizeBytes = 4_096L,
        )
        val vm = ConflictResolutionViewModel(
            fileId = FILE_ID,
            conflictRepository = FakeConflictRepository(initial = listOf(record)),
            fileRepository = FakeFileRepo(cachedItem = sampleItem(FILE_ID, name = "notes.txt")),
            networkObserver = FakeNetworkObserver(),
        )

        val job = subscribe(vm, this)
        advanceUntilIdle()

        val state = vm.state.value
        assertTrue(
            state.detection is ConflictRecord.Detection.DeletedElsewhere,
            "D2 record must surface DeletedElsewhere detection",
        )
        assertTrue(state.isDeletedElsewhere)
        assertFalse(state.isEditEdit)
        assertNotNull(state.mineCell, "D2 must still populate mineCell")
        assertNull(state.theirsCell, "D2 has no remote version — theirsCell must be null")

        job.cancel()
    }

    // ----- EXT-014 DevicePlatform → UiText.Resource mapping ------------------

    @Test
    fun deletedElsewhereWithAndroidPlatformResolvesMineDeviceNameToAndroidResource() = runTest {
        // D2 path: minePlatform non-null + mineDeviceName=null per the
        // synthesizeDeletedElsewhere contract — the VM routes the device label
        // through stringResource() so it localises.
        val record = deletedElsewhereRecord(
            fileId = FILE_ID,
            mineDeviceName = null,
            minePlatform = DevicePlatform.ANDROID,
        )
        val vm = ConflictResolutionViewModel(
            fileId = FILE_ID,
            conflictRepository = FakeConflictRepository(initial = listOf(record)),
            fileRepository = FakeFileRepo(cachedItem = sampleItem(FILE_ID, name = "x.txt")),
            networkObserver = FakeNetworkObserver(),
        )

        val job = subscribe(vm, this)
        advanceUntilIdle()

        val mineCell = vm.state.value.mineCell
        assertNotNull(mineCell)
        assertEquals(
            Res.string.device_label_android,
            mineCell.deviceName.resourceId(),
            "ANDROID minePlatform → device_label_android resource",
        )

        job.cancel()
    }

    @Test
    fun deletedElsewhereWithIosPlatformResolvesMineDeviceNameToIosResource() = runTest {
        val record = deletedElsewhereRecord(
            fileId = FILE_ID,
            mineDeviceName = null,
            minePlatform = DevicePlatform.IOS,
        )
        val vm = ConflictResolutionViewModel(
            fileId = FILE_ID,
            conflictRepository = FakeConflictRepository(initial = listOf(record)),
            fileRepository = FakeFileRepo(cachedItem = sampleItem(FILE_ID, name = "x.txt")),
            networkObserver = FakeNetworkObserver(),
        )

        val job = subscribe(vm, this)
        advanceUntilIdle()

        val mineCell = vm.state.value.mineCell
        assertNotNull(mineCell)
        assertEquals(
            Res.string.device_label_ios,
            mineCell.deviceName.resourceId(),
            "IOS minePlatform → device_label_ios resource",
        )

        job.cancel()
    }

    @Test
    fun deletedElsewhereWithUnknownPlatformResolvesMineDeviceNameToUnknownResource() = runTest {
        // Forward-compat path — the mapper's valueOfOrUnknown helper maps any
        // unknown server-side enum value to UNKNOWN, which must still render a
        // sensible device label.
        val record = deletedElsewhereRecord(
            fileId = FILE_ID,
            mineDeviceName = null,
            minePlatform = DevicePlatform.UNKNOWN,
        )
        val vm = ConflictResolutionViewModel(
            fileId = FILE_ID,
            conflictRepository = FakeConflictRepository(initial = listOf(record)),
            fileRepository = FakeFileRepo(cachedItem = sampleItem(FILE_ID, name = "x.txt")),
            networkObserver = FakeNetworkObserver(),
        )

        val job = subscribe(vm, this)
        advanceUntilIdle()

        val mineCell = vm.state.value.mineCell
        assertNotNull(mineCell)
        assertEquals(
            Res.string.device_label_unknown,
            mineCell.deviceName.resourceId(),
            "UNKNOWN minePlatform → device_label_unknown resource",
        )

        job.cancel()
    }

    @Test
    fun editEditWithNullPlatformFallsBackToBackendMineDeviceNameDynamicString() = runTest {
        // D1 path — backend label is the source of truth; minePlatform stays
        // null (only D2 synthesis stamps it). UiText.DynamicString keeps the
        // backend string verbatim (no localization concern; the backend chose
        // the per-device label).
        val record = editEditRecord(
            fileId = FILE_ID,
            mineDeviceName = "Alice's MacBook",
        )
        val vm = ConflictResolutionViewModel(
            fileId = FILE_ID,
            conflictRepository = FakeConflictRepository(initial = listOf(record)),
            fileRepository = FakeFileRepo(cachedItem = sampleItem(FILE_ID, name = "x.txt")),
            networkObserver = FakeNetworkObserver(),
        )

        val job = subscribe(vm, this)
        advanceUntilIdle()

        val mineCell = vm.state.value.mineCell
        assertNotNull(mineCell)
        assertEquals(
            "Alice's MacBook",
            mineCell.deviceName.dynamicValue(),
            "null minePlatform → mineDeviceName routed through UiText.DynamicString",
        )

        job.cancel()
    }

    @Test
    fun editEditWithNullPlatformAndNullDeviceNameFallsBackToEmptyDynamicString() = runTest {
        // Degenerate path — backend omitted the device name AND no platform was
        // synthesised. The VM must not crash; mineDeviceName.orEmpty() yields
        // an empty DynamicString so the cell still renders with a blank label
        // (the version cell still shows timestamp + size).
        val record = editEditRecord(
            fileId = FILE_ID,
            mineDeviceName = null,
        )
        val vm = ConflictResolutionViewModel(
            fileId = FILE_ID,
            conflictRepository = FakeConflictRepository(initial = listOf(record)),
            fileRepository = FakeFileRepo(cachedItem = sampleItem(FILE_ID, name = "x.txt")),
            networkObserver = FakeNetworkObserver(),
        )

        val job = subscribe(vm, this)
        advanceUntilIdle()

        val mineCell = vm.state.value.mineCell
        assertNotNull(mineCell)
        assertEquals("", mineCell.deviceName.dynamicValue())

        job.cancel()
    }

    @Test
    fun missingRecordFlagsIsMissingAndDoesNotPopulateCells() = runTest {
        val vm = ConflictResolutionViewModel(
            fileId = FILE_ID,
            conflictRepository = FakeConflictRepository(initial = emptyList()),
            fileRepository = FakeFileRepo(),
            networkObserver = FakeNetworkObserver(),
        )

        val job = subscribe(vm, this)
        advanceUntilIdle()

        val state = vm.state.value
        assertTrue(state.isMissing, "no matching record -> isMissing=true")
        assertNull(state.detection)
        assertNull(state.mineCell)

        job.cancel()
    }

    // ----- D1 EditEdit happy paths -------------------------------------------

    @Test
    fun onKeepMineSuccessCallsRepoAndEmitsDismissWithKeepMineSnackbar() = runTest {
        val record = editEditRecord(FILE_ID)
        val repo = FakeConflictRepository(initial = listOf(record))
        val vm = newVm(repo)

        val job = subscribe(vm, this)
        advanceUntilIdle()
        val events = collectEvents(vm)

        vm.onAction(ConflictResolutionAction.OnKeepMine)
        advanceUntilIdle()

        assertEquals(1, repo.keepMineCalls.size, "keepMine called exactly once")
        val call = repo.keepMineCalls.single()
        assertEquals(FILE_ID, call.fileId)
        assertEquals(record.mineVersionId, call.mineVersionId)
        assertEquals(
            (record.detection as ConflictRecord.Detection.EditEdit).theirsVersionId,
            call.baseVersionId,
        )

        val dismiss = events.values.filterIsInstance<ConflictResolutionEvent.DismissWithSuccess>().single()
        assertEquals(Res.string.conflict_resolved_keep_mine_snackbar, dismiss.message.resourceId())

        assertFalse(vm.state.value.isLoading, "isLoading cleared after success")
        events.job.cancel(); job.cancel()
    }

    @Test
    fun onKeepTheirsSuccessCallsRepoAndEmitsDismissWithKeepTheirsSnackbar() = runTest {
        val record = editEditRecord(FILE_ID)
        val repo = FakeConflictRepository(initial = listOf(record))
        val vm = newVm(repo)

        val job = subscribe(vm, this)
        advanceUntilIdle()
        val events = collectEvents(vm)

        vm.onAction(ConflictResolutionAction.OnKeepTheirs)
        advanceUntilIdle()

        assertEquals(1, repo.keepTheirsCalls.size)
        val dismiss = events.values.filterIsInstance<ConflictResolutionEvent.DismissWithSuccess>().single()
        assertEquals(Res.string.conflict_resolved_keep_theirs_snackbar, dismiss.message.resourceId())

        events.job.cancel(); job.cancel()
    }

    @Test
    fun onKeepBothSuccessCallsRepoAndEmitsDismissWithKeepBothSnackbar() = runTest {
        val record = editEditRecord(FILE_ID)
        val repo = FakeConflictRepository(initial = listOf(record))
        val vm = newVm(repo)

        val job = subscribe(vm, this)
        advanceUntilIdle()
        val events = collectEvents(vm)

        vm.onAction(ConflictResolutionAction.OnKeepBoth)
        advanceUntilIdle()

        assertEquals(1, repo.keepBothCalls.size)
        val dismiss = events.values.filterIsInstance<ConflictResolutionEvent.DismissWithSuccess>().single()
        assertEquals(Res.string.conflict_resolved_keep_both_snackbar, dismiss.message.resourceId())

        events.job.cancel(); job.cancel()
    }

    // ----- D2 DeletedElsewhere happy paths -----------------------------------

    @Test
    fun onDiscardSuccessCallsRepoAndEmitsDismissWithDiscardSnackbar() = runTest {
        val record = deletedElsewhereRecord(FILE_ID)
        val repo = FakeConflictRepository(initial = listOf(record))
        val vm = newVm(repo)

        val job = subscribe(vm, this)
        advanceUntilIdle()
        val events = collectEvents(vm)

        vm.onAction(ConflictResolutionAction.OnDiscard)
        advanceUntilIdle()

        assertEquals(listOf(FILE_ID), repo.discardCalls)
        val dismiss = events.values.filterIsInstance<ConflictResolutionEvent.DismissWithSuccess>().single()
        assertEquals(Res.string.conflict_d2_discard_snackbar, dismiss.message.resourceId())

        events.job.cancel(); job.cancel()
    }

    @Test
    fun onSaveAsNewSuccessCallsRepoAndEmitsDismissWithSaveAsNewSnackbar() = runTest {
        val record = deletedElsewhereRecord(FILE_ID)
        val repo = FakeConflictRepository(initial = listOf(record))
        val vm = newVm(repo)

        val job = subscribe(vm, this)
        advanceUntilIdle()
        val events = collectEvents(vm)

        vm.onAction(ConflictResolutionAction.OnSaveAsNew)
        advanceUntilIdle()

        assertEquals(listOf(FILE_ID), repo.saveAsNewCalls)
        val dismiss = events.values.filterIsInstance<ConflictResolutionEvent.DismissWithSuccess>().single()
        assertEquals(Res.string.conflict_d2_save_as_new_snackbar, dismiss.message.resourceId())

        events.job.cancel(); job.cancel()
    }

    // ----- error mapping -----------------------------------------------------

    @Test
    fun keepMineFailureKeepBothTokenInvalidMapsToTokenInvalidStringAndKeepsDialogOpen() = runTest {
        val record = editEditRecord(FILE_ID)
        val repo = FakeConflictRepository(initial = listOf(record)).apply {
            nextKeepMineResult = Result.Failure(ConflictResolutionError.KeepBothTokenInvalid)
        }
        val vm = newVm(repo)

        val job = subscribe(vm, this)
        advanceUntilIdle()
        val events = collectEvents(vm)

        vm.onAction(ConflictResolutionAction.OnKeepMine)
        advanceUntilIdle()

        val showError = events.values.filterIsInstance<ConflictResolutionEvent.ShowError>().single()
        assertEquals(
            Res.string.conflict_keep_both_token_invalid_snackbar,
            showError.message.resourceId(),
        )
        // AC-W5p-B-043 — dialog stays open on failure.
        assertTrue(
            events.values.none { it is ConflictResolutionEvent.DismissWithSuccess },
            "failure must NOT emit DismissWithSuccess",
        )
        assertFalse(vm.state.value.isLoading, "isLoading cleared even on failure")

        events.job.cancel(); job.cancel()
    }

    @Test
    fun keepTheirsFailureFileNotFoundMapsToNotFoundString() = runTest {
        val record = editEditRecord(FILE_ID)
        val repo = FakeConflictRepository(initial = listOf(record)).apply {
            nextKeepTheirsResult = Result.Failure(ConflictResolutionError.FileNotFound)
        }
        val vm = newVm(repo)

        val job = subscribe(vm, this)
        advanceUntilIdle()
        val events = collectEvents(vm)

        vm.onAction(ConflictResolutionAction.OnKeepTheirs)
        advanceUntilIdle()

        val showError = events.values.filterIsInstance<ConflictResolutionEvent.ShowError>().single()
        assertEquals(Res.string.conflict_resolution_not_found, showError.message.resourceId())

        events.job.cancel(); job.cancel()
    }

    @Test
    fun keepBothFailureVersionMismatchMapsToStaleRetryString() = runTest {
        val record = editEditRecord(FILE_ID)
        val repo = FakeConflictRepository(initial = listOf(record)).apply {
            nextKeepBothResult = Result.Failure(ConflictResolutionError.VersionMismatch)
        }
        val vm = newVm(repo)

        val job = subscribe(vm, this)
        advanceUntilIdle()
        val events = collectEvents(vm)

        vm.onAction(ConflictResolutionAction.OnKeepBoth)
        advanceUntilIdle()

        val showError = events.values.filterIsInstance<ConflictResolutionEvent.ShowError>().single()
        assertEquals(Res.string.conflict_stale_retry_snackbar, showError.message.resourceId())

        events.job.cancel(); job.cancel()
    }

    @Test
    fun discardFailureNetworkMapsToOfflineString() = runTest {
        val record = deletedElsewhereRecord(FILE_ID)
        val repo = FakeConflictRepository(initial = listOf(record)).apply {
            nextDiscardResult = Result.Failure(ConflictResolutionError.Network)
        }
        val vm = newVm(repo)

        val job = subscribe(vm, this)
        advanceUntilIdle()
        val events = collectEvents(vm)

        vm.onAction(ConflictResolutionAction.OnDiscard)
        advanceUntilIdle()

        val showError = events.values.filterIsInstance<ConflictResolutionEvent.ShowError>().single()
        assertEquals(Res.string.conflict_resolution_offline, showError.message.resourceId())

        events.job.cancel(); job.cancel()
    }

    @Test
    fun saveAsNewFailureUnknownMapsToGenericErrorString() = runTest {
        val record = deletedElsewhereRecord(FILE_ID)
        val repo = FakeConflictRepository(initial = listOf(record)).apply {
            nextSaveAsNewResult = Result.Failure(ConflictResolutionError.Unknown("boom"))
        }
        val vm = newVm(repo)

        val job = subscribe(vm, this)
        advanceUntilIdle()
        val events = collectEvents(vm)

        vm.onAction(ConflictResolutionAction.OnSaveAsNew)
        advanceUntilIdle()

        val showError = events.values.filterIsInstance<ConflictResolutionEvent.ShowError>().single()
        assertEquals(Res.string.conflict_resolution_generic_error, showError.message.resourceId())

        events.job.cancel(); job.cancel()
    }

    // ----- EXT-001 offline guard ---------------------------------------------

    @Test
    fun offlineStatePropagatesFromNetworkObserverToState() = runTest {
        val net = FakeNetworkObserver(initiallyConnected = true)
        val vm = newVm(FakeConflictRepository(initial = listOf(editEditRecord(FILE_ID))), networkObserver = net)

        val job = subscribe(vm, this)
        advanceUntilIdle()
        assertFalse(vm.state.value.isOffline, "starts online")

        net.setConnected(false)
        advanceUntilIdle()
        assertTrue(vm.state.value.isOffline, "isOffline mirrors NetworkObserver=false")

        net.setConnected(true)
        advanceUntilIdle()
        assertFalse(vm.state.value.isOffline, "isOffline clears when NetworkObserver=true")

        job.cancel()
    }

    @Test
    fun whenOfflineKeepMineSkipsRepoAndEmitsNoInternetError() = runTest {
        val record = editEditRecord(FILE_ID)
        val repo = FakeConflictRepository(initial = listOf(record))
        val net = FakeNetworkObserver(initiallyConnected = false)
        val vm = newVm(repo, networkObserver = net)

        val job = subscribe(vm, this)
        advanceUntilIdle()
        val events = collectEvents(vm)

        vm.onAction(ConflictResolutionAction.OnKeepMine)
        advanceUntilIdle()

        assertTrue(repo.keepMineCalls.isEmpty(), "offline must short-circuit before reaching repo")
        val showError = events.values.filterIsInstance<ConflictResolutionEvent.ShowError>().single()
        assertEquals(Res.string.error_no_internet, showError.message.resourceId())
        assertTrue(
            events.values.none { it is ConflictResolutionEvent.DismissWithSuccess },
            "offline guard must NOT emit DismissWithSuccess",
        )
        assertFalse(vm.state.value.isLoading, "offline guard returns before flipping isLoading=true")

        events.job.cancel(); job.cancel()
    }

    @Test
    fun whenOfflineKeepTheirsSkipsRepoAndEmitsNoInternetError() = runTest {
        val record = editEditRecord(FILE_ID)
        val repo = FakeConflictRepository(initial = listOf(record))
        val vm = newVm(repo, networkObserver = FakeNetworkObserver(initiallyConnected = false))

        val job = subscribe(vm, this)
        advanceUntilIdle()
        val events = collectEvents(vm)

        vm.onAction(ConflictResolutionAction.OnKeepTheirs)
        advanceUntilIdle()

        assertTrue(repo.keepTheirsCalls.isEmpty())
        val showError = events.values.filterIsInstance<ConflictResolutionEvent.ShowError>().single()
        assertEquals(Res.string.error_no_internet, showError.message.resourceId())

        events.job.cancel(); job.cancel()
    }

    @Test
    fun whenOfflineKeepBothSkipsRepoAndEmitsNoInternetError() = runTest {
        val record = editEditRecord(FILE_ID)
        val repo = FakeConflictRepository(initial = listOf(record))
        val vm = newVm(repo, networkObserver = FakeNetworkObserver(initiallyConnected = false))

        val job = subscribe(vm, this)
        advanceUntilIdle()
        val events = collectEvents(vm)

        vm.onAction(ConflictResolutionAction.OnKeepBoth)
        advanceUntilIdle()

        assertTrue(repo.keepBothCalls.isEmpty())
        val showError = events.values.filterIsInstance<ConflictResolutionEvent.ShowError>().single()
        assertEquals(Res.string.error_no_internet, showError.message.resourceId())

        events.job.cancel(); job.cancel()
    }

    @Test
    fun whenOfflineDiscardLocalSkipsRepoAndEmitsNoInternetError() = runTest {
        // discardLocal is purely client-side but the guard is uniform — see
        // ConflictResolutionState.isOffline KDoc + EXT-001 reviewer note.
        val record = deletedElsewhereRecord(FILE_ID)
        val repo = FakeConflictRepository(initial = listOf(record))
        val vm = newVm(repo, networkObserver = FakeNetworkObserver(initiallyConnected = false))

        val job = subscribe(vm, this)
        advanceUntilIdle()
        val events = collectEvents(vm)

        vm.onAction(ConflictResolutionAction.OnDiscard)
        advanceUntilIdle()

        assertTrue(repo.discardCalls.isEmpty(), "uniform offline guard also blocks client-side discardLocal")
        val showError = events.values.filterIsInstance<ConflictResolutionEvent.ShowError>().single()
        assertEquals(Res.string.error_no_internet, showError.message.resourceId())

        events.job.cancel(); job.cancel()
    }

    @Test
    fun whenOfflineSaveAsNewSkipsRepoAndEmitsNoInternetError() = runTest {
        val record = deletedElsewhereRecord(FILE_ID)
        val repo = FakeConflictRepository(initial = listOf(record))
        val vm = newVm(repo, networkObserver = FakeNetworkObserver(initiallyConnected = false))

        val job = subscribe(vm, this)
        advanceUntilIdle()
        val events = collectEvents(vm)

        vm.onAction(ConflictResolutionAction.OnSaveAsNew)
        advanceUntilIdle()

        assertTrue(repo.saveAsNewCalls.isEmpty())
        val showError = events.values.filterIsInstance<ConflictResolutionEvent.ShowError>().single()
        assertEquals(Res.string.error_no_internet, showError.message.resourceId())

        events.job.cancel(); job.cancel()
    }

    @Test
    fun whenOnlineKeepMineProceedsAsUsual() = runTest {
        // Regression guard — explicit re-assert that the existing online happy
        // path is unchanged once the guard is wired in.
        val record = editEditRecord(FILE_ID)
        val repo = FakeConflictRepository(initial = listOf(record))
        val vm = newVm(repo, networkObserver = FakeNetworkObserver(initiallyConnected = true))

        val job = subscribe(vm, this)
        advanceUntilIdle()
        val events = collectEvents(vm)

        vm.onAction(ConflictResolutionAction.OnKeepMine)
        advanceUntilIdle()

        assertEquals(1, repo.keepMineCalls.size, "online path must reach repo")
        assertTrue(
            events.values.any { it is ConflictResolutionEvent.DismissWithSuccess },
            "online success must emit DismissWithSuccess",
        )

        events.job.cancel(); job.cancel()
    }

    // ----- dismiss -----------------------------------------------------------

    @Test
    fun onDismissEmitsDismissEvent() = runTest {
        val record = editEditRecord(FILE_ID)
        val vm = newVm(FakeConflictRepository(initial = listOf(record)))

        val job = subscribe(vm, this)
        advanceUntilIdle()
        val events = collectEvents(vm)

        vm.onAction(ConflictResolutionAction.OnDismiss)
        advanceUntilIdle()

        assertTrue(events.values.any { it is ConflictResolutionEvent.Dismiss })

        events.job.cancel(); job.cancel()
    }

    // -------------------------------------------------------------------------
    // helpers
    // -------------------------------------------------------------------------

    private data class EventStream(val values: MutableList<ConflictResolutionEvent>, val job: Job)

    private fun CoroutineScope.collectEvents(vm: ConflictResolutionViewModel): EventStream {
        val list = mutableListOf<ConflictResolutionEvent>()
        val job = launch { vm.events.toList(list) }
        return EventStream(list, job)
    }

    private fun newVm(
        repo: ConflictRepository,
        cachedItem: Item? = sampleItem(FILE_ID, name = "Report.pdf"),
        networkObserver: NetworkObserver = FakeNetworkObserver(),
    ): ConflictResolutionViewModel = ConflictResolutionViewModel(
        fileId = FILE_ID,
        conflictRepository = repo,
        fileRepository = FakeFileRepo(cachedItem = cachedItem),
        networkObserver = networkObserver,
    )

    private fun UiText.resourceId(): StringResource =
        (this as UiText.Resource).id

    private fun UiText.dynamicValue(): String =
        (this as UiText.DynamicString).value

    private companion object {
        const val FILE_ID = "file-1"
    }
}

// -------------------------------------------------------------------------
// Fixtures
// -------------------------------------------------------------------------

private fun editEditRecord(
    fileId: String,
    mineVersionId: String = "mine-$fileId",
    theirsVersionId: String = "theirs-$fileId",
    mineDeviceName: String? = "Pixel 8",
    theirsDeviceName: String? = "MacBook Pro",
    mineSizeBytes: Long? = 1_024L,
    theirsSizeBytes: Long? = 2_048L,
): ConflictRecord = ConflictRecord(
    fileId = fileId,
    mineVersionId = mineVersionId,
    detection = ConflictRecord.Detection.EditEdit(theirsVersionId = theirsVersionId),
    kind = null,
    status = ConflictRecord.STATUS_DETECTED,
    detectedAt = "1970-01-01T00:00:00Z",
    mineDeviceName = mineDeviceName,
    theirsDeviceName = theirsDeviceName,
    mineSizeBytes = mineSizeBytes,
    theirsSizeBytes = theirsSizeBytes,
)

private fun deletedElsewhereRecord(
    fileId: String,
    mineVersionId: String = "mine-$fileId",
    mineDeviceName: String? = "Pixel 8",
    mineSizeBytes: Long? = 4_096L,
    minePlatform: DevicePlatform? = null,
): ConflictRecord = ConflictRecord(
    fileId = fileId,
    mineVersionId = mineVersionId,
    detection = ConflictRecord.Detection.DeletedElsewhere,
    kind = null,
    status = ConflictRecord.STATUS_DETECTED,
    detectedAt = "1970-01-01T00:00:00Z",
    mineDeviceName = mineDeviceName,
    theirsDeviceName = null,
    mineSizeBytes = mineSizeBytes,
    theirsSizeBytes = null,
    minePlatform = minePlatform,
)

private fun sampleItem(id: String, name: String): Item = Item(
    id = id,
    name = name,
    type = FileType.REGULAR,
    parentId = null,
    mimeType = "application/pdf",
    sizeBytes = 1_024L,
    currentVersionId = "v1",
    createdAt = Instant.fromEpochSeconds(1_700_000_000L),
    updatedAt = Instant.fromEpochSeconds(1_700_000_000L),
)

/**
 * Hand-rolled [ConflictRepository] fake — MockK / Mockito are not KMP-compatible
 * per `feedback_presentation_patterns`. Records every call site the VM reaches
 * and lets a test stub each result via the `nextXxxResult` fields. Defaults to
 * Success(Unit) per call.
 */
private class FakeConflictRepository(
    initial: List<ConflictRecord> = emptyList(),
) : ConflictRepository {

    data class KeepMineCall(val fileId: String, val baseVersionId: String, val mineVersionId: String)
    data class KeepTheirsCall(val fileId: String, val baseVersionId: String)
    data class KeepBothCall(val fileId: String, val baseVersionId: String, val mineVersionId: String)

    private val _conflicts = MutableStateFlow(initial)

    val keepMineCalls = mutableListOf<KeepMineCall>()
    val keepTheirsCalls = mutableListOf<KeepTheirsCall>()
    val keepBothCalls = mutableListOf<KeepBothCall>()
    val discardCalls = mutableListOf<String>()
    val saveAsNewCalls = mutableListOf<String>()

    var nextKeepMineResult: Result<Unit, ConflictResolutionError> = Result.Success(Unit)
    var nextKeepTheirsResult: Result<Unit, ConflictResolutionError> = Result.Success(Unit)
    var nextKeepBothResult: Result<Unit, ConflictResolutionError> = Result.Success(Unit)
    var nextDiscardResult: Result<Unit, ConflictResolutionError> = Result.Success(Unit)
    var nextSaveAsNewResult: Result<Unit, ConflictResolutionError> = Result.Success(Unit)

    override fun observeConflicts(): Flow<List<ConflictRecord>> = _conflicts

    override suspend fun upsertConflict(conflict: ConflictRecord) = Unit
    override suspend fun deleteConflict(fileId: String) = Unit

    override suspend fun keepMine(
        fileId: String,
        baseVersionId: String,
        mineVersionId: String,
    ): Result<Unit, ConflictResolutionError> {
        keepMineCalls += KeepMineCall(fileId, baseVersionId, mineVersionId)
        return nextKeepMineResult
    }

    override suspend fun keepTheirs(
        fileId: String,
        baseVersionId: String,
    ): Result<Unit, ConflictResolutionError> {
        keepTheirsCalls += KeepTheirsCall(fileId, baseVersionId)
        return nextKeepTheirsResult
    }

    override suspend fun keepBoth(
        fileId: String,
        baseVersionId: String,
        mineVersionId: String,
    ): Result<Unit, ConflictResolutionError> {
        keepBothCalls += KeepBothCall(fileId, baseVersionId, mineVersionId)
        return nextKeepBothResult
    }

    override suspend fun discardLocal(fileId: String): Result<Unit, ConflictResolutionError> {
        discardCalls += fileId
        return nextDiscardResult
    }

    override suspend fun saveAsNew(fileId: String): Result<Unit, ConflictResolutionError> {
        saveAsNewCalls += fileId
        return nextSaveAsNewResult
    }

    override suspend fun synthesizeDeletedElsewhere(fileId: String) =
        Result.Success(com.plcoding.foldio.conflicts.domain.ConflictStatus.NO_CONFLICT)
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

/**
 * Minimal [FileRepository] fake — the VM only calls `getCachedItem(fileId)` to
 * resolve the display name. Every other method returns a benign empty result.
 */
private class FakeFileRepo(
    private val cachedItem: Item? = null,
) : FileRepository {
    override fun pagedItems(
        parentId: String?,
        sortBy: SortBy,
        sortOrder: SortOrder,
        kindFilter: FileKind?,
        filesOnly: Boolean,
    ) = flowOf(PagingData.empty<Item>())

    override fun searchPaged(query: String, parentId: String?) = flowOf(PagingData.empty<Item>())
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

    override suspend fun getCachedItem(id: String): Item? = cachedItem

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
    ): Result<BatchOperationHandle, DataError> =
        Result.Success(BatchOperationHandle("op", 0))

    override suspend fun pollBatchDeleteStatus(operationId: String): Result<BatchOperationStatus, DataError> =
        Result.Failure(DataError.Remote.UNKNOWN)

    override suspend fun pollBatchMoveStatus(operationId: String): Result<BatchOperationStatus, DataError> =
        Result.Failure(DataError.Remote.UNKNOWN)

    override suspend fun copyFile(
        sourceFileId: String,
        sourceVersionId: String?,
        parentId: String?,
        name: String?,
    ): Result<CopyOutcome, DataError> = Result.Failure(DataError.Remote.UNKNOWN)

    override suspend fun pollCopyAsyncStatus(operationId: String): Result<FolderCopyStatus, DataError> =
        Result.Failure(DataError.Remote.UNKNOWN)

    override suspend fun countChildren(parentId: String): Int = 0
    override suspend fun invalidateItem(itemId: String) = Unit
    override suspend fun refreshItem(itemId: String): Result<Item, DataError> =
        Result.Failure(DataError.Remote.NOT_FOUND)

    override suspend fun invalidateAll() = Unit
}

/**
 * Hand-rolled [NetworkObserver] fake (EXT-001) — exposes a mutable
 * `isConnected` [StateFlow][kotlinx.coroutines.flow.StateFlow] so tests can
 * flip the connectivity state mid-flow and assert the VM's [ConflictResolutionState.isOffline]
 * mirror plus the launchResolution guard behaviour. Mirrors the shape of
 * `FakeNetworkObserver` in `FileVersionsViewModelTest` / `FileBrowserViewModelTest`.
 */
private class FakeNetworkObserver(
    initiallyConnected: Boolean = true,
) : NetworkObserver {
    private val _connected = MutableStateFlow(initiallyConnected)
    override val isConnected = _connected
    fun setConnected(value: Boolean) { _connected.value = value }
}
