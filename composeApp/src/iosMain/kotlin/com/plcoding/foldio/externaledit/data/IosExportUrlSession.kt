package com.plcoding.foldio.externaledit.data

import com.plcoding.foldio.core.data.IosAppDirectories
import com.plcoding.foldio.core.data.transfer.IosTransferSession
import com.plcoding.foldio.core.logging.FoldioLogger
import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSError
import platform.Foundation.NSFileManager
import platform.Foundation.NSURL
import platform.Foundation.NSURLErrorBackgroundTaskCancelledReasonKey
import platform.Foundation.NSURLErrorCancelled
import platform.Foundation.NSURLErrorDomain
import platform.Foundation.NSURLRequest
import platform.Foundation.NSURLSession
import platform.Foundation.NSURLSessionDelegateProtocol
import platform.Foundation.NSURLSessionDownloadDelegateProtocol
import platform.Foundation.NSURLSessionDownloadTask
import platform.Foundation.NSURLSessionTask
import platform.Foundation.NSURLSessionTaskStateCanceling
import platform.Foundation.NSURLSessionTaskStateCompleted
import platform.Foundation.NSUUID
import platform.darwin.NSObject
import org.koin.mp.KoinPlatformTools
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

private const val DELEGATE_TAG = "ExportUrlSession"

/**
 * The #298 Files-Downloads export's background NSURLSession (identifier
 * `com.plcoding.foldio.export`). Reuses [IosTransferSession] for the concern-agnostic spine
 * (session creation, pending-task stash, `resume`, the stashed-completion-handler
 * discipline) and adds only the export-specific `downloadTask` + download delegate. The
 * delegate forwards callbacks to [IosExportEngine], resolved LAZILY from Koin (the engine
 * depends on this session, so constructor-injecting both ways would be a cycle).
 */
@OptIn(ExperimentalForeignApi::class)
internal class IosExportUrlSession(
    logger: FoldioLogger,
) : IosTransferSession(SESSION_IDENTIFIER, logger), ExportTransfer {

    override val delegate: NSURLSessionDelegateProtocol = Delegate(logger, completionStash)

    override suspend fun createDownload(url: String): Long {
        val nsUrl = NSURL.URLWithString(url) ?: return NO_TASK
        val task: NSURLSessionDownloadTask = session.downloadTaskWithRequest(NSURLRequest.requestWithURL(nsUrl))
        val id = task.taskIdentifier.toLong()
        stashPendingTask(id, task)
        return id
    }

    // Task ids of transfers still running out of process — a normally-backgrounded export keeps its
    // nsurlsessiond task alive, so the foreground resume scan must NOT restart it (that's the #298 bug).
    override suspend fun activeTaskIds(): Set<Long> = allTasks()
        .filter { it.state != NSURLSessionTaskStateCompleted && it.state != NSURLSessionTaskStateCanceling }
        .map { it.taskIdentifier.toLong() }
        .toSet()

    // Cancel every in-flight export transfer — invoked when the user cancels the progress pill.
    override suspend fun cancelAll() = allTasks().forEach { it.cancel() }

    /** Bridges the callback-based `getAllTasksWithCompletionHandler` to a suspend result. */
    private suspend fun allTasks(): List<NSURLSessionTask> = suspendCancellableCoroutine { cont ->
        session.getAllTasksWithCompletionHandler { tasks ->
            @Suppress("UNCHECKED_CAST")
            cont.resume((tasks as? List<NSURLSessionTask>) ?: emptyList())
        }
    }

    /**
     * NSURLSession download delegate — a FINAL `NSObject` (K/N can't subclass the base's
     * delegate). Forwards to the engine; on finish it MOVES the temp file synchronously (the
     * OS deletes it once this returns). `URLSessionDidFinishEventsForBackgroundURLSession`
     * forwards to the shared [IosTransferSession.CompletionHandlerStash].
     */
    private class Delegate(
        private val logger: FoldioLogger,
        private val completionStash: IosTransferSession.CompletionHandlerStash,
    ) : NSObject(), NSURLSessionDownloadDelegateProtocol {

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
            completionStash.finishEvents()
        }

        /**
         * Move the URLSession temp into the export ciphertext dir. Sync.
         *
         * Resolves via [IosAppDirectories.exportCipher] — the SAME definition `IosExportEngine`
         * uses. This previously hand-rolled `URLForDirectory(NSApplicationSupportDirectory)` +
         * `/export_cipher` under a comment claiming it matched the engine; once ADR-036 scoped the
         * App Support root by bundle id, that produced a silent *sibling* directory. Backup
         * exclusion comes from the marked dir, so there's no per-file mark to lose either.
         */
        private fun moveTempToCipherDir(tempUrl: NSURL): String? {
            val manager = NSFileManager.defaultManager
            val dest = "${IosAppDirectories.exportCipher()}/${NSUUID().UUIDString()}.bin"
            val moved = manager.moveItemAtURL(tempUrl, NSURL.fileURLWithPath(dest), error = null)
            return if (moved) dest else null
        }
    }

    companion object {
        /**
         * Background-session identifier. Recreated with this exact id at launch
         * (foreground or background relaunch) and matched by the
         * [com.plcoding.foldio.core.data.transfer.handleEvents] routing table (called from
         * `iOSApp.swift`'s `application(_:handleEventsForBackgroundURLSession:)`) so we only
         * adopt OUR session's events.
         */
        const val SESSION_IDENTIFIER = "com.plcoding.foldio.export"
    }
}
