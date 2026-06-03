package com.plcoding.foldio.externaledit.data

import android.net.Uri
import com.plcoding.foldio.core.logging.FoldioLogger
import com.plcoding.foldio.externaledit.domain.ActivitySaveAsBridge
import com.plcoding.foldio.externaledit.domain.SaveAsPicker
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Process-scoped bridge between [AndroidExternalEditor.download] (a Koin
 * `single`, no Activity reference) and the foreground Activity that hosts the
 * SAF `ACTION_CREATE_DOCUMENT` picker (W5' preview pivot — closes #172).
 *
 * Why a bridge, not a direct `startActivityForResult`:
 *  - SAF save-as on AndroidX requires a [androidx.activity.result.ActivityResultLauncher]
 *    registered during the Activity's `STARTED` lifecycle (Lint / lifecycle
 *    rule). `AndroidExternalEditor` is a process-lifetime singleton and cannot
 *    own a launcher.
 *  - Same indirection precedent as [com.plcoding.foldio.auth.platform.BiometricActivityHolder]:
 *    the platform-scoped service hands the Activity-bound work back to the
 *    Activity through a small held reference, with a `WeakReference`-style
 *    contract so a dead Activity doesn't leak.
 *
 * Contract:
 *  - `MainActivity.onCreate` registers a [CreateDocument] launcher and calls
 *    [bindLauncher] with a `(displayName, mimeType) -> Unit` that drives the
 *    launcher; `onDestroy` calls [unbindLauncher].
 *  - The launcher's result callback funnels back through [deliverResult].
 *  - `AndroidExternalEditor.download` suspends on [requestSave] until either
 *    the user picks a destination (`Uri`) or dismisses the picker (`null`).
 *
 * A single in-flight save is serialised by [mutex] — there is no UI surface for
 * concurrent save-as requests today (the user can only tap one Download row at
 * a time), and serialising is cheaper than the cross-thread routing that
 * multi-request would need.
 */
internal class SafSaveAsBridge(
    private val logger: FoldioLogger,
) : SaveAsPicker, ActivitySaveAsBridge {

    /**
     * Set by MainActivity to actually trigger the SAF picker. `null` when no
     * Activity is bound (the app is fully backgrounded with no recreate
     * pending) — in that window [requestSave] reports as if the user cancelled,
     * which is safer than silently dropping the request.
     */
    @Volatile
    private var launcher: ((displayName: String, mimeType: String) -> Unit)? = null

    /**
     * Pending deferred for an in-flight save. Replaced atomically inside
     * [mutex] so [deliverResult] always completes the *current* request, never
     * one that was racing a prior cancellation.
     */
    @Volatile
    private var pending: CompletableDeferred<Uri?>? = null

    /**
     * Serialises in-flight save requests (one at a time — the UI cannot dispatch
     * two save-as flows concurrently). Without it, a second `requestSave` while
     * the picker is up would either lose the first deferred or deliver the
     * first picker's result to the second caller.
     */
    private val mutex = Mutex()

    /**
     * MainActivity calls this in `onCreate` once it has registered a
     * `CreateDocument` launcher. The supplied lambda must call
     * `launcher.launch(displayName)` with the appropriate mime; the
     * `ActivityResultContract` cannot be set after registration so the
     * mimeType travels via the lambda capture each launch.
     */
    override fun bindLauncher(launch: (displayName: String, mimeType: String) -> Unit) {
        launcher = launch
    }

    /**
     * MainActivity calls this in `onDestroy`. If an Activity is recreated
     * mid-save the new instance will re-register and `bindLauncher` overwrites
     * the stale reference — the unbind only fires for the final teardown.
     */
    override fun unbindLauncher(launch: (displayName: String, mimeType: String) -> Unit) {
        if (launcher === launch) {
            launcher = null
        }
    }

    /**
     * Suspends until the user picks a destination URI or dismisses the picker.
     * Returns `null` when no Activity is bound (no foreground host) or the user
     * cancelled. Mutex-serialised so concurrent calls queue rather than collide.
     */
    override suspend fun requestSave(displayName: String, mimeType: String): Uri? =
        mutex.withLock {
            val l = launcher
            if (l == null) {
                logger.warn(
                    tag = TAG,
                    message = "saveAs requested but no Activity launcher bound — treating as cancelled",
                )
                return@withLock null
            }
            val deferred = CompletableDeferred<Uri?>()
            pending = deferred
            try {
                l(displayName, mimeType)
                deferred.await()
            } catch (e: CancellationException) {
                // Caller scope cancelled — clear the pending so a late
                // ActivityResult doesn't complete an already-cancelled
                // deferred (no-op anyway, but tidies the slot).
                pending = null
                throw e
            } finally {
                if (pending === deferred) pending = null
            }
        }

    /**
     * Activity result callback. Completes the in-flight deferred (if any).
     * Tolerant of stray results (e.g. a result delivered after caller
     * cancellation) — the deferred completion is a no-op in that case.
     */
    override fun deliverResult(uri: Uri?) {
        val d = pending
        if (d == null) {
            logger.info(
                tag = TAG,
                message = "saveAs result delivered with no pending request — ignoring",
            )
            return
        }
        d.complete(uri)
    }

    private companion object {
        const val TAG = "ExternalEdit"
    }
}
