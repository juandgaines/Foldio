package com.plcoding.foldio.upload.presentation

import androidx.compose.runtime.Composable

/**
 * Best-effort POST_NOTIFICATIONS prompt for the upload flow.
 *
 * R5.2c's [com.plcoding.foldio.upload.data.UploadWorker] posts a foreground
 * notification with chunk progress. On Android 13+ (API 33+) that requires
 * the user to have granted `POST_NOTIFICATIONS`. The pre-existing
 * `NotificationsRationaleScreen` flow only fires once after the first Home
 * entry, so users who skipped or dismissed it never granted the permission
 * and never see the upload notification.
 *
 * This requester fires at the FAB-tap boundary (right when the user
 * actually triggers an upload, where the permission's purpose is obvious).
 * The result does NOT gate the upload — `UploadWorker.trySetForeground`
 * already swallows the `SecurityException` per ERR-007 so denied =
 * notification-less silent upload. The terminal snackbar still fires.
 *
 * iOS actual is a no-op.
 */
@Composable
expect fun rememberPostNotificationsPermissionRequester(): PostNotificationsPermissionRequester

interface PostNotificationsPermissionRequester {
    /**
     * If the permission is already granted, or the request would be a no-op
     * (API ≤ 32, or iOS), returns immediately. Otherwise launches the OS
     * permission dialog. Always returns without throwing.
     */
    fun requestIfNeeded()
}
