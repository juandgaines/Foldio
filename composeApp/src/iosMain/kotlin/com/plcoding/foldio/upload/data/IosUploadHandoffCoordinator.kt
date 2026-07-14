package com.plcoding.foldio.upload.data

import com.plcoding.foldio.core.logging.FoldioLogger
import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSLock
import platform.UIKit.UIApplication
import platform.UIKit.UIBackgroundTaskIdentifier
import platform.UIKit.UIBackgroundTaskInvalid

/**
 * Prod [UploadHandoffCoordinator] backing the iOS re-suspend fix (see the interface KDoc).
 *
 * [begin] takes a `UIApplication.beginBackgroundTask` assertion so the OS keeps the process alive long
 * enough to hand chunk N+1 to `nsurlsessiond`, and bumps a pending-handoff count. [end] releases the
 * matching assertion; when the count reaches zero it flushes any completion handler that [onFinishEvents]
 * deferred while a handoff was in flight — so the background-URLSession completion handler (which lets
 * iOS re-suspend) can never fire before N+1's `resume()` has settled.
 *
 * The assertion also survives the completion handler firing early (belt-and-suspenders): even if
 * `finishEvents()` runs, a live background-task assertion blocks suspension until [end]. Called from the
 * URLSession delegate thread ([begin] / [onFinishEvents]) and the enqueue coroutine ([end]), so all
 * shared state is guarded by an [NSLock]. `beginBackgroundTask` / `endBackgroundTask` are thread-safe.
 */
@OptIn(ExperimentalForeignApi::class)
internal class IosUploadHandoffCoordinator(
    private val logger: FoldioLogger,
) : UploadHandoffCoordinator {

    private val lock = NSLock()
    private var pending = 0
    private var deferredFinish: (() -> Unit)? = null
    private var nextToken = 0L
    private val assertions = mutableMapOf<Long, UIBackgroundTaskIdentifier>()

    override fun begin(label: String): Long {
        val token: Long
        lock.lock()
        try {
            token = nextToken++
            pending++
        } finally {
            lock.unlock()
        }
        // Expiration handler ends THIS token's assertion if we run out of the granted window; the durable
        // `lastSuccessfulChunk` cursor + foreground resume scan recover the un-handed chunk.
        val taskId = UIApplication.sharedApplication.beginBackgroundTaskWithName(label) { endInternal(token) }
        lock.lock()
        try {
            assertions[token] = taskId
        } finally {
            lock.unlock()
        }
        return token
    }

    override fun end(token: Long) = endInternal(token)

    private fun endInternal(token: Long) {
        var flush: (() -> Unit)? = null
        var taskId: UIBackgroundTaskIdentifier? = null
        lock.lock()
        try {
            taskId = assertions.remove(token)
            // Guard the double-fire (normal end racing the expiration handler): only settle once per token.
            if (taskId != null) {
                if (pending > 0) pending--
                if (pending == 0) {
                    flush = deferredFinish
                    deferredFinish = null
                }
            }
        } finally {
            lock.unlock()
        }
        if (taskId != null && taskId != UIBackgroundTaskInvalid) {
            UIApplication.sharedApplication.endBackgroundTask(taskId)
        }
        flush?.invoke()
    }

    override fun onFinishEvents(finish: () -> Unit) {
        var runNow = false
        lock.lock()
        try {
            if (pending == 0) runNow = true else deferredFinish = finish
        } finally {
            lock.unlock()
        }
        if (runNow) finish()
    }
}
