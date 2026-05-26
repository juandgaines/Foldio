package com.plcoding.foldio.upload.data

import com.plcoding.foldio.upload.domain.UploadTerminalEvent

import com.plcoding.foldio.upload.domain.UploadProgressSource

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/**
 * In-process event bus that bridges the iOS `BGContinuedProcessingTask`
 * handler's terminal-state emissions to the foreground [IosUploadProgressSource]
 * observer.
 *
 * Both the [UploadBGTaskHandler] (which runs in the app process when iOS
 * wakes us for background work) and the [IosUploadProgressSource]
 * (collected by `FileBrowserViewModel.onStart`) live in the same KMP
 * `iosMain` source set and resolve to the same Kotlin/Native singleton —
 * no cross-process IPC, no NSNotificationCenter detour. The handler
 * calls [emit] when a `resumeUpload` returns terminal; the observer
 * reads via [events].
 *
 * ## Why a SharedFlow with replay = 0
 *
 * Same semantic as the Android observer's "first-emission flush" fix
 * (see `WorkManagerUploadProgressSource`): if the BGTask completes
 * while the foreground app is not subscribed (e.g., app fully killed,
 * scene backgrounded with no active VM), the user does NOT get a
 * snackbar on next launch — they see the file in their list via the
 * R5.1 SSE refresh instead. Terminal snackbars are informational, not
 * actionable; ghost-snackbar storms on cold-start (which Android had)
 * are worse than missing one.
 *
 * `extraBufferCapacity = 64` covers a handler invocation draining a
 * full R5.2d batch (`MAX_BATCH_FILES = 50`) while the observer is briefly
 * resubscribing across a configuration change — sized above the cap with
 * headroom so a 50-completion burst against a transient slow subscriber
 * cannot silently drop terminal events and strand rows as `Queued` in
 * `BatchUploadProgressSheet`. `tryEmit` still returns false on overflow
 * but the buffer is now large enough that overflow requires pathological
 * back-pressure, not a normal full-batch completion burst.
 */
internal object IosUploadTerminalEventBus {

    private val _events = MutableSharedFlow<UploadTerminalEvent>(
        replay = 0,
        extraBufferCapacity = 64,
    )

    /** Read side — consumed by [IosUploadProgressSource]. */
    val events: Flow<UploadTerminalEvent> = _events.asSharedFlow()

    /**
     * Write side — called from [UploadBGTaskHandler] after each
     * `resumeUpload` settles to a terminal state. `tryEmit` is the
     * non-suspending variant; we don't care if the buffer overflows
     * (would only matter under pathological observer-back-pressure,
     * which doesn't happen for ~one-event-per-upload cardinality).
     */
    fun emit(event: UploadTerminalEvent) {
        _events.tryEmit(event)
    }
}
