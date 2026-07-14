package com.plcoding.foldio.core.data.transfer

import com.plcoding.foldio.core.logging.FoldioLogger
import com.plcoding.foldio.core.logging.bgLog
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import platform.UserNotifications.UNMutableNotificationContent
import platform.UserNotifications.UNNotificationRequest
import platform.UserNotifications.UNNotificationSound
import platform.UserNotifications.UNUserNotificationCenter

/**
 * Local `UNUserNotificationCenter` notifications for the background download / upload transfers.
 *
 * Two kinds, both foreground-suppressed via [isForeground] (the in-app snackbar / progress bar already
 * covers the on-screen case), both best-effort (a denied authorisation just drops the banner; never
 * throws, never blocks the transfer), both NEVER include bytes — only the file name:
 *
 * 1. TERMINAL (a8243c67) — the "complete" / "failed" banner a suspended-then-finished transfer would
 *    otherwise miss (no foreground snackbar surface). Per-file stacking identifier.
 * 2. ONGOING / PROGRESS — an in-place-updating "in progress" banner (STABLE per-transfer identifier so
 *    re-posts REPLACE rather than stack). Compensates for the weak `BGContinuedProcessingTask` pill on
 *    non-Dynamic-Island hardware (e.g. iPhone 13). Upload updates per chunk with a live percent (the app
 *    wakes on every delegate handoff); download posts ONE static "in progress" banner (iOS gives no
 *    progress callbacks while the single background task runs suspended — see [postDownloadOngoing]).
 *    Cleared on terminal and on foreground return (so a stale "45%" can't linger behind the in-app bar).
 *
 * Copy matches the Android `UploadWorker` / `DownloadWorker` ongoing notifications verbatim (see
 * [OngoingNotificationPolicy]) so the two platforms read identically.
 */
internal interface TransferNotifier {
    suspend fun notifyDownloadComplete(displayName: String)
    suspend fun notifyDownloadFailed(displayName: String)
    suspend fun notifyUploadComplete(displayName: String)
    suspend fun notifyUploadFailed(displayName: String)

    /** Post/replace the ongoing upload banner for [uploadId] with the overall [fraction]'s percent. */
    suspend fun postUploadProgress(uploadId: String, displayName: String, fraction: Float)

    /** Post/replace the ongoing download banner for [fileId] ([fraction] usually 0 — iOS has no live %). */
    suspend fun postDownloadOngoing(fileId: String, displayName: String, fraction: Float)

    /** Remove the ongoing upload banner (delivered + pending) for [uploadId]. */
    suspend fun clearUploadOngoing(uploadId: String)

    /** Remove the ongoing download banner (delivered + pending) for [fileId]. */
    suspend fun clearDownloadOngoing(fileId: String)
}

/** Test / defensive no-op. */
internal object NoOpTransferNotifier : TransferNotifier {
    override suspend fun notifyDownloadComplete(displayName: String) = Unit
    override suspend fun notifyDownloadFailed(displayName: String) = Unit
    override suspend fun notifyUploadComplete(displayName: String) = Unit
    override suspend fun notifyUploadFailed(displayName: String) = Unit
    override suspend fun postUploadProgress(uploadId: String, displayName: String, fraction: Float) = Unit
    override suspend fun postDownloadOngoing(fileId: String, displayName: String, fraction: Float) = Unit
    override suspend fun clearUploadOngoing(uploadId: String) = Unit
    override suspend fun clearDownloadOngoing(fileId: String) = Unit
}

/**
 * Pure, side-effect-free decision surface for the ongoing/progress notifications — the testable seam.
 * Holds the STABLE per-transfer identifiers, the foreground-suppression + percent-throttle decisions,
 * and the Android-parity title/body text so [IosTransferNotifier] stays a thin UNUserNotificationCenter
 * shell.
 */
internal object OngoingNotificationPolicy {

    /** Only re-post the upload banner when the percent advances by at least this (plus always the final 100%). */
    const val MIN_PERCENT_STEP = 5

    /** Android `DownloadWorker` parity — constant title (real `…` ellipsis, U+2026). */
    const val DOWNLOAD_TITLE = "Downloading…"

    fun uploadIdentifier(uploadId: String) = "upload-progress-$uploadId"

    fun downloadIdentifier(fileId: String) = "download-ongoing-$fileId"

    /** Ongoing banners are only meaningful while backgrounded; foreground shows the in-app bar. */
    fun shouldPost(isForeground: Boolean): Boolean = !isForeground

    fun percentOf(fraction: Float): Int = (fraction.coerceIn(0f, 1f) * 100f).toInt().coerceIn(0, 100)

    /**
     * Post-throttle for the upload banner: post the first sample, then only when the percent jumps by
     * [MIN_PERCENT_STEP]+, and always the final 100% — so a chunk-frequent stream doesn't hammer the
     * notification centre with one add() per delegate callback.
     */
    fun shouldUpdate(lastPercent: Int?, newPercent: Int): Boolean = when {
        lastPercent == null -> true
        newPercent >= 100 && lastPercent < 100 -> true
        newPercent - lastPercent >= MIN_PERCENT_STEP -> true
        else -> false
    }

    /** Android `UploadWorker` parity — "Uploading <name>" / "Uploading…" (real `…`, U+2026). */
    fun uploadTitle(displayName: String): String =
        if (displayName.isNotEmpty()) "Uploading $displayName" else "Uploading…"

    /** Android parity — the percent body, e.g. "45%". */
    fun percentBody(percent: Int): String = "$percent%"

    /** Android `DownloadWorker` parity — "<pct>%" once known, else the pre-progress text. */
    fun downloadBody(fraction: Float): String =
        if (fraction > 0f) percentBody(percentOf(fraction)) else "Saving for offline access"
}

internal class IosTransferNotifier(
    // Current foreground state (reads UIApplication.applicationState on main); true => suppress the banner.
    private val isForeground: suspend () -> Boolean,
    private val logger: FoldioLogger,
) : TransferNotifier {

    // Last-posted percent per uploadId, for the ongoing-upload post-throttle. Guarded so the per-chunk
    // delegate launches and the finalize/foreground clears can't race the map.
    private val lastUploadPercent = mutableMapOf<String, Int>()
    private val throttleGuard = Mutex()

    override suspend fun notifyDownloadComplete(displayName: String) =
        postIfBackgrounded("dl.done", "Download complete", displayName)

    override suspend fun notifyDownloadFailed(displayName: String) =
        postIfBackgrounded("dl.failed", "Download failed", "Couldn't download $displayName")

    override suspend fun notifyUploadComplete(displayName: String) =
        postIfBackgrounded("ul.done", "Upload complete", displayName)

    override suspend fun notifyUploadFailed(displayName: String) =
        postIfBackgrounded("ul.failed", "Upload failed", "Couldn't upload $displayName")

    override suspend fun postUploadProgress(uploadId: String, displayName: String, fraction: Float) {
        if (!OngoingNotificationPolicy.shouldPost(isForeground())) {
            // Foreground: the in-app bar covers it; drop the throttle cursor so a later background
            // resume re-posts from scratch instead of being throttled against a stale percent.
            throttleGuard.withLock { lastUploadPercent.remove(uploadId) }
            return
        }
        val percent = OngoingNotificationPolicy.percentOf(fraction)
        val post = throttleGuard.withLock {
            if (OngoingNotificationPolicy.shouldUpdate(lastUploadPercent[uploadId], percent)) {
                lastUploadPercent[uploadId] = percent
                true
            } else {
                false
            }
        }
        if (!post) return
        bgLog("notif ONGOING upload=$uploadId pct=$percent")
        postOngoing(
            identifier = OngoingNotificationPolicy.uploadIdentifier(uploadId),
            title = OngoingNotificationPolicy.uploadTitle(displayName),
            body = OngoingNotificationPolicy.percentBody(percent),
        )
    }

    override suspend fun postDownloadOngoing(fileId: String, displayName: String, fraction: Float) {
        if (!OngoingNotificationPolicy.shouldPost(isForeground())) return
        bgLog("notif ONGOING download=$fileId")
        postOngoing(
            identifier = OngoingNotificationPolicy.downloadIdentifier(fileId),
            title = OngoingNotificationPolicy.DOWNLOAD_TITLE,
            body = OngoingNotificationPolicy.downloadBody(fraction),
        )
    }

    override suspend fun clearUploadOngoing(uploadId: String) {
        throttleGuard.withLock { lastUploadPercent.remove(uploadId) }
        removeOngoing(OngoingNotificationPolicy.uploadIdentifier(uploadId))
    }

    override suspend fun clearDownloadOngoing(fileId: String) {
        removeOngoing(OngoingNotificationPolicy.downloadIdentifier(fileId))
    }

    private suspend fun postIfBackgrounded(kind: String, title: String, body: String) {
        if (isForeground()) {
            bgLog("notifier SUPPRESSED (foreground) kind=$kind")
            return // the in-app snackbar already surfaces this — no redundant banner
        }
        val content = UNMutableNotificationContent().apply {
            setTitle(title)
            setBody(body)
            setSound(UNNotificationSound.defaultSound)
        }
        // Per-file identifier so distinct transfers stack; re-posting the same file replaces in place.
        val request = UNNotificationRequest.requestWithIdentifier(
            identifier = "$ID_PREFIX.$kind.$body",
            content = content,
            trigger = null, // deliver immediately
        )
        bgLog("notifier POSTING kind=$kind title=$title")
        UNUserNotificationCenter.currentNotificationCenter().addNotificationRequest(request) { error ->
            if (error != null) {
                logger.warn(tag = TAG, message = "transfer notification add failed ($kind): ${error.localizedDescription}")
            }
        }
    }

    /** Post/replace an ongoing banner. NO sound — an in-place progress update must not ding on every
     *  percent step (Android parity: PRIORITY_LOW + setOnlyAlertOnce). The stable [identifier] makes iOS
     *  REPLACE the previously delivered request rather than stacking a new one. */
    private fun postOngoing(identifier: String, title: String, body: String) {
        val content = UNMutableNotificationContent().apply {
            setTitle(title)
            setBody(body)
            // Deliberately no sound (silent in-place update).
        }
        val request = UNNotificationRequest.requestWithIdentifier(identifier, content, null)
        UNUserNotificationCenter.currentNotificationCenter().addNotificationRequest(request) { error ->
            if (error != null) {
                logger.warn(tag = TAG, message = "ongoing notification add failed ($identifier): ${error.localizedDescription}")
            }
        }
    }

    /** Remove both the delivered banner and any still-pending request for [identifier]. */
    private fun removeOngoing(identifier: String) {
        val ids = listOf(identifier)
        val center = UNUserNotificationCenter.currentNotificationCenter()
        center.removePendingNotificationRequestsWithIdentifiers(ids)
        center.removeDeliveredNotificationsWithIdentifiers(ids)
        bgLog("notif CLEARED $identifier")
    }

    private companion object {
        const val TAG = "TransferNotifier"
        const val ID_PREFIX = "com.plcoding.foldio.transfer"
    }
}
