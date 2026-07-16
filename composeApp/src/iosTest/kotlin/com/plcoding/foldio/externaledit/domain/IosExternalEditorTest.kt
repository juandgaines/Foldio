package com.plcoding.foldio.externaledit.domain

import com.plcoding.foldio.core.domain.BackgroundExportScheduler
import com.plcoding.foldio.core.domain.coroutines.DispatcherProvider
import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.Result
import com.plcoding.foldio.core.logging.FoldioLogger
import com.plcoding.foldio.conflicts.data.NoOpBackgroundUploadScheduler
import com.plcoding.foldio.downloads.domain.EnvelopeAndPlaintext
import com.plcoding.foldio.downloads.domain.FileContentResolver
import com.plcoding.foldio.externaledit.data.IosEditExchangeStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.test.runTest
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * iOS [IosExternalEditor] unit coverage for the **decrypt-failure seam** — the
 * one path that doesn't require a live UIKit presenter (which a unit test has
 * no way to supply). When [FileContentResolver.loadPlaintext] fails, none of
 * the three entry points should crash; each must return its feature-specific
 * terminal FAILED result WITHOUT attempting a presentation.
 *
 * The happy-path (decrypt succeeds → present QuickLook / share sheet) is
 * exercised on the simulator / device per the Manual Verification section of
 * the #153 commit — there is no top-most `UIViewController` in a headless test
 * harness, so asserting presentation here would only ever observe the
 * no-presenter branch and add no signal.
 */
class IosExternalEditorTest {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @AfterTest
    fun tearDown() {
        scope.coroutineContext[kotlinx.coroutines.Job]?.cancel()
    }

    private fun editor(
        resolver: FileContentResolver,
        scheduler: BackgroundExportScheduler = RecordingExportScheduler(),
    ): IosExternalEditor =
        IosExternalEditor(
            fileContentResolver = resolver,
            backgroundExportScheduler = scheduler,
            backgroundUploadScheduler = NoOpBackgroundUploadScheduler,
            // Real store: no App Group in a test host, so isAvailable() is false
            // and edit() takes the share-sheet fallback — the path under test.
            editExchangeStore = IosEditExchangeStore(
                dispatchers = ImmediateDispatchers,
                logger = NoopLogger,
            ),
            applicationScope = scope,
            dispatchers = ImmediateDispatchers,
            logger = NoopLogger,
        )

    @Test
    fun view_returns_FAILED_when_decrypt_fails() = runTest {
        val sut = editor(FailingFileContentResolver)
        val result = sut.view("file-1", "v1", "doc.txt", "text/plain", 10L)
        assertEquals(ViewLaunchResult.FAILED, result)
    }

    @Test
    fun download_enqueues_background_export_and_returns_LAUNCHED() = runTest {
        // #298: download no longer decrypts/presents inline — it hands the
        // export to the background-URLSession scheduler and returns LAUNCHED.
        // The resolver is irrelevant on this path (the engine fetches/decrypts
        // out of band), so even a failing resolver yields LAUNCHED.
        val scheduler = RecordingExportScheduler()
        val sut = editor(FailingFileContentResolver, scheduler)
        val result = sut.download("file-1", "v1", "doc.txt", "text/plain", 10L)
        assertEquals(DownloadLaunchResult.LAUNCHED, result)
        assertEquals(1, scheduler.enqueueCalls.size)
        val call = scheduler.enqueueCalls.single()
        assertEquals("file-1", call.fileId)
        assertEquals("v1", call.versionId)
        assertEquals("doc.txt", call.displayName)
    }

    @Test
    fun download_returns_FAILED_when_enqueue_throws() = runTest {
        val sut = editor(FailingFileContentResolver, ThrowingExportScheduler)
        val result = sut.download("file-1", "v1", "doc.txt", "text/plain", 10L)
        assertEquals(DownloadLaunchResult.FAILED, result)
    }

    @Test
    fun edit_returns_FAILED_when_decrypt_fails() = runTest {
        val sut = editor(FailingFileContentResolver)
        val result = sut.edit("file-1", "v1", "doc.txt", "text/plain", 10L)
        assertEquals(EditLaunchResult.FAILED, result)
    }

    private object FailingFileContentResolver : FileContentResolver {
        override suspend fun loadPlaintext(
            fileId: String,
            versionId: String,
        ): Result<ByteArray, DataError> = Result.Failure(DataError.Remote.NOT_FOUND)

        override suspend fun loadEnvelopeAndPlaintext(
            fileId: String,
            versionId: String,
        ): Result<EnvelopeAndPlaintext, DataError> = Result.Failure(DataError.Remote.NOT_FOUND)
    }

    private class RecordingExportScheduler : BackgroundExportScheduler {
        data class Call(
            val fileId: String,
            val versionId: String,
            val displayName: String,
            val mimeType: String,
        )

        val enqueueCalls = mutableListOf<Call>()

        override suspend fun enqueueExport(
            fileId: String,
            versionId: String,
            displayName: String,
            mimeType: String,
        ) {
            enqueueCalls += Call(fileId, versionId, displayName, mimeType)
        }
    }

    private object ThrowingExportScheduler : BackgroundExportScheduler {
        override suspend fun enqueueExport(
            fileId: String,
            versionId: String,
            displayName: String,
            mimeType: String,
        ): Unit = throw IllegalStateException("enqueue boom")
    }

    private object ImmediateDispatchers : DispatcherProvider {
        override val main get() = Dispatchers.Default
        override val io get() = Dispatchers.Default
        override val default get() = Dispatchers.Default
    }

    private object NoopLogger : FoldioLogger {
        override fun debug(tag: String, message: String, throwable: Throwable?) = Unit
        override fun info(tag: String, message: String, throwable: Throwable?) = Unit
        override fun warn(tag: String, message: String, throwable: Throwable?) = Unit
        override fun error(tag: String, message: String, throwable: Throwable?) = Unit
    }
}
