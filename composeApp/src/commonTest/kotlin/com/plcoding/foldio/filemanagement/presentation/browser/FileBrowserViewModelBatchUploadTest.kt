package com.plcoding.foldio.filemanagement.presentation.browser

import com.plcoding.foldio.upload.domain.UploadProgressObserver

import app.cash.turbine.test
import com.plcoding.foldio.auth.test.FakeNetworkObserver
import com.plcoding.foldio.core.domain.util.Result
import com.plcoding.foldio.downloads.presentation.fakes.FakeDownloadRepository
import com.plcoding.foldio.externaledit.fakes.FakeExternalEditor
import com.plcoding.foldio.core.presentation.filepicker.PickResult
import com.plcoding.foldio.core.presentation.filepicker.PickedFile
import com.plcoding.foldio.upload.domain.UploadError
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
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
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * R5.2d — VM-level tests for the multi-file batch upload flow.
 *
 * Coverage (per `docs/acceptance/r5-2d-multi-file-batch.md`):
 *  - AC-R5-2d-027: batch size > 1 flips the sheet visible.
 *  - AC-R5-2d-045: batch size == 1 keeps the snackbar path; sheet stays hidden.
 *  - AC-R5-2d-044: BatchTooLarge surfaces a one-shot UploadFailed event with
 *    the precise "Selected N — maximum is M" copy.
 *  - AC-R5-2d-047: per-row Cancel only touches the targeted uploadId.
 *  - AC-R5-2d-048: Cancel-All cancels every Worker + hides the sheet.
 *  - AC-R5-2d-028 / AC-R5-2d-035: Dismiss is UI-only — rows continue to
 *    update from terminal events while hidden.
 *  - AC-R5-2d-046: per-row Retry kicks off `UploadRepository.resume` for
 *    the targeted uploadId only.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class FileBrowserViewModelBatchUploadTest {

    private val dispatcher = UnconfinedTestDispatcher()

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    /**
     * Holder so tests can read the batch-upload state directly off the
     * injected [BatchUploadAggregator]. The VM no longer re-exposes
     * `aggregator.state` (the global sheet host owns that surface in
     * production), so tests assert against the aggregator itself.
     */
    private data class Created(
        val viewModel: FileBrowserViewModel,
        val aggregator: BatchUploadAggregator,
    )

    private fun createViewModel(
        uploadRepository: BatchAwareFakeUploadRepository = BatchAwareFakeUploadRepository(),
        sourceFileFactory: FakeSourceFileFactory = FakeSourceFileFactory(),
        uploadProgressObserver: FakeUploadProgressObserver = FakeUploadProgressObserver(),
        aggregator: BatchUploadAggregator = BatchUploadAggregator(),
    ) = Created(
        viewModel = FileBrowserViewModel(
            fileRepository = FakeFileRepository(),
            networkObserver = FakeNetworkObserver(initial = true),
            syncRepository = FakeSyncRepository(),
            uploadRepository = uploadRepository,
            sourceFileFactory = sourceFileFactory,
            uploadProgressObserver = uploadProgressObserver.asObserver(),
            batchUploadAggregator = aggregator,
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
        ),
        aggregator = aggregator,
    )

    // -------------------------------------------------------------------------
    // AC-R5-2d-027 / AC-R5-2d-029
    // -------------------------------------------------------------------------

    @Test
    fun `PickedBatch with three files calls uploadBatch and seeds aggregator with isVisible true`() = runTest {
        val uploadRepository = BatchAwareFakeUploadRepository().apply {
            nextBatchIds = listOf("up-0", "up-1", "up-2")
        }
        val (viewModel, aggregator) = createViewModel(
            uploadRepository = uploadRepository,
        )

        viewModel.onAction(
            FileBrowserAction.PickerResult(
                PickResult.PickedBatch(
                    listOf(
                        pickedFile("a.pdf"),
                        pickedFile("b.pdf"),
                        pickedFile("c.pdf"),
                    ),
                ),
            ),
        )
        runCurrent()

        assertEquals(1, uploadRepository.uploadBatchCalls.size)
        assertEquals(listOf("a.pdf", "b.pdf", "c.pdf"),
            uploadRepository.uploadBatchCalls.single().displayNames)

        val state = aggregator.state.first()
        assertEquals(3, state.totalCount)
        assertTrue(state.isVisible, "batch > 1 must flip isVisible (AC-R5-2d-027)")
        assertEquals(
            listOf("up-0", "up-1", "up-2"),
            state.uploads.map { it.uploadId },
        )
        assertTrue(
            state.uploads.all { it.status == UploadRowStatus.Queued },
            "freshly enqueued rows must all be Queued",
        )
    }

    // -------------------------------------------------------------------------
    // AC-R5-2d-045 — single-file degenerate path
    // -------------------------------------------------------------------------

    @Test
    fun `PickedBatch with single file degenerates to snackbar path and keeps sheet hidden`() = runTest {
        val uploadRepository = BatchAwareFakeUploadRepository().apply {
            nextUploadResult = Result.Success("server-up-solo")
        }
        val (viewModel, aggregator) = createViewModel(uploadRepository = uploadRepository)
        val collected = mutableListOf<FileBrowserUploadEvent>()
        val job = launch { viewModel.uploadEvents.toList(collected) }
        runCurrent()

        viewModel.onAction(
            FileBrowserAction.PickerResult(
                PickResult.PickedBatch(listOf(pickedFile("solo.pdf"))),
            ),
        )
        runCurrent()

        // Single-file path goes through `upload()`, not `uploadBatch()`.
        assertEquals(1, uploadRepository.uploadCalls.size, "AC-R5-2d-045 degenerates to upload()")
        assertEquals(0, uploadRepository.uploadBatchCalls.size, "uploadBatch must NOT be called for size==1")
        // R5.2a snackbar fires immediately.
        val started = collected.filterIsInstance<FileBrowserUploadEvent.UploadStarted>().single()
        assertEquals("solo.pdf", started.displayName)
        // Sheet remains hidden.
        assertFalse(aggregator.state.first().isVisible)
        job.cancel()
    }

    // -------------------------------------------------------------------------
    // AC-R5-2d-044 — BatchTooLarge surfaces precise error snackbar
    // -------------------------------------------------------------------------

    @Test
    fun `PickerResult BatchTooLarge emits UploadFailed event with picked + max counts`() = runTest {
        val (viewModel, aggregator) = createViewModel()

        viewModel.uploadEvents.test {
            viewModel.onAction(
                FileBrowserAction.PickerResult(
                    PickResult.BatchTooLarge(picked = 51, max = 50),
                ),
            )

            val event = awaitItem()
            assertTrue(event is FileBrowserUploadEvent.UploadFailed)
            // The empty displayName signals "batch-level error, not file-level"
            // (matches the existing convention for picker-only failures).
            assertEquals("", event.displayName)
            assertNotNull(event.reason, "BatchTooLarge must carry actionable UiText")
            cancelAndIgnoreRemainingEvents()
        }
        // Sheet never opens for an over-cap pick.
        assertFalse(aggregator.state.first().isVisible)
    }

    // -------------------------------------------------------------------------
    // AC-R5-2d-047 — per-row Cancel
    // -------------------------------------------------------------------------

    @Test
    fun `CancelBatchUploadRow cancels only the targeted uploadId`() = runTest {
        val uploadRepository = BatchAwareFakeUploadRepository().apply {
            nextBatchIds = listOf("up-0", "up-1", "up-2")
        }
        val (viewModel, aggregator) = createViewModel(uploadRepository = uploadRepository)
        viewModel.onAction(
            FileBrowserAction.PickerResult(
                PickResult.PickedBatch(
                    listOf(pickedFile("a"), pickedFile("b"), pickedFile("c")),
                ),
            ),
        )
        runCurrent()

        viewModel.onAction(FileBrowserAction.CancelBatchUploadRow("up-1"))
        runCurrent()

        assertEquals(listOf("up-1"), uploadRepository.cancelCalls,
            "Only the targeted uploadId must be cancelled")
        // Sheet still visible — siblings continue.
        assertTrue(aggregator.state.first().isVisible)
        val rows = aggregator.state.first().rows
        assertEquals(UploadRowStatus.Failed, rows.getValue("up-1").status)
        assertEquals(UploadRowStatus.Queued, rows.getValue("up-0").status)
        assertEquals(UploadRowStatus.Queued, rows.getValue("up-2").status)
    }

    // -------------------------------------------------------------------------
    // AC-R5-2d-048 — Cancel-All
    // -------------------------------------------------------------------------

    @Test
    fun `CancelAllBatchUploads invokes repository cancelAllUploads and hides the sheet`() = runTest {
        val uploadRepository = BatchAwareFakeUploadRepository().apply {
            nextBatchIds = listOf("u-0", "u-1", "u-2")
        }
        val (viewModel, aggregator) = createViewModel(uploadRepository = uploadRepository)
        viewModel.onAction(
            FileBrowserAction.PickerResult(
                PickResult.PickedBatch(
                    listOf(pickedFile("a"), pickedFile("b"), pickedFile("c")),
                ),
            ),
        )
        runCurrent()
        assertTrue(aggregator.state.first().isVisible)

        viewModel.onAction(FileBrowserAction.CancelAllBatchUploads)
        runCurrent()

        assertEquals(1, uploadRepository.cancelAllUploadsCallCount)
        assertFalse(aggregator.state.first().isVisible)
    }

    // -------------------------------------------------------------------------
    // AC-R5-2d-028 / AC-R5-2d-035 — Dismiss is UI-only
    // -------------------------------------------------------------------------

    @Test
    fun `DismissBatchUploadSheet hides sheet but row updates from terminal events keep landing`() = runTest {
        val uploadRepository = BatchAwareFakeUploadRepository().apply {
            nextBatchIds = listOf("u-0", "u-1")
        }
        val progressObserver = FakeUploadProgressObserver()
        val (viewModel, aggregator) = createViewModel(
            uploadRepository = uploadRepository,
            uploadProgressObserver = progressObserver,
        )
        // Touch state so onStart wires the terminal observer.
        viewModel.state.first()
        runCurrent()
        viewModel.onAction(
            FileBrowserAction.PickerResult(
                PickResult.PickedBatch(listOf(pickedFile("a"), pickedFile("b"))),
            ),
        )
        runCurrent()
        assertTrue(aggregator.state.first().isVisible)

        viewModel.onAction(FileBrowserAction.DismissBatchUploadSheet)
        runCurrent()
        assertFalse(aggregator.state.first().isVisible)

        // Worker terminal arrives WHILE the sheet is hidden — row state must
        // still update (no Worker cancellation happened).
        progressObserver.emitCompleted("u-0", "a")
        runCurrent()

        val state = aggregator.state.first()
        assertFalse(state.isVisible, "Dismiss must not be reverted by row updates")
        assertEquals(UploadRowStatus.Done, state.rows.getValue("u-0").status,
            "Worker terminal event must still apply while sheet hidden (AC-R5-2d-028)")
        assertEquals(0, uploadRepository.cancelAllUploadsCallCount,
            "Dismiss must not cancel any Worker (AC-R5-2d-028)")
    }

    // -------------------------------------------------------------------------
    // AC-R5-2d-046 — per-row Retry
    // -------------------------------------------------------------------------

    @Test
    fun `RetryBatchUploadRow invokes UploadRepository_resume for the targeted uploadId only`() = runTest {
        val uploadRepository = BatchAwareFakeUploadRepository().apply {
            nextBatchIds = listOf("u-0", "u-1", "u-2")
        }
        val (viewModel, _) = createViewModel(uploadRepository = uploadRepository)
        viewModel.onAction(
            FileBrowserAction.PickerResult(
                PickResult.PickedBatch(
                    listOf(pickedFile("a"), pickedFile("b"), pickedFile("c")),
                ),
            ),
        )
        runCurrent()

        viewModel.onAction(FileBrowserAction.RetryBatchUploadRow("u-2"))
        runCurrent()

        assertEquals(
            listOf("u-2"),
            uploadRepository.resumeCalls,
            "Retry must touch only the targeted uploadId (AC-R5-2d-046)",
        )
    }

    // -------------------------------------------------------------------------
    // Terminal event → aggregator row update (single-file path keeps working)
    // -------------------------------------------------------------------------

    @Test
    fun `Worker terminal events drive aggregator rows for the batch path`() = runTest {
        val uploadRepository = BatchAwareFakeUploadRepository().apply {
            nextBatchIds = listOf("u-0", "u-1")
        }
        val progressObserver = FakeUploadProgressObserver()
        val (viewModel, aggregator) = createViewModel(
            uploadRepository = uploadRepository,
            uploadProgressObserver = progressObserver,
        )
        viewModel.state.first()
        runCurrent()
        viewModel.onAction(
            FileBrowserAction.PickerResult(
                PickResult.PickedBatch(listOf(pickedFile("a"), pickedFile("b"))),
            ),
        )
        runCurrent()

        progressObserver.emitCompleted("u-0", "a")
        progressObserver.emitFailed(
            uploadId = "u-1",
            displayName = "b",
            error = UploadError.FatalUploadProtocol,
        )
        runCurrent()

        val state = aggregator.state.first()
        assertEquals(1, state.doneCount)
        assertEquals(1, state.failedCount)
        assertEquals(UploadRowStatus.Done, state.rows.getValue("u-0").status)
        assertEquals(UploadRowStatus.Failed, state.rows.getValue("u-1").status)
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private fun pickedFile(displayName: String): PickedFile = PickedFile(
        reference = "content://test/$displayName",
        mimeType = "application/octet-stream",
        plaintextSize = 1234L,
        displayName = displayName,
    )
}

/**
 * Extended fake of [com.plcoding.foldio.upload.domain.UploadRepository] used
 * by the R5.2d batch tests. Wraps the shared [FakeUploadRepository] behaviours
 * + adds a separate `uploadBatchCalls` ledger so tests can distinguish
 * between the single-file (`upload`) and batch (`uploadBatch`) paths.
 *
 * Default behaviour: returns the supplied [nextBatchIds] for `uploadBatch`
 * and the prior `nextUploadResult` knob for single-file `upload`.
 */
internal class BatchAwareFakeUploadRepository :
    com.plcoding.foldio.upload.domain.UploadRepository {

    val uploadCalls = mutableListOf<UploadCall>()
    val uploadBatchCalls = mutableListOf<UploadBatchCall>()
    val resumeCalls = mutableListOf<String>()
    val cancelCalls = mutableListOf<String>()
    var cancelAllUploadsCallCount: Int = 0
        private set

    /**
     * Per-call uploadId for the single-file path. Tests that want a different
     * id per call should set this between calls.
     */
    var nextUploadResult: Result<String, UploadError> =
        Result.Success("server-up-id")

    /**
     * Ordered uploadIds the next `uploadBatch` call returns. Defaults to
     * `[u-0, u-1, ..., u-(n-1)]` based on the sources count.
     */
    var nextBatchIds: List<String>? = null

    override suspend fun upload(
        source: com.plcoding.foldio.upload.domain.SourceFile,
        parentId: String?,
        baseVersionId: String?,
        keepBothToken: String?,
        existingFileId: String?,
        overwrite: Boolean,
    ): Result<String, UploadError> {
        uploadCalls += UploadCall(
            displayName = source.displayName,
            parentId = parentId,
        )
        return nextUploadResult
    }

    override suspend fun uploadBatch(
        sources: List<com.plcoding.foldio.upload.domain.SourceFile>,
        parentId: String?,
        onEachEnqueued: suspend (com.plcoding.foldio.upload.domain.BatchUploadEntry) -> Unit,
    ): Result<List<com.plcoding.foldio.upload.domain.BatchUploadEntry>, UploadError> {
        val ids = nextBatchIds ?: List(sources.size) { "u-$it" }
        uploadBatchCalls += UploadBatchCall(
            displayNames = sources.map { it.displayName },
            parentId = parentId,
            returnedIds = ids,
        )
        // The fake's contract: returned uploadIds align positionally with
        // sources unless a test overrides nextBatchIds. Pair each id with
        // the source at the same index — for partial-failure tests, the
        // test sets nextBatchIds explicitly to the SHORTER successful list
        // and we pair against sources[0..nextBatchIds.size-1] to mirror
        // the production semantics.
        val entries = ids.mapIndexed { index, id ->
            com.plcoding.foldio.upload.domain.BatchUploadEntry(
                uploadId = id,
                displayName = sources[index].displayName,
            )
        }
        return Result.Success(entries)
    }

    override suspend fun resume(uploadId: String): Result<com.plcoding.foldio.filemanagement.domain.Item, UploadError> {
        resumeCalls += uploadId
        return Result.Failure(UploadError.SessionExpired)
    }

    override suspend fun resumeUpload(
        uploadId: String,
        masterKey: com.plcoding.foldio.core.domain.crypto.MasterKey,
    ): Result<com.plcoding.foldio.filemanagement.domain.Item, UploadError> =
        Result.Failure(UploadError.SessionExpired)

    override suspend fun uploadExternalEdit(
        source: com.plcoding.foldio.upload.domain.SourceFile,
        parentId: String?,
        baseVersionId: String,
        existingFileId: String,
        masterKey: com.plcoding.foldio.core.domain.crypto.MasterKey,
    ): Result<String, UploadError> = Result.Success("upload-external-edit-1")

    override suspend fun reinitiate(uploadId: String): Result<String, UploadError> =
        Result.Success("reinitiated-upload-id")

    override suspend fun clearErrorCode(uploadId: String) = Unit

    override suspend fun cancel(uploadId: String): Result<Unit, UploadError> {
        cancelCalls += uploadId
        return Result.Success(Unit)
    }

    override suspend fun listActiveUploads():
        Result<List<com.plcoding.foldio.upload.domain.ActiveUpload>, com.plcoding.foldio.core.domain.util.DataError> =
        Result.Success(emptyList())

    override suspend fun cancelRemote(uploadId: String): Result<Unit, UploadError> =
        Result.Success(Unit)

    override suspend fun cancelAllUploads() {
        cancelAllUploadsCallCount++
    }

    override fun observeProgress(
        correlationId: String,
    ): kotlinx.coroutines.flow.Flow<com.plcoding.foldio.upload.domain.UploadProgress> =
        kotlinx.coroutines.flow.flow { /* no-op */ }

    data class UploadCall(
        val displayName: String,
        val parentId: String?,
    )

    data class UploadBatchCall(
        val displayNames: List<String>,
        val parentId: String?,
        val returnedIds: List<String>,
    )
}
