package com.plcoding.foldio.quotarecovery.presentation

import com.plcoding.foldio.core.designsystem.components.FoldioSnackbarKind
import com.plcoding.foldio.core.designsystem.components.VersionDeviceKind
import com.plcoding.foldio.filemanagement.presentation.browser.FakeUploadRepository
import com.plcoding.foldio.upload.domain.ActiveUpload
import com.plcoding.foldio.upload.domain.QuotaDetails
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * #299 — presentation tests for [QuotaRecoveryViewModel]: per-device grouping +
 * progress derivation, the cancel→reload→close loop, and the snackbar / nav
 * one-time events. The repo seam is the shared [FakeUploadRepository].
 */
@OptIn(ExperimentalCoroutinesApi::class)
class QuotaRecoveryViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val repo = FakeUploadRepository()

    private val quota = QuotaDetails(
        quotaBytes = 10_000,
        storedBytes = 9_800,
        reservedBytes = 150,
        requestedBytes = 500,
        reclaimableBytes = 150,
    )

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private fun vm() = QuotaRecoveryViewModel(quota = quota, uploadRepository = repo)

    private fun upload(
        id: String,
        device: String?,
        size: Long,
        lastChunk: Int,
        total: Int,
    ) = ActiveUpload(
        uploadId = id,
        fileName = "$id.bin",
        deviceName = device,
        plaintextSize = size,
        reservedBytes = size,
        status = "IN_PROGRESS",
        parentId = null,
        lastSuccessfulChunk = lastChunk,
        totalChunks = total,
        createdAt = null,
        expiresAt = null,
    )

    @Test
    fun reviewActiveUploads_listsEachSessionVerbatim_andDerivesPerUploadProgress() =
        runTest(dispatcher) {
            repo.listActiveUploadsHandler = {
                com.plcoding.foldio.core.domain.util.Result.Success(
                    listOf(
                        upload("a", "MacBook Pro", size = 100, lastChunk = 2, total = 10),
                        upload("b", "MacBook Pro", size = 300, lastChunk = 7, total = 10),
                        upload("c", "Pixel 8", size = 80, lastChunk = -1, total = 4),
                    ),
                )
            }
            val viewModel = vm()

            viewModel.onAction(QuotaRecoveryAction.ReviewActiveUploads)
            advanceUntilIdle()

            val state = viewModel.state.value
            assertEquals(QuotaRecoveryState.Step.Sheet, state.step)
            // One row per session — NOT grouped by device.
            assertEquals(3, state.uploads.size)

            val a = state.uploads.first { it.uploadId == "a" }
            assertEquals("a.bin", a.fileName)
            assertEquals("MacBook Pro", a.deviceName)
            assertEquals(VersionDeviceKind.LAPTOP, a.deviceKind)
            assertEquals(100, a.sizeBytes)
            // (2+1)/10 = 0.3
            assertEquals(0.3f, a.progress)

            val c = state.uploads.first { it.uploadId == "c" }
            assertEquals(VersionDeviceKind.PHONE, c.deviceKind)
            // queued (lastSuccessfulChunk == -1) → null progress
            assertNull(c.progress)
        }

    @Test
    fun confirmCancelAll_cancelsEverySession_emitsSuccess_andClosesOverlay() =
        runTest(dispatcher) {
            repo.listActiveUploadsHandler = {
                com.plcoding.foldio.core.domain.util.Result.Success(
                    listOf(
                        upload("a", "MacBook Pro", size = 100, lastChunk = 1, total = 5),
                        upload("c", "Pixel 8", size = 80, lastChunk = 0, total = 4),
                    ),
                )
            }
            val viewModel = vm()
            val events = mutableListOf<QuotaRecoveryEvent>()
            val collector = launch { viewModel.events.toList(events) }

            viewModel.onAction(QuotaRecoveryAction.ReviewActiveUploads)
            advanceUntilIdle()
            viewModel.onAction(QuotaRecoveryAction.CancelAll)
            viewModel.onAction(QuotaRecoveryAction.ConfirmCancel)
            advanceUntilIdle()

            // Every session in the batch is cancelled (order-independent: parallel).
            assertEquals(setOf("a", "c"), repo.cancelCalls.toSet())
            assertEquals(null, viewModel.state.value.confirm)
            assertTrue(
                events.any {
                    it is QuotaRecoveryEvent.ShowSnackbar && it.kind == FoldioSnackbarKind.SUCCESS
                },
            )
            // Always closes the whole overlay after a confirmed cancel.
            assertTrue(events.any { it == QuotaRecoveryEvent.Close })
            collector.cancel()
        }

    @Test
    fun confirmCancelOne_withOthersRemaining_dropsRowAndKeepsSheetOpen() =
        runTest(dispatcher) {
            repo.listActiveUploadsHandler = {
                com.plcoding.foldio.core.domain.util.Result.Success(
                    listOf(
                        upload("a", "MacBook Pro", size = 100, lastChunk = 1, total = 5),
                        upload("c", "Pixel 8", size = 80, lastChunk = 0, total = 4),
                    ),
                )
            }
            val viewModel = vm()
            val events = mutableListOf<QuotaRecoveryEvent>()
            val collector = launch { viewModel.events.toList(events) }

            viewModel.onAction(QuotaRecoveryAction.ReviewActiveUploads)
            advanceUntilIdle()
            val first = viewModel.state.value.uploads.first { it.uploadId == "a" }
            viewModel.onAction(QuotaRecoveryAction.CancelUpload(first))
            viewModel.onAction(QuotaRecoveryAction.ConfirmCancel)
            advanceUntilIdle()

            // Cancelled row is dropped (list refreshed); the other stays.
            assertEquals(listOf("c"), viewModel.state.value.uploads.map { it.uploadId })
            // Sheet stays open — no Close, no premature "all cancelled" snackbar.
            assertFalse(events.any { it == QuotaRecoveryEvent.Close })
            assertFalse(events.any { it is QuotaRecoveryEvent.ShowSnackbar })
            collector.cancel()
        }

    @Test
    fun confirmCancel_whenADeleteFails_emitsErrorSnackbar() = runTest(dispatcher) {
        repo.listActiveUploadsHandler = {
            com.plcoding.foldio.core.domain.util.Result.Success(
                listOf(upload("a", "MacBook Pro", size = 100, lastChunk = 1, total = 5)),
            )
        }
        repo.cancelHandler = {
            com.plcoding.foldio.core.domain.util.Result.Failure(
                com.plcoding.foldio.upload.domain.UploadError.Network(
                    com.plcoding.foldio.core.domain.util.DataError.Remote.SERVER_ERROR,
                ),
            )
        }
        val viewModel = vm()
        val events = mutableListOf<QuotaRecoveryEvent>()
        val collector = launch { viewModel.events.toList(events) }

        viewModel.onAction(QuotaRecoveryAction.ReviewActiveUploads)
        advanceUntilIdle()
        viewModel.onAction(QuotaRecoveryAction.CancelUpload(viewModel.state.value.uploads.first()))
        viewModel.onAction(QuotaRecoveryAction.ConfirmCancel)
        advanceUntilIdle()

        assertTrue(
            events.any {
                it is QuotaRecoveryEvent.ShowSnackbar && it.kind == FoldioSnackbarKind.ERROR
            },
        )
        collector.cancel()
    }

    @Test
    fun reviewActiveUploads_whenLoadFails_setsLoadFailed_andRetryRecovers() = runTest(dispatcher) {
        var attempt = 0
        repo.listActiveUploadsHandler = {
            attempt++
            if (attempt == 1) {
                com.plcoding.foldio.core.domain.util.Result.Failure(
                    com.plcoding.foldio.core.domain.util.DataError.Remote.NO_INTERNET,
                )
            } else {
                com.plcoding.foldio.core.domain.util.Result.Success(
                    listOf(upload("a", "MacBook Pro", size = 100, lastChunk = 1, total = 5)),
                )
            }
        }
        val viewModel = vm()

        viewModel.onAction(QuotaRecoveryAction.ReviewActiveUploads)
        advanceUntilIdle()
        assertTrue(viewModel.state.value.loadFailed)
        assertTrue(viewModel.state.value.uploads.isEmpty())

        viewModel.onAction(QuotaRecoveryAction.RetrySessions)
        advanceUntilIdle()
        assertEquals(false, viewModel.state.value.loadFailed)
        assertEquals(1, viewModel.state.value.uploads.size)
    }

    @Test
    fun freeUpSpace_emitsNavigateToFilesRoot_andDismissDialogCloses() = runTest(dispatcher) {
        val viewModel = vm()
        val events = mutableListOf<QuotaRecoveryEvent>()
        val collector = launch { viewModel.events.toList(events) }

        viewModel.onAction(QuotaRecoveryAction.FreeUpSpace)
        viewModel.onAction(QuotaRecoveryAction.DismissDialog)
        advanceUntilIdle()

        assertTrue(events.any { it == QuotaRecoveryEvent.NavigateToFilesRoot })
        assertTrue(events.any { it == QuotaRecoveryEvent.Close })
        collector.cancel()
    }
}
