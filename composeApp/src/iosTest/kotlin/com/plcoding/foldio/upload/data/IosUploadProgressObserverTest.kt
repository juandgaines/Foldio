package com.plcoding.foldio.upload.data

import com.plcoding.foldio.upload.domain.UploadTerminalEvent

import com.plcoding.foldio.upload.domain.UploadProgressSource

import com.plcoding.foldio.upload.domain.UploadProgressObserver

import app.cash.turbine.test
import com.plcoding.foldio.upload.data.database.PendingUploadDao
import com.plcoding.foldio.upload.data.database.PendingUploadEntity
import com.plcoding.foldio.upload.domain.UploadError
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * iOS-side coverage for the R5.2c terminal-event bridge (PR #105
 * follow-up after the iOS 26 minSdk bump).
 *
 * Asserts the shape that the `UploadBGTaskHandler` ↔
 * `IosUploadTerminalEventBus` ↔ `IosUploadProgressSource` chain
 * exposes to `FileBrowserViewModel.observeUploadTerminalEvents()`.
 * We don't drive the actual `BGContinuedProcessingTask` here — that
 * requires the iOS simulator's `_simulateLaunchForTaskWithIdentifier:`
 * lldb hook and isn't a unit-test surface. Instead we exercise the
 * bus directly (which is exactly what the handler does on every
 * `resumeUpload` settle) and assert the observer surfaces it.
 *
 * Wraps the source in the same commonMain [UploadProgressObserver]
 * the ViewModel resolves from Koin so the test catches any future
 * shape drift between the platform source and the wrapper class.
 */
class IosUploadProgressObserverTest {

    @Test
    fun observer_surfaces_completed_emitted_to_bus() = runTest {
        val source = IosUploadProgressSource(NoopPendingUploadDao())
        val observer = UploadProgressObserver(source)

        observer.observe().test {
            IosUploadTerminalEventBus.emit(
                UploadTerminalEvent.Completed(
                    uploadId = "upload-1",
                    displayName = "report.pdf",
                ),
            )

            val event = awaitItem()
            assertTrue(event is UploadTerminalEvent.Completed)
            assertEquals("upload-1", event.uploadId)
            assertEquals("report.pdf", event.displayName)

            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun observer_surfaces_failed_with_error_passthrough() = runTest {
        val source = IosUploadProgressSource(NoopPendingUploadDao())
        val observer = UploadProgressObserver(source)

        observer.observe().test {
            IosUploadTerminalEventBus.emit(
                UploadTerminalEvent.Failed(
                    uploadId = "upload-2",
                    displayName = "video.mp4",
                    // Worker-driven failure with a known mapped error.
                    error = UploadError.SourceUnreadable(detail = "test"),
                ),
            )

            val event = awaitItem()
            assertTrue(event is UploadTerminalEvent.Failed)
            assertEquals("upload-2", event.uploadId)
            assertEquals("video.mp4", event.displayName)
            assertTrue(event.error is UploadError.SourceUnreadable)

            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun observer_surfaces_failed_with_null_error() = runTest {
        // Handler emits error = null when the failure carried no mapped
        // domain reason — mirrors the Android observer's contract today
        // (R5.2c deviation DEV-R5-2c-003: structured failure reasons land
        // in R5.2d / W8 progress sheet).
        val source = IosUploadProgressSource(NoopPendingUploadDao())
        val observer = UploadProgressObserver(source)

        observer.observe().test {
            IosUploadTerminalEventBus.emit(
                UploadTerminalEvent.Failed(
                    uploadId = "upload-3",
                    displayName = "doc.txt",
                    error = null,
                ),
            )

            val event = awaitItem()
            assertTrue(event is UploadTerminalEvent.Failed)
            assertEquals(null, event.error)

            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun multiple_emissions_preserve_order() = runTest {
        // Validates the BGTask handler's per-row drain loop: it emits one
        // event per `resumeUpload` settle in the order it processes rows
        // from PendingUploadDao.findAll(). Observer must surface them in
        // the same order so the snackbar fires for each file in turn.
        val source = IosUploadProgressSource(NoopPendingUploadDao())
        val observer = UploadProgressObserver(source)

        observer.observe().test {
            IosUploadTerminalEventBus.emit(
                UploadTerminalEvent.Completed(
                    uploadId = "u-1",
                    displayName = "first.bin",
                ),
            )
            IosUploadTerminalEventBus.emit(
                UploadTerminalEvent.Failed(
                    uploadId = "u-2",
                    displayName = "second.bin",
                    error = null,
                ),
            )
            IosUploadTerminalEventBus.emit(
                UploadTerminalEvent.Completed(
                    uploadId = "u-3",
                    displayName = "third.bin",
                ),
            )

            assertEquals("u-1", awaitItem().uploadId)
            assertEquals("u-2", awaitItem().uploadId)
            assertEquals("u-3", awaitItem().uploadId)

            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun late_subscriber_misses_pre_subscription_emissions() = runTest {
        // Documents and locks in the intentional replay = 0 behavior of
        // IosUploadTerminalEventBus. If BGTask completes while the
        // foreground app isn't subscribed (truly killed app), the event
        // drops — user sees the file via SSE refresh on next browse;
        // ghost-snackbar storms on cold-start (which the Android side had
        // pre-`2ef4fbe` fix) are worse than missing one. This test fixes
        // that contract so a future change to bump replay catches a unit
        // test regression first.
        val source = IosUploadProgressSource(NoopPendingUploadDao())
        val observer = UploadProgressObserver(source)

        // Emit BEFORE anyone subscribes — must be dropped.
        IosUploadTerminalEventBus.emit(
            UploadTerminalEvent.Completed(
                uploadId = "missed",
                displayName = "dropped.bin",
            ),
        )

        observer.observe().test {
            // Now emit something the subscriber CAN see.
            IosUploadTerminalEventBus.emit(
                UploadTerminalEvent.Completed(
                    uploadId = "received",
                    displayName = "kept.bin",
                ),
            )

            // First (and only) item must be "received" — "missed" must
            // not have been buffered.
            val event = awaitItem()
            assertEquals("received", event.uploadId)

            cancelAndIgnoreRemainingEvents()
        }
    }
}

/**
 * No-op [PendingUploadDao] for these tests — they exercise only the terminal
 * event bus (`observe()`), not `observeActivity()`, so the DAO the durable-feed
 * source now requires can be inert.
 */
private class NoopPendingUploadDao : PendingUploadDao {
    override suspend fun upsert(entity: PendingUploadEntity) = Unit
    override suspend fun findById(uploadId: String): PendingUploadEntity? = null
    override suspend fun findByFileId(fileId: String): PendingUploadEntity? = null
    override suspend fun findAll(): List<PendingUploadEntity> = emptyList()
    override suspend fun findAllByStatus(status: String): List<PendingUploadEntity> = emptyList()
    override suspend fun findAllWithBaseVersionId(): List<PendingUploadEntity> = emptyList()
    override fun observeAll(): Flow<List<PendingUploadEntity>> = flowOf(emptyList())
    override suspend fun setLastSuccessfulChunk(uploadId: String, index: Int) = Unit
    override suspend fun setLastErrorCode(uploadId: String, code: String?) = Unit
    override suspend fun setStatus(uploadId: String, status: String) = Unit
    override suspend fun delete(uploadId: String) = Unit
}
