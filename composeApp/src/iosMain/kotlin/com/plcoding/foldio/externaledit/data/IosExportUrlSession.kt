package com.plcoding.foldio.externaledit.data

import com.plcoding.foldio.core.logging.FoldioLogger
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import platform.Foundation.NSError
import platform.Foundation.NSFileManager
import platform.Foundation.NSURL
import platform.Foundation.NSURLErrorBackgroundTaskCancelledReasonKey
import platform.Foundation.NSURLErrorCancelled
import platform.Foundation.NSURLErrorDomain
import platform.Foundation.NSURLRequest
import platform.Foundation.NSURLSession
import platform.Foundation.NSURLSessionConfiguration
import platform.Foundation.NSURLSessionDownloadDelegateProtocol
import platform.Foundation.NSURLSessionDownloadTask
import platform.Foundation.NSURLSessionTask
import platform.Foundation.NSUUID
import platform.darwin.NSObject
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue
import org.koin.mp.KoinPlatformTools

private const val DELEGATE_TAG = "ExportUrlSession"

/**
 * Owns the singleton background `NSURLSession` for the #298 Files-Downloads
 * export and starts download tasks on it. The session is configured
 * `background(withIdentifier:)` so transfers run OUT OF PROCESS — they survive
 * app suspension / termination and relaunch the app on completion.
 *
 * ## The canonical background-session contract
 *
 *  - **EAGER recreation at launch.** Apple requires the SAME-identifier session
 *    to be recreated as soon as the app launches (foreground OR background
 *    relaunch), BEFORE any completion can be delivered. We recreate it in the
 *    engine's Koin construction (`createdAtStart`) so the delegate is wired
 *    before iOS delivers `urlSession:downloadTask:didFinishDownloadingTo:`.
 *  - **`sessionSendsLaunchEvents = true`** so finishing while terminated
 *    relaunches the app into the background.
 *  - **`isDiscretionary = false`** so the OS doesn't defer a user-initiated
 *    "Download" indefinitely.
 *  - **The stored Swift completion handler.** When iOS relaunches us in the
 *    background for a finished transfer it passes a completion handler via
 *    `application(_:handleEventsForBackgroundURLSession:completionHandler:)`.
 *    We stash it ([setPendingCompletionHandler]) and invoke it on the main
 *    queue from `urlSessionDidFinishEventsForBackgroundURLSession` — the signal
 *    that all enqueued delegate messages have been delivered.
 *
 * ## Delegate → engine, lazily
 *
 * The delegate ([Delegate]) forwards callbacks to [IosExportEngine], resolved
 * LAZILY from Koin on first use rather than constructor-injected — the engine
 * depends on this session, so a constructor edge both ways would be a Koin
 * cycle. By the time any delegate callback fires the graph is fully built.
 */
@OptIn(ExperimentalForeignApi::class)
internal class IosExportUrlSession(
    private val logger: FoldioLogger,
) : ExportTransfer {

    private val delegate = Delegate(logger)

    // Tasks created but not yet resumed, keyed by taskIdentifier — so the engine
    // can persist the id BEFORE resume() starts the out-of-process download (else
    // a fast finish races the still-NO_TASK row).
    private val pendingMutex = Mutex()
    private val pendingTasks = mutableMapOf<Long, NSURLSessionDownloadTask>()

    // The background session. `lazy` so construction (which the Koin
    // `createdAtStart` engine triggers) eagerly recreates the same-identifier
    // session at launch.
    private val session: NSURLSession by lazy {
        val config = NSURLSessionConfiguration.backgroundSessionConfigurationWithIdentifier(SESSION_IDENTIFIER)
        config.sessionSendsLaunchEvents = true
        config.discretionary = false
        NSURLSession.sessionWithConfiguration(
            configuration = config,
            delegate = delegate,
            delegateQueue = null,
        )
    }

    /** Force the session into existence (eager recreation at launch). */
    fun ensureSession() {
        session
    }

    override suspend fun createDownload(url: String): Long {
        val nsUrl = NSURL.URLWithString(url) ?: return NO_TASK
        val task: NSURLSessionDownloadTask = session.downloadTaskWithRequest(NSURLRequest.requestWithURL(nsUrl))
        val id = task.taskIdentifier.toLong()
        pendingMutex.withLock { pendingTasks[id] = task }
        return id
    }

    override suspend fun resume(taskId: Long) {
        val task = pendingMutex.withLock { pendingTasks.remove(taskId) }
        task?.resume()
    }

    /** Stash the Swift `handleEventsForBackgroundURLSession` completion handler. */
    fun setPendingCompletionHandler(handler: (() -> Unit)?) {
        delegate.pendingCompletionHandler = handler
    }

    /**
     * NSURLSession download delegate. Forwards to the engine; on finish it
     * MOVES the temp file synchronously (the OS deletes it once this returns).
     */
    private class Delegate(
        private val logger: FoldioLogger,
    ) : NSObject(), NSURLSessionDownloadDelegateProtocol {

        var pendingCompletionHandler: (() -> Unit)? = null

        private val engine: IosExportEngine?
            get() = KoinPlatformTools.defaultContext().getOrNull()?.get()

        override fun URLSession(
            session: NSURLSession,
            downloadTask: NSURLSessionDownloadTask,
            didWriteData: Long,
            totalBytesWritten: Long,
            totalBytesExpectedToWrite: Long,
        ) {
            engine?.onProgress(
                taskId = downloadTask.taskIdentifier.toLong(),
                written = totalBytesWritten,
                total = totalBytesExpectedToWrite,
            )
        }

        override fun URLSession(
            session: NSURLSession,
            downloadTask: NSURLSessionDownloadTask,
            didFinishDownloadingToURL: NSURL,
        ) {
            // MUST move the temp synchronously — iOS deletes it when this
            // returns. Move into the engine's ApplicationSupport staging dir.
            val taskId = downloadTask.taskIdentifier.toLong()
            val destPath = moveTempToCipherDir(didFinishDownloadingToURL)
            if (destPath == null) {
                // Non-recoverable: the OS temp is deleted on return, so there's
                // nothing to retry. Surface a failure instead of leaving the job
                // frozen in AWAITING_BYTES with a stuck notification.
                logger.warn(tag = DELEGATE_TAG, message = "export: could not move finished temp for task=$taskId")
                engine?.onTransferError(taskId, recoverable = false, reason = "MOVE_FAILED")
                return
            }
            engine?.onBytesLanded(taskId, destPath)
        }

        override fun URLSession(
            session: NSURLSession,
            task: NSURLSessionTask,
            didCompleteWithError: NSError?,
        ) {
            val error = didCompleteWithError ?: return // success handled in didFinishDownloading
            val taskId = task.taskIdentifier.toLong()
            // Force-quit / connection-loss interruptions are recoverable — the
            // foreground resume scan re-enqueues. A background-cancelled task
            // carries NSURLErrorBackgroundTaskCancelledReasonKey.
            val recoverable = error.domain == NSURLErrorDomain &&
                (
                    error.code == NSURLErrorCancelled ||
                        error.userInfo[NSURLErrorBackgroundTaskCancelledReasonKey] != null
                    )
            engine?.onTransferError(
                taskId = taskId,
                recoverable = recoverable,
                reason = "URLSESSION_${error.code}",
            )
        }

        override fun URLSessionDidFinishEventsForBackgroundURLSession(session: NSURLSession) {
            // All queued delegate messages delivered — tell iOS we're done so it
            // can snapshot / re-suspend. Apple requires this on the main queue.
            val handler = pendingCompletionHandler
            pendingCompletionHandler = null
            dispatch_async(dispatch_get_main_queue()) {
                handler?.invoke()
            }
        }

        /** Move the URLSession temp into `ApplicationSupport/export_cipher/<uuid>.bin`. Sync. */
        private fun moveTempToCipherDir(tempUrl: NSURL): String? {
            val manager = NSFileManager.defaultManager
            // ApplicationSupport, not Documents — the latter is surfaced to Files
            // by UIFileSharingEnabled. Must match IosExportEngine.CIPHER_DIR.
            val base = manager.URLForDirectory(
                directory = platform.Foundation.NSApplicationSupportDirectory,
                inDomain = platform.Foundation.NSUserDomainMask,
                appropriateForURL = null,
                create = true,
                error = null,
            )?.path ?: return null
            val dir = "$base/export_cipher"
            if (!manager.fileExistsAtPath(dir)) {
                manager.createDirectoryAtPath(dir, withIntermediateDirectories = true, attributes = null, error = null)
            }
            val dest = "$dir/${NSUUID().UUIDString()}.bin"
            val destUrl = NSURL.fileURLWithPath(dest)
            val moved = manager.moveItemAtURL(tempUrl, destUrl, error = null)
            if (!moved) return null
            destUrl.setResourceValue(true, forKey = "NSURLIsExcludedFromBackupKey", error = null)
            return dest
        }
    }

    companion object {
        /**
         * Background-session identifier. Recreated with this exact id at launch
         * (foreground or background relaunch) and matched by the Swift
         * `application(_:handleEventsForBackgroundURLSession:)` guard in
         * `iOSApp.swift` so we only adopt OUR session's events.
         */
        const val SESSION_IDENTIFIER = "com.plcoding.foldio.export"

        const val NO_TASK = -1L
    }
}
