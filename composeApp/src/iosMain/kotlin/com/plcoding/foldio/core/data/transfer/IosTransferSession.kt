package com.plcoding.foldio.core.data.transfer

import com.plcoding.foldio.core.logging.FoldioLogger
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import platform.Foundation.NSURLSession
import platform.Foundation.NSURLSessionConfiguration
import platform.Foundation.NSURLSessionDelegateProtocol
import platform.Foundation.NSURLSessionTask
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue

/**
 * Reusable spine for Foldio's OUT-OF-PROCESS background transfers (#298 export today;
 * download / upload to follow). Owns one `background(withIdentifier:)` NSURLSession with
 * `sessionSendsLaunchEvents = true` + `discretionary = false`, so transfers survive
 * suspension / termination and relaunch the app on completion. Apple requires the
 * same-identifier session be recreated eagerly at launch before any completion is delivered
 * — hence [ensureSession] (called from the `createdAtStart` owner + the
 * [IosBackgroundTransferBridge]).
 *
 * The base holds the concern-agnostic mechanics: session creation, the pending-task stash
 * (create → persist id → resume, so a fast finish can't race a NO_TASK row), and the
 * stashed-Swift-completion-handler discipline ([CompletionHandlerStash]). Concrete
 * subclasses ([IosExportUrlSession] and future download/upload sessions) supply their
 * task-type delegate via [delegate] — a FINAL `NSObject` (Kotlin/Native forbids non-final
 * subclasses of Obj-C classes, so the delegate can't be inherited). The delegate's
 * `URLSessionDidFinishEventsForBackgroundURLSession` forwards one line to
 * [CompletionHandlerStash.finishEvents], keeping the invoke-once-on-main discipline shared.
 */
@OptIn(ExperimentalForeignApi::class)
internal abstract class IosTransferSession(
    // Public (ARCH-001): the identifier-routed [IosBackgroundTransferBridge]
    // resolves the owning session generically via `koin.getAll<IosTransferSession>()`
    // filtered on this val — so `core.data.transfer` never names a concrete
    // feature session type. Each feature binds its own session in the platform
    // DI module (also `bind IosTransferSession::class`).
    val sessionIdentifier: String,
    private val logger: FoldioLogger,
) {

    /** The concrete task-type delegate — a final `NSObject` conforming to the session's protocol. */
    protected abstract val delegate: NSURLSessionDelegateProtocol

    /**
     * Shared stash for the Swift `handleEventsForBackgroundURLSession` completion handler.
     * The subclass's delegate forwards `URLSessionDidFinishEventsForBackgroundURLSession`
     * here so the invoke-once-on-the-main-queue discipline stays in one place.
     */
    protected val completionStash = CompletionHandlerStash()

    // Tasks created but not yet resumed, keyed by taskIdentifier — so the owner engine can
    // persist the id BEFORE resume() starts the out-of-process transfer (else a fast finish
    // races a still-NO_TASK row).
    private val pendingMutex = Mutex()
    private val pendingTasks = mutableMapOf<Long, NSURLSessionTask>()

    // `lazy` so construction (which the `createdAtStart` owner triggers) eagerly recreates
    // the same-identifier session at launch.
    protected val session: NSURLSession by lazy {
        val config = NSURLSessionConfiguration.backgroundSessionConfigurationWithIdentifier(sessionIdentifier)
        config.sessionSendsLaunchEvents = true
        config.discretionary = false
        NSURLSession.sessionWithConfiguration(
            configuration = config,
            delegate = delegate,
            delegateQueue = null,
        )
    }

    /** Force the session into existence (eager same-identifier recreation at launch). */
    fun ensureSession() {
        session
    }

    /** Stash a created-but-not-yet-resumed task so [resume] can start it after its id is persisted. */
    protected suspend fun stashPendingTask(id: Long, task: NSURLSessionTask) {
        pendingMutex.withLock { pendingTasks[id] = task }
    }

    /** Starts a task previously stashed by a subclass's create step. */
    suspend fun resume(taskId: Long) {
        val task = pendingMutex.withLock { pendingTasks.remove(taskId) }
        task?.resume()
    }

    /** Stash the Swift `handleEventsForBackgroundURLSession` completion handler. */
    fun setPendingCompletionHandler(handler: (() -> Unit)?) {
        completionStash.handler = handler
    }

    /**
     * Holds the Swift `handleEvents` completion handler and invokes it exactly once — on the
     * main queue — from a delegate's `URLSessionDidFinishEventsForBackgroundURLSession`,
     * then nils it. A plain class (not an `NSObject`) so it can be composed into any final
     * delegate rather than inherited.
     */
    internal class CompletionHandlerStash {
        var handler: (() -> Unit)? = null

        fun finishEvents() {
            // All queued delegate messages delivered — tell iOS we're done so it can
            // snapshot / re-suspend. Apple requires this on the main queue.
            val h = handler
            handler = null
            dispatch_async(dispatch_get_main_queue()) {
                h?.invoke()
            }
        }
    }

    companion object {
        /** Sentinel "no URLSession task yet" id. Real task identifiers are ≥ 0. */
        const val NO_TASK = -1L
    }
}
