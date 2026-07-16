package com.plcoding.foldio.upload.data

import com.plcoding.foldio.core.data.transfer.IosTransferSession
import com.plcoding.foldio.core.logging.FoldioLogger
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.suspendCancellableCoroutine
import org.koin.mp.KoinPlatformTools
import platform.Foundation.NSError
import platform.Foundation.NSHTTPURLResponse
import platform.Foundation.NSURL
import platform.Foundation.NSURLErrorBackgroundTaskCancelledReasonKey
import platform.Foundation.NSURLErrorCancelled
import platform.Foundation.NSURLErrorDomain
import platform.Foundation.NSURLRequest
import platform.Foundation.NSURLSession
import platform.Foundation.NSURLSessionDelegateProtocol
import platform.Foundation.NSURLSessionTask
import platform.Foundation.NSURLSessionTaskDelegateProtocol
import platform.Foundation.NSURLSessionUploadTask
import platform.darwin.NSObject
import kotlin.coroutines.resume

/**
 * The upload chunk-transfer background NSURLSession (id `com.plcoding.foldio.upload.transfer` —
 * distinct from the BGTask id `com.plcoding.foldio.upload`). Replaces the in-process Ktor chunk PUT:
 * `nsurlsessiond` carries each encrypted chunk through suspension / termination and relaunches the
 * app on completion (the ARCH-001 [com.plcoding.foldio.core.data.transfer] bridge adopts the events).
 *
 * MANDATORY `uploadTask(with:fromFile:)` — a background `Data`/stream body fails after suspension and
 * can crash the daemon (-997). Built on [IosTransferSession] + a FINAL `NSObject` task delegate (K/N
 * forbids non-final Obj-C subclasses → composition); the delegate forwards to [IosUploadEngine] (lazy
 * Koin). Reassociation across app death: `uploadId|chunkIndex` rides in the task's `taskDescription`.
 */
@OptIn(ExperimentalForeignApi::class)
internal class IosUploadUrlSession(
    logger: FoldioLogger,
) : IosTransferSession(SESSION_IDENTIFIER, logger), UploadTransfer {

    override val delegate: NSURLSessionDelegateProtocol = Delegate(completionStash)

    override suspend fun createUpload(
        request: NSURLRequest,
        fromFilePath: String,
        uploadId: String,
        chunkIndex: Int,
    ): Long {
        val task: NSURLSessionUploadTask =
            session.uploadTaskWithRequest(request, fromFile = NSURL.fileURLWithPath(fromFilePath))
        task.taskDescription = UploadTransfer.key(uploadId, chunkIndex) // durable out-of-process reassociation
        val id = task.taskIdentifier.toLong()
        stashPendingTask(id, task)
        return id
    }

    override suspend fun cancel(uploadId: String) {
        val prefix = "$uploadId|"
        allTasks().filter { it.taskDescription?.startsWith(prefix) == true }.forEach { it.cancel() }
    }

    override suspend fun cancelAll() = allTasks().forEach { it.cancel() }

    /** Bridges the callback-based `getAllTasksWithCompletionHandler` to a suspend result. */
    private suspend fun allTasks(): List<NSURLSessionTask> = suspendCancellableCoroutine { cont ->
        session.getAllTasksWithCompletionHandler { tasks ->
            @Suppress("UNCHECKED_CAST")
            cont.resume((tasks as? List<NSURLSessionTask>) ?: emptyList())
        }
    }

    /** FINAL `NSObject` task delegate. Minimal work in the tens-of-seconds relaunch window — the
     *  engine owns the next-chunk enqueue / finalize on its own scope. */
    private class Delegate(
        private val completionStash: IosTransferSession.CompletionHandlerStash,
    ) : NSObject(), NSURLSessionTaskDelegateProtocol {

        private val engine: IosUploadEngine?
            get() = KoinPlatformTools.defaultContext().getOrNull()?.get()

        override fun URLSession(
            session: NSURLSession,
            task: NSURLSessionTask,
            didSendBodyData: Long,
            totalBytesSent: Long,
            totalBytesExpectedToSend: Long,
        ) {
            val (uploadId, chunkIndex) = task.taskDescription?.let(::splitKey) ?: return
            if (totalBytesExpectedToSend <= 0L) return
            engine?.onChunkProgress(uploadId, chunkIndex, totalBytesSent, totalBytesExpectedToSend)
        }

        override fun URLSession(
            session: NSURLSession,
            task: NSURLSessionTask,
            didCompleteWithError: NSError?,
        ) {
            val (uploadId, chunkIndex) = task.taskDescription?.let(::splitKey) ?: return
            val error = didCompleteWithError
            if (error != null) {
                // Force-quit / connection-loss interruptions are recoverable; everything else transport.
                val recoverable = error.domain == NSURLErrorDomain &&
                    (error.code == NSURLErrorCancelled || error.userInfo[NSURLErrorBackgroundTaskCancelledReasonKey] != null)
                engine?.onChunkFailed(uploadId, chunkIndex, httpStatus = null, recoverable = recoverable)
                return
            }
            val status = (task.response as? NSHTTPURLResponse)?.statusCode?.toInt()
            engine?.onChunkCompleted(uploadId, chunkIndex, httpStatus = status)
        }

        override fun URLSessionDidFinishEventsForBackgroundURLSession(session: NSURLSession) {
            // Route through the engine so the completion handler (which lets iOS re-suspend) is released
            // ONLY once any in-flight chunk-N+1 handoff has resumed; falls back to immediate release if the
            // graph isn't up (cold relaunch — nothing pending anyway).
            val e = engine
            if (e != null) e.onBackgroundEventsFinished { completionStash.finishEvents() } else completionStash.finishEvents()
        }

        private fun splitKey(key: String): Pair<String, Int>? {
            val i = key.lastIndexOf('|')
            if (i <= 0) return null
            val idx = key.substring(i + 1).toIntOrNull() ?: return null
            return key.substring(0, i) to idx
        }
    }

    companion object {
        /** Recreated with this exact id at launch + matched by the generic
         *  [com.plcoding.foldio.core.data.transfer.handleEvents] resolution. DISTINCT from the BGTask id. */
        const val SESSION_IDENTIFIER = "com.plcoding.foldio.upload.transfer"
    }
}
