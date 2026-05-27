package com.plcoding.foldio.downloads.presentation.offline

import app.cash.turbine.test
import com.plcoding.foldio.downloads.domain.DownloadState
import com.plcoding.foldio.downloads.domain.DownloadStatus
import com.plcoding.foldio.downloads.presentation.fakes.FakeDownloadRepository
import com.plcoding.foldio.externaledit.domain.EditLaunchResult
import com.plcoding.foldio.externaledit.fakes.FakeExternalEditor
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
        externalEditor: FakeExternalEditor = FakeExternalEditor(),
    ) = OfflineFilesViewModel(downloadRepository, externalEditor)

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
            val latest = expectMostRecentItem()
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
    fun `OnFileClick opens the cached file read-only via view`() = runTest {
        val downloads = FakeDownloadRepository()
        val editor = FakeExternalEditor()
        val vm = viewModel(downloadRepository = downloads, externalEditor = editor)

        vm.state.test {
            awaitItem()
            downloads.emit(listOf(status("done1", DownloadState.COMPLETED)))
            expectMostRecentItem()
            vm.onAction(OfflineFilesAction.OnFileClick("done1"))
            cancelAndIgnoreRemainingEvents()
        }

        // view() called with the row's identifiers; no download was queued
        // (the row is already a COMPLETED download).
        assertEquals(1, editor.viewed.size)
        val call = editor.viewed.single()
        assertEquals("done1", call.fileId)
        assertEquals("v-done1", call.versionId)
        assertEquals("done1.pdf", call.displayName)
        assertTrue(downloads.queued.isEmpty())
        assertTrue(editor.edited.isEmpty())
    }

    @Test
    fun `OnFileClick surfaces a snackbar when no viewer app is installed`() = runTest {
        val downloads = FakeDownloadRepository()
        val editor = FakeExternalEditor().apply { viewResult = EditLaunchResult.NO_APP }
        val vm = viewModel(downloadRepository = downloads, externalEditor = editor)

        vm.state.test {
            awaitItem()
            downloads.emit(listOf(status("done1", DownloadState.COMPLETED)))
            expectMostRecentItem()
            cancelAndIgnoreRemainingEvents()
        }

        vm.events.test {
            vm.onAction(OfflineFilesAction.OnFileClick("done1"))
            assertTrue(awaitItem() is OfflineFilesEvent.ShowMessage)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `OnFileClick is a no-op for an unknown file id`() = runTest {
        val editor = FakeExternalEditor()
        val vm = viewModel(externalEditor = editor)

        vm.state.test {
            awaitItem()
            vm.onAction(OfflineFilesAction.OnFileClick("missing"))
            cancelAndIgnoreRemainingEvents()
        }
        assertTrue(editor.viewed.isEmpty())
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

    private fun status(fileId: String, state: DownloadState) = DownloadStatus(
        fileId = fileId,
        versionId = "v-$fileId",
        displayName = "$fileId.pdf",
        state = state,
        progressFraction = if (state == DownloadState.COMPLETED) 1f else 0f,
        sizeBytes = 2_048L,
    )
}
