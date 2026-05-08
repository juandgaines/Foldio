package com.plcoding.foldio.notifications

import kotlinx.coroutines.suspendCancellableCoroutine
import platform.UserNotifications.UNAuthorizationOptionAlert
import platform.UserNotifications.UNAuthorizationOptionBadge
import platform.UserNotifications.UNAuthorizationOptionSound
import platform.UserNotifications.UNAuthorizationStatusAuthorized
import platform.UserNotifications.UNAuthorizationStatusEphemeral
import platform.UserNotifications.UNAuthorizationStatusProvisional
import platform.UserNotifications.UNUserNotificationCenter
import kotlin.coroutines.resume

/**
 * iOS actual: routes through `UNUserNotificationCenter` for both the status
 * check and the request. `request()` resumes with the boolean the OS returns
 * after the user dismisses the system prompt.
 */
actual class NotificationsPermission {

    actual suspend fun isGranted(): Boolean = suspendCancellableCoroutine { cont ->
        UNUserNotificationCenter.currentNotificationCenter()
            .getNotificationSettingsWithCompletionHandler { settings ->
                if (cont.isCompleted) return@getNotificationSettingsWithCompletionHandler
                val status = settings?.authorizationStatus
                cont.resume(
                    status == UNAuthorizationStatusAuthorized ||
                        status == UNAuthorizationStatusProvisional ||
                        status == UNAuthorizationStatusEphemeral,
                )
            }
    }

    actual suspend fun request(): Boolean = suspendCancellableCoroutine { cont ->
        val options = UNAuthorizationOptionAlert or
            UNAuthorizationOptionBadge or
            UNAuthorizationOptionSound
        UNUserNotificationCenter.currentNotificationCenter()
            .requestAuthorizationWithOptions(options) { granted, _ ->
                if (cont.isCompleted) return@requestAuthorizationWithOptions
                cont.resume(granted)
            }
    }
}
