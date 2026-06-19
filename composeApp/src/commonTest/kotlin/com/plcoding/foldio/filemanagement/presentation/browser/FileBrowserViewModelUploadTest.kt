package com.plcoding.foldio.filemanagement.presentation.browser

import com.plcoding.foldio.upload.domain.UploadTerminalEvent

import com.plcoding.foldio.upload.domain.UploadProgressObserver

import app.cash.turbine.test
import com.plcoding.foldio.auth.test.FakeNetworkObserver
import com.plcoding.foldio.core.domain.util.DataError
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
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * R5.2a + R5.2c — upload-flow tests for [FileBrowserViewModel].
 *
 * R5.2c contract reminder: `UploadRepository.upload(...)` is fire-and-forget
 * — it encrypts, hits `/uploads/initiate`, enqueues a Worker / BGTask, and
 * returns `Result.Success(uploadId)` immediately. The terminal
 * `UploadCompleted` / `UploadFailed` snackbar is now driven by the
 * Worker-progress observer (`UploadProgressObserver`), not by the inline
 * `upload()` result. These tests cover both halves of that pipeline.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class FileBrowserViewModelUploadTest {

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
        uploadRepository: FakeUploadRepository = FakeUploadRepository(),
        sourceFileFactory: FakeSourceFileFactory = FakeSourceFileFactory(),
        uploadProgressObserver: FakeUploadProgressObserver = FakeUploadProgressObserver(),
        downloadRepository: FakeDownloadRepository = FakeDownloadRepository(),
    ) = FileBrowserViewModel(
        fileRepository = FakeFileRepository(),
        networkObserver = FakeNetworkObserver(initial = true),
        syncRepository = FakeSyncRepository(),
        uploadRepository = uploadRepository,
        sourceFileFactory = sourceFileFactory,
        uploadProgressObserver = uploadProgressObserver.asObserver(),
        batchUploadAggregator = BatchUploadAggregator(),
        downloadRepository = downloadRepository,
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

    @Test
    fun `OnFabClick emits OpenUploadPicker upload event`() = runTest {
        val viewModel = createViewModel()
        val collected = mutableListOf<FileBrowserUploadEvent>()
        val job = launch { viewModel.uploadEvents.toList(collected) }
        runCurrent()

        viewModel.onAction(FileBrowserAction.OnFabClick)
        runCurrent()

        assertTrue(collected.any { it is FileBrowserUploadEvent.OpenUploadPicker })
        job.cancel()
    }

    @Test
    fun `PickerResult Cancelled emits no upload event`() = runTest {
        val viewModel = createViewModel()
        val collected = mutableListOf<FileBrowserUploadEvent>()
        val job = launch { viewModel.uploadEvents.toList(collected) }
        runCurrent()

        viewModel.onAction(FileBrowserAction.PickerResult(PickResult.Cancelled))
        runCurrent()

        assertTrue(
            collected.isEmpty(),
            "cancelling the picker must not emit any event (AC-R5-2a-007/020), got: $collected",
        )
        job.cancel()
    }

    @Test
    fun `PickerResult Unreadable emits UploadFailed with source-unreadable mapping`() = runTest {
        val viewModel = createViewModel()
        val collected = mutableListOf<FileBrowserUploadEvent>()
        val job = launch { viewModel.uploadEvents.toList(collected) }
        runCurrent()

        viewModel.onAction(
            FileBrowserAction.PickerResult(PickResult.Unreadable(message = "denied")),
        )
        runCurrent()

        val failed = collected.filterIsInstance<FileBrowserUploadEvent.UploadFailed>().single()
        // Stable display name is left empty when the picker itself could not
        // resolve a file — the failure UiText carries the user-visible copy.
        assertEquals("", failed.displayName)
        assertNotNull(failed.reason)
        job.cancel()
    }

    @Test
    fun `PickerResult Picked enqueues upload and emits UploadStarted per R5_2c fire-and-forget`() = runTest {
        val uploadRepository = FakeUploadRepository().apply {
            nextUploadResult = Result.Success("server-upload-id-42")
        }
        val viewModel = createViewModel(uploadRepository = uploadRepository)
        val collected = mutableListOf<FileBrowserUploadEvent>()
        val job = launch { viewModel.uploadEvents.toList(collected) }
        runCurrent()

        // Drill into a subfolder so the upload picks up its id (AC-R5-2a-013 / -018).
        val subfolder = folderItem("folder-123")
        viewModel.onAction(FileBrowserAction.NavigateToFolder(subfolder))
        runCurrent()

        val picked = pickedFile("report.pdf")
        viewModel.onAction(FileBrowserAction.PickerResult(PickResult.Picked(picked)))
        runCurrent()

        // R5.2c follow-up: UploadStarted fires IMMEDIATELY when the source
        // opens, BEFORE the inline encryption pass + /uploads/initiate
        // round-trip that upload() does. Otherwise the snackbar lags 1-3s
        // behind the user picking a file (user-reported R5.2c bug). If
        // upload() then fails synchronously, UploadFailed dismisses and
        // replaces the Started snackbar — see the "Synchronous enqueue
        // failure" test below for that path.
        val started = collected.filterIsInstance<FileBrowserUploadEvent.UploadStarted>().single()
        assertEquals("report.pdf", started.displayName)

        assertEquals(1, uploadRepository.uploadCalls.size)
        val call = uploadRepository.uploadCalls.single()
        assertEquals("folder-123", call.parentId)
        assertEquals("report.pdf", call.displayName)
        assertNull(call.baseVersionId)
        assertNull(call.keepBothToken)

        // R5.2c: the inline path emits only UploadStarted — the Worker drives
        // terminal state. There is no success event at all (policy); a failure
        // would only arrive via the Worker observer. The retry snapshot stays
        // populated until the Worker terminal event arrives (see the next test).
        assertTrue(
            collected.none { it is FileBrowserUploadEvent.UploadFailed },
            "enqueue-and-return must not emit a terminal failure inline",
        )
        assertNotNull(
            viewModel.state.first().lastUploadAttempt,
            "lastUploadAttempt only clears after the Worker reports Completed",
        )
        job.cancel()
    }

    @Test
    fun `Worker UploadTerminalEvent Completed emits no snackbar and clears retry snapshot`() = runTest {
        val uploadRepository = FakeUploadRepository().apply {
            nextUploadResult = Result.Success("server-upload-id-42")
        }
        val progressObserver = FakeUploadProgressObserver()
        val viewModel = createViewModel(
            uploadRepository = uploadRepository,
            uploadProgressObserver = progressObserver,
        )
        val collected = mutableListOf<FileBrowserUploadEvent>()
        val job = launch { viewModel.uploadEvents.toList(collected) }
        runCurrent()

        // Touch state so onStart wires the observer.
        viewModel.state.first()
        runCurrent()

        val picked = pickedFile("report.pdf")
        viewModel.onAction(FileBrowserAction.PickerResult(PickResult.Picked(picked)))
        runCurrent()

        // Simulate the Worker reaching SUCCEEDED.
        progressObserver.emitCompleted(
            uploadId = "server-upload-id-42",
            displayName = "report.pdf",
        )
        runCurrent()

        // No success snackbar (policy) — the uploaded row appears on its own.
        // Only the upfront UploadStarted should have fired; no terminal failure.
        assertTrue(collected.none { it is FileBrowserUploadEvent.UploadFailed })
        assertEquals(1, collected.count { it is FileBrowserUploadEvent.UploadStarted })
        // Worker completion clears the retry snapshot so a fresh upload
        // doesn't replay against the previously-completed file.
        assertNull(viewModel.state.first().lastUploadAttempt)
        job.cancel()
    }

    @Test
    fun `Worker UploadTerminalEvent Failed emits UploadFailed snackbar`() = runTest {
        val uploadRepository = FakeUploadRepository().apply {
            nextUploadResult = Result.Success("server-upload-id-99")
        }
        val progressObserver = FakeUploadProgressObserver()
        val viewModel = createViewModel(
            uploadRepository = uploadRepository,
            uploadProgressObserver = progressObserver,
        )
        val collected = mutableListOf<FileBrowserUploadEvent>()
        val job = launch { viewModel.uploadEvents.toList(collected) }
        runCurrent()

        viewModel.state.first()
        runCurrent()

        val picked = pickedFile("contract.docx")
        viewModel.onAction(FileBrowserAction.PickerResult(PickResult.Picked(picked)))
        runCurrent()

        progressObserver.emitFailed(
            uploadId = "server-upload-id-99",
            displayName = "contract.docx",
            error = UploadError.Network(cause = DataError.Remote.NO_INTERNET),
        )
        runCurrent()

        val failed = collected.filterIsInstance<FileBrowserUploadEvent.UploadFailed>().single()
        assertEquals("contract.docx", failed.displayName)
        assertNotNull(failed.reason)
        job.cancel()
    }

    @Test
    fun `Synchronous enqueue failure emits UploadStarted then UploadFailed`() = runTest {
        val uploadRepository = FakeUploadRepository().apply {
            // VaultLocked surfaces synchronously at enqueue time — the
            // Worker never gets enqueued, so no terminal event will arrive.
            nextUploadResult = Result.Failure(UploadError.VaultLocked)
        }
        val viewModel = createViewModel(uploadRepository = uploadRepository)

        // PR #105 review (juandgaines) — converted from mutableListOf +
        // viewModel.uploadEvents.toList(collected) + manual filterIsInstance
        // assertions to Turbine. The sequential `awaitItem()` calls assert
        // both presence AND order natively without the indexOfFirst dance.
        // Other tests in this file stay on the existing style for now —
        // bulk-migrating wasn't in scope for R5.2c per the project memory
        // around the android-testing skill. New tests should adopt this
        // pattern.
        viewModel.uploadEvents.test {
            val picked = pickedFile("contract.docx")
            viewModel.onAction(FileBrowserAction.PickerResult(PickResult.Picked(picked)))

            // R5.2c follow-up: UploadStarted fires optimistically BEFORE
            // upload() runs, so the snackbar appears in <50ms instead of
            // 1-3s. If upload() then returns Failure, UploadFailed fires
            // immediately after and HomeNavGraph dismisses + replaces the
            // Started snackbar.
            val started = awaitItem()
            assertTrue(started is FileBrowserUploadEvent.UploadStarted)
            assertEquals("contract.docx", started.displayName)

            val failed = awaitItem()
            assertTrue(failed is FileBrowserUploadEvent.UploadFailed)
            assertEquals("contract.docx", failed.displayName)
            assertNotNull(failed.reason)

            cancelAndIgnoreRemainingEvents()
        }

        val attempt = viewModel.state.first().lastUploadAttempt
        assertNotNull(attempt, "failed upload must keep PickedFile in state so Retry works")
        assertEquals("contract.docx", attempt.picked.displayName)
        assertNull(attempt.parentId)
    }

    @Test
    fun `Source-file factory failure surfaces UploadFailed without calling upload repository`() = runTest {
        val uploadRepository = FakeUploadRepository()
        val sourceFileFactory = FakeSourceFileFactory().apply {
            nextResult = { Result.Failure(UploadError.SourceUnreadable(detail = "denied")) }
        }
        val viewModel = createViewModel(
            uploadRepository = uploadRepository,
            sourceFileFactory = sourceFileFactory,
        )
        val collected = mutableListOf<FileBrowserUploadEvent>()
        val job = launch { viewModel.uploadEvents.toList(collected) }
        runCurrent()

        val picked = pickedFile("locked.bin")
        viewModel.onAction(FileBrowserAction.PickerResult(PickResult.Picked(picked)))
        runCurrent()

        assertTrue(
            uploadRepository.uploadCalls.isEmpty(),
            "factory failure must short-circuit before repository.upload",
        )
        val failed = collected.filterIsInstance<FileBrowserUploadEvent.UploadFailed>().single()
        assertEquals("locked.bin", failed.displayName)
        job.cancel()
    }

    @Test
    fun `RetryUpload re-runs upload with the cached PickedFile and parent`() = runTest {
        val uploadRepository = FakeUploadRepository().apply {
            nextUploadResult = Result.Failure(
                UploadError.Network(cause = DataError.Remote.NO_INTERNET),
            )
        }
        val viewModel = createViewModel(uploadRepository = uploadRepository)
        backgroundScope.launch { viewModel.state.collect {} }
        // Drain the rendezvous uploadEvents channel — `performUpload` sends
        // `UploadStarted` on it BEFORE calling `upload()`, so without a
        // collector the send() parks and the upload never fires.
        backgroundScope.launch { viewModel.uploadEvents.collect {} }
        runCurrent()

        val picked = pickedFile("notes.txt")
        viewModel.onAction(FileBrowserAction.PickerResult(PickResult.Picked(picked)))
        advanceUntilIdle()
        assertEquals(1, uploadRepository.uploadCalls.size)

        // Flip the repository to enqueue success and fire Retry. With the
        // enqueue-and-return contract, success means the Worker is enqueued
        // — UploadCompleted does NOT fire inline.
        uploadRepository.nextUploadResult = Result.Success("retried-upload-id")

        viewModel.onAction(FileBrowserAction.RetryUpload)
        advanceUntilIdle()

        assertEquals(2, uploadRepository.uploadCalls.size)
        assertEquals(picked.displayName, uploadRepository.uploadCalls.last().displayName)
        // The retry snapshot stays populated — only the Worker terminal
        // Completed event clears it.
        assertNotNull(viewModel.state.first().lastUploadAttempt)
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

    private fun folderItem(id: String, name: String = "name-$id") =
        com.plcoding.foldio.filemanagement.domain.Item(
            id = id,
            name = name,
            type = com.plcoding.foldio.filemanagement.domain.FileType.FOLDER,
            parentId = null,
            mimeType = null,
            sizeBytes = null,
            currentVersionId = null,
            createdAt = kotlin.time.Instant.fromEpochMilliseconds(0),
            updatedAt = kotlin.time.Instant.fromEpochMilliseconds(0),
        )

    private fun fileItem(
        id: String,
        currentVersionId: String? = "v-$id",
    ) = com.plcoding.foldio.filemanagement.domain.Item(
        id = id,
        name = "$id.pdf",
        type = com.plcoding.foldio.filemanagement.domain.FileType.REGULAR,
        parentId = null,
        mimeType = "application/pdf",
        sizeBytes = 1_024L,
        currentVersionId = currentVersionId,
        createdAt = kotlin.time.Instant.fromEpochMilliseconds(0),
        updatedAt = kotlin.time.Instant.fromEpochMilliseconds(0),
    )

    // --- W5b / ADR-018/019: file-actions Download trigger --------------------

    // Removed: "OnDownloadClick queues the file at its current version" — obsolete
    // pre-#298 contract (kebab Download = offline-pin queue). #298 changed
    // OnDownloadClick to export via ExternalEditor.download into Download/Foldio/.
    // The current contract is covered by FileBrowserViewModelTest
    // "OnDownloadClick dispatches externalEditor download and does not queue
    // offline pin" + "...surfaces an error snackbar when the export fails".

    @Test
    fun `OnDownloadClick on an item without a version does not queue`() = runTest {
        val downloads = FakeDownloadRepository()
        val viewModel = createViewModel(downloadRepository = downloads)
        runCurrent()

        viewModel.onAction(
            FileBrowserAction.OnDownloadClick(fileItem("doc", currentVersionId = null)),
        )
        runCurrent()

        assertTrue(downloads.queued.isEmpty())
    }
}
