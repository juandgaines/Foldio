package com.plcoding.foldio.externaledit.domain

import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.os.Environment
import android.provider.MediaStore
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.plcoding.foldio.auth.platform.BiometricActivityHolder
import com.plcoding.foldio.core.logging.FoldioLogger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Instrumented coverage for the headline branches of
 * `AndroidExternalEditor.view` / `download` and the
 * [DownloadsFolderWriter] (#298 — direct-to-Downloads export). Lives in
 * `androidDeviceTest` because Robolectric isn't on this module's classpath (see
 * `composeApp/build.gradle.kts:195`) and because MediaStore needs a real
 * device/emulator.
 *
 * Scoped narrowly to outcomes that don't depend on which third-party apps
 * happen to be installed on the test device:
 *  - `view()` MIME the OS can't handle → `NO_APP`.
 *  - `DownloadsFolderWriter` real MediaStore round-trip: insert pending → write
 *    bytes → finalize → read back → abandon-cleanup (the export Worker uses
 *    this writer to land the decrypted plaintext in Downloads).
 *  - `download()` now ENQUEUES a background export Worker: it returns LAUNCHED
 *    when the scheduler accepts the enqueue, FAILED when the scheduler throws.
 */
@RunWith(AndroidJUnit4::class)
class AndroidExternalEditorInstrumentedTest {

    private val realContext: Context get() = ApplicationProvider.getApplicationContext()

    private val silentLogger = object : FoldioLogger {
        override fun debug(tag: String, message: String, throwable: Throwable?) = Unit
        override fun info(tag: String, message: String, throwable: Throwable?) = Unit
        override fun warn(tag: String, message: String, throwable: Throwable?) = Unit
        override fun error(tag: String, message: String, throwable: Throwable?) = Unit
    }

    private val biometricHolder = BiometricActivityHolder()

    private val applicationScope = CoroutineScope(SupervisorJob())

    @After
    fun tearDown() {
        applicationScope.cancel()
    }

    @Test
    fun view_returns_NO_APP_for_a_MIME_no_installed_app_handles() = runTest {
        // No installed app on any test image registers for this synthetic
        // MIME, and the editor short-circuits on the empty
        // queryIntentActivities result before ever attempting startActivity.
        // The recording wrapper confirms no launch happened.
        val context = RecordingContextWrapper(realContext)
        val editor = newEditor(context)

        val result = editor.view(
            fileId = "doc-1",
            versionId = "v-1",
            displayName = "obscure.foldio",
            mimeType = "application/x-foldio-unhandleable",
            plaintextSize = 42L,
        )

        assertEquals(ViewLaunchResult.NO_APP, result)
        assertEquals(
            emptyList(),
            context.startedActivities,
            "view() must not call startActivity when the handler list is empty",
        )
    }

    @Test
    fun downloadsFolderWriter_inserts_writes_finalizes_and_reads_back() {
        // End-to-end MediaStore round-trip: the pending entry must be writable,
        // become visible after finalize, and contain exactly the bytes written.
        val writer = DownloadsFolderWriter(realContext)
        val name = "foldio-test-${System.nanoTime()}.txt"
        val payload = "hello downloads".encodeToByteArray()

        val uri = writer.newDownloadDestination(name, "text/plain")
        assertNotNull(uri, "newDownloadDestination must return a content Uri")

        try {
            realContext.contentResolver.openOutputStream(uri)!!.use { out ->
                out.write(payload)
                out.flush()
            }
            writer.finalizePending(uri)

            // IS_PENDING must be cleared so other apps can see the file.
            realContext.contentResolver.query(
                uri,
                arrayOf(
                    MediaStore.Downloads.IS_PENDING,
                    MediaStore.Downloads.RELATIVE_PATH,
                ),
                null,
                null,
                null,
            )!!.use { cursor ->
                assertTrue(cursor.moveToFirst())
                val pending = cursor.getInt(
                    cursor.getColumnIndexOrThrow(MediaStore.Downloads.IS_PENDING),
                )
                assertEquals(0, pending, "finalizePending must clear IS_PENDING")
                val relPath = cursor.getString(
                    cursor.getColumnIndexOrThrow(MediaStore.Downloads.RELATIVE_PATH),
                )
                assertTrue(
                    relPath.startsWith("${Environment.DIRECTORY_DOWNLOADS}/Foldio"),
                    "must land under Download/Foldio/ — was $relPath",
                )
            }

            val readBack = realContext.contentResolver.openInputStream(uri)!!.use { it.readBytes() }
            assertEquals(payload.toList(), readBack.toList(), "bytes must round-trip")
        } finally {
            writer.abandon(uri)
        }
    }

    @Test
    fun downloadsFolderWriter_abandon_removes_a_pending_entry() {
        val writer = DownloadsFolderWriter(realContext)
        val uri = writer.newDownloadDestination(
            "foldio-abandon-${System.nanoTime()}.txt",
            "text/plain",
        )
        assertNotNull(uri)

        writer.abandon(uri)

        // After abandon the row must be gone — query returns no rows.
        realContext.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            assertEquals(0, cursor.count, "abandon must delete the pending entry")
        }
    }

    @Test
    fun download_returns_LAUNCHED_and_enqueues_the_export_when_the_scheduler_accepts() = runTest {
        // #298: download() no longer copies in-process — it hands the export to
        // the BackgroundExportScheduler and returns LAUNCHED. The fake records
        // the enqueue so we assert the resolved MIME + identity were forwarded.
        val context = RecordingContextWrapper(realContext)
        val scheduler = RecordingExportScheduler()
        val editor = newEditor(context, scheduler = scheduler)

        val result = editor.download(
            fileId = "doc-1",
            versionId = "v-1",
            displayName = "report.txt",
            mimeType = "text/plain",
            plaintextSize = 42L,
        )

        assertEquals(DownloadLaunchResult.LAUNCHED, result)
        assertEquals(1, scheduler.enqueued.size, "download() must enqueue exactly one export")
        val call = scheduler.enqueued.single()
        assertEquals("doc-1", call.fileId)
        assertEquals("v-1", call.versionId)
        assertEquals("report.txt", call.displayName)
        assertEquals("text/plain", call.mimeType)
    }

    @Test
    fun download_returns_FAILED_when_the_scheduler_throws() = runTest {
        // A scheduling failure (e.g. WorkManager rejected the request) maps to
        // FAILED so the VM surfaces the error snackbar.
        val context = RecordingContextWrapper(realContext)
        val scheduler = RecordingExportScheduler(throwOnEnqueue = true)
        val editor = newEditor(context, scheduler = scheduler)

        val result = editor.download(
            fileId = "doc-2",
            versionId = "v-1",
            displayName = "report.txt",
            mimeType = "text/plain",
            plaintextSize = 42L,
        )

        assertEquals(DownloadLaunchResult.FAILED, result)
    }

    private fun newEditor(
        context: Context,
        scheduler: BackgroundExportScheduler = RecordingExportScheduler(),
    ): AndroidExternalEditor = AndroidExternalEditor(
        context = context,
        activityHolder = biometricHolder, // no Activity bound → app-context fallback
        backgroundExportScheduler = scheduler,
        applicationScope = applicationScope,
        logger = silentLogger,
    )
}

/** Records every enqueueExport call; optionally throws to exercise the FAILED branch. */
private class RecordingExportScheduler(
    private val throwOnEnqueue: Boolean = false,
) : BackgroundExportScheduler {

    data class Call(
        val fileId: String,
        val versionId: String,
        val displayName: String,
        val mimeType: String,
    )

    val enqueued = mutableListOf<Call>()

    override suspend fun enqueueExport(
        fileId: String,
        versionId: String,
        displayName: String,
        mimeType: String,
    ) {
        if (throwOnEnqueue) error("enqueue rejected")
        enqueued += Call(fileId, versionId, displayName, mimeType)
    }
}

/**
 * Records every `startActivity` call without launching anything. Pure
 * platform `ContextWrapper` — no Robolectric, no Mockito. The `view()` /
 * `download()` tests only need to assert outcomes that don't depend on a
 * real app actually launching, so suppressing the launch is sufficient.
 */
private class RecordingContextWrapper(base: Context) : ContextWrapper(base) {

    val startedActivities = mutableListOf<Intent>()

    override fun startActivity(intent: Intent) {
        startedActivities += intent
    }

    override fun startActivity(intent: Intent, options: android.os.Bundle?) {
        startedActivities += intent
    }
}
