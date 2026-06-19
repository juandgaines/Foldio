package com.plcoding.foldio.upload.presentation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import platform.UserNotifications.UNAuthorizationOptionAlert
import platform.UserNotifications.UNAuthorizationOptionBadge
import platform.UserNotifications.UNAuthorizationOptionSound
import platform.UserNotifications.UNUserNotificationCenter

@Composable
actual fun rememberPostNotificationsPermissionRequester(): PostNotificationsPermissionRequester =
    remember { IosPostNotificationsPermissionRequester }

/**
 * iOS notification-permission requester (#298). The background-URLSession
 * Files-Downloads export posts a `UNUserNotificationCenter` local notification
 * on completion / failure, which requires the user to have authorised alerts.
 *
 * `requestAuthorizationWithOptions` is idempotent and cheap: if the user has
 * already decided (granted or denied) iOS resolves the completion immediately
 * without re-prompting, so calling this at the export-trigger boundary
 * (mirroring the Android FAB-tap wiring) is safe to repeat.
 *
 * Result does NOT gate the export — a denied authorisation just means the
 * completion notification is silently dropped by the OS; the file still lands
 * in Files → On My iPhone → Foldio → Downloads. Best-effort, never throws.
 */
private object IosPostNotificationsPermissionRequester : PostNotificationsPermissionRequester {
    override fun requestIfNeeded() {
        val options = UNAuthorizationOptionAlert or
            UNAuthorizationOptionSound or
            UNAuthorizationOptionBadge
        UNUserNotificationCenter.currentNotificationCenter()
            .requestAuthorizationWithOptions(options) { _, _ ->
                // Outcome intentionally ignored — denial just means no
                // completion banner; the export still completes. Never crash
                // the app over a notification decision.
            }
    }
}
