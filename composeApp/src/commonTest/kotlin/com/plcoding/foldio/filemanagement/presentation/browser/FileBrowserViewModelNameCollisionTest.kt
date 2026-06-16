package com.plcoding.foldio.filemanagement.presentation.browser

import com.plcoding.foldio.auth.test.FakeNetworkObserver
import com.plcoding.foldio.core.domain.util.Result
import com.plcoding.foldio.core.presentation.filepicker.PickResult
import com.plcoding.foldio.core.presentation.filepicker.PickedFile
import com.plcoding.foldio.downloads.presentation.fakes.FakeDownloadRepository
import com.plcoding.foldio.externaledit.fakes.FakeExternalEditor
import com.plcoding.foldio.filemanagement.domain.FileType
import com.plcoding.foldio.filemanagement.domain.Item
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
 * Server-authoritative upload name-collision flow for [FileBrowserViewModel].
 * A `409 FILE_DUPLICATE_NAME` from `/uploads/initiate` surfaces as
 * [UploadError.DuplicateName]; the VM opens the name-collision dialog instead
 * of a snackbar and routes Replace / Keep both / Skip back through the shared
 * upload path.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class FileBrowserViewModelNameCollisionTest {

    private val dispatcher = UnconfinedTestDispatcher()

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private fun createViewModel(
        uploadRepository: FakeUploadRepository = FakeUploadRepository(),
        fileRepository: FakeFileRepository = FakeFileRepository(),
    ) = FileBrowserViewModel(
        fileRepository = fileRepository,
        networkObserver = FakeNetworkObserver(initial = true),
        syncRepository = FakeSyncRepository(),
        uploadRepository = uploadRepository,
        sourceFileFactory = FakeSourceFileFactory(),
        uploadProgressObserver = FakeUploadProgressObserver().asObserver(),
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

    private val duplicate = UploadError.DuplicateName(
        existingFileId = "existing-file-1",
        existingName = "report.pdf",
        currentVersionId = "v-existing",
        sizeBytes = 2_048L,
    )

    @Test
    fun `DuplicateName opens the dialog and fires no failure snackbar`() = runTest {
        val uploadRepository = FakeUploadRepository().apply {
            nextUploadResult = Result.Failure(duplicate)
        }
        val viewModel = createViewModel(uploadRepository = uploadRepository)
        val collected = mutableListOf<FileBrowserUploadEvent>()
        val job = launch { viewModel.uploadEvents.toList(collected) }
        runCurrent()

        viewModel.onAction(FileBrowserAction.PickerResult(PickResult.Picked(pickedFile("report.pdf"))))
        runCurrent()

        val collision = viewModel.state.first().nameCollision
        assertNotNull(collision, "DuplicateName must raise the name-collision dialog")
        assertEquals("report.pdf", collision.existingName)
        assertEquals("pdf", collision.existingExtension)
        assertNotNull(collision.sizeLabel)
        assertTrue(
            collected.none { it is FileBrowserUploadEvent.UploadFailed },
            "a name collision is handled by the dialog, never a failure snackbar",
        )
        job.cancel()
    }

    @Test
    fun `Replace re-uploads as a new version with the existing file and base version`() = runTest {
        val uploadRepository = FakeUploadRepository().apply {
            // First (new-file) attempt collides; the Replace re-upload succeeds.
            uploadResultFor = { call ->
                if (call.existingFileId == null) Result.Failure(duplicate)
                else Result.Success("replaced-upload-id")
            }
        }
        val viewModel = createViewModel(uploadRepository = uploadRepository)
        // Rendezvous uploadEvents channel: a collector must drain UploadStarted
        // or performUpload's send() parks before upload() runs.
        val job = launch { viewModel.uploadEvents.toList(mutableListOf()) }
        runCurrent()

        viewModel.onAction(FileBrowserAction.PickerResult(PickResult.Picked(pickedFile("report.pdf"))))
        runCurrent()
        assertNotNull(viewModel.state.first().nameCollision)

        viewModel.onAction(FileBrowserAction.OnReplaceCollision)
        runCurrent()

        assertEquals(2, uploadRepository.uploadCalls.size)
        val replace = uploadRepository.uploadCalls.last()
        assertEquals("existing-file-1", replace.existingFileId)
        assertEquals("v-existing", replace.baseVersionId)
        assertNull(viewModel.state.first().nameCollision, "dialog clears after Replace")
        job.cancel()
    }

    @Test
    fun `Replace never starts an existing-file upload without a base version`() = runTest {
        // Server omitted currentVersionId AND the local cache has no head — the
        // VM must refuse the existing-file upload (it would hit
        // 400 INVALID_COMPLETE_REQUEST) and surface a failure snackbar instead.
        val versionlessDuplicate = duplicate.copy(currentVersionId = null)
        val uploadRepository = FakeUploadRepository().apply {
            nextUploadResult = Result.Failure(versionlessDuplicate)
        }
        val viewModel = createViewModel(uploadRepository = uploadRepository)
        val collected = mutableListOf<FileBrowserUploadEvent>()
        val job = launch { viewModel.uploadEvents.toList(collected) }
        runCurrent()

        viewModel.onAction(FileBrowserAction.PickerResult(PickResult.Picked(pickedFile("report.pdf"))))
        runCurrent()
        viewModel.onAction(FileBrowserAction.OnReplaceCollision)
        runCurrent()

        // Only the original new-file attempt ran; no existingFileId upload was issued.
        assertEquals(1, uploadRepository.uploadCalls.size)
        assertTrue(uploadRepository.uploadCalls.none { it.existingFileId != null })
        assertTrue(collected.any { it is FileBrowserUploadEvent.UploadFailed })
        job.cancel()
    }

    @Test
    fun `Keep both re-uploads under the next free name`() = runTest {
        val fileRepository = FakeFileRepository().apply {
            folderChildren = listOf(fileNamed("report.pdf"))
        }
        val uploadRepository = FakeUploadRepository().apply {
            uploadResultFor = { call ->
                if (call.displayName == "report.pdf") Result.Failure(duplicate)
                else Result.Success("keep-both-upload-id")
            }
        }
        val viewModel = createViewModel(
            uploadRepository = uploadRepository,
            fileRepository = fileRepository,
        )
        val job = launch { viewModel.uploadEvents.toList(mutableListOf()) }
        runCurrent()

        viewModel.onAction(FileBrowserAction.PickerResult(PickResult.Picked(pickedFile("report.pdf"))))
        runCurrent()
        viewModel.onAction(FileBrowserAction.OnKeepBothCollision)
        runCurrent()

        assertEquals(2, uploadRepository.uploadCalls.size)
        val keepBoth = uploadRepository.uploadCalls.last()
        assertEquals("report (1).pdf", keepBoth.displayName)
        assertNull(keepBoth.existingFileId)
        assertNull(keepBoth.baseVersionId)
        assertNull(viewModel.state.first().nameCollision, "dialog clears after Keep both")
        job.cancel()
    }

    @Test
    fun `Keep both renames even when the folder cache is empty - no loop`() = runTest {
        // Regression: the local cache has NO record of the colliding file
        // (folderChildren empty). The candidate must still differ from the
        // colliding name — otherwise keep-both re-uploads the same name and the
        // server 409s again, looping the dialog forever.
        val uploadRepository = FakeUploadRepository().apply {
            uploadResultFor = { call ->
                if (call.displayName == "report.pdf") Result.Failure(duplicate)
                else Result.Success("keep-both-upload-id")
            }
        }
        val viewModel = createViewModel(
            uploadRepository = uploadRepository,
            fileRepository = FakeFileRepository(), // folderChildren defaults to empty
        )
        val job = launch { viewModel.uploadEvents.toList(mutableListOf()) }
        runCurrent()

        viewModel.onAction(FileBrowserAction.PickerResult(PickResult.Picked(pickedFile("report.pdf"))))
        runCurrent()
        viewModel.onAction(FileBrowserAction.OnKeepBothCollision)
        runCurrent()

        assertEquals(2, uploadRepository.uploadCalls.size)
        assertEquals("report (1).pdf", uploadRepository.uploadCalls.last().displayName)
        assertNull(viewModel.state.first().nameCollision)
        job.cancel()
    }

    @Test
    fun `Skip aborts with no further upload`() = runTest {
        val uploadRepository = FakeUploadRepository().apply {
            nextUploadResult = Result.Failure(duplicate)
        }
        val viewModel = createViewModel(uploadRepository = uploadRepository)
        val job = launch { viewModel.uploadEvents.toList(mutableListOf()) }
        runCurrent()

        viewModel.onAction(FileBrowserAction.PickerResult(PickResult.Picked(pickedFile("report.pdf"))))
        runCurrent()
        viewModel.onAction(FileBrowserAction.OnSkipCollision)
        runCurrent()

        assertEquals(1, uploadRepository.uploadCalls.size, "Skip must not re-upload")
        assertNull(viewModel.state.first().nameCollision)
        job.cancel()
    }

    private fun pickedFile(displayName: String): PickedFile = PickedFile(
        reference = "content://test/$displayName",
        mimeType = "application/pdf",
        plaintextSize = 1234L,
        displayName = displayName,
    )

    private fun fileNamed(name: String): Item = Item(
        id = "id-$name",
        name = name,
        type = FileType.REGULAR,
        parentId = null,
        mimeType = "application/pdf",
        sizeBytes = 1_024L,
        currentVersionId = "v-$name",
        createdAt = kotlin.time.Instant.fromEpochMilliseconds(0),
        updatedAt = kotlin.time.Instant.fromEpochMilliseconds(0),
    )
}
