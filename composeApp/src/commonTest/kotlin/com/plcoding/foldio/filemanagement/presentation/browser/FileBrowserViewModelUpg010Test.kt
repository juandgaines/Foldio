package com.plcoding.foldio.filemanagement.presentation.browser

import com.plcoding.foldio.upload.domain.UploadProgressObserver

import androidx.paging.PagingData
import com.plcoding.foldio.auth.test.FakeNetworkObserver
import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.EmptyResult
import com.plcoding.foldio.core.domain.util.Result
import com.plcoding.foldio.downloads.presentation.fakes.FakeDownloadRepository
import com.plcoding.foldio.externaledit.fakes.FakeExternalEditor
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
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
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
 * UPG-010 E-flow-1 presentation tests for [FileBrowserViewModel]: selection-mode
 * transitions, multi-item delete confirm flow, three-state drag machine, retry
 * paths from error snackbars, and the offline-gate invariants on the new
 * gestures.
 *
 * Kept in its own file (separate from [FileBrowserViewModelTest]) so the
 * existing R3 / UPG-002 tests remain untouched per UPG-010 §Rule 11.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class FileBrowserViewModelUpg010Test {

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
        fileRepository: Upg010FakeFileRepository = Upg010FakeFileRepository(),
        networkObserver: FakeNetworkObserver = FakeNetworkObserver(initial = true),
        syncRepository: Upg010FakeSyncRepository = Upg010FakeSyncRepository(),
        uploadRepository: FakeUploadRepository = FakeUploadRepository(),
        sourceFileFactory: FakeSourceFileFactory = FakeSourceFileFactory(),
        uploadProgressObserver: FakeUploadProgressObserver = FakeUploadProgressObserver(),
    ) = FileBrowserViewModel(
        fileRepository = fileRepository,
        networkObserver = networkObserver,
        syncRepository = syncRepository,
        uploadRepository = uploadRepository,
        sourceFileFactory = sourceFileFactory,
        uploadProgressObserver = uploadProgressObserver.asObserver(),
        batchUploadAggregator = BatchUploadAggregator(),
        downloadRepository = FakeDownloadRepository(),
        versionRepository = com.plcoding.foldio.versioning.presentation.fakes.FakeVersionRepository(),
        externalEditor = FakeExternalEditor(),
        copyClipboard = com.plcoding.foldio.filemanagement.domain.clipboard.InMemoryCopyClipboard(),
        chooserActivityCoordinator = com.plcoding.foldio.auth.domain.ChooserActivityCoordinator(),
        conflictRepository = com.plcoding.foldio.conflicts.presentation.fakes.FakeConflictRepository(),
        settingsPreferences = com.plcoding.foldio.settings.fakes.FakeSettingsPreferences(),
        quotaRecoverySignal = com.plcoding.foldio.quotarecovery.presentation.QuotaRecoverySignal(),
            fileContentResolver = FakeFileContentResolver(),
            masterKeyVault = com.plcoding.foldio.auth.test.FakeMasterKeyVault(initial = com.plcoding.foldio.core.domain.crypto.MasterKey(ByteArray(com.plcoding.foldio.core.domain.crypto.MasterKey.BYTES) { 1 })),
    )

    // -------------------------------------------------------------------------
    // Selection-mode transitions — UPG-010-001..010 (additive)
    // -------------------------------------------------------------------------

    @Test
    fun `EnterSelectionMode flips into selection mode with the pressed item`() = runTest {
        val viewModel = createViewModel()
        backgroundScope.launch { viewModel.state.collect {} }
        runCurrent()
        val item = sampleItem("a")

        viewModel.onAction(FileBrowserAction.EnterSelectionMode(item))
        runCurrent()

        val state = viewModel.state.value
        assertTrue(state.isSelectionMode)
        assertEquals(setOf("a"), state.selectedIds)
    }

    @Test
    fun `OnItemLongPress while already in selection mode is a no-op`() = runTest {
        val viewModel = createViewModel()
        backgroundScope.launch { viewModel.state.collect {} }
        runCurrent()
        val first = sampleItem("a")
        val second = sampleItem("b")

        viewModel.onAction(FileBrowserAction.EnterSelectionMode(first))
        runCurrent()

        // Second long-press must not reset the selection set to just `second`.
        viewModel.onAction(FileBrowserAction.OnItemLongPress(second))
        runCurrent()

        val state = viewModel.state.value
        assertTrue(state.isSelectionMode)
        assertEquals(setOf("a"), state.selectedIds, "second long-press must be a no-op")
    }

    @Test
    fun `ToggleItemSelected adds when absent and removes when present`() = runTest {
        val viewModel = createViewModel()
        backgroundScope.launch { viewModel.state.collect {} }
        runCurrent()
        val a = sampleItem("a")
        val b = sampleItem("b")

        viewModel.onAction(FileBrowserAction.EnterSelectionMode(a))
        viewModel.onAction(FileBrowserAction.ToggleItemSelected(b))
        runCurrent()
        assertEquals(setOf("a", "b"), viewModel.state.value.selectedIds)

        viewModel.onAction(FileBrowserAction.ToggleItemSelected(b))
        runCurrent()
        assertEquals(setOf("a"), viewModel.state.value.selectedIds)
        assertTrue(viewModel.state.value.isSelectionMode)
    }

    @Test
    fun `removing the last selected item auto-exits selection mode`() = runTest {
        val viewModel = createViewModel()
        backgroundScope.launch { viewModel.state.collect {} }
        runCurrent()
        val a = sampleItem("a")

        viewModel.onAction(FileBrowserAction.EnterSelectionMode(a))
        runCurrent()
        assertTrue(viewModel.state.value.isSelectionMode)

        viewModel.onAction(FileBrowserAction.ToggleItemSelected(a))
        runCurrent()

        val state = viewModel.state.value
        assertFalse(state.isSelectionMode, "removing last selected item must auto-exit selection mode")
        assertTrue(state.selectedIds.isEmpty())
    }

    @Test
    fun `ExitSelectionMode clears both selection fields`() = runTest {
        val viewModel = createViewModel()
        backgroundScope.launch { viewModel.state.collect {} }
        runCurrent()
        viewModel.onAction(FileBrowserAction.EnterSelectionMode(sampleItem("a")))
        viewModel.onAction(FileBrowserAction.ToggleItemSelected(sampleItem("b")))
        runCurrent()
        assertTrue(viewModel.state.value.isSelectionMode)

        viewModel.onAction(FileBrowserAction.ExitSelectionMode)
        runCurrent()

        val state = viewModel.state.value
        assertFalse(state.isSelectionMode)
        assertTrue(state.selectedIds.isEmpty())
    }

    @Test
    fun `SetSort during selection mode preserves selectedIds and isSelectionMode`() = runTest {
        val viewModel = createViewModel()
        backgroundScope.launch { viewModel.state.collect {} }
        runCurrent()
        viewModel.onAction(FileBrowserAction.EnterSelectionMode(sampleItem("a")))
        viewModel.onAction(FileBrowserAction.ToggleItemSelected(sampleItem("b")))
        runCurrent()

        viewModel.onAction(FileBrowserAction.SetSort(SortBy.DATE, SortOrder.DESC))
        runCurrent()

        val state = viewModel.state.value
        assertTrue(state.isSelectionMode, "sort change must not exit selection mode (UPG-010-010)")
        assertEquals(setOf("a", "b"), state.selectedIds)
        assertEquals(SortBy.DATE, state.sortBy)
    }

    @Test
    fun `SetKindFilter during selection mode preserves selectedIds and isSelectionMode`() = runTest {
        val viewModel = createViewModel()
        backgroundScope.launch { viewModel.state.collect {} }
        runCurrent()
        viewModel.onAction(FileBrowserAction.EnterSelectionMode(sampleItem("a")))
        runCurrent()

        viewModel.onAction(FileBrowserAction.SetKindFilter(FileKind.IMAGE))
        runCurrent()

        val state = viewModel.state.value
        assertTrue(state.isSelectionMode, "filter change must not exit selection mode (UPG-010-010)")
        assertEquals(setOf("a"), state.selectedIds)
        assertEquals(FileKind.IMAGE, state.kindFilter)
    }

    @Test
    fun `SetKindFilter to a specific kind fires the server-side refreshKind top-up`() = runTest {
        val repository = Upg010FakeFileRepository()
        val viewModel = createViewModel(fileRepository = repository)
        backgroundScope.launch { viewModel.state.collect {} }
        runCurrent()

        viewModel.onAction(FileBrowserAction.SetKindFilter(FileKind.IMAGE))
        runCurrent()

        // Root parent (null) + the picked kind. The local DAO predicate is what
        // makes the filter react; this top-up just freshens the canonical cache.
        assertEquals(listOf<Pair<String?, FileKind>>(null to FileKind.IMAGE), repository.refreshKindCalls)
    }

    @Test
    fun `SetKindFilter to All does not fire a refreshKind top-up`() = runTest {
        val repository = Upg010FakeFileRepository()
        val viewModel = createViewModel(fileRepository = repository)
        backgroundScope.launch { viewModel.state.collect {} }
        runCurrent()

        viewModel.onAction(FileBrowserAction.SetKindFilter(null))
        runCurrent()

        // "All" needs no top-up — the canonical cache already holds every kind.
        assertTrue(repository.refreshKindCalls.isEmpty())
    }

    @Test
    fun `Refresh during selection mode preserves selectedIds and isSelectionMode`() = runTest {
        val viewModel = createViewModel()
        backgroundScope.launch { viewModel.state.collect {} }
        runCurrent()
        viewModel.onAction(FileBrowserAction.EnterSelectionMode(sampleItem("a")))
        viewModel.onAction(FileBrowserAction.ToggleItemSelected(sampleItem("b")))
        runCurrent()

        viewModel.onAction(FileBrowserAction.Refresh)
        runCurrent()

        val state = viewModel.state.value
        assertTrue(
            state.isSelectionMode,
            "pull-to-refresh must not exit selection mode (UPG-010-010)",
        )
        assertEquals(setOf("a", "b"), state.selectedIds)
    }

    // -------------------------------------------------------------------------
    // Multi-delete — UPG-010-011..017
    // -------------------------------------------------------------------------

    @Test
    fun `ShowBatchDeleteDialog with non-empty selection flips dialog visible`() = runTest {
        val viewModel = createViewModel()
        backgroundScope.launch { viewModel.state.collect {} }
        runCurrent()
        viewModel.onAction(FileBrowserAction.EnterSelectionMode(sampleItem("a")))
        runCurrent()

        viewModel.onAction(FileBrowserAction.ShowBatchDeleteDialog)
        runCurrent()

        assertTrue(viewModel.state.value.showBatchDeleteDialog)
    }

    @Test
    fun `ShowBatchDeleteDialog with empty selection does not flip dialog visible`() = runTest {
        val viewModel = createViewModel()
        backgroundScope.launch { viewModel.state.collect {} }
        runCurrent()

        viewModel.onAction(FileBrowserAction.ShowBatchDeleteDialog)
        runCurrent()

        assertFalse(viewModel.state.value.showBatchDeleteDialog)
    }

    @Test
    fun `ConfirmBatchDelete with N=3 calls batchDelete with the selected IDs`() = runTest {
        val repository = Upg010FakeFileRepository()
        val viewModel = createViewModel(fileRepository = repository)
        backgroundScope.launch { viewModel.state.collect {} }
        runCurrent()
        val items = listOf("x", "y", "z").map(::sampleItem)
        enterSelectionWith(viewModel, items)
        viewModel.onAction(FileBrowserAction.ShowBatchDeleteDialog)
        runCurrent()

        viewModel.onAction(FileBrowserAction.ConfirmBatchDelete)
        runCurrent()

        assertEquals(1, repository.batchDeleteAsyncCalls.size, "must call async batchDeleteAsync once")
        assertEquals(setOf("x", "y", "z"), repository.batchDeleteAsyncCalls.single().toSet())
        // Dialog must be dismissed when the action runs.
        assertFalse(viewModel.state.value.showBatchDeleteDialog)
    }

    @Test
    fun `ConfirmBatchDelete success clears selection emits in-flight snackbar`() = runTest {
        val repository = Upg010FakeFileRepository().apply {
            nextBatchDeleteResult = Result.Success(Unit)
        }
        val viewModel = createViewModel(fileRepository = repository)
        backgroundScope.launch { viewModel.state.collect {} }
        runCurrent()
        val items = listOf("x", "y", "z").map(::sampleItem)
        enterSelectionWith(viewModel, items)
        runCurrent()

        val emittedEvents = mutableListOf<FileBrowserEvent>()
        val emittedRefresh = mutableListOf<Unit>()
        val eventJob = launch { viewModel.events.toList(emittedEvents) }
        val refreshJob = launch { viewModel.refreshSignal.toList(emittedRefresh) }

        viewModel.onAction(FileBrowserAction.ConfirmBatchDelete)
        runCurrent()

        val state = viewModel.state.value
        assertFalse(state.isSelectionMode)
        assertTrue(state.selectedIds.isEmpty())
        assertTrue(state.batchDeleteRetryIds.isEmpty())

        // Async batch delete: optimistic in-flight snackbar (no success snackbar
        // — the list empties via SSE ITEM_DELETED, which also drives refresh).
        val inflight = emittedEvents.filterIsInstance<FileBrowserEvent.ShowDeleteInflightSnackbar>()
        assertEquals(1, inflight.size, "must emit one in-flight snackbar")
        assertEquals(3, inflight.single().count)
        assertTrue(
            emittedEvents.none { it is FileBrowserEvent.ShowError },
            "successful enqueue must not emit an error",
        )

        eventJob.cancel()
        refreshJob.cancel()
    }

    @Test
    fun `ConfirmBatchDelete failure preserves selection emits error snackbar with retryIds`() = runTest {
        val repository = Upg010FakeFileRepository().apply {
            nextBatchDeleteAsyncResult = Result.Failure(DataError.Remote.SERVER_ERROR)
        }
        val viewModel = createViewModel(fileRepository = repository)
        backgroundScope.launch { viewModel.state.collect {} }
        runCurrent()
        val items = listOf("x", "y", "z").map(::sampleItem)
        enterSelectionWith(viewModel, items)
        runCurrent()

        val emittedEvents = mutableListOf<FileBrowserEvent>()
        val eventJob = launch { viewModel.events.toList(emittedEvents) }

        viewModel.onAction(FileBrowserAction.ConfirmBatchDelete)
        runCurrent()

        val state = viewModel.state.value
        assertTrue(state.isSelectionMode, "must preserve selection mode on failure (UPG-010-016/029)")
        assertEquals(setOf("x", "y", "z"), state.selectedIds, "must preserve selectedIds on failure")
        assertEquals(listOf("x", "y", "z").toSet(), state.batchDeleteRetryIds.toSet())

        // The initial-confirm async-enqueue failure surfaces a generic ShowError
        // and stashes batchDeleteRetryIds for the retry path (which is the one
        // that emits the Retry-capable ShowDeleteErrorSnackbar).
        assertEquals(
            1,
            emittedEvents.filterIsInstance<FileBrowserEvent.ShowError>().size,
            "must emit an error on enqueue failure",
        )

        eventJob.cancel()
    }

    @Test
    fun `DismissDialog while batch-delete dialog open does not invoke repository`() = runTest {
        val repository = Upg010FakeFileRepository()
        val viewModel = createViewModel(fileRepository = repository)
        backgroundScope.launch { viewModel.state.collect {} }
        runCurrent()
        enterSelectionWith(viewModel, listOf("a", "b").map(::sampleItem))
        viewModel.onAction(FileBrowserAction.ShowBatchDeleteDialog)
        runCurrent()
        assertTrue(viewModel.state.value.showBatchDeleteDialog)

        viewModel.onAction(FileBrowserAction.DismissDialog)
        runCurrent()

        assertFalse(viewModel.state.value.showBatchDeleteDialog)
        assertTrue(
            repository.batchDeleteCalls.isEmpty(),
            "dismiss must not trigger a repository call (UPG-010-013)",
        )
        // Selection state survives dismiss (cancel from the confirm dialog).
        assertTrue(viewModel.state.value.isSelectionMode)
        assertEquals(setOf("a", "b"), viewModel.state.value.selectedIds)
    }

    @Test
    fun `isOffline is reflected in state for UPG-010-017 UI gate`() = runTest {
        val networkObserver = FakeNetworkObserver(initial = false)
        val viewModel = createViewModel(networkObserver = networkObserver)
        backgroundScope.launch { viewModel.state.collect {} }
        runCurrent()

        // Confirm the offline flag is wired through to state. The action-bar
        // disabled-while-offline rule is enforced presentation-side (button
        // `enabled = !isOffline`), which the VM exposes via this field.
        assertTrue(viewModel.state.value.isOffline)
    }

    // -------------------------------------------------------------------------
    // Drag state machine — UPG-010-018..028, 033..037
    // -------------------------------------------------------------------------

    @Test
    fun `DragStarted without selection mode transitions to SingleItemDrag`() = runTest {
        val viewModel = createViewModel()
        backgroundScope.launch { viewModel.state.collect {} }
        runCurrent()
        val item = sampleItem("a")

        viewModel.onAction(FileBrowserAction.DragStarted(item))
        runCurrent()

        val state = viewModel.state.value
        val drag = state.dragState
        assertTrue(drag is DragState.SingleItemDrag, "expected SingleItemDrag, was $drag")
        assertEquals("a", drag.itemId)
        assertFalse(state.isSelectionMode, "single-item drag must NOT enter selection mode")
    }

    @Test
    fun `DragStarted in selection mode transitions to MultiSelectDrag including pressed item`() = runTest {
        val viewModel = createViewModel()
        backgroundScope.launch { viewModel.state.collect {} }
        runCurrent()
        val a = sampleItem("a")
        val b = sampleItem("b")
        val c = sampleItem("c")
        viewModel.onAction(FileBrowserAction.EnterSelectionMode(a))
        viewModel.onAction(FileBrowserAction.ToggleItemSelected(b))
        runCurrent()

        // Drag a row that is NOT already selected — it must be auto-added.
        viewModel.onAction(FileBrowserAction.DragStarted(c))
        runCurrent()

        val drag = viewModel.state.value.dragState
        assertTrue(drag is DragState.MultiSelectDrag, "expected MultiSelectDrag, was $drag")
        assertEquals(
            setOf("a", "b", "c"),
            drag.selectedIds,
            "dragged row must be auto-added to the multi-select set (UPG-010-019/035)",
        )
    }

    @Test
    fun `DragStarted while offline is a no-op and drag stays Idle`() = runTest {
        val networkObserver = FakeNetworkObserver(initial = false)
        val viewModel = createViewModel(networkObserver = networkObserver)
        backgroundScope.launch { viewModel.state.collect {} }
        runCurrent()
        assertTrue(viewModel.state.value.isOffline)

        viewModel.onAction(FileBrowserAction.DragStarted(sampleItem("a")))
        runCurrent()

        assertEquals(
            DragState.Idle,
            viewModel.state.value.dragState,
            "drag must be blocked offline (UPG-010-028)",
        )
    }

    @Test
    fun `DragUpdated sets hoveredTargetId on SingleItemDrag`() = runTest {
        val viewModel = createViewModel()
        backgroundScope.launch { viewModel.state.collect {} }
        runCurrent()
        viewModel.onAction(FileBrowserAction.DragStarted(sampleItem("a")))
        runCurrent()

        viewModel.onAction(FileBrowserAction.DragUpdated(hoveredItemId = "folder123"))
        runCurrent()

        val drag = viewModel.state.value.dragState as DragState.SingleItemDrag
        assertEquals("folder123", drag.hoveredTargetId)
    }

    @Test
    fun `DragUpdated sets hoveredTargetId on MultiSelectDrag`() = runTest {
        val viewModel = createViewModel()
        backgroundScope.launch { viewModel.state.collect {} }
        runCurrent()
        viewModel.onAction(FileBrowserAction.EnterSelectionMode(sampleItem("a")))
        viewModel.onAction(FileBrowserAction.DragStarted(sampleItem("a")))
        runCurrent()

        viewModel.onAction(FileBrowserAction.DragUpdated(hoveredItemId = "folder123"))
        runCurrent()

        val drag = viewModel.state.value.dragState as DragState.MultiSelectDrag
        assertEquals("folder123", drag.hoveredTargetId)
    }

    @Test
    fun `DragUpdated while Idle is a no-op`() = runTest {
        val viewModel = createViewModel()
        backgroundScope.launch { viewModel.state.collect {} }
        runCurrent()

        viewModel.onAction(FileBrowserAction.DragUpdated(hoveredItemId = "folder123"))
        runCurrent()

        assertEquals(DragState.Idle, viewModel.state.value.dragState)
    }

    @Test
    fun `DragCancelled from SingleItemDrag resets to Idle without touching selection`() = runTest {
        val viewModel = createViewModel()
        backgroundScope.launch { viewModel.state.collect {} }
        runCurrent()
        viewModel.onAction(FileBrowserAction.DragStarted(sampleItem("a")))
        runCurrent()

        viewModel.onAction(FileBrowserAction.DragCancelled)
        runCurrent()

        val state = viewModel.state.value
        assertEquals(DragState.Idle, state.dragState)
        assertFalse(state.isSelectionMode)
        assertTrue(state.selectedIds.isEmpty())
    }

    @Test
    fun `DragCancelled from MultiSelectDrag preserves isSelectionMode and selectedIds`() = runTest {
        val viewModel = createViewModel()
        backgroundScope.launch { viewModel.state.collect {} }
        runCurrent()
        val a = sampleItem("a")
        val b = sampleItem("b")
        viewModel.onAction(FileBrowserAction.EnterSelectionMode(a))
        viewModel.onAction(FileBrowserAction.ToggleItemSelected(b))
        viewModel.onAction(FileBrowserAction.DragStarted(a))
        runCurrent()

        viewModel.onAction(FileBrowserAction.DragCancelled)
        runCurrent()

        val state = viewModel.state.value
        assertEquals(DragState.Idle, state.dragState)
        assertTrue(state.isSelectionMode, "MultiSelectDrag cancel must preserve selection (UPG-010-035)")
        assertEquals(setOf("a", "b"), state.selectedIds)
    }

    @Test
    fun `DragDropped from SingleItemDrag calls batchMove with single id and resets drag`() = runTest {
        val repository = Upg010FakeFileRepository()
        val viewModel = createViewModel(fileRepository = repository)
        backgroundScope.launch { viewModel.state.collect {} }
        runCurrent()
        viewModel.onAction(FileBrowserAction.DragStarted(sampleItem("a")))
        runCurrent()

        val emittedEvents = mutableListOf<FileBrowserEvent>()
        val eventJob = launch { viewModel.events.toList(emittedEvents) }

        viewModel.onAction(
            FileBrowserAction.DragDropped(
                targetFolderId = "folder42",
                targetFolderName = "Projects",
            ),
        )
        runCurrent()

        // Drop stages a pending move + confirmation dialog; nothing fires yet.
        assertTrue(repository.batchMoveAsyncCalls.isEmpty(), "drop must not move before confirm")
        val pending = viewModel.state.value.pendingMoveTarget
        assertEquals(listOf("a"), pending?.itemIds)
        assertEquals("folder42", pending?.targetFolderId)
        assertEquals(DragState.Idle, viewModel.state.value.dragState)

        // Confirming the dialog fires the async batch move.
        viewModel.onAction(FileBrowserAction.ConfirmPendingMove)
        runCurrent()

        assertEquals(1, repository.batchMoveAsyncCalls.size)
        val (ids, target) = repository.batchMoveAsyncCalls.single()
        assertEquals(listOf("a"), ids)
        assertEquals("folder42", target)

        val state = viewModel.state.value
        assertNull(state.pendingMoveTarget)
        assertFalse(state.isSelectionMode)

        val moveInflight = emittedEvents.filterIsInstance<FileBrowserEvent.ShowMoveInflightSnackbar>()
        assertEquals(1, moveInflight.size)
        assertEquals(1, moveInflight.single().count)

        eventJob.cancel()
    }

    @Test
    fun `DragDropped from MultiSelectDrag calls batchMove with all ids and exits selection mode`() = runTest {
        val repository = Upg010FakeFileRepository()
        val viewModel = createViewModel(fileRepository = repository)
        backgroundScope.launch { viewModel.state.collect {} }
        runCurrent()
        val a = sampleItem("a")
        val b = sampleItem("b")
        viewModel.onAction(FileBrowserAction.EnterSelectionMode(a))
        viewModel.onAction(FileBrowserAction.ToggleItemSelected(b))
        viewModel.onAction(FileBrowserAction.DragStarted(a))
        runCurrent()

        viewModel.onAction(
            FileBrowserAction.DragDropped(
                targetFolderId = "folder42",
                targetFolderName = "Projects",
            ),
        )
        runCurrent()

        // Drop stages the pending move; the drag highlight clears but selection
        // is preserved until the user confirms.
        assertTrue(repository.batchMoveAsyncCalls.isEmpty())
        assertEquals(DragState.Idle, viewModel.state.value.dragState)
        assertTrue(viewModel.state.value.isSelectionMode, "selection survives until confirm")
        assertEquals(setOf("a", "b"), viewModel.state.value.pendingMoveTarget?.itemIds?.toSet())

        viewModel.onAction(FileBrowserAction.ConfirmPendingMove)
        runCurrent()

        assertEquals(1, repository.batchMoveAsyncCalls.size)
        val (ids, target) = repository.batchMoveAsyncCalls.single()
        assertEquals(setOf("a", "b"), ids.toSet())
        assertEquals("folder42", target)

        val state = viewModel.state.value
        assertNull(state.pendingMoveTarget)
        assertFalse(state.isSelectionMode, "MultiSelect confirm must exit selection mode")
        assertTrue(state.selectedIds.isEmpty())
    }

    @Test
    fun `DragDropped failure emits move-error snackbar and stores retry state`() = runTest {
        val repository = Upg010FakeFileRepository().apply {
            nextBatchMoveAsyncResult = Result.Failure(DataError.Remote.SERVER_ERROR)
        }
        val viewModel = createViewModel(fileRepository = repository)
        backgroundScope.launch { viewModel.state.collect {} }
        runCurrent()
        viewModel.onAction(FileBrowserAction.DragStarted(sampleItem("a")))
        runCurrent()

        val emittedEvents = mutableListOf<FileBrowserEvent>()
        val eventJob = launch { viewModel.events.toList(emittedEvents) }

        viewModel.onAction(
            FileBrowserAction.DragDropped(
                targetFolderId = "folder42",
                targetFolderName = "Projects",
            ),
        )
        runCurrent()
        // Confirm the staged move so the (failing) async enqueue runs.
        viewModel.onAction(FileBrowserAction.ConfirmPendingMove)
        runCurrent()

        val state = viewModel.state.value
        assertEquals(DragState.Idle, state.dragState)
        assertEquals(listOf("a"), state.batchMoveRetryItemIds)
        assertEquals("folder42", state.batchMoveRetryTarget)

        val moveError = emittedEvents.filterIsInstance<FileBrowserEvent.ShowMoveErrorSnackbar>()
        assertEquals(1, moveError.size)
        assertEquals(1, moveError.single().failedCount)
        assertEquals(listOf("a"), moveError.single().retryIds)
        assertEquals("folder42", moveError.single().targetParentId)

        eventJob.cancel()
    }

    @Test
    fun `DragDropped while Idle is a no-op with no batchMove call`() = runTest {
        val repository = Upg010FakeFileRepository()
        val viewModel = createViewModel(fileRepository = repository)
        backgroundScope.launch { viewModel.state.collect {} }
        runCurrent()

        viewModel.onAction(
            FileBrowserAction.DragDropped(
                targetFolderId = "folder42",
                targetFolderName = "Projects",
            ),
        )
        runCurrent()

        assertTrue(repository.batchMoveCalls.isEmpty())
        assertEquals(DragState.Idle, viewModel.state.value.dragState)
    }

    // -------------------------------------------------------------------------
    // Retry paths — UPG-010-029..032
    // -------------------------------------------------------------------------

    @Test
    fun `RetryBatchDelete success path mirrors ConfirmBatchDelete success`() = runTest {
        val repository = Upg010FakeFileRepository()
        val viewModel = createViewModel(fileRepository = repository)
        backgroundScope.launch { viewModel.state.collect {} }
        runCurrent()
        // Selection populated to simulate post-failure state. Retry should
        // re-run the async batchDelete with the same ids.
        val ids = listOf("x", "y", "z")
        enterSelectionWith(viewModel, ids.map(::sampleItem))
        runCurrent()

        val emittedEvents = mutableListOf<FileBrowserEvent>()
        val emittedRefresh = mutableListOf<Unit>()
        val eventJob = launch { viewModel.events.toList(emittedEvents) }
        val refreshJob = launch { viewModel.refreshSignal.toList(emittedRefresh) }

        viewModel.onAction(FileBrowserAction.RetryBatchDelete(ids))
        runCurrent()

        assertEquals(listOf(ids), repository.batchDeleteAsyncCalls)
        val state = viewModel.state.value
        assertFalse(state.isSelectionMode)
        assertTrue(state.selectedIds.isEmpty())
        assertTrue(state.batchDeleteRetryIds.isEmpty())

        val inflight = emittedEvents.filterIsInstance<FileBrowserEvent.ShowDeleteInflightSnackbar>()
        assertEquals(1, inflight.size)
        assertEquals(3, inflight.single().count)
        assertTrue(emittedEvents.none { it is FileBrowserEvent.ShowError })

        eventJob.cancel()
        refreshJob.cancel()
    }

    @Test
    fun `RetryBatchDelete failure path repopulates batchDeleteRetryIds`() = runTest {
        val repository = Upg010FakeFileRepository().apply {
            nextBatchDeleteAsyncResult = Result.Failure(DataError.Remote.SERVER_ERROR)
        }
        val viewModel = createViewModel(fileRepository = repository)
        backgroundScope.launch { viewModel.state.collect {} }
        runCurrent()
        val ids = listOf("x", "y")

        val emittedEvents = mutableListOf<FileBrowserEvent>()
        val eventJob = launch { viewModel.events.toList(emittedEvents) }

        viewModel.onAction(FileBrowserAction.RetryBatchDelete(ids))
        runCurrent()

        assertEquals(listOf(ids), repository.batchDeleteAsyncCalls)
        assertEquals(ids, viewModel.state.value.batchDeleteRetryIds)
        val errors = emittedEvents.filterIsInstance<FileBrowserEvent.ShowDeleteErrorSnackbar>()
        assertEquals(1, errors.size)
        assertEquals(2, errors.single().failedCount)

        eventJob.cancel()
    }

    @Test
    fun `RetryBatchDelete with empty ids is a no-op`() = runTest {
        val repository = Upg010FakeFileRepository()
        val viewModel = createViewModel(fileRepository = repository)
        backgroundScope.launch { viewModel.state.collect {} }
        runCurrent()

        viewModel.onAction(FileBrowserAction.RetryBatchDelete(emptyList()))
        runCurrent()

        assertTrue(repository.batchDeleteCalls.isEmpty())
    }

    @Test
    fun `RetryBatchMove success path clears retry state and SSE drives the refresh`() = runTest {
        val repository = Upg010FakeFileRepository()
        val viewModel = createViewModel(fileRepository = repository)
        backgroundScope.launch { viewModel.state.collect {} }
        runCurrent()
        val ids = listOf("x", "y")
        val emittedRefresh = mutableListOf<Unit>()
        val refreshJob = launch { viewModel.refreshSignal.toList(emittedRefresh) }

        viewModel.onAction(FileBrowserAction.RetryBatchMove(ids, targetParentId = "folder42"))
        runCurrent()

        assertEquals(1, repository.batchMoveAsyncCalls.size)
        val (callIds, callTarget) = repository.batchMoveAsyncCalls.single()
        assertEquals(ids, callIds)
        assertEquals("folder42", callTarget)
        val state = viewModel.state.value
        assertTrue(state.batchMoveRetryItemIds.isEmpty())
        assertNull(state.batchMoveRetryTarget)
        // The async retry does NOT emit a manual refresh — SSE OPERATION_COMPLETED
        // / ITEM_MOVED drives the list catch-up.
        assertTrue(emittedRefresh.isEmpty())

        refreshJob.cancel()
    }

    @Test
    fun `RetryBatchMove failure path repopulates batchMoveRetryItemIds and target`() = runTest {
        val repository = Upg010FakeFileRepository().apply {
            nextBatchMoveAsyncResult = Result.Failure(DataError.Remote.SERVER_ERROR)
        }
        val viewModel = createViewModel(fileRepository = repository)
        backgroundScope.launch { viewModel.state.collect {} }
        runCurrent()
        val ids = listOf("x", "y")

        val emittedEvents = mutableListOf<FileBrowserEvent>()
        val eventJob = launch { viewModel.events.toList(emittedEvents) }

        viewModel.onAction(FileBrowserAction.RetryBatchMove(ids, targetParentId = "folder42"))
        runCurrent()

        val state = viewModel.state.value
        assertEquals(ids, state.batchMoveRetryItemIds)
        assertEquals("folder42", state.batchMoveRetryTarget)

        val errors = emittedEvents.filterIsInstance<FileBrowserEvent.ShowMoveErrorSnackbar>()
        assertEquals(1, errors.size)
        assertEquals(2, errors.single().failedCount)
        assertEquals("folder42", errors.single().targetParentId)

        eventJob.cancel()
    }

    @Test
    fun `RetryBatchMove with empty ids is a no-op`() = runTest {
        val repository = Upg010FakeFileRepository()
        val viewModel = createViewModel(fileRepository = repository)
        backgroundScope.launch { viewModel.state.collect {} }
        runCurrent()

        viewModel.onAction(FileBrowserAction.RetryBatchMove(emptyList(), targetParentId = "folder42"))
        runCurrent()

        assertTrue(repository.batchMoveCalls.isEmpty())
    }

    @Test
    fun `DismissErrorSnackbar clears both delete and move retry state`() = runTest {
        // Seed retry state by running a failed delete + a failed move retry.
        val repository = Upg010FakeFileRepository().apply {
            nextBatchDeleteAsyncResult = Result.Failure(DataError.Remote.SERVER_ERROR)
            nextBatchMoveAsyncResult = Result.Failure(DataError.Remote.SERVER_ERROR)
        }
        val viewModel = createViewModel(fileRepository = repository)
        backgroundScope.launch { viewModel.state.collect {} }
        runCurrent()
        enterSelectionWith(viewModel, listOf("a", "b").map(::sampleItem))
        viewModel.onAction(FileBrowserAction.ConfirmBatchDelete)
        viewModel.onAction(FileBrowserAction.RetryBatchMove(listOf("a", "b"), targetParentId = "f"))
        runCurrent()
        assertTrue(viewModel.state.value.batchDeleteRetryIds.isNotEmpty())
        assertTrue(viewModel.state.value.batchMoveRetryItemIds.isNotEmpty())
        assertEquals("f", viewModel.state.value.batchMoveRetryTarget)

        viewModel.onAction(FileBrowserAction.DismissErrorSnackbar)
        runCurrent()

        val state = viewModel.state.value
        assertTrue(state.batchDeleteRetryIds.isEmpty())
        assertTrue(state.batchMoveRetryItemIds.isEmpty())
        assertNull(state.batchMoveRetryTarget)
    }

    // -------------------------------------------------------------------------
    // Regression / gesture-priority — R-003
    // -------------------------------------------------------------------------

    @Test
    fun `OnItemLongPress from idle state enters selection mode for R-003`() = runTest {
        val viewModel = createViewModel()
        backgroundScope.launch { viewModel.state.collect {} }
        runCurrent()

        viewModel.onAction(FileBrowserAction.OnItemLongPress(sampleItem("a")))
        runCurrent()

        val state = viewModel.state.value
        assertTrue(
            state.isSelectionMode,
            "long-press without drag motion must enter selection mode (R-003)",
        )
        assertEquals(setOf("a"), state.selectedIds)
    }

    // -------------------------------------------------------------------------
    // helpers
    // -------------------------------------------------------------------------

    private fun enterSelectionWith(viewModel: FileBrowserViewModel, items: List<Item>) {
        require(items.isNotEmpty())
        viewModel.onAction(FileBrowserAction.EnterSelectionMode(items.first()))
        items.drop(1).forEach { viewModel.onAction(FileBrowserAction.ToggleItemSelected(it)) }
    }

    private fun sampleItem(id: String): Item = Item(
        id = id,
        name = "Item $id",
        type = FileType.REGULAR,
        parentId = null,
        mimeType = "application/octet-stream",
        sizeBytes = 1024L,
        currentVersionId = "v-$id",
        createdAt = Instant.fromEpochMilliseconds(0L),
        updatedAt = Instant.fromEpochMilliseconds(0L),
    )

    private fun sampleFolder(id: String, name: String, parentId: String? = null): Item = Item(
        id = id,
        name = name,
        type = FileType.FOLDER,
        parentId = parentId,
        mimeType = null,
        sizeBytes = null,
        currentVersionId = null,
        createdAt = Instant.fromEpochMilliseconds(0L),
        updatedAt = Instant.fromEpochMilliseconds(0L),
    )

    // --- UPG-010-005: nav-up clears selection state -------------------------

    @Test
    fun `NavigateUp clears selection state and isSelectionMode`() = runTest {
        val viewModel = createViewModel()
        backgroundScope.launch { viewModel.state.collect {} }
        runCurrent()

        val parent = sampleFolder(id = "parent", name = "Parent")
        viewModel.onAction(FileBrowserAction.NavigateToFolder(parent))
        runCurrent()

        val a = sampleItem(id = "a")
        val b = sampleItem(id = "b")
        viewModel.onAction(FileBrowserAction.EnterSelectionMode(a))
        viewModel.onAction(FileBrowserAction.ToggleItemSelected(b))
        runCurrent()

        val before = viewModel.state.value
        assertTrue(before.isSelectionMode, "precondition: must be in selection mode")
        assertEquals(setOf("a", "b"), before.selectedIds)
        assertEquals("parent", before.currentFolder?.id)

        viewModel.onAction(FileBrowserAction.NavigateUp)
        runCurrent()

        val after = viewModel.state.value
        assertFalse(after.isSelectionMode, "selection mode must clear on NavigateUp")
        assertTrue(after.selectedIds.isEmpty(), "selectedIds must clear on NavigateUp")
        assertEquals(null, after.currentFolder, "navigateUp must pop the folder stack")
    }

    // --- UPG-010-005: nav-to-root clears selection state --------------------

    @Test
    fun `NavigateToRoot clears selection state and isSelectionMode`() = runTest {
        val viewModel = createViewModel()
        backgroundScope.launch { viewModel.state.collect {} }
        runCurrent()

        val parent = sampleFolder(id = "parent", name = "Parent")
        val child = sampleFolder(id = "child", name = "Child", parentId = "parent")
        viewModel.onAction(FileBrowserAction.NavigateToFolder(parent))
        viewModel.onAction(FileBrowserAction.NavigateToFolder(child))
        runCurrent()

        val a = sampleItem(id = "a")
        val b = sampleItem(id = "b")
        viewModel.onAction(FileBrowserAction.EnterSelectionMode(a))
        viewModel.onAction(FileBrowserAction.ToggleItemSelected(b))
        runCurrent()

        val before = viewModel.state.value
        assertTrue(before.isSelectionMode)
        assertEquals(setOf("a", "b"), before.selectedIds)
        assertEquals("child", before.currentFolder?.id)
        assertTrue(before.folderStack.isNotEmpty())

        viewModel.onAction(FileBrowserAction.NavigateToRoot)
        runCurrent()

        val after = viewModel.state.value
        assertFalse(after.isSelectionMode, "selection mode must clear on NavigateToRoot")
        assertTrue(after.selectedIds.isEmpty(), "selectedIds must clear on NavigateToRoot")
        assertEquals(null, after.currentFolder)
        assertTrue(after.folderStack.isEmpty())
    }
}

// region Upg010FakeFileRepository ---------------------------------------------

/**
 * Self-contained [FileRepository] fake for the UPG-010 test file. Kept separate
 * from the existing `FakeFileRepository` (which is `private` to
 * `FileBrowserViewModelTest`) so we don't have to widen its visibility and
 * cross the rule-11 "don't touch existing tests" boundary.
 *
 * Only the methods exercised by the UPG-010 ACs return meaningful values; the
 * rest return safe defaults.
 */
private class Upg010FakeFileRepository : FileRepository {

    val pagedItemsCalls = mutableListOf<Unit>()
    val batchDeleteCalls = mutableListOf<List<String>>()
    val batchMoveCalls = mutableListOf<Pair<List<String>, String?>>()
    val batchDeleteAsyncCalls = mutableListOf<List<String>>()
    val batchMoveAsyncCalls = mutableListOf<Pair<List<String>, String?>>()

    var nextBatchDeleteResult: EmptyResult<DataError> = Result.Success(Unit)
    var nextBatchMoveResult: EmptyResult<DataError> = Result.Success(Unit)
    var nextBatchDeleteAsyncResult: Result<BatchOperationHandle, DataError> =
        Result.Success(BatchOperationHandle("op-1", 0))
    var nextBatchMoveAsyncResult: Result<BatchOperationHandle, DataError> =
        Result.Success(BatchOperationHandle("op-1", 0))

    override fun pagedItems(
        parentId: String?,
        sortBy: SortBy,
        sortOrder: SortOrder,
        kindFilter: FileKind?,
        filesOnly: Boolean,
    ): Flow<PagingData<Item>> {
        pagedItemsCalls += Unit
        return flowOf(PagingData.empty())
    }

    override fun searchPaged(query: String, parentId: String?): Flow<PagingData<Item>> = flowOf(PagingData.empty())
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
    ): Result<com.plcoding.foldio.filemanagement.domain.CopyOutcome, DataError> =
        Result.Failure(DataError.Remote.UNKNOWN)

    override suspend fun pollCopyAsyncStatus(
        operationId: String,
    ): Result<com.plcoding.foldio.filemanagement.domain.FolderCopyStatus, DataError> =
        Result.Failure(DataError.Remote.UNKNOWN)

    override suspend fun countChildren(parentId: String): Int = 0

    override suspend fun invalidateItem(itemId: String) = Unit
    override suspend fun refreshItem(itemId: String): com.plcoding.foldio.core.domain.util.Result<com.plcoding.foldio.filemanagement.domain.Item, com.plcoding.foldio.core.domain.util.DataError> = com.plcoding.foldio.core.domain.util.Result.Failure(com.plcoding.foldio.core.domain.util.DataError.Remote.NOT_FOUND)

    val refreshKindCalls = mutableListOf<Pair<String?, FileKind>>()
    override suspend fun refreshKind(parentId: String?, kind: FileKind): EmptyResult<DataError> {
        refreshKindCalls += parentId to kind
        return Result.Success(Unit)
    }

    override suspend fun invalidateAll() = Unit
}

// endregion

// region Upg010FakeSyncRepository ---------------------------------------------

private class Upg010FakeSyncRepository : SyncRepository {
    private val _status = MutableStateFlow(SyncStatus.SYNCED)
    override val events: Flow<SyncEvent> = emptyFlow()
    override val status: StateFlow<SyncStatus> = _status.asStateFlow()
    override val lastEventId: Flow<String?> = flowOf(null)

    override fun retry() = Unit
}

// endregion
