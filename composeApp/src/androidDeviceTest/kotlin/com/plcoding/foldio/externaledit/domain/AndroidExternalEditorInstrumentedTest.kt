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
import com.plcoding.foldio.externaledit.data.TestDispatchers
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
 * `AndroidExternalEditor.view` / `download` and the new
 * [DownloadsFolderWriter] (#298 — direct-to-Downloads export replaces the SAF
 * "Save as" picker). Lives in `androidDeviceTest` because Robolectric isn't on
 * this module's classpath (see `composeApp/build.gradle.kts:195`) and because
 * MediaStore needs a real device/emulator.
 *
 * Scoped narrowly to outcomes that don't depend on which third-party apps
 * happen to be installed on the test device:
 *  - `view()` MIME the OS can't handle → `NO_APP`.
 *  - `DownloadsFolderWriter` real MediaStore round-trip: insert pending → write
 *    bytes → finalize → read back → abandon-cleanup.
 *  - `download()` FAILED when the decrypt source can't be opened (the writer
 *    creates a real pending entry, the copy fails, the entry is abandoned).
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
    fun download_returns_FAILED_and_leaves_no_ghost_when_the_decrypt_source_cannot_be_opened() = runTest {
        // The writer creates a real pending Downloads entry, but the SAF source
        // URI resolves to no provider (no Koin/coordinator wired here) so
        // copyDecryptedTo throws → FAILED, and the pending entry is abandoned.
        val context = RecordingContextWrapper(realContext)
        val writer = DownloadsFolderWriter(realContext)
        val editor = newEditor(context, writer = writer)

        val before = countFoldioDownloads()

        val result = editor.download(
            fileId = "doc-unresolvable",
            versionId = "v-1",
            displayName = "foldio-fail-${System.nanoTime()}.txt",
            mimeType = "text/plain",
            plaintextSize = 42L,
        )

        assertEquals(DownloadLaunchResult.FAILED, result)
        // The abandon() in the failure branch must have removed the ghost, so
        // the Foldio Downloads count is unchanged.
        assertEquals(
            before,
            countFoldioDownloads(),
            "a failed copy must not leave a pending entry behind",
        )
    }

    /** Count Foldio entries currently in the Downloads collection. */
    private fun countFoldioDownloads(): Int =
        realContext.contentResolver.query(
            MediaStore.Downloads.EXTERNAL_CONTENT_URI,
            arrayOf(MediaStore.Downloads._ID),
            "${MediaStore.Downloads.RELATIVE_PATH} LIKE ?",
            arrayOf("${Environment.DIRECTORY_DOWNLOADS}/Foldio%"),
            null,
        )?.use { it.count } ?: 0

    private fun newEditor(
        context: Context,
        writer: DownloadsFolderWriter = DownloadsFolderWriter(realContext),
    ): AndroidExternalEditor = AndroidExternalEditor(
        context = context,
        activityHolder = biometricHolder, // no Activity bound → app-context fallback
        downloadsFolderWriter = writer,
        applicationScope = applicationScope,
        dispatchers = TestDispatchers(),
        logger = silentLogger,
    )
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
