package com.plcoding.foldio.externaledit.data

import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.plcoding.foldio.core.logging.FoldioLogger
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * Unit-flavoured instrumented tests for [SafSaveAsBridge] — the
 * Activity-result indirection that lets the process-scoped
 * `AndroidExternalEditor.download` suspend on a user pick (W5' preview pivot,
 * #172). Lives in androidDeviceTest because [Uri.parse] needs the Android
 * platform implementation; the bridge itself has no UI surface and no
 * BiometricActivityHolder coupling — only deferred-completion semantics.
 *
 * The three branches that matter and are exercised here:
 *  1. Normal pick: a bound launcher fires, the activity result callback
 *     funnels back through [SafSaveAsBridge.deliverResult] with a non-null
 *     URI, and the suspending [SafSaveAsBridge.requestSave] resumes with it.
 *  2. Cancelled pick: the launcher fires, the callback delivers `null`,
 *     and `requestSave` resumes with `null` (call site maps to CANCELLED).
 *  3. No Activity bound: `requestSave` short-circuits to `null` immediately
 *     (treated as cancelled at the call site rather than silently hanging).
 *
 * A late `deliverResult` with no pending request is tolerated as a no-op so
 * a stale ActivityResult delivered after caller cancellation never blows up
 * the bridge.
 */
@RunWith(AndroidJUnit4::class)
class SafSaveAsBridgeTest {

    private val silentLogger = object : FoldioLogger {
        override fun debug(tag: String, message: String, throwable: Throwable?) = Unit
        override fun info(tag: String, message: String, throwable: Throwable?) = Unit
        override fun warn(tag: String, message: String, throwable: Throwable?) = Unit
        override fun error(tag: String, message: String, throwable: Throwable?) = Unit
    }

    @Test
    fun `requestSave with no launcher bound returns null without suspending forever`() = runTest {
        val bridge = SafSaveAsBridge(silentLogger)
        // No bindLauncher(...) call — no foreground host is "available".
        val result = bridge.requestSave("notes.txt", "text/plain")
        assertNull(result, "no Activity bound should resolve to null (cancelled-equivalent)")
    }

    @Test
    fun `requestSave resolves to the URI delivered by the bound launcher`() = runTest {
        val bridge = SafSaveAsBridge(silentLogger)
        val captured = mutableListOf<Pair<String, String>>()
        bridge.bindLauncher { displayName, mime -> captured += displayName to mime }

        val expected = Uri.parse("content://com.android.externalstorage.documents/document/primary%3ADownloads%2Fnotes.txt")
        val deferred = async { bridge.requestSave("notes.txt", "text/plain") }

        // The launcher captures the suggested name + mime; on the real device
        // these flow into CreateDocument("*/*"). Simulate the ActivityResult
        // by funnelling the destination URI back through deliverResult.
        bridge.deliverResult(expected)

        assertEquals(expected, deferred.await())
        assertEquals(listOf("notes.txt" to "text/plain"), captured)
    }

    @Test
    fun `requestSave resolves to null when the user cancels the picker`() = runTest {
        val bridge = SafSaveAsBridge(silentLogger)
        bridge.bindLauncher { _, _ -> /* launcher fires, user cancels later */ }

        val deferred = async { bridge.requestSave("photo.jpg", "image/jpeg") }
        bridge.deliverResult(null)

        assertNull(deferred.await(), "RESULT_CANCELED should resolve the deferred to null")
    }

    @Test
    fun `deliverResult before any requestSave is a tolerated no-op`() = runTest {
        val bridge = SafSaveAsBridge(silentLogger)
        bridge.bindLauncher { _, _ -> }

        // Stray result (e.g. delivered after caller scope cancellation).
        // Must not throw and must not corrupt the next requestSave slot.
        bridge.deliverResult(Uri.parse("content://stale/uri"))

        val expected = Uri.parse("content://fresh/uri")
        val deferred = async { bridge.requestSave("file.bin", "*/*") }
        bridge.deliverResult(expected)

        assertEquals(expected, deferred.await())
    }

    @Test
    fun `unbindLauncher only clears when the identity matches`() = runTest {
        val bridge = SafSaveAsBridge(silentLogger)
        val first: (String, String) -> Unit = { _, _ -> }
        val second: (String, String) -> Unit = { _, _ -> }

        bridge.bindLauncher(first)
        // A new MainActivity recreate would bind a *different* lambda; the old
        // one's onDestroy fires unbind(first) AFTER the new one's bind — the
        // unbind should be a no-op in that case so the second instance stays
        // wired up.
        bridge.bindLauncher(second)
        bridge.unbindLauncher(first)

        // Confirm `second` is still the active launcher: a requestSave should
        // route through it, not short-circuit to null.
        val expected = Uri.parse("content://post-recreate/uri")
        val deferred = async { bridge.requestSave("doc.md", "text/markdown") }
        bridge.deliverResult(expected)

        assertEquals(expected, deferred.await())
    }
}
