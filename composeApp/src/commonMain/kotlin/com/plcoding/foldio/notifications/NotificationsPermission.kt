package com.plcoding.foldio.notifications

/**
 * Platform-backed runtime permission helper for the post-login
 * "Stay in the loop" rationale screen (Figma 1:1387 / FIX-LOOP-5).
 *
 *  - Android: requests `POST_NOTIFICATIONS` (API 33+). On older versions the
 *    permission is implicit (no runtime prompt) and the actual returns true
 *    immediately.
 *  - iOS: requests `.alert | .badge | .sound` via `UNUserNotificationCenter
 *    .requestAuthorization`.
 *
 * Implementations dispatch the platform call onto the appropriate scheduler;
 * callers can invoke from a ViewModel without blocking the main thread.
 */
expect class NotificationsPermission {

    /**
     * Returns `true` when notifications are already authorised — useful for
     * skipping the rationale screen entirely on a re-install with prefs reset
     * but OS-level permission already granted.
     */
    suspend fun isGranted(): Boolean

    /**
     * Drives the OS-level permission prompt. Returns `true` if the user
     * granted, `false` if denied. The decision is also recorded by the OS so
     * subsequent calls reflect the final answer without re-prompting.
     */
    suspend fun request(): Boolean
}
