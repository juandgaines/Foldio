package com.plcoding.foldio.core.data.transfer

import com.plcoding.foldio.core.logging.FoldioLogger
import com.plcoding.foldio.core.logging.bgLog
import platform.UserNotifications.UNMutableNotificationContent
import platform.UserNotifications.UNNotificationRequest
import platform.UserNotifications.UNNotificationSound
import platform.UserNotifications.UNUserNotificationCenter

/**
 * Terminal `UNUserNotificationCenter` local notifications for the background download / upload transfers
 * — the analog of `IosExportNotifier` for the download + upload spines. A transfer that finishes while the
 * app is SUSPENDED (relaunched in the background by `nsurlsessiond`) has no foreground snackbar surface, so
 * this posts the "complete" / "failed" banner the user would otherwise miss.
 *
 * Foreground suppression: when the app is on screen the in-app snackbar (off the terminal-event buses)
 * already shows the result, so a banner would be redundant — [isForeground] gates the post. Best-effort:
 * a denied authorisation simply drops the banner (reuses the existing #298 permission plumbing); never
 * throws, never blocks the transfer. NEVER includes bytes — only the file name.
 */
internal interface TransferNotifier {
    suspend fun notifyDownloadComplete(displayName: String)
    suspend fun notifyDownloadFailed(displayName: String)
    suspend fun notifyUploadComplete(displayName: String)
    suspend fun notifyUploadFailed(displayName: String)
}

/** Test / defensive no-op. */
internal object NoOpTransferNotifier : TransferNotifier {
    override suspend fun notifyDownloadComplete(displayName: String) = Unit
    override suspend fun notifyDownloadFailed(displayName: String) = Unit
    override suspend fun notifyUploadComplete(displayName: String) = Unit
    override suspend fun notifyUploadFailed(displayName: String) = Unit
}

internal class IosTransferNotifier(
    // Current foreground state (reads UIApplication.applicationState on main); true => suppress the banner.
    private val isForeground: suspend () -> Boolean,
    private val logger: FoldioLogger,
) : TransferNotifier {

    override suspend fun notifyDownloadComplete(displayName: String) =
        postIfBackgrounded("dl.done", "Download complete", displayName)

    override suspend fun notifyDownloadFailed(displayName: String) =
        postIfBackgrounded("dl.failed", "Download failed", "Couldn't download $displayName")

    override suspend fun notifyUploadComplete(displayName: String) =
        postIfBackgrounded("ul.done", "Upload complete", displayName)

    override suspend fun notifyUploadFailed(displayName: String) =
        postIfBackgrounded("ul.failed", "Upload failed", "Couldn't upload $displayName")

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

    private companion object {
        const val TAG = "TransferNotifier"
        const val ID_PREFIX = "com.plcoding.foldio.transfer"
    }
}
