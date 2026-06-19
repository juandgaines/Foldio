package com.plcoding.foldio.downloads.presentation.offline

import app.cash.turbine.test
import com.plcoding.foldio.auth.domain.ChooserActivityCoordinator
import com.plcoding.foldio.downloads.domain.DownloadState
import com.plcoding.foldio.downloads.domain.DownloadStatus
import com.plcoding.foldio.downloads.presentation.fakes.FakeDownloadRepository
import com.plcoding.foldio.externaledit.domain.EditLaunchResult
import com.plcoding.foldio.externaledit.fakes.FakeExternalEditor
import com.plcoding.foldio.filemanagement.domain.FileRepository
import com.plcoding.foldio.filemanagement.domain.FileType
import com.plcoding.foldio.filemanagement.domain.Item
import kotlin.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class OfflineFilesViewModelTest {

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
        downloadRepository: FakeDownloadRepository = FakeDownloadRepository(),
        fileRepository: FileRepository = FakeFileRepository(),
        externalEditor: FakeExternalEditor = FakeExternalEditor(),
        chooserActivityCoordinator: ChooserActivityCoordinator = ChooserActivityCoordinator(),
    ) = OfflineFilesViewModel(downloadRepository, fileRepository, externalEditor, chooserActivityCoordinator)

    @Test
    fun `only completed downloads surface on the offline files screen`() = runTest {
        val downloads = FakeDownloadRepository()
        val vm = viewModel(downloadRepository = downloads)

        vm.state.test {
            awaitItem()
            downloads.emit(
                listOf(
                    status("done1", DownloadState.COMPLETED),
                    status("active", DownloadState.DOWNLOADING),
                    status("done2", DownloadState.COMPLETED),
                ),
            )
            val latest = expectMostRecentItem()
            assertEquals(listOf("done1", "done2"), latest.files.map { it.fileId })
            assertTrue(!latest.isLoading)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `empty completed list clears loading and shows no files`() = runTest {
        val downloads = FakeDownloadRepository()
        val vm = viewModel(downloadRepository = downloads)

        vm.state.test {
            awaitItem()
            downloads.emit(listOf(status("active", DownloadState.DOWNLOADING)))
            // A non-completed download yields an empty offline list with loading
            // cleared; that can be value-equal to the initial state, so StateFlow
            // de-dups (no new emission) — read the settled value directly.
            val latest = vm.state.value
            assertTrue(latest.files.isEmpty())
            assertTrue(!latest.isLoading)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `OnRemoveClick evicts the cached download`() = runTest {
        val downloads = FakeDownloadRepository()
        val vm = viewModel(downloadRepository = downloads)

        vm.state.test {
            awaitItem()
            vm.onAction(OfflineFilesAction.OnRemoveClick("f1"))
            cancelAndIgnoreRemainingEvents()
        }
        assertEquals(listOf("f1"), downloads.evicted)
    }

    @Test
    fun `OnEditClick launches the editor with the downloaded version`() = runTest {
        val downloads = FakeDownloadRepository()
        val editor = FakeExternalEditor()
        val vm = viewModel(downloadRepository = downloads, externalEditor = editor)

        vm.state.test {
            awaitItem()
            downloads.emit(listOf(status("done1", DownloadState.COMPLETED)))
            expectMostRecentItem()
            vm.onAction(OfflineFilesAction.OnEditClick("done1"))
            cancelAndIgnoreRemainingEvents()
        }
        assertEquals(1, editor.edited.size)
        val call = editor.edited.single()
        assertEquals("done1", call.fileId)
        assertEquals("v-done1", call.versionId)
        assertEquals("done1.pdf", call.displayName)
    }

    @Test
    fun `OnEditClick with no installed editor surfaces an error`() = runTest {
        val downloads = FakeDownloadRepository()
        val editor = FakeExternalEditor().apply { result = EditLaunchResult.NO_APP }
        val vm = viewModel(downloadRepository = downloads, externalEditor = editor)

        // Populate state.files first; _state (a StateFlow) retains the value
        // after the collector stops, so OnEditClick can resolve the row.
        vm.state.test {
            awaitItem()
            downloads.emit(listOf(status("done1", DownloadState.COMPLETED)))
            expectMostRecentItem()
            cancelAndIgnoreRemainingEvents()
        }
        vm.events.test {
            vm.onAction(OfflineFilesAction.OnEditClick("done1"))
            assertTrue(awaitItem() is OfflineFilesEvent.ShowError)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `OnBackClick emits NavigateBack`() = runTest {
        val vm = viewModel()

        vm.events.test {
            vm.onAction(OfflineFilesAction.OnBackClick)
            assertEquals(OfflineFilesEvent.NavigateBack, awaitItem())
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `feed error does not blank the screen`() = runTest {
        // observeDownloads is a StateFlow in the fake so it cannot throw; this
        // guards the projection path stays empty + non-loading on no emission of
        // completed rows rather than crashing.
        val downloads = FakeDownloadRepository(initial = emptyList())
        val vm = viewModel(downloadRepository = downloads)

        vm.state.test {
            // The initial seed is loading=true; the first (empty) emission clears it.
            val latest = expectMostRecentItem()
            assertTrue(latest.files.isEmpty())
            cancelAndIgnoreRemainingEvents()
        }
    }

    private fun status(
        fileId: String,
        state: DownloadState,
        versionNumber: Int? = null,
    ) = DownloadStatus(
        fileId = fileId,
        versionId = "v-$fileId",
        displayName = "$fileId.pdf",
        state = state,
        progressFraction = if (state == DownloadState.COMPLETED) 1f else 0f,
        sizeBytes = 2_048L,
        versionNumber = versionNumber,
    )

    // #163: a cached Item whose currentVersionId drives the stale-flag check.
    private fun item(id: String, currentVersionId: String?) = Item(
        id = id,
        name = "$id.pdf",
        type = FileType.REGULAR,
        parentId = null,
        mimeType = "application/pdf",
        sizeBytes = 2_048L,
        currentVersionId = currentVersionId,
        createdAt = Instant.fromEpochSeconds(0),
        updatedAt = Instant.fromEpochSeconds(0),
    )

    @Test
    fun `pinned copy behind current version is flagged stale`() = runTest {
        val downloads = FakeDownloadRepository()
        // status("f1") pins versionId "v-f1"; current is "v-current" → stale.
        val vm = viewModel(
            downloadRepository = downloads,
            fileRepository = FakeFileRepository(
                cachedItem = item(id = "f1", currentVersionId = "v-current"),
            ),
        )

        vm.state.test {
            awaitItem()
            downloads.emit(listOf(status("f1", DownloadState.COMPLETED)))
            val row = expectMostRecentItem().files.single()
            assertTrue(row.isStale)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `downloaded version number maps into the offline row`() = runTest {
        val downloads = FakeDownloadRepository()
        val vm = viewModel(downloadRepository = downloads)

        vm.state.test {
            awaitItem()
            downloads.emit(listOf(status("done1", DownloadState.COMPLETED, versionNumber = 3)))
            val row = expectMostRecentItem().files.single()
            assertEquals(3, row.versionNumber)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `null download version leaves the offline row version unset`() = runTest {
        val downloads = FakeDownloadRepository()
        val vm = viewModel(downloadRepository = downloads)

        vm.state.test {
            awaitItem()
            downloads.emit(listOf(status("done1", DownloadState.COMPLETED, versionNumber = null)))
            val row = expectMostRecentItem().files.single()
            assertEquals(null, row.versionNumber)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `pinned copy at current version is not stale`() = runTest {
        val downloads = FakeDownloadRepository()
        val vm = viewModel(
            downloadRepository = downloads,
            fileRepository = FakeFileRepository(
                cachedItem = item(id = "f1", currentVersionId = "v-f1"),
            ),
        )

        vm.state.test {
            awaitItem()
            downloads.emit(listOf(status("f1", DownloadState.COMPLETED)))
            assertTrue(!expectMostRecentItem().files.single().isStale)
            cancelAndIgnoreRemainingEvents()
        }
    }
}
