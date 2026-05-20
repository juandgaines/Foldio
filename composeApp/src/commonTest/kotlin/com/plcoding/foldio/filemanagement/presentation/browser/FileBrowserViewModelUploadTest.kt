package com.plcoding.foldio.filemanagement.presentation.browser

import com.plcoding.foldio.auth.test.FakeNetworkObserver
import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.Result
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
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * R5.2a — upload-flow tests for [FileBrowserViewModel]:
 *  - Picker result routing (Cancelled / Unreadable / Picked) — AC-R5-2a-007 /
 *    -020 / -021 / -013 / -014.
 *  - Upload happy path → UploadStarted + UploadCompleted events — AC-R5-2a-015,
 *    AC-R5-2a-016.
 *  - Upload failure → UploadFailed event with mapped UiText — AC-R5-2a-019,
 *    AC-R5-2a-025.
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
    ) = FileBrowserViewModel(
        fileRepository = FakeFileRepository(),
        networkObserver = FakeNetworkObserver(initial = true),
        syncRepository = FakeSyncRepository(),
        uploadRepository = uploadRepository,
        sourceFileFactory = sourceFileFactory,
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
    fun `PickerResult Picked calls upload with currentFolderId as parent and emits started + completed`() = runTest {
        val uploadRepository = FakeUploadRepository()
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

        val started = collected.filterIsInstance<FileBrowserUploadEvent.UploadStarted>().single()
        assertEquals("report.pdf", started.displayName)

        assertEquals(1, uploadRepository.uploadCalls.size)
        val call = uploadRepository.uploadCalls.single()
        assertEquals("folder-123", call.parentId)
        assertEquals("report.pdf", call.displayName)
        assertNull(call.baseVersionId)
        assertNull(call.keepBothToken)

        val completed = collected.filterIsInstance<FileBrowserUploadEvent.UploadCompleted>().single()
        assertEquals("report.pdf", completed.displayName)

        // Successful upload clears the retry snapshot.
        assertNull(viewModel.state.first().lastUploadAttempt)
        job.cancel()
    }

    @Test
    fun `Upload failure emits UploadFailed and preserves lastUploadAttempt for retry`() = runTest {
        val uploadRepository = FakeUploadRepository().apply {
            nextUploadResult = Result.Failure(
                UploadError.Network(cause = DataError.Remote.NO_INTERNET),
            )
        }
        val viewModel = createViewModel(uploadRepository = uploadRepository)
        val collected = mutableListOf<FileBrowserUploadEvent>()
        val job = launch { viewModel.uploadEvents.toList(collected) }
        runCurrent()

        val picked = pickedFile("contract.docx")
        viewModel.onAction(FileBrowserAction.PickerResult(PickResult.Picked(picked)))
        runCurrent()

        val failed = collected.filterIsInstance<FileBrowserUploadEvent.UploadFailed>().single()
        assertEquals("contract.docx", failed.displayName)
        assertNotNull(failed.reason)

        val attempt = viewModel.state.first().lastUploadAttempt
        assertNotNull(attempt, "failed upload must keep PickedFile in state so Retry works")
        assertEquals(picked, attempt.picked)
        assertNull(attempt.parentId) // root, since we never navigated into a folder
        job.cancel()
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
        runCurrent()

        val picked = pickedFile("notes.txt")
        viewModel.onAction(FileBrowserAction.PickerResult(PickResult.Picked(picked)))
        runCurrent()
        assertEquals(1, uploadRepository.uploadCalls.size)

        // Flip the repository to success and fire Retry.
        uploadRepository.nextUploadResult = Result.Success(
            com.plcoding.foldio.filemanagement.domain.Item(
                id = "after-retry",
                name = picked.displayName,
                type = com.plcoding.foldio.filemanagement.domain.FileType.REGULAR,
                parentId = null,
                mimeType = picked.mimeType,
                sizeBytes = picked.plaintextSize,
                currentVersionId = "v1",
                createdAt = kotlin.time.Instant.fromEpochMilliseconds(0),
                updatedAt = kotlin.time.Instant.fromEpochMilliseconds(0),
            ),
        )

        viewModel.onAction(FileBrowserAction.RetryUpload)
        runCurrent()

        assertEquals(2, uploadRepository.uploadCalls.size)
        assertEquals(picked.displayName, uploadRepository.uploadCalls.last().displayName)
        // Successful retry clears the cached attempt.
        assertNull(viewModel.state.first().lastUploadAttempt)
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
}
