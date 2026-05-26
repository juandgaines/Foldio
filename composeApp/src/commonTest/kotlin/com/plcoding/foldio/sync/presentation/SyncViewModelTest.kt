package com.plcoding.foldio.sync.presentation

import app.cash.turbine.test
import com.plcoding.foldio.core.domain.crypto.MasterKey
import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.EmptyResult
import com.plcoding.foldio.core.domain.util.Result
import com.plcoding.foldio.filemanagement.domain.BatchOperationHandle
import com.plcoding.foldio.filemanagement.domain.BatchOperationStatus
import com.plcoding.foldio.filemanagement.domain.FileKind
import com.plcoding.foldio.filemanagement.domain.FileRepository
import com.plcoding.foldio.filemanagement.domain.FileType
import com.plcoding.foldio.filemanagement.domain.Item
import com.plcoding.foldio.filemanagement.domain.PaginatedItems
import com.plcoding.foldio.filemanagement.domain.SortBy
import com.plcoding.foldio.filemanagement.domain.SortOrder
import com.plcoding.foldio.filemanagement.domain.StorageUsage
import com.plcoding.foldio.sync.domain.SyncEvent
import com.plcoding.foldio.sync.domain.SyncPreferences
import com.plcoding.foldio.sync.domain.SyncRepository
import com.plcoding.foldio.sync.domain.SyncStatus
import com.plcoding.foldio.upload.domain.BackgroundUploadScheduler
import com.plcoding.foldio.upload.domain.UploadActivity
import com.plcoding.foldio.upload.domain.UploadProgressObserver
import com.plcoding.foldio.upload.domain.UploadProgressSource
import com.plcoding.foldio.upload.domain.UploadRunningProgress
import com.plcoding.foldio.upload.domain.UploadTerminalEvent
import com.plcoding.foldio.upload.domain.BatchUploadEntry
import com.plcoding.foldio.upload.domain.SourceFile
import com.plcoding.foldio.upload.domain.UploadError
import com.plcoding.foldio.upload.domain.UploadProgress
import com.plcoding.foldio.upload.domain.UploadRepository
import androidx.paging.PagingData
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Unit tests for [SyncViewModel] (W5a-1) covering the "unit-testable" ACs from
 * `docs/acceptance-criteria/AC-W5a-1-sync-shell.md`:
 *  - AC-006-100..104, AC-W5a-1-005 : SyncStatus → SyncState header/banner mapping
 *  - AC-006-105                    : Retry forwards to SyncRepository.retry()
 *  - AC-006-103                    : Wi-Fi-only-on-cellular PAUSED presentation
 *  - AC-W5a-1-009                  : scope-chip selection updates state
 *  - AC-W5a-1-011/012              : hasSyncedAtLeastOnce empty-state latch
 *  - REL-W5a-001/002, OFF-W5a-001/002, ERR-W5a-001/002/004
 *
 * The VM exposes raw [SyncState] (status + wifiOnly + selectedChip +
 * hasSyncedAtLeastOnce). The header pin/label, banner choice, and empty-state
 * copy are pure functions of those fields in `SyncScreen.kt`, so asserting the
 * state fields is equivalent to asserting the rendering. Each test names the
 * concrete rendering it stands for.
 *
 * `UnconfinedTestDispatcher` + `Dispatchers.setMain` (per kmp-testing). The VM
 * bootstraps its status/wifiOnly collectors via the `state` flow's `.onStart {}`
 * operator under `SharingStarted.WhileSubscribed`, so observation only runs
 * while `state` has a collector. Tests therefore drive the VM inside a
 * `vm.state.test { … }` Turbine block — collecting fires `.onStart {}`, and
 * status/pref emissions then land synchronously under the unconfined dispatcher.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SyncViewModelTest {

    private val testDispatcher = UnconfinedTestDispatcher()

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun viewModel(
        repository: FakeSyncRepository = FakeSyncRepository(),
        preferences: FakeSyncPreferences = FakeSyncPreferences(),
        observer: UploadProgressObserver = UploadProgressObserver(FakeUploadProgressSource()),
        aggregator: SyncActivityAggregator = SyncActivityAggregator(),
        scheduler: FakeBackgroundUploadScheduler = FakeBackgroundUploadScheduler(),
        uploadRepository: FakeUploadRepository = FakeUploadRepository(),
        fileRepository: FakeFileRepository = FakeFileRepository(),
    ) = SyncViewModel(
        repository,
        preferences,
        observer,
        aggregator,
        scheduler,
        uploadRepository,
        fileRepository,
    )

    // region AC-006-100..104 / AC-W5a-1-005 — status → state mapping

    @Test
    fun `initial state seeds status from repository value before collection`() = runTest {
        // ERR-W5a-004: VM seeds _state from the hot StateFlow's current value so
        // the header is correct immediately on (re)creation. stateIn exposes that
        // seed as `initialValue`, readable before any collector subscribes.
        val repository = FakeSyncRepository(initialStatus = SyncStatus.SYNCED)
        val vm = viewModel(repository = repository)

        // No collector yet — value comes from the stateIn seed, not the .onStart collector.
        assertEquals(SyncStatus.SYNCED, vm.state.value.status)
    }

    @Test
    fun `CONNECTING maps to connecting header`() = runTest {
        // AC-006-100 — Connecting indicator (RECONNECTING pin + connecting label).
        val repository = FakeSyncRepository(initialStatus = SyncStatus.CONNECTING)
        val vm = viewModel(repository = repository)

        vm.state.test {
            assertEquals(SyncStatus.CONNECTING, awaitItem().status)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `SYNCED maps to synced header`() = runTest {
        // AC-006-101 — Synced/Online indicator without user action.
        val repository = FakeSyncRepository()
        val vm = viewModel(repository = repository)

        vm.state.test {
            awaitItem() // initial seed
            repository.emitStatus(SyncStatus.SYNCED)
            assertEquals(SyncStatus.SYNCED, awaitItem().status)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `PAUSED maps to paused state`() = runTest {
        // AC-006-102 — Warning inline-card "Sync paused" (wifiOnly defaults false).
        val repository = FakeSyncRepository()
        val vm = viewModel(repository = repository)

        vm.state.test {
            awaitItem() // initial seed
            repository.emitStatus(SyncStatus.PAUSED)
            val paused = awaitItem()
            assertEquals(SyncStatus.PAUSED, paused.status)
            assertFalse(paused.wifiOnly)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `ERROR maps to error state and exposes retry`() = runTest {
        // AC-006-104 / ERR-W5a-003 — FoldioSyncErrorBanner shown only when ERROR.
        val repository = FakeSyncRepository()
        val vm = viewModel(repository = repository)

        vm.state.test {
            awaitItem() // initial seed
            repository.emitStatus(SyncStatus.ERROR)
            assertEquals(SyncStatus.ERROR, awaitItem().status)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `OFFLINE maps to offline state distinct from PAUSED`() = runTest {
        // AC-W5a-1-005 / OFF-W5a-002 — OFFLINE renders the Error inline-card via
        // its own branch, never the Wi-Fi-only PAUSED branch.
        val repository = FakeSyncRepository()
        val vm = viewModel(repository = repository)

        vm.state.test {
            awaitItem() // initial seed
            repository.emitStatus(SyncStatus.OFFLINE)
            assertEquals(SyncStatus.OFFLINE, awaitItem().status)
            cancelAndIgnoreRemainingEvents()
        }
    }

    // endregion

    // region AC-006-103 — Wi-Fi-only-on-cellular PAUSED presentation

    @Test
    fun `PAUSED with wifiOnly on maps to waiting-for-wifi presentation`() = runTest {
        // AC-006-103 — PAUSED + syncWifiOnly=true → "Waiting for Wi-Fi" copy,
        // distinct from the generic Paused message.
        val repository = FakeSyncRepository()
        val preferences = FakeSyncPreferences()
        val vm = viewModel(repository = repository, preferences = preferences)

        vm.state.test {
            awaitItem() // initial seed
            preferences.emitWifiOnly(true)
            repository.emitStatus(SyncStatus.PAUSED)

            // Collect the latest conflated value once both collectors have run.
            val latest = expectMostRecentItem()
            assertEquals(SyncStatus.PAUSED, latest.status)
            assertTrue(latest.wifiOnly)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `PAUSED with wifiOnly off does not map to waiting-for-wifi`() = runTest {
        // AC-006-103 negative — wifiOnly stays false → generic Paused banner.
        val repository = FakeSyncRepository()
        val preferences = FakeSyncPreferences()
        val vm = viewModel(repository = repository, preferences = preferences)

        vm.state.test {
            awaitItem() // initial seed
            repository.emitStatus(SyncStatus.PAUSED)

            val latest = expectMostRecentItem()
            assertEquals(SyncStatus.PAUSED, latest.status)
            assertFalse(latest.wifiOnly)
            cancelAndIgnoreRemainingEvents()
        }
    }

    // endregion

    // region AC-W5a-1-011/012 — empty-state latch

    @Test
    fun `hasSyncedAtLeastOnce is false before first SYNCED`() = runTest {
        // AC-W5a-1-012 — fresh state before any SYNCED → "No syncs yet".
        val repository = FakeSyncRepository(initialStatus = SyncStatus.CONNECTING)
        val vm = viewModel(repository = repository)

        vm.state.test {
            assertFalse(awaitItem().hasSyncedAtLeastOnce)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `hasSyncedAtLeastOnce latches true after first SYNCED`() = runTest {
        // AC-W5a-1-011 — after at least one SYNCED → "Everything is up to date".
        val repository = FakeSyncRepository()
        val vm = viewModel(repository = repository)

        vm.state.test {
            awaitItem() // initial seed
            repository.emitStatus(SyncStatus.SYNCED)
            assertTrue(awaitItem().hasSyncedAtLeastOnce)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `hasSyncedAtLeastOnce stays true after leaving SYNCED`() = runTest {
        // AC-W5a-1-011/012 — the latch never flips back; once synced, the empty
        // body keeps the "up to date" copy even when status degrades.
        val repository = FakeSyncRepository()
        val vm = viewModel(repository = repository)

        vm.state.test {
            awaitItem() // initial seed
            repository.emitStatus(SyncStatus.SYNCED)
            repository.emitStatus(SyncStatus.OFFLINE)

            val latest = expectMostRecentItem()
            assertTrue(latest.hasSyncedAtLeastOnce)
            assertEquals(SyncStatus.OFFLINE, latest.status)
            cancelAndIgnoreRemainingEvents()
        }
    }

    // endregion

    // region AC-006-105 — retry forwards to repository

    @Test
    fun `OnRetryClick forwards to repository retry exactly once`() = runTest {
        // AC-006-105 — Retry button calls SyncRepository.retry() once per tap.
        // retry() is a direct repository call (not state-routed), so no collector
        // is required to exercise it.
        val repository = FakeSyncRepository()
        val vm = viewModel(repository = repository)

        vm.onAction(SyncAction.OnRetryClick)

        assertEquals(1, repository.retryCallCount)
    }

    // endregion

    // region AC-W5a-1-009 — scope-chip selection

    @Test
    fun `selected chip defaults to ALL`() = runTest {
        // AC-W5a-1-007 — first open selects "All".
        val vm = viewModel()

        vm.state.test {
            assertEquals(SyncScopeChip.ALL, awaitItem().selectedChip)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `OnChipSelected updates the selected chip`() = runTest {
        // AC-W5a-1-009 — selection persists in state, doesn't jump back to ALL.
        val vm = viewModel()

        vm.state.test {
            awaitItem() // initial seed (ALL)
            vm.onAction(SyncAction.OnChipSelected(SyncScopeChip.CONFLICTS))
            assertEquals(SyncScopeChip.CONFLICTS, awaitItem().selectedChip)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `OnChipSelected to CONFLICTS does not disturb status latch`() = runTest {
        // AC-W5a-1-010 — selecting Conflicts only changes the chip; the synced
        // latch and status are untouched (empty-state copy switches via chip).
        val repository = FakeSyncRepository()
        val vm = viewModel(repository = repository)

        vm.state.test {
            awaitItem() // initial seed
            repository.emitStatus(SyncStatus.SYNCED)
            vm.onAction(SyncAction.OnChipSelected(SyncScopeChip.CONFLICTS))

            val latest = expectMostRecentItem()
            assertEquals(SyncScopeChip.CONFLICTS, latest.selectedChip)
            assertTrue(latest.hasSyncedAtLeastOnce)
            assertEquals(SyncStatus.SYNCED, latest.status)
            cancelAndIgnoreRemainingEvents()
        }
    }

    // endregion

    // region ERR-W5a-001 — rapid status transitions reflect latest

    @Test
    fun `rapid status transitions reflect only the latest status`() = runTest {
        // ERR-W5a-001 — CONNECTING → SYNCED → OFFLINE collapses to OFFLINE.
        val repository = FakeSyncRepository(initialStatus = SyncStatus.CONNECTING)
        val vm = viewModel(repository = repository)

        vm.state.test {
            // Initial emission (seed = CONNECTING).
            assertEquals(SyncStatus.CONNECTING, awaitItem().status)

            repository.emitStatus(SyncStatus.SYNCED)
            assertEquals(SyncStatus.SYNCED, awaitItem().status)

            repository.emitStatus(SyncStatus.OFFLINE)
            val offline = awaitItem()
            assertEquals(SyncStatus.OFFLINE, offline.status)
            // SYNCED was seen on the way down, so the latch stays true.
            assertTrue(offline.hasSyncedAtLeastOnce)

            cancelAndIgnoreRemainingEvents()
        }
    }

    // endregion

    // region ERR-W5a-002 — guarded single-collector under WhileSubscribed

    @Test
    fun `re-subscribing to state does not launch a second status collector`() = runTest {
        // ERR-W5a-002 — the `hasLoadedInitialData` guard inside `.onStart {}`
        // makes observeStatus() run its collector exactly once for the VM's
        // lifetime. Re-entry (a fresh `state` collection after teardown) must
        // NOT bootstrap a second collector — otherwise collectors accumulate
        // one pair per re-entry. The status flow is collected once; the latest
        // status still propagates; a single retry tap remains 1:1.
        val repository = FakeSyncRepository()
        val vm = viewModel(repository = repository)

        // First subscription — observe PAUSED.
        vm.state.test {
            awaitItem() // initial seed
            repository.emitStatus(SyncStatus.PAUSED)
            assertEquals(SyncStatus.PAUSED, awaitItem().status)
            cancelAndIgnoreRemainingEvents()
        }

        // Second subscription (re-entry). The guard suppresses a second
        // observeStatus(); the original collector (rooted in viewModelScope)
        // is still alive and keeps `_state` current.
        vm.state.test {
            repository.emitStatus(SyncStatus.ERROR)
            assertEquals(SyncStatus.ERROR, expectMostRecentItem().status)

            // The canonical idempotency assertion: still exactly ONE collector
            // on the status flow — re-entry did not stack a second one.
            assertEquals(1, repository.statusSubscriberCount)
            cancelAndIgnoreRemainingEvents()
        }

        vm.onAction(SyncAction.OnRetryClick)
        assertEquals(1, repository.retryCallCount)
    }

    @Test
    fun `status emitted after re-subscription still updates state`() = runTest {
        // ERR-W5a-002 follow-on — the single guarded collector survives the
        // first subscription's teardown (it's rooted in viewModelScope), so
        // emissions after re-entry still land in state.
        val repository = FakeSyncRepository()
        val vm = viewModel(repository = repository)

        vm.state.test {
            awaitItem()
            cancelAndIgnoreRemainingEvents()
        }

        vm.state.test {
            repository.emitStatus(SyncStatus.ERROR)
            assertEquals(SyncStatus.ERROR, expectMostRecentItem().status)
            assertEquals(1, repository.statusSubscriberCount)
            cancelAndIgnoreRemainingEvents()
        }
    }

    // endregion

    // region W5a-2 — transfer feed wiring

    @Test
    fun `local running progress surfaces a transfer row and live count`() = runTest {
        // AC-W5a-2-001/004/023 — observeRunning() feeds the aggregator; the row
        // and the live transferringCount mirror into state.
        val source = FakeUploadProgressSource()
        val vm = viewModel(observer = UploadProgressObserver(source))

        vm.state.test {
            awaitItem() // initial seed
            source.emitRunning(
                UploadRunningProgress(uploadId = "u1", displayName = "a.png", fraction = 0.4f),
            )
            val latest = expectMostRecentItem()
            assertEquals(1, latest.transfers.size)
            assertEquals("a.png", latest.transfers.first().displayName)
            assertEquals(1, latest.transferringCount)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `local terminal completed removes the row from transferring`() = runTest {
        // AC-W5a-2-007 — Completed evicts after the linger; here we assert it
        // leaves the active set (doneCount=1, transferringCount=0).
        val source = FakeUploadProgressSource()
        val vm = viewModel(observer = UploadProgressObserver(source))

        vm.state.test {
            awaitItem()
            source.emitRunning(
                UploadRunningProgress(uploadId = "u1", displayName = "a.png", fraction = 0.9f),
            )
            source.emitTerminal(UploadTerminalEvent.Completed("u1", "a.png"))
            val latest = expectMostRecentItem()
            assertEquals(0, latest.transferringCount)
            assertEquals(1, latest.transfersDoneCount)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `sse events do not feed the transfer section`() = runTest {
        // DEV-W5a-2-003 — in-flight progress is local-only; the VM does NOT
        // consume SyncRepository.events for the transfer feed, so neither a
        // remote UploadProgress nor an ItemCreated mutates transfer state. The
        // sole row here comes from the local feed and is untouched by SSE.
        val repository = FakeSyncRepository()
        val source = FakeUploadProgressSource()
        val vm = viewModel(repository = repository, observer = UploadProgressObserver(source))

        vm.state.test {
            awaitItem()
            source.emitRunning(
                UploadRunningProgress(uploadId = "u1", displayName = "a.png", fraction = 0.3f),
            )
            repository.emitEvent(SyncEvent.UploadProgress(uploadId = "u2", progress = 50, eventId = "e1"))
            repository.emitEvent(SyncEvent.ItemCreated(itemId = "u1", parentId = null, eventId = "e2"))
            val latest = expectMostRecentItem()
            assertEquals(1, latest.transfers.size)
            assertEquals("u1", latest.transfers.first().uploadId)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `transfer row resolves parent folder name from FileRepository`() = runTest {
        // sync-row-v2 §0 — a progress sample carrying a parentId triggers a
        // getItem lookup; the resolved folder name lands on the row's folderName.
        val source = FakeUploadProgressSource()
        val fileRepository = FakeFileRepository().apply {
            putItem(folderItem(id = "p1", name = "Design"))
        }
        val vm = viewModel(observer = UploadProgressObserver(source), fileRepository = fileRepository)

        vm.state.test {
            awaitItem() // seed
            source.emitRunning(
                UploadRunningProgress(
                    uploadId = "u1",
                    displayName = "banner.png",
                    fraction = 0.4f,
                    sizeBytes = 2_200_000L,
                    parentId = "p1",
                ),
            )
            // The folder name lands once the Room-only getCachedItem resolves
            // (immediate under the unconfined dispatcher → republish).
            val latest = expectMostRecentItem()
            assertEquals("Design", latest.transfers.first().folderName)
            assertEquals(listOf("p1"), fileRepository.getCachedItemCalls)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `parent folder name is resolved once and cached for repeat parentIds`() = runTest {
        // The in-VM cache de-dupes: a second progress sample for the same parentId
        // must NOT fire a second getCachedItem lookup.
        val source = FakeUploadProgressSource()
        val fileRepository = FakeFileRepository().apply {
            putItem(folderItem(id = "p1", name = "Recordings"))
        }
        val vm = viewModel(observer = UploadProgressObserver(source), fileRepository = fileRepository)

        vm.state.test {
            awaitItem()
            source.emitRunning(
                UploadRunningProgress("u1", "a.mp4", 0.2f, sizeBytes = 1L, parentId = "p1"),
            )
            source.emitRunning(
                UploadRunningProgress("u2", "b.mp4", 0.3f, sizeBytes = 2L, parentId = "p1"),
            )
            val latest = expectMostRecentItem()
            assertEquals("Recordings", latest.transfers[0].folderName)
            assertEquals("Recordings", latest.transfers[1].folderName)
            // Exactly one lookup for the shared parentId.
            assertEquals(listOf("p1"), fileRepository.getCachedItemCalls)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `unresolved folder name leaves the row without a folder segment`() = runTest {
        // A cache miss (folder not in Room) keeps folderName null — the row
        // renders without a folder segment rather than blocking or erroring.
        val source = FakeUploadProgressSource()
        val fileRepository = FakeFileRepository() // no items → getCachedItem returns null
        val vm = viewModel(observer = UploadProgressObserver(source), fileRepository = fileRepository)

        vm.state.test {
            awaitItem()
            source.emitRunning(
                UploadRunningProgress("u1", "a.png", 0.5f, sizeBytes = 10L, parentId = "missing"),
            )
            val latest = expectMostRecentItem()
            assertEquals(null, latest.transfers.first().folderName)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `OnCancelTransfer cancels the upload and removes the active row`() = runTest {
        // sync-row-v2 §4b — the × cancel aborts via UploadRepository.cancel and
        // optimistically removes the active Transferring row.
        val source = FakeUploadProgressSource()
        val uploadRepository = FakeUploadRepository()
        val vm = viewModel(
            observer = UploadProgressObserver(source),
            uploadRepository = uploadRepository,
        )

        vm.state.test {
            awaitItem()
            source.emitRunning(UploadRunningProgress("u1", "a.png", 0.4f))
            assertEquals(1, expectMostRecentItem().transferringCount)

            vm.onAction(SyncAction.OnCancelTransfer("u1"))

            assertEquals(0, expectMostRecentItem().transferringCount)
            assertEquals(listOf("u1"), uploadRepository.cancelCalls)
            cancelAndIgnoreRemainingEvents()
        }
    }

    // endregion

    // region W5a-3 — Failed section retry / clear wiring

    @Test
    fun `local terminal failed surfaces a failed row retained in state`() = runTest {
        // AC-W5a-3-001/005 — Failed rows are retained (not evicted) and mirrored
        // into SyncState.failed; they are NOT in the Transferring list.
        val source = FakeUploadProgressSource()
        val vm = viewModel(observer = UploadProgressObserver(source))

        vm.state.test {
            awaitItem()
            source.emitRunning(
                UploadRunningProgress(uploadId = "u1", displayName = "a.png", fraction = 0.5f),
            )
            source.emitTerminal(
                UploadTerminalEvent.Failed("u1", "a.png", UploadError.FileTooLarge),
            )
            val latest = expectMostRecentItem()
            assertEquals(1, latest.failed.size)
            assertEquals("a.png", latest.failed.first().displayName)
            assertEquals(UploadError.FileTooLarge, latest.failed.first().error)
            assertEquals(1, latest.failedCount)
            assertEquals(0, latest.transferringCount)
            assertTrue(latest.transfers.isEmpty())
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `OnRetryFailed re-enqueues the upload and removes the failed row`() = runTest {
        // AC-W5a-3-014/018 — retry calls enqueueUpload and optimistically drops
        // the row from the Failed section.
        val source = FakeUploadProgressSource()
        val scheduler = FakeBackgroundUploadScheduler()
        val vm = viewModel(observer = UploadProgressObserver(source), scheduler = scheduler)

        vm.state.test {
            awaitItem()
            source.emitTerminal(
                UploadTerminalEvent.Failed("u1", "a.png", UploadError.ChecksumMismatch),
            )
            assertEquals(1, expectMostRecentItem().failedCount)

            vm.onAction(SyncAction.OnRetryFailed("u1"))

            assertEquals(listOf("u1"), scheduler.enqueuedIds)
            assertEquals(0, expectMostRecentItem().failedCount)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `OnClearFailed removes the row without re-enqueueing`() = runTest {
        // AC-W5a-3-011 / DUR-W5a-3-002 — clear is view-only; no scheduler call.
        val source = FakeUploadProgressSource()
        val scheduler = FakeBackgroundUploadScheduler()
        val vm = viewModel(observer = UploadProgressObserver(source), scheduler = scheduler)

        vm.state.test {
            awaitItem()
            source.emitTerminal(UploadTerminalEvent.Failed("u1", "a.png", null))
            assertEquals(1, expectMostRecentItem().failedCount)

            vm.onAction(SyncAction.OnClearFailed("u1"))

            assertEquals(0, expectMostRecentItem().failedCount)
            assertTrue(scheduler.enqueuedIds.isEmpty())
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `OnRetryAllFailed re-enqueues every failed upload`() = runTest {
        // AC-W5a-3-014 — Retry all re-enqueues each failed id.
        val source = FakeUploadProgressSource()
        val scheduler = FakeBackgroundUploadScheduler()
        val vm = viewModel(observer = UploadProgressObserver(source), scheduler = scheduler)

        vm.state.test {
            awaitItem()
            source.emitTerminal(UploadTerminalEvent.Failed("u1", "a.png", UploadError.FileTooLarge))
            source.emitTerminal(UploadTerminalEvent.Failed("u2", "b.png", UploadError.SessionExpired))
            assertEquals(2, expectMostRecentItem().failedCount)

            vm.onAction(SyncAction.OnRetryAllFailed)

            assertEquals(listOf("u1", "u2"), scheduler.enqueuedIds)
            assertEquals(0, expectMostRecentItem().failedCount)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `OnRetryAllFailed continues after a single enqueue failure`() = runTest {
        // AC-W5a-3-016 / REL-W5a-3-004 — one bad enqueue must not abort the rest;
        // the failing row stays in Failed, the others are removed.
        val source = FakeUploadProgressSource()
        val scheduler = FakeBackgroundUploadScheduler().apply { throwForId = "u1" }
        val vm = viewModel(observer = UploadProgressObserver(source), scheduler = scheduler)

        vm.state.test {
            awaitItem()
            source.emitTerminal(UploadTerminalEvent.Failed("u1", "a.png", UploadError.FileTooLarge))
            source.emitTerminal(UploadTerminalEvent.Failed("u2", "b.png", UploadError.SessionExpired))
            assertEquals(2, expectMostRecentItem().failedCount)

            vm.onAction(SyncAction.OnRetryAllFailed)

            // Both enqueue attempts were made; u1 threw (row retained), u2 removed.
            assertEquals(listOf("u1", "u2"), scheduler.enqueuedIds)
            val latest = expectMostRecentItem()
            assertEquals(1, latest.failedCount)
            assertEquals("u1", latest.failed.first().uploadId)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `retry enqueue failure keeps the failed row and emits ShowError`() = runTest {
        // WARN-2 / REL-W5a-3-004 — when enqueueUpload throws, the row is NOT
        // dropped (kept so the user can retry again) AND a one-time ShowError is
        // emitted so the failure is visible rather than silently swallowed.
        val source = FakeUploadProgressSource()
        val scheduler = FakeBackgroundUploadScheduler().apply { throwForId = "u1" }
        val vm = viewModel(observer = UploadProgressObserver(source), scheduler = scheduler)

        // Collect state so the VM's onStart collectors bootstrap, then seed a failure.
        vm.state.test {
            awaitItem()
            source.emitTerminal(UploadTerminalEvent.Failed("u1", "a.png", UploadError.FileTooLarge))
            assertEquals(1, expectMostRecentItem().failedCount)

            vm.events.test {
                vm.onAction(SyncAction.OnRetryFailed("u1"))

                // The enqueue was attempted, threw, and the row was KEPT.
                assertEquals(listOf("u1"), scheduler.enqueuedIds)
                assertTrue(awaitItem() is SyncEvent.ShowError)
                cancelAndIgnoreRemainingEvents()
            }
            assertEquals(1, expectMostRecentItem().failedCount)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `OnClearAllFailed removes all rows without re-enqueueing`() = runTest {
        // AC-W5a-3-015 / DUR-W5a-3-001 — Clear all is view-only.
        val source = FakeUploadProgressSource()
        val scheduler = FakeBackgroundUploadScheduler()
        val vm = viewModel(observer = UploadProgressObserver(source), scheduler = scheduler)

        vm.state.test {
            awaitItem()
            source.emitTerminal(UploadTerminalEvent.Failed("u1", "a.png", UploadError.FileTooLarge))
            source.emitTerminal(UploadTerminalEvent.Failed("u2", "b.png", null))
            assertEquals(2, expectMostRecentItem().failedCount)

            vm.onAction(SyncAction.OnClearAllFailed)

            assertEquals(0, expectMostRecentItem().failedCount)
            assertTrue(scheduler.enqueuedIds.isEmpty())
            cancelAndIgnoreRemainingEvents()
        }
    }

    // endregion
}

/**
 * Driveable [SyncRepository] fake for VM tests. Backs [status] with a
 * [MutableStateFlow] so tests can push status transitions, and counts
 * [retry] calls. `events` / `lastEventId` are unused by the VM (SEC-W5a-001 —
 * the VM reads only the status enum) so they stay inert.
 */
private class FakeSyncRepository(
    initialStatus: SyncStatus = SyncStatus.CONNECTING,
) : SyncRepository {

    private val _status = MutableStateFlow(initialStatus)
    override val status: StateFlow<SyncStatus> = _status

    /**
     * Live count of active collectors on the status flow. The VM's single
     * guarded collector (observeStatus(), rooted in viewModelScope) subscribes
     * once and never unsubscribes for the VM's lifetime — so this peaks at 1.
     * If the `hasLoadedInitialData` guard were missing, a >5s re-entry would
     * launch a SECOND collector and this would climb to 2 (ERR-W5a-002).
     */
    val statusSubscriberCount: Int
        get() = _status.subscriptionCount.value

    private val _events = MutableSharedFlow<SyncEvent>(extraBufferCapacity = 16)
    override val events: Flow<SyncEvent> = _events
    override val lastEventId: Flow<String?> = emptyFlow()

    var retryCallCount: Int = 0
        private set

    fun emitStatus(status: SyncStatus) {
        _status.value = status
    }

    suspend fun emitEvent(event: SyncEvent) {
        _events.emit(event)
    }

    override fun retry() {
        retryCallCount++
    }
}

/**
 * Driveable [UploadProgressSource] fake for the W5a-2 transfer-feed tests.
 * Backs both feeds with replay-0 [MutableSharedFlow]s so a test can push
 * running-progress samples and terminal events into the aggregator via the VM.
 */
private class FakeUploadProgressSource : UploadProgressSource {

    private val running = MutableSharedFlow<UploadRunningProgress>(extraBufferCapacity = 16)
    private val terminal = MutableSharedFlow<UploadTerminalEvent>(extraBufferCapacity = 16)
    private val activity = MutableSharedFlow<List<UploadActivity>>(
        replay = 1,
        extraBufferCapacity = 16,
    )

    override fun observe(): Flow<UploadTerminalEvent> = terminal
    override fun observeRunning(): Flow<UploadRunningProgress> = running
    override fun observeActivity(): Flow<List<UploadActivity>> = activity

    suspend fun emitRunning(progress: UploadRunningProgress) = running.emit(progress)
    suspend fun emitTerminal(event: UploadTerminalEvent) = terminal.emit(event)
    suspend fun emitActivity(items: List<UploadActivity>) = activity.emit(items)
}

/**
 * Driveable [BackgroundUploadScheduler] fake for the W5a-3 retry tests. Records
 * each [enqueueUpload] call so a test can assert which ids were re-enqueued, and
 * can be set to throw on a specific id to exercise the "one bad enqueue does not
 * abort Retry all" path (AC-W5a-3-016 / REL-W5a-3-004).
 */
private class FakeBackgroundUploadScheduler : BackgroundUploadScheduler {

    val enqueuedIds = mutableListOf<String>()
    var throwForId: String? = null

    override suspend fun enqueueUpload(uploadId: String) {
        enqueuedIds += uploadId
        if (uploadId == throwForId) error("simulated enqueue failure for $uploadId")
    }

    override suspend fun cancelUpload(uploadId: String) = Unit
    override suspend fun cancelAllUploads() = Unit
}

/**
 * Driveable [UploadRepository] fake for the W5a sync-row-v2 cancel tests. Records
 * each [cancel] call so a test can assert the × affordance aborted the right
 * upload. Every other member is inert — the VM only calls [cancel].
 */
private class FakeUploadRepository : UploadRepository {

    val cancelCalls = mutableListOf<String>()

    override suspend fun upload(
        source: SourceFile,
        parentId: String?,
        baseVersionId: String?,
        keepBothToken: String?,
    ): Result<String, UploadError> = Result.Success("upload-id")

    override suspend fun uploadBatch(
        sources: List<SourceFile>,
        parentId: String?,
        onEachEnqueued: suspend (BatchUploadEntry) -> Unit,
    ): Result<List<BatchUploadEntry>, UploadError> = Result.Success(emptyList())

    override suspend fun resume(uploadId: String): Result<Item, UploadError> =
        Result.Failure(UploadError.SessionExpired)

    override suspend fun resumeUpload(
        uploadId: String,
        masterKey: MasterKey,
    ): Result<Item, UploadError> = Result.Failure(UploadError.SessionExpired)

    override suspend fun cancel(uploadId: String): Result<Unit, UploadError> {
        cancelCalls += uploadId
        return Result.Success(Unit)
    }

    override suspend fun cancelAllUploads() = Unit

    override fun observeProgress(correlationId: String): Flow<UploadProgress> = emptyFlow()
}

/**
 * Driveable [FileRepository] fake for the W5a sync-row-v2 folder-name resolution
 * tests. Only [getCachedItem] is meaningful — the Room-only lookup the VM uses
 * for per-row folder labels. It returns the item put via [putItem] (or `null` on
 * a miss) and records each lookup in [getCachedItemCalls] so a test can assert
 * the cache de-dupes repeat parentIds. Every other member is an inert stub
 * (mirrors `RecordingFileRepository` in `SyncEventDispatcherTest`).
 */
private class FakeFileRepository : FileRepository {

    private val items = mutableMapOf<String, Item>()
    val getCachedItemCalls = mutableListOf<String>()

    fun putItem(item: Item) {
        items[item.id] = item
    }

    override suspend fun getCachedItem(id: String): Item? {
        getCachedItemCalls += id
        return items[id]
    }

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

    override suspend fun batchDelete(itemIds: List<String>): EmptyResult<DataError> =
        Result.Success(Unit)

    override suspend fun batchMove(
        itemIds: List<String>,
        targetParentId: String?,
    ): EmptyResult<DataError> = Result.Success(Unit)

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

    override suspend fun countChildren(parentId: String): Int = 0

    override suspend fun invalidateItem(itemId: String) = Unit

    override suspend fun invalidateAll() = Unit
}

/** A folder [Item] stub for the folder-name resolution tests. */
private fun folderItem(id: String, name: String): Item = Item(
    id = id,
    name = name,
    type = FileType.FOLDER,
    parentId = null,
    mimeType = null,
    sizeBytes = null,
    currentVersionId = null,
    createdAt = kotlin.time.Instant.fromEpochMilliseconds(0L),
    updatedAt = kotlin.time.Instant.fromEpochMilliseconds(0L),
)

/**
 * Driveable [SyncPreferences] fake for VM tests. Backs [syncWifiOnly] with a
 * [MutableStateFlow] so tests can toggle the Wi-Fi-only preference. The other
 * members are inert — the VM reads only [syncWifiOnly].
 */
private class FakeSyncPreferences(
    initialWifiOnly: Boolean = false,
) : SyncPreferences {

    private val _syncWifiOnly = MutableStateFlow(initialWifiOnly)
    override val syncWifiOnly: Flow<Boolean> = _syncWifiOnly

    override val lastEventId: Flow<String?> = emptyFlow()

    fun emitWifiOnly(enabled: Boolean) {
        _syncWifiOnly.value = enabled
    }

    override suspend fun setLastEventId(eventId: String) = Unit
    override suspend fun clearLastEventId() = Unit
    override suspend fun setSyncWifiOnly(enabled: Boolean) = Unit
}
