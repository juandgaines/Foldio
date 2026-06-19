package com.plcoding.foldio.externaledit.data

import com.plcoding.foldio.core.logging.FoldioLogger
import platform.UserNotifications.UNMutableNotificationContent
import platform.UserNotifications.UNNotificationRequest
import platform.UserNotifications.UNUserNotificationCenter

/**
 * Posts the user-facing `UNUserNotificationCenter` local notifications for the
 * #298 background-URLSession Files-Downloads export — the iOS analog of
 * `DownloadExportWorker`'s progress + completion + failure notifications.
 *
 * Three surfaces, all best-effort (a denied authorisation simply drops the
 * banner; never blocks the export, never throws):
 *
 *  - [postProgress] — an in-progress banner updated (throttled) as bytes flow.
 *    Re-posting with the SAME identifier replaces the existing banner in place
 *    rather than stacking, mirroring Android's ongoing progress notification.
 *  - [postCompletion] — the terminal "Saved to Files" banner; the user can open
 *    the Files app to find the file under On My iPhone → Foldio → Downloads.
 *  - [postFailure] — the terminal "Download failed" banner.
 *
 * iOS gives no "ongoing / non-dismissible" flag for local notifications (that
 * is a Live Activity concern), so the progress banner is an ordinary one we
 * overwrite by identifier and then replace with the terminal banner.
 *
 * NEVER includes plaintext bytes — only the file name + percentage.
 */
internal class IosExportNotifier(
    private val logger: FoldioLogger,
) : ExportNotifications {

    override fun postProgress(jobId: String, displayName: String, percent: Int) {
        val content = UNMutableNotificationContent().apply {
            setTitle("Downloading $displayName…")
            setBody("$percent%")
        }
        post(progressIdentifier(jobId), content)
    }

    override fun postCompletion(jobId: String, displayName: String) {
        // Clear the in-progress banner first so we don't leave a stale "…%"
        // alongside the completion banner.
        clearProgress(jobId)
        val content = UNMutableNotificationContent().apply {
            setTitle("Saved to Files")
            setBody("Saved $displayName to On My iPhone → Foldio → Downloads")
            setSound(platform.UserNotifications.UNNotificationSound.defaultSound)
        }
        post(completionIdentifier(jobId), content)
    }

    override fun postFailure(jobId: String, displayName: String) {
        clearProgress(jobId)
        val content = UNMutableNotificationContent().apply {
            setTitle("Download failed")
            setBody("Couldn't save $displayName to Downloads")
        }
        post(failureIdentifier(jobId), content)
    }

    /** Remove the in-progress banner (used at terminal transitions). */
    fun clearProgress(jobId: String) {
        UNUserNotificationCenter.currentNotificationCenter()
            .removeDeliveredNotificationsWithIdentifiers(listOf(progressIdentifier(jobId)))
    }

    private fun post(identifier: String, content: UNMutableNotificationContent) {
        // trigger = null → deliver immediately.
        val request = UNNotificationRequest.requestWithIdentifier(
            identifier = identifier,
            content = content,
            trigger = null,
        )
        UNUserNotificationCenter.currentNotificationCenter()
            .addNotificationRequest(request) { error ->
                if (error != null) {
                    logger.warn(
                        tag = TAG,
                        message = "export notification add failed ($identifier): " +
                            (error.localizedDescription),
                    )
                }
            }
    }

    private fun progressIdentifier(jobId: String) = "$ID_PREFIX.progress.$jobId"
    private fun completionIdentifier(jobId: String) = "$ID_PREFIX.done.$jobId"
    private fun failureIdentifier(jobId: String) = "$ID_PREFIX.failed.$jobId"

    private companion object {
        const val TAG = "ExportNotifier"
        const val ID_PREFIX = "com.plcoding.foldio.export"
    }
}
