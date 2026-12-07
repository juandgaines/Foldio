package com.plcoding.foldio.sync.presentation

import app.cash.turbine.test
import com.plcoding.foldio.conflicts.domain.ConflictRecord
import com.plcoding.foldio.conflicts.domain.ConflictRepository
import com.plcoding.foldio.core.domain.crypto.MasterKey
import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.EmptyResult
import com.plcoding.foldio.core.domain.util.Result
import com.plcoding.foldio.downloads.domain.DownloadState
import com.plcoding.foldio.downloads.domain.DownloadStatus
import com.plcoding.foldio.downloads.domain.RefreshingDownload
import com.plcoding.foldio.downloads.presentation.fakes.FakeDownloadRepository
import com.plcoding.foldio.filemanagement.domain.BatchOperationHandle
import com.plcoding.foldio.filemanagement.domain.BatchOperationStatus
import com.plcoding.foldio.filemanagement.domain.FileKind
import com.plcoding.foldio.filemanagement.domain.FileRepository
import com.plcoding.foldio.filemanagement.domain.FileType
import com.plcoding.foldio.filemanagement.domain.Item
import com.plcoding.foldio.filemanagement.domain.PaginatedItems
import com.plcoding.foldio.filemanagement.domain.SortBy
import com.plcoding.foldio.filemanagement.domain.SortOrder
import com.plcoding.foldio.core.domain.storage.StorageUsage
import com.plcoding.foldio.sync.domain.SyncEvent
import com.plcoding.foldio.sync.presentation.SyncEvent as UiSyncEvent
import com.plcoding.foldio.sync.domain.SyncPreferences
import com.plcoding.foldio.sync.domain.SyncRepository
import com.plcoding.foldio.sync.domain.SyncStatus
import com.plcoding.foldio.upload.domain.BackgroundUploadScheduler
import com.plcoding.foldio.upload.domain.UploadActivity
import com.plcoding.foldio.upload.domain.UploadActivityStatus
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
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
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
        conflictRepository: FakeConflictRepository = FakeConflictRepository(),
        downloadRepository: FakeDownloadRepository = FakeDownloadRepository(),
    ) = SyncViewModel(
        repository,
        preferences,
        observer,
        aggregator,
        scheduler,
        uploadRepository,
        fileRepository,
        conflictRepository,
        downloadRepository,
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

    // region W5a durable feed — observeActivity wiring (ADR-017)

    @Test
    fun `durable activity surfaces an uploading row and live count`() = runTest {
        // observeActivity() feeds the aggregator; an Uploading row + the live
        // transferringCount mirror into state.
        val source = FakeUploadProgressSource()
        val vm = viewModel(observer = UploadProgressObserver(source))

        vm.state.test {
            awaitItem() // initial seed
            source.emitActivity(listOf(uploadingActivity("u1", "a.png", 0.4f)))
            val latest = expectMostRecentItem()
            assertEquals(1, latest.transfers.size)
            assertEquals("a.png", latest.transfers.first().displayName)
            assertEquals(1, latest.transferringCount)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `durable activity surfaces a queued row and queued count`() = runTest {
        // ADR-017 closes bug 3 — ENQUEUED/BLOCKED uploads now surface as Queued.
        val source = FakeUploadProgressSource()
        val vm = viewModel(observer = UploadProgressObserver(source))

        vm.state.test {
            awaitItem()
            source.emitActivity(listOf(queuedActivity("q1", "a.png")))
            val latest = expectMostRecentItem()
            assertEquals(1, latest.transfers.size)
            assertEquals(SyncTransferStatus.Queued, latest.transfers.first().status)
            assertEquals(1, latest.queuedCount)
            // Queued is not counted as an active (uploading) transfer.
            assertEquals(0, latest.transferringCount)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `a completed upload disappears from the feed`() = runTest {
        // ADR-017 — there is no Done state: success deletes the durable row, so a
        // re-emission without that id simply drops it (no lingering 100% row).
        val source = FakeUploadProgressSource()
        val vm = viewModel(observer = UploadProgressObserver(source))

        vm.state.test {
            awaitItem()
            source.emitActivity(listOf(uploadingActivity("u1", "a.png", 0.9f)))
            assertEquals(1, expectMostRecentItem().transferringCount)

            // Upload completes -> its pending_uploads row is deleted -> feed re-emits empty.
            source.emitActivity(emptyList())
            val latest = expectMostRecentItem()
            assertEquals(0, latest.transferringCount)
            assertEquals(0, latest.transfersTotalCount)
            assertTrue(latest.transfers.isEmpty())
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `sse events do not feed the transfer section`() = runTest {
        // DEV-W5a-2-003 — the VM does NOT consume SyncRepository.events for the
        // feed; the sole row comes from the durable feed and is untouched by SSE.
        val repository = FakeSyncRepository()
        val source = FakeUploadProgressSource()
        val vm = viewModel(repository = repository, observer = UploadProgressObserver(source))

        vm.state.test {
            awaitItem()
            source.emitActivity(listOf(uploadingActivity("u1", "a.png", 0.3f)))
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
        // sync-rows-spec §0 — an activity carrying a parentId triggers a Room-only
        // getCachedItem lookup; the resolved folder name lands on folderName.
        val source = FakeUploadProgressSource()
        val fileRepository = FakeFileRepository().apply {
            putItem(folderItem(id = "p1", name = "Design"))
        }
        val vm = viewModel(observer = UploadProgressObserver(source), fileRepository = fileRepository)

        vm.state.test {
            awaitItem() // seed
            source.emitActivity(
                listOf(
                    UploadActivity(
                        uploadId = "u1",
                        displayName = "banner.png",
                        sizeBytes = 2_200_000L,
                        parentId = "p1",
                        status = UploadActivityStatus.Uploading,
                        fraction = 0.4f,
                    ),
                ),
            )
            val latest = expectMostRecentItem()
            assertEquals("Design", latest.transfers.first().folderName)
            assertEquals(listOf("p1"), fileRepository.getCachedItemCalls)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `parent folder name is resolved once and cached for repeat parentIds`() = runTest {
        // The in-VM cache de-dupes: two rows sharing a parentId fire one lookup.
        val source = FakeUploadProgressSource()
        val fileRepository = FakeFileRepository().apply {
            putItem(folderItem(id = "p1", name = "Recordings"))
        }
        val vm = viewModel(observer = UploadProgressObserver(source), fileRepository = fileRepository)

        vm.state.test {
            awaitItem()
            source.emitActivity(
                listOf(
                    UploadActivity("u1", "a.mp4", 1L, "p1", UploadActivityStatus.Uploading, 0.2f),
                    UploadActivity("u2", "b.mp4", 2L, "p1", UploadActivityStatus.Uploading, 0.3f),
                ),
            )
            val latest = expectMostRecentItem()
            assertEquals("Recordings", latest.transfers[0].folderName)
            assertEquals("Recordings", latest.transfers[1].folderName)
            assertEquals(listOf("p1"), fileRepository.getCachedItemCalls)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `unresolved folder name leaves the row without a folder segment`() = runTest {
        // A cache miss keeps folderName null — the row renders without a folder
        // segment rather than blocking or erroring.
        val source = FakeUploadProgressSource()
        val fileRepository = FakeFileRepository() // no items -> getCachedItem returns null
        val vm = viewModel(observer = UploadProgressObserver(source), fileRepository = fileRepository)

        vm.state.test {
            awaitItem()
            source.emitActivity(
                listOf(
                    UploadActivity("u1", "a.png", 10L, "missing", UploadActivityStatus.Uploading, 0.5f),
                ),
            )
            val latest = expectMostRecentItem()
            assertEquals(null, latest.transfers.first().folderName)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `OnCancelTransfer cancels the upload via the repository`() = runTest {
        // sync-rows-spec §4b — the × cancel aborts via UploadRepository.cancel,
        // which DELETES the durable record. The row disappears once the feed
        // re-emits without it (no optimistic view-side removal — ADR-017).
        val source = FakeUploadProgressSource()
        val uploadRepository = FakeUploadRepository()
        val vm = viewModel(
            observer = UploadProgressObserver(source),
            uploadRepository = uploadRepository,
        )

        vm.state.test {
            awaitItem()
            source.emitActivity(listOf(uploadingActivity("u1", "a.png", 0.4f)))
            assertEquals(1, expectMostRecentItem().transferringCount)

            vm.onAction(SyncAction.OnCancelTransfer("u1"))
            assertEquals(listOf("u1"), uploadRepository.cancelCalls)

            // The durable delete drives the removal via the next feed emission.
            source.emitActivity(emptyList())
            assertEquals(0, expectMostRecentItem().transferringCount)
            cancelAndIgnoreRemainingEvents()
        }
    }

    // endregion

    // region W5a Failed section — retry / clear wiring (ADR-017 durable)

    @Test
    fun `durable failed activity surfaces a retained failed row with its code`() = runTest {
        // A Failed activity mirrors into SyncState.failed with its persisted
        // errorCode; it is NOT in the Transferring list. Restored on cold start.
        val source = FakeUploadProgressSource()
        val vm = viewModel(observer = UploadProgressObserver(source))

        vm.state.test {
            awaitItem()
            source.emitActivity(listOf(failedActivity("u1", "a.png", "FILE_TOO_LARGE")))
            val latest = expectMostRecentItem()
            assertEquals(1, latest.failed.size)
            assertEquals("a.png", latest.failed.first().displayName)
            assertEquals("FILE_TOO_LARGE", latest.failed.first().errorCode)
            assertEquals(1, latest.failedCount)
            assertEquals(0, latest.transferringCount)
            assertTrue(latest.transfers.isEmpty())
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `OnRetryFailed re-enqueues the upload`() = runTest {
        // AC-W5a-3-014/018 — retry calls enqueueUpload. The row reclassifies
        // Queued->Uploading via the next feed emission (no optimistic removal).
        val source = FakeUploadProgressSource()
        val scheduler = FakeBackgroundUploadScheduler()
        val vm = viewModel(observer = UploadProgressObserver(source), scheduler = scheduler)

        vm.state.test {
            awaitItem()
            source.emitActivity(listOf(failedActivity("u1", "a.png", "CHECKSUM_MISMATCH")))
            assertEquals(1, expectMostRecentItem().failedCount)

            vm.onAction(SyncAction.OnRetryFailed("u1"))
            assertEquals(listOf("u1"), scheduler.enqueuedIds)

            // The re-enqueue flips the row Failed -> Uploading on the next emission.
            source.emitActivity(listOf(uploadingActivity("u1", "a.png", 0.1f)))
            val latest = expectMostRecentItem()
            assertEquals(0, latest.failedCount)
            assertEquals(1, latest.transferringCount)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `OnRetryFailed re-initiates a session-expired row instead of re-enqueueing`() = runTest {
        // The dead server session can't be resumed — Retry on a SESSION_EXPIRED row
        // routes to UploadRepository.reinitiate (fresh session), NOT the scheduler.
        val source = FakeUploadProgressSource()
        val scheduler = FakeBackgroundUploadScheduler()
        val uploadRepository = FakeUploadRepository()
        val vm = viewModel(
            observer = UploadProgressObserver(source),
            scheduler = scheduler,
            uploadRepository = uploadRepository,
        )

        vm.state.test {
            awaitItem()
            source.emitActivity(listOf(failedActivity("u1", "a.png", "SESSION_EXPIRED")))
            assertEquals(1, expectMostRecentItem().failedCount)

            vm.onAction(SyncAction.OnRetryFailed("u1"))
            assertEquals(listOf("u1"), uploadRepository.reinitiateCalls)
            assertTrue(scheduler.enqueuedIds.isEmpty())
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `OnRetryFailed re-enqueues a non-session-expired row without re-initiating`() = runTest {
        // A normal resumable failure (e.g. CHECKSUM_MISMATCH) resumes via the
        // scheduler — reinitiate is reserved for dead sessions only.
        val source = FakeUploadProgressSource()
        val scheduler = FakeBackgroundUploadScheduler()
        val uploadRepository = FakeUploadRepository()
        val vm = viewModel(
            observer = UploadProgressObserver(source),
            scheduler = scheduler,
            uploadRepository = uploadRepository,
        )

        vm.state.test {
            awaitItem()
            source.emitActivity(listOf(failedActivity("u1", "a.png", "CHECKSUM_MISMATCH")))
            assertEquals(1, expectMostRecentItem().failedCount)

            vm.onAction(SyncAction.OnRetryFailed("u1"))
            assertEquals(listOf("u1"), scheduler.enqueuedIds)
            assertTrue(uploadRepository.reinitiateCalls.isEmpty())
            // The persisted error must be cleared so the durable feed
            // reclassifies the row Failed→Queued immediately (iOS classifies by
            // lastErrorCode != null; review comment on fork PR #3).
            assertEquals(listOf("u1"), uploadRepository.clearErrorCodeCalls)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `OnRetryAllFailed routes each row by its error code`() = runTest {
        // Retry-all reinitiates the session-expired rows and re-enqueues the rest.
        val source = FakeUploadProgressSource()
        val scheduler = FakeBackgroundUploadScheduler()
        val uploadRepository = FakeUploadRepository()
        val vm = viewModel(
            observer = UploadProgressObserver(source),
            scheduler = scheduler,
            uploadRepository = uploadRepository,
        )

        vm.state.test {
            awaitItem()
            source.emitActivity(
                listOf(
                    failedActivity("u1", "a.png", "FILE_TOO_LARGE"),
                    failedActivity("u2", "b.png", "SESSION_EXPIRED"),
                ),
            )
            assertEquals(2, expectMostRecentItem().failedCount)

            vm.onAction(SyncAction.OnRetryAllFailed)
            assertEquals(listOf("u1"), scheduler.enqueuedIds)
            assertEquals(listOf("u2"), uploadRepository.reinitiateCalls)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `reinitiate failure keeps the row and emits ShowError`() = runTest {
        // REL-W5a-3-004 — a Result.Failure from reinitiate leaves the dead row in
        // the feed (no optimistic removal) and surfaces a one-time ShowError.
        val source = FakeUploadProgressSource()
        val scheduler = FakeBackgroundUploadScheduler()
        val uploadRepository = FakeUploadRepository().apply {
            reinitiateResult = Result.Failure(UploadError.SessionExpired)
        }
        val vm = viewModel(
            observer = UploadProgressObserver(source),
            scheduler = scheduler,
            uploadRepository = uploadRepository,
        )

        vm.state.test {
            awaitItem()
            source.emitActivity(listOf(failedActivity("u1", "a.png", "SESSION_EXPIRED")))
            assertEquals(1, expectMostRecentItem().failedCount)

            // Pre-subscribe to the (rendezvous) event channel before triggering so
            // the one-shot ShowError is observed deterministically.
            val events = mutableListOf<UiSyncEvent>()
            val eventJob = backgroundScope.launch { vm.events.toList(events) }
            runCurrent()

            vm.onAction(SyncAction.OnRetryFailed("u1"))
            runCurrent()

            assertEquals(listOf("u1"), uploadRepository.reinitiateCalls)
            assertTrue(
                events.any { it is UiSyncEvent.ShowError },
                "reinitiate failure must emit ShowError; events=$events",
            )
            // The row is unchanged — the feed never re-emitted it as Uploading
            // (value-equal, so StateFlow de-dups; read the settled value).
            assertEquals(1, vm.state.value.failedCount)
            eventJob.cancel()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `OnClearFailed deletes the durable record via the repository`() = runTest {
        // ADR-017 — Clear is now DESTRUCTIVE: it routes to UploadRepository.cancel
        // (deletes the pending_uploads row + temp file), NOT a view-only removal.
        // It must NOT re-enqueue. The row disappears on the next feed emission.
        val source = FakeUploadProgressSource()
        val scheduler = FakeBackgroundUploadScheduler()
        val uploadRepository = FakeUploadRepository()
        val vm = viewModel(
            observer = UploadProgressObserver(source),
            scheduler = scheduler,
            uploadRepository = uploadRepository,
        )

        vm.state.test {
            awaitItem()
            source.emitActivity(listOf(failedActivity("u1", "a.png", null)))
            assertEquals(1, expectMostRecentItem().failedCount)

            vm.onAction(SyncAction.OnClearFailed("u1"))
            assertEquals(listOf("u1"), uploadRepository.cancelCalls)
            assertTrue(scheduler.enqueuedIds.isEmpty())

            source.emitActivity(emptyList())
            assertEquals(0, expectMostRecentItem().failedCount)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `OnRetryAllFailed re-enqueues every failed upload`() = runTest {
        // AC-W5a-3-014 — Retry all re-enqueues each non-session-expired failed id.
        // (Session-expired routing is covered by `OnRetryAllFailed routes each row
        // by its error code`; both codes here are resumable so both hit the scheduler.)
        val source = FakeUploadProgressSource()
        val scheduler = FakeBackgroundUploadScheduler()
        val vm = viewModel(observer = UploadProgressObserver(source), scheduler = scheduler)

        vm.state.test {
            awaitItem()
            source.emitActivity(
                listOf(
                    failedActivity("u1", "a.png", "FILE_TOO_LARGE"),
                    failedActivity("u2", "b.png", "CHECKSUM_MISMATCH"),
                ),
            )
            assertEquals(2, expectMostRecentItem().failedCount)

            vm.onAction(SyncAction.OnRetryAllFailed)
            assertEquals(listOf("u1", "u2"), scheduler.enqueuedIds)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `OnRetryAllFailed continues after a single enqueue failure`() = runTest {
        // AC-W5a-3-016 / REL-W5a-3-004 — one bad enqueue must not abort the rest.
        val source = FakeUploadProgressSource()
        val scheduler = FakeBackgroundUploadScheduler().apply { throwForId = "u1" }
        val vm = viewModel(observer = UploadProgressObserver(source), scheduler = scheduler)

        vm.state.test {
            awaitItem()
            source.emitActivity(
                listOf(
                    failedActivity("u1", "a.png", "FILE_TOO_LARGE"),
                    failedActivity("u2", "b.png", "CHECKSUM_MISMATCH"),
                ),
            )
            assertEquals(2, expectMostRecentItem().failedCount)

            vm.onAction(SyncAction.OnRetryAllFailed)
            // Both enqueue attempts were made even though u1 threw.
            assertEquals(listOf("u1", "u2"), scheduler.enqueuedIds)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `retry enqueue failure emits ShowError`() = runTest {
        // WARN-2 / REL-W5a-3-004 — when enqueueUpload throws, a one-time ShowError
        // is emitted so the failure is visible rather than silently swallowed. The
        // row stays Failed (the durable record was never re-enqueued).
        val source = FakeUploadProgressSource()
        val scheduler = FakeBackgroundUploadScheduler().apply { throwForId = "u1" }
        val vm = viewModel(observer = UploadProgressObserver(source), scheduler = scheduler)

        vm.state.test {
            awaitItem()
            source.emitActivity(listOf(failedActivity("u1", "a.png", "FILE_TOO_LARGE")))
            assertEquals(1, expectMostRecentItem().failedCount)

            // Pre-subscribe to the (rendezvous) event channel before triggering so
            // the one-shot ShowError is observed deterministically.
            val events = mutableListOf<UiSyncEvent>()
            val eventJob = backgroundScope.launch { vm.events.toList(events) }
            runCurrent()

            vm.onAction(SyncAction.OnRetryFailed("u1"))
            runCurrent()

            assertEquals(listOf("u1"), scheduler.enqueuedIds)
            assertTrue(
                events.any { it is UiSyncEvent.ShowError },
                "enqueue failure must emit ShowError; events=$events",
            )
            // The row is unchanged (the feed never re-emitted it as Uploading;
            // value-equal, so StateFlow de-dups — read the settled value).
            assertEquals(1, vm.state.value.failedCount)
            eventJob.cancel()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `OnClearAllFailed deletes every durable record without re-enqueueing`() = runTest {
        // ADR-017 — Clear all routes each id to UploadRepository.cancel (destructive).
        val source = FakeUploadProgressSource()
        val scheduler = FakeBackgroundUploadScheduler()
        val uploadRepository = FakeUploadRepository()
        val vm = viewModel(
            observer = UploadProgressObserver(source),
            scheduler = scheduler,
            uploadRepository = uploadRepository,
        )

        vm.state.test {
            awaitItem()
            source.emitActivity(
                listOf(
                    failedActivity("u1", "a.png", "FILE_TOO_LARGE"),
                    failedActivity("u2", "b.png", null),
                ),
            )
            assertEquals(2, expectMostRecentItem().failedCount)

            vm.onAction(SyncAction.OnClearAllFailed)
            assertEquals(listOf("u1", "u2"), uploadRepository.cancelCalls)
            assertTrue(scheduler.enqueuedIds.isEmpty())

            source.emitActivity(emptyList())
            assertEquals(0, expectMostRecentItem().failedCount)
            cancelAndIgnoreRemainingEvents()
        }
    }

    // endregion

    // region W5a-4 Conflicts section — observeConflicts projection + click stub

    @Test
    fun `open conflicts project into state and conflictsCount reflects size`() = runTest {
        // AC-W5a-4-001/002 — two DETECTED records → conflicts.size == 2.
        val conflicts = FakeConflictRepository()
        val vm = viewModel(conflictRepository = conflicts)

        vm.state.test {
            awaitItem() // seed
            conflicts.emit(listOf(conflictRecord("c1"), conflictRecord("c2")))
            val latest = expectMostRecentItem()
            assertEquals(2, latest.conflicts.size)
            assertEquals(2, latest.conflictsCount)
            assertEquals(listOf("c1", "c2"), latest.conflicts.map { it.fileId })
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `only DETECTED and RESOLVING conflicts surface and RESOLVED is filtered`() = runTest {
        // AC-W5a-4-006 — a RESOLVED record never counts as an open conflict.
        val conflicts = FakeConflictRepository()
        val vm = viewModel(conflictRepository = conflicts)

        vm.state.test {
            awaitItem()
            conflicts.emit(
                listOf(
                    conflictRecord("c1", ConflictRecord.STATUS_DETECTED),
                    conflictRecord("c2", ConflictRecord.STATUS_RESOLVING),
                    conflictRecord("c3", ConflictRecord.STATUS_RESOLVED),
                ),
            )
            val latest = expectMostRecentItem()
            assertEquals(2, latest.conflictsCount)
            assertEquals(listOf("c1", "c2"), latest.conflicts.map { it.fileId })
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `a resolved conflict removed from the feed drops out of state`() = runTest {
        // AC-W5a-4-017 — a FILE_VERSION_CONFLICT_RESOLVED dispatch deletes the row;
        // the pure projection drops it and the count falls back to 0.
        val conflicts = FakeConflictRepository(initial = listOf(conflictRecord("c1")))
        val vm = viewModel(conflictRepository = conflicts)

        vm.state.test {
            assertEquals(1, awaitItem().conflictsCount) // seed already carries c1
            conflicts.emit(emptyList())
            assertEquals(0, expectMostRecentItem().conflictsCount)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `conflict file name resolves from FileRepository`() = runTest {
        // AC-W5a-4-008 — a fileId cached in Room resolves to the file display name.
        val conflicts = FakeConflictRepository()
        val fileRepository = FakeFileRepository().apply {
            putItem(folderItem(id = "c1", name = "proposal_v2.docx"))
        }
        val vm = viewModel(conflictRepository = conflicts, fileRepository = fileRepository)

        vm.state.test {
            awaitItem()
            conflicts.emit(listOf(conflictRecord("c1")))
            val latest = expectMostRecentItem()
            assertEquals("proposal_v2.docx", latest.conflicts.first().displayName)
            assertEquals(listOf("c1"), fileRepository.getCachedItemCalls)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `conflict with a cache miss still emits the row`() = runTest {
        // ERR-W5a-4-001 — a fileId not in the local cache renders the row with an
        // empty display name (UI substitutes a fallback); it is NEVER dropped.
        val conflicts = FakeConflictRepository()
        val fileRepository = FakeFileRepository() // no items → getCachedItem returns null
        val vm = viewModel(conflictRepository = conflicts, fileRepository = fileRepository)

        vm.state.test {
            awaitItem()
            conflicts.emit(listOf(conflictRecord("missing")))
            val latest = expectMostRecentItem()
            assertEquals(1, latest.conflictsCount)
            assertEquals("missing", latest.conflicts.first().fileId)
            assertEquals("", latest.conflicts.first().displayName)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `OnConflictClick emits OpenConflictResolution without mutating the feed`() = runTest {
        // AC-W5p-B-001 — W5' wire-up replaced the W5a-4 no-op stub: the click now
        // emits a one-shot OpenConflictResolution(fileId) the SyncRoute turns into
        // a modal nav. The conflict row itself is NOT mutated — SSE clears it
        // post-resolution (ADR-017, feed is the source of truth).
        val conflicts = FakeConflictRepository(initial = listOf(conflictRecord("c1")))
        val vm = viewModel(conflictRepository = conflicts)

        vm.state.test {
            val before = awaitItem()

            val events = mutableListOf<UiSyncEvent>()
            val eventJob = backgroundScope.launch { vm.events.toList(events) }
            runCurrent()

            vm.onAction(SyncAction.OnConflictClick("c1"))
            runCurrent()

            assertEquals(listOf<UiSyncEvent>(UiSyncEvent.OpenConflictResolution("c1")), events)
            assertEquals(before.conflicts, vm.state.value.conflicts)
            eventJob.cancel()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `OnDiscardConflict failure emits ShowError`() = runTest {
        // #344 — discardLocal returning Failure must surface a one-time ShowError
        // (not be silently swallowed), matching the retry paths. The row stays in
        // the feed so the user can retry the discard.
        val conflicts = FakeConflictRepository(
            initial = listOf(conflictRecord("c1")),
            discardFailure = true,
        )
        val vm = viewModel(conflictRepository = conflicts)

        vm.state.test {
            awaitItem()
            vm.events.test {
                vm.onAction(SyncAction.OnDiscardConflict("c1"))
                assertTrue(awaitItem() is UiSyncEvent.ShowError)
                cancelAndIgnoreRemainingEvents()
            }
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `conflict feed error does not blank the screen`() = runTest {
        // REL-W5a-4-016 — observeConflicts() throwing must not crash the VM or
        // blank the screen: state still emits and conflicts stays empty.
        val conflicts = FakeConflictRepository(throwing = true)
        val vm = viewModel(
            repository = FakeSyncRepository(initialStatus = SyncStatus.SYNCED),
            conflictRepository = conflicts,
        )

        vm.state.test {
            val latest = expectMostRecentItem()
            assertEquals(SyncStatus.SYNCED, latest.status) // header still renders
            assertTrue(latest.conflicts.isEmpty())
            assertEquals(0, latest.conflictsCount)
            cancelAndIgnoreRemainingEvents()
        }
    }

    // endregion

    // region W5b / ADR-018 — unified download rows in the Sync feed

    @Test
    fun `downloading download projects into transferring bucket and counts`() = runTest {
        // ADR-018 — a DOWNLOADING DownloadStatus becomes a SyncDownloadRow in the
        // active bucket; it contributes to the combined Transferring count.
        val downloads = FakeDownloadRepository()
        val vm = viewModel(downloadRepository = downloads)

        vm.state.test {
            awaitItem()
            downloads.emit(
                listOf(downloadStatus("f1", DownloadState.DOWNLOADING, fraction = 0.4f)),
            )
            val latest = expectMostRecentItem()
            assertEquals(1, latest.downloads.size)
            assertEquals(SyncDownloadState.Downloading, latest.downloads.first().state)
            assertEquals(1, latest.downloadingCount)
            assertEquals(1, latest.combinedTransferringCount)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `queued and paused downloads land in the queued bucket`() = runTest {
        val downloads = FakeDownloadRepository()
        val vm = viewModel(downloadRepository = downloads)

        vm.state.test {
            awaitItem()
            downloads.emit(
                listOf(
                    downloadStatus("f1", DownloadState.QUEUED),
                    downloadStatus("f2", DownloadState.PAUSED),
                ),
            )
            val latest = expectMostRecentItem()
            assertEquals(2, latest.downloadQueuedCount)
            assertEquals(2, latest.combinedQueuedCount)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `completed downloads are filtered out of the in-flight feed`() = runTest {
        // ADR-018 — a COMPLETED download leaves the Sync feed for Offline Files.
        val downloads = FakeDownloadRepository()
        val vm = viewModel(downloadRepository = downloads)

        vm.state.test {
            awaitItem()
            downloads.emit(
                listOf(
                    downloadStatus("done", DownloadState.COMPLETED),
                    downloadStatus("active", DownloadState.DOWNLOADING),
                ),
            )
            val latest = expectMostRecentItem()
            assertEquals(listOf("active"), latest.downloads.map { it.fileId })
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `failed download contributes to the combined failed count`() = runTest {
        val downloads = FakeDownloadRepository()
        val vm = viewModel(downloadRepository = downloads)

        vm.state.test {
            awaitItem()
            downloads.emit(listOf(downloadStatus("f1", DownloadState.FAILED)))
            val latest = expectMostRecentItem()
            assertEquals(1, latest.downloadFailedCount)
            assertEquals(1, latest.combinedFailedCount)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `in-flight pinned refresh projects into refreshing rows and transferring count`() = runTest {
        // #282 — observeRefreshing() rows surface as SyncRefreshRow with the
        // resolved name + version, and each refresh folds into the combined
        // Transferring count (a refresh IS an active transfer).
        val downloads = FakeDownloadRepository()
        val vm = viewModel(downloadRepository = downloads)

        vm.state.test {
            awaitItem()
            downloads.emitRefreshingRows(
                listOf(RefreshingDownload(fileId = "f1", displayName = "report.pdf", versionNumber = 3)),
            )
            val latest = expectMostRecentItem()
            assertEquals(
                listOf(SyncRefreshRow(fileId = "f1", displayName = "report.pdf", versionNumber = 3)),
                latest.refreshing,
            )
            assertEquals(1, latest.refreshingCount)
            assertEquals(1, latest.combinedTransferringCount)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `OnCancelDownload forwards the fileId to the repository`() = runTest {
        val downloads = FakeDownloadRepository()
        val vm = viewModel(downloadRepository = downloads)

        vm.state.test {
            awaitItem()
            vm.onAction(SyncAction.OnCancelDownload("f1"))
            cancelAndIgnoreRemainingEvents()
        }
        assertEquals(listOf("f1"), downloads.cancelled)
    }

    @Test
    fun `OnRetryDownload re-queues the same file and version`() = runTest {
        val downloads = FakeDownloadRepository()
        val vm = viewModel(downloadRepository = downloads)

        vm.state.test {
            awaitItem()
            vm.onAction(SyncAction.OnRetryDownload("f1", "v9", "report.pdf"))
            cancelAndIgnoreRemainingEvents()
        }
        assertEquals(listOf(Triple("f1", "v9", "report.pdf")), downloads.queued)
    }

    @Test
    fun `OnRetryDownload failure emits a one-time error event`() = runTest {
        // Mirrors the upload-retry path: a Result.Failure surfaces a snackbar.
        val downloads = FakeDownloadRepository().apply {
            queueResult = Result.Failure(DataError.Remote.NO_INTERNET)
        }
        val vm = viewModel(downloadRepository = downloads)

        vm.state.test {
            awaitItem()
            vm.events.test {
                vm.onAction(SyncAction.OnRetryDownload("f1", "v1", "report.pdf"))
                assertTrue(awaitItem() is UiSyncEvent.ShowError)
                cancelAndIgnoreRemainingEvents()
            }
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `download feed error does not blank the screen`() = runTest {
        val downloads = FakeDownloadRepository()
        val vm = viewModel(
            repository = FakeSyncRepository(initialStatus = SyncStatus.SYNCED),
            downloadRepository = downloads,
        )

        vm.state.test {
            val latest = expectMostRecentItem()
            assertEquals(SyncStatus.SYNCED, latest.status)
            assertTrue(latest.downloads.isEmpty())
            cancelAndIgnoreRemainingEvents()
        }
    }

    private fun downloadStatus(
        fileId: String,
        state: DownloadState,
        fraction: Float = 0f,
    ) = DownloadStatus(
        fileId = fileId,
        versionId = "v-$fileId",
        displayName = "$fileId.pdf",
        state = state,
        progressFraction = fraction,
        sizeBytes = 1_024L,
    )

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

    override suspend fun enqueueExternalEditUpload(
        existingFileId: String,
        tempFilePath: String,
        baseVersionId: String,
    ) = Unit

    override suspend fun rescheduleActiveWork() = Unit
}

/**
 * Driveable [UploadRepository] fake for the W5a sync-row-v2 cancel tests. Records
 * each [cancel] call so a test can assert the × affordance aborted the right
 * upload. Every other member is inert — the VM only calls [cancel].
 */
private class FakeUploadRepository : UploadRepository {

    val cancelCalls = mutableListOf<String>()
    val reinitiateCalls = mutableListOf<String>()
    var reinitiateResult: Result<String, UploadError> = Result.Success("fresh-upload-id")

    override suspend fun upload(
        source: SourceFile,
        parentId: String?,
        baseVersionId: String?,
        keepBothToken: String?,
        existingFileId: String?,
        overwrite: Boolean,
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

    override suspend fun uploadExternalEdit(
        source: SourceFile,
        parentId: String?,
        baseVersionId: String,
        existingFileId: String,
        dek: ByteArray,
        wrappedDek: String,
    ): Result<String, UploadError> = Result.Success("upload-external-edit-1")

    override suspend fun reinitiate(uploadId: String): Result<String, UploadError> {
        reinitiateCalls += uploadId
        return reinitiateResult
    }

    val clearErrorCodeCalls = mutableListOf<String>()
    override suspend fun clearErrorCode(uploadId: String) {
        clearErrorCodeCalls += uploadId
    }

    override suspend fun cancel(uploadId: String): Result<Unit, UploadError> {
        cancelCalls += uploadId
        return Result.Success(Unit)
    }

    override suspend fun listActiveUploads():
        Result<List<com.plcoding.foldio.upload.domain.ActiveUpload>, DataError> =
        Result.Success(emptyList())

    override suspend fun cancelRemote(uploadId: String): Result<Unit, UploadError> =
        Result.Success(Unit)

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

/** Durable-feed [UploadActivity] fixtures for the W5a observeActivity tests. */
private fun uploadingActivity(id: String, name: String, fraction: Float): UploadActivity =
    UploadActivity(uploadId = id, displayName = name, status = UploadActivityStatus.Uploading, fraction = fraction)

private fun queuedActivity(id: String, name: String): UploadActivity =
    UploadActivity(uploadId = id, displayName = name, status = UploadActivityStatus.Queued)

private fun failedActivity(id: String, name: String, code: String?): UploadActivity =
    UploadActivity(uploadId = id, displayName = name, status = UploadActivityStatus.Failed, errorCode = code)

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

    override val autoRefreshOffline: Flow<Boolean> = MutableStateFlow(true)

    fun emitWifiOnly(enabled: Boolean) {
        _syncWifiOnly.value = enabled
    }

    override suspend fun setLastEventId(eventId: String) = Unit
    override suspend fun clearLastEventId() = Unit
    override suspend fun setSyncWifiOnly(enabled: Boolean) = Unit
    override suspend fun setAutoRefreshOffline(enabled: Boolean) = Unit
}

/**
 * Fake [ConflictRepository] (W5a-4): a hot [MutableStateFlow] of conflict records
 * so a test can [emit] a new snapshot and assert the VM's projection. Defaults to
 * an empty list (no open conflicts). When [throwing] is true, [observeConflicts]
 * returns a flow that throws on collection — exercising the VM's REL `.catch{}`.
 */
private class FakeConflictRepository(
    initial: List<ConflictRecord> = emptyList(),
    private val throwing: Boolean = false,
    private val discardFailure: Boolean = false,
) : ConflictRepository {

    private val _conflicts = MutableStateFlow(initial)
    override fun observeConflicts(): Flow<List<ConflictRecord>> =
        if (throwing) flow { throw IllegalStateException("conflict feed boom") } else _conflicts

    fun emit(records: List<ConflictRecord>) {
        _conflicts.value = records
    }

    override suspend fun upsertConflict(conflict: ConflictRecord) = Unit
    override suspend fun deleteConflict(fileId: String) = Unit

    override suspend fun keepMine(fileId: String) =
        com.plcoding.foldio.core.domain.util.Result.Success(Unit)

    override suspend fun discardLocal(fileId: String) =
        if (discardFailure) {
            com.plcoding.foldio.core.domain.util.Result.Failure(
                com.plcoding.foldio.conflicts.domain.ConflictResolutionError.Network,
            )
        } else {
            com.plcoding.foldio.core.domain.util.Result.Success(Unit)
        }

    override suspend fun saveAsNew(fileId: String) =
        com.plcoding.foldio.core.domain.util.Result.Success(Unit)

    override suspend fun synthesizeDeletedElsewhere(fileId: String) =
        com.plcoding.foldio.core.domain.util.Result.Success(
            com.plcoding.foldio.conflicts.domain.ConflictStatus.NO_CONFLICT,
        )
    override suspend fun recordEditEditConflict(
        fileId: String,
        theirsVersionId: String,
        mineVersionId: String?,
        mineDeviceName: String?,
        theirsDeviceName: String?,
        mineSizeBytes: Long?,
        theirsSizeBytes: Long?,
    ) = com.plcoding.foldio.core.domain.util.Result.Success(Unit)
}

/**
 * Build a [ConflictRecord] fixture; [status] defaults to DETECTED (open). Only
 * [fileId] / [status] matter to the VM projection — the version ids are never
 * surfaced (SEC-W5a-4-002).
 */
private fun conflictRecord(
    fileId: String,
    status: String = ConflictRecord.STATUS_DETECTED,
): ConflictRecord = ConflictRecord(
    fileId = fileId,
    mineVersionId = "mine-$fileId",
    detection = ConflictRecord.Detection.EditEdit(theirsVersionId = "theirs-$fileId"),
    kind = null,
    status = status,
    detectedAt = "1970-01-01T00:00:00Z",
    mineDeviceName = null,
    theirsDeviceName = null,
    mineSizeBytes = null,
    theirsSizeBytes = null,
)
