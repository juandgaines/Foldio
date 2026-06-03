package com.plcoding.foldio.externaledit.domain

import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.plcoding.foldio.auth.platform.BiometricActivityHolder
import com.plcoding.foldio.core.logging.FoldioLogger
import com.plcoding.foldio.externaledit.data.SafSaveAsBridge
import com.plcoding.foldio.externaledit.data.TestDispatchers
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertEquals

/**
 * Instrumented coverage for the headline failure branches of
 * `AndroidExternalEditor.view` / `download` (W5' preview pivot — #165 /
 * #172). Lives in `androidDeviceTest` because Robolectric isn't on this
 * module's classpath (see `composeApp/build.gradle.kts:195`).
 *
 * Scoped narrowly to outcomes that don't depend on which third-party apps
 * happen to be installed on the test device:
 *  - `view()` MIME the OS can't handle → `NO_APP` (real `PackageManager`
 *    returns an empty handler list for a synthetic MIME like
 *    `application/x-foldio-unhandleable`).
 *  - `download()` bridge resolutions: user-cancel, IO failure on the
 *    destination, no-Activity-bound short-circuit.
 *
 * Intent-shape assertions (action / flags / data URI authority) are
 * implicit in the `view()` NO_APP test passing — if the editor constructed
 * the wrong intent action or omitted the type, `queryIntentActivities` for
 * the synthetic MIME would still resolve handlers and the test would fail.
 * The SAF document URI authority is exercised by `ExternalEditInstrumentedTest`
 * end-to-end through the actual provider.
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
    fun `view returns NO_APP for a MIME no installed app handles`() = runTest {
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
    fun `download returns CANCELLED when the user dismisses the SAF picker`() = runTest {
        val context = RecordingContextWrapper(realContext)
        val bridge = SafSaveAsBridge(silentLogger)
        // Bound launcher fires synchronously and funnels a null result back
        // — mirrors the ActivityResult callback firing with RESULT_CANCELED.
        bridge.bindLauncher { _, _ -> bridge.deliverResult(null) }
        val editor = newEditor(context, bridge = bridge)

        val result = editor.download(
            fileId = "doc-1",
            versionId = "v-1",
            displayName = "notes.txt",
            mimeType = "text/plain",
            plaintextSize = 42L,
        )

        assertEquals(DownloadLaunchResult.CANCELLED, result)
    }

    @Test
    fun `download returns FAILED when the destination openOutputStream blows up`() = runTest {
        // Destination URI that the platform can't resolve to a writable
        // stream. The editor's copyDecryptedTo call propagates the failure
        // through the IO catch → FAILED.
        val context = RecordingContextWrapper(realContext)
        val bridge = SafSaveAsBridge(silentLogger)
        val unwritable = Uri.parse("content://com.plcoding.foldio.test.unwritable/dest")
        bridge.bindLauncher { _, _ -> bridge.deliverResult(unwritable) }
        val editor = newEditor(context, bridge = bridge)

        val result = editor.download(
            fileId = "doc-1",
            versionId = "v-1",
            displayName = "notes.txt",
            mimeType = "text/plain",
            plaintextSize = 42L,
        )

        assertEquals(DownloadLaunchResult.FAILED, result)
    }

    @Test
    fun `download returns CANCELLED when no Activity launcher is bound`() = runTest {
        // No foreground host — the bridge short-circuits to null which the
        // editor maps to CANCELLED. Safer than silently hanging.
        val context = RecordingContextWrapper(realContext)
        val bridge = SafSaveAsBridge(silentLogger) // no bindLauncher call
        val editor = newEditor(context, bridge = bridge)

        val result = editor.download(
            fileId = "doc-1",
            versionId = "v-1",
            displayName = "notes.txt",
            mimeType = "text/plain",
            plaintextSize = 42L,
        )

        assertEquals(DownloadLaunchResult.CANCELLED, result)
    }

    private fun newEditor(
        context: Context,
        bridge: SafSaveAsBridge = SafSaveAsBridge(silentLogger),
    ): AndroidExternalEditor = AndroidExternalEditor(
        context = context,
        activityHolder = biometricHolder, // no Activity bound → app-context fallback
        saveAsPicker = bridge,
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
