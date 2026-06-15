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
    fun reviewActiveUploads_groupsByDevice_andDerivesProgress() = runTest(dispatcher) {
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
        assertEquals(2, state.deviceGroups.size)

        val mac = state.deviceGroups.first { it.deviceName == "MacBook Pro" }
        assertEquals(2, mac.fileCount)
        assertEquals(400, mac.totalBytes)
        assertEquals(VersionDeviceKind.LAPTOP, mac.deviceKind)
        // accepted = (2+1)+(7+1)=11, total=20 → 0.55
        assertEquals(0.55f, mac.progress)

        val pixel = state.deviceGroups.first { it.deviceName == "Pixel 8" }
        assertEquals(VersionDeviceKind.PHONE, pixel.deviceKind)
        // sole session is queued (lastSuccessfulChunk == -1) → null progress
        assertNull(pixel.progress)
    }

    @Test
    fun confirmCancelAll_cancelsEverySession_reloadsEmpty_emitsSuccess_andCloses() =
        runTest(dispatcher) {
            var loadCount = 0
            repo.listActiveUploadsHandler = {
                loadCount++
                val rows = if (loadCount == 1) {
                    listOf(
                        upload("a", "MacBook Pro", size = 100, lastChunk = 1, total = 5),
                        upload("c", "Pixel 8", size = 80, lastChunk = 0, total = 4),
                    )
                } else {
                    emptyList()
                }
                com.plcoding.foldio.core.domain.util.Result.Success(rows)
            }
            val viewModel = vm()
            val events = mutableListOf<QuotaRecoveryEvent>()
            val collector = launch { viewModel.events.toList(events) }

            viewModel.onAction(QuotaRecoveryAction.ReviewActiveUploads)
            advanceUntilIdle()
            viewModel.onAction(QuotaRecoveryAction.CancelAll)
            viewModel.onAction(QuotaRecoveryAction.ConfirmCancel)
            advanceUntilIdle()

            assertEquals(listOf("a", "c"), repo.cancelRemoteCalls)
            assertTrue(viewModel.state.value.deviceGroups.isEmpty())
            assertTrue(
                events.any {
                    it is QuotaRecoveryEvent.ShowSnackbar && it.kind == FoldioSnackbarKind.SUCCESS
                },
            )
            assertTrue(events.any { it == QuotaRecoveryEvent.Close })
            collector.cancel()
        }

    @Test
    fun confirmCancel_whenADeleteFails_emitsErrorSnackbar() = runTest(dispatcher) {
        repo.listActiveUploadsHandler = {
            com.plcoding.foldio.core.domain.util.Result.Success(
                listOf(upload("a", "MacBook Pro", size = 100, lastChunk = 1, total = 5)),
            )
        }
        repo.cancelRemoteHandler = {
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
        viewModel.onAction(QuotaRecoveryAction.CancelDevice(viewModel.state.value.deviceGroups.first()))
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
        assertTrue(viewModel.state.value.deviceGroups.isEmpty())

        viewModel.onAction(QuotaRecoveryAction.RetrySessions)
        advanceUntilIdle()
        assertEquals(false, viewModel.state.value.loadFailed)
        assertEquals(1, viewModel.state.value.deviceGroups.size)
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
