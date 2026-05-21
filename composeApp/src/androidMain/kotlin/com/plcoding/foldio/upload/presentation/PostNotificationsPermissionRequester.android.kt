package com.plcoding.foldio.upload.presentation

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat

@Composable
actual fun rememberPostNotificationsPermissionRequester(): PostNotificationsPermissionRequester {
    val context = LocalContext.current
    // RequestPermission ignores the result here; UploadWorker.trySetForeground
    // already silently degrades on denial. We only need the dialog to surface
    // once so users who'd accept can opt in.
    val launcher: ActivityResultLauncher<String> = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { /* result ignored — see KDoc */ }

    return remember(launcher) {
        AndroidPostNotificationsPermissionRequester(
            isGranted = {
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                    true
                } else {
                    ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.POST_NOTIFICATIONS,
                    ) == PackageManager.PERMISSION_GRANTED
                }
            },
            request = { launcher.launch(Manifest.permission.POST_NOTIFICATIONS) },
        )
    }
}

private class AndroidPostNotificationsPermissionRequester(
    private val isGranted: () -> Boolean,
    private val request: () -> Unit,
) : PostNotificationsPermissionRequester {

    override fun requestIfNeeded() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        if (isGranted()) return
        request()
    }
}
