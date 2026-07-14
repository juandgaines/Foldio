package com.plcoding.foldio.downloads.data

import com.plcoding.foldio.core.data.transfer.IosTransferSession
import com.plcoding.foldio.core.logging.FoldioLogger
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.suspendCancellableCoroutine
import org.koin.mp.KoinPlatformTools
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
import platform.darwin.NSObject
import kotlin.coroutines.resume

private const val DELEGATE_TAG = "DownloadUrlSession"

/**
 * The offline-download's background NSURLSession (`com.plcoding.foldio.download`). Replaces the
 * in-process Ktor fetch: `nsurlsessiond` carries the transfer through suspension / termination and
 * relaunches the app on completion (the identifier-routed `core.data.transfer` bridge adopts the
 * events). Ciphertext at rest (ADR-019) → the delegate does NO crypto, only moves the finished temp
 * into the cache `.part` slot synchronously (OS deletes it on return); the engine promotes.
 *
 * Reuses [IosTransferSession] + a FINAL `NSObject` delegate (K/N forbids non-final Obj-C subclasses →
 * composition, like `IosExportUrlSession`); the delegate forwards to [IosDownloadEngine] (lazy Koin).
 * Reassociation without a schema change: the task carries `fileId|versionId` in its `taskDescription`,
 * which `nsurlsessiond` persists out of process — survives app death, `byFileId` finds the row.
 */
@OptIn(ExperimentalForeignApi::class)
internal class IosDownloadUrlSession(
    logger: FoldioLogger,
) : IosTransferSession(SESSION_IDENTIFIER, logger), DownloadTransfer {

    override val delegate: NSURLSessionDelegateProtocol = Delegate(logger, completionStash)

    override suspend fun createDownload(url: String, fileId: String, versionId: String): Long {
        val nsUrl = NSURL.URLWithString(url) ?: return DownloadTransfer.NO_TASK
        val task: NSURLSessionDownloadTask = session.downloadTaskWithRequest(NSURLRequest.requestWithURL(nsUrl))
        task.taskDescription = DownloadTransfer.key(fileId, versionId) // durable out-of-process reassociation
        val id = task.taskIdentifier.toLong()
        stashPendingTask(id, task)
        return id
    }

    override suspend fun cancel(fileId: String) {
        val prefix = "$fileId|"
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

    /** FINAL `NSObject` download delegate. Forwards to the engine (lazy Koin); moves the finished
     *  temp into the cache `.part` slot synchronously (OS deletes it on return) → engine promotes. */
    private class Delegate(
        private val logger: FoldioLogger,
        private val completionStash: IosTransferSession.CompletionHandlerStash,
    ) : NSObject(), NSURLSessionDownloadDelegateProtocol {

        private val engine: IosDownloadEngine?
            get() = KoinPlatformTools.defaultContext().getOrNull()?.get()

        override fun URLSession(
            session: NSURLSession,
            downloadTask: NSURLSessionDownloadTask,
            didFinishDownloadingToURL: NSURL,
        ) {
            val key = downloadTask.taskDescription ?: return
            val (fileId, versionId) = splitKey(key) ?: return
            // MUST move synchronously — iOS deletes the temp when this returns.
            if (!moveTempToPartial(didFinishDownloadingToURL, fileId, versionId)) {
                logger.warn(tag = DELEGATE_TAG, message = "could not move finished temp for $key")
                engine?.onTransferError(fileId, recoverable = false, reason = "MOVE_FAILED")
                return
            }
            engine?.onBytesLanded(fileId, versionId)
        }

        override fun URLSession(
            session: NSURLSession,
            task: NSURLSessionTask,
            didCompleteWithError: NSError?,
        ) {
            val error = didCompleteWithError ?: return // success handled in didFinishDownloading
            val fileId = task.taskDescription?.let { splitKey(it)?.first } ?: return
            // Force-quit / connection-loss interruptions are recoverable — the resume scan restarts.
            val recoverable = error.domain == NSURLErrorDomain &&
                (
                    error.code == NSURLErrorCancelled ||
                        error.userInfo[NSURLErrorBackgroundTaskCancelledReasonKey] != null
                    )
            engine?.onTransferError(fileId, recoverable = recoverable, reason = "URLSESSION_${error.code}")
        }

        override fun URLSessionDidFinishEventsForBackgroundURLSession(session: NSURLSession) {
            completionStash.finishEvents()
        }

        private fun splitKey(key: String): Pair<String, String>? {
            val i = key.indexOf('|')
            return if (i <= 0) null else key.substring(0, i) to key.substring(i + 1)
        }

        /** Move the temp into the cache `.part` slot via the store's SHARED path builder (WARN-001 —
         *  land bytes exactly where `promotePartial` renames from). Sync. */
        private fun moveTempToPartial(tempUrl: NSURL, fileId: String, versionId: String): Boolean {
            val manager = NSFileManager.defaultManager
            val partPath = IosFileDownloadCacheStore.partPathFor(fileId, versionId)
            if (manager.fileExistsAtPath(partPath)) manager.removeItemAtPath(partPath, null) // overwrite stale
            val destUrl = NSURL.fileURLWithPath(partPath)
            if (!manager.moveItemAtURL(tempUrl, destUrl, error = null)) return false
            destUrl.setResourceValue(true, forKey = "NSURLIsExcludedFromBackupKey", error = null) // no iCloud (ADR-028)
            return true
        }
    }

    companion object {
        /** Recreated with this id at launch; matched by the generic `handleEvents` resolution. */
        const val SESSION_IDENTIFIER = "com.plcoding.foldio.download"
    }
}
