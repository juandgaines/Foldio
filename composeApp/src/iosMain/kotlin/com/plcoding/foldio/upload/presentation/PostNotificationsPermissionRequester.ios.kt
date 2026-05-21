package com.plcoding.foldio.upload.presentation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember

@Composable
actual fun rememberPostNotificationsPermissionRequester(): PostNotificationsPermissionRequester =
    remember { IosPostNotificationsPermissionRequester }

/**
 * iOS BGTask uploads do not post a foreground notification today (the
 * iOS upload progress surface is a [FUTURE-PHASE] STUB until W5b/W8).
 * No permission to request — the requester is a no-op.
 */
private object IosPostNotificationsPermissionRequester : PostNotificationsPermissionRequester {
    override fun requestIfNeeded() = Unit
}
