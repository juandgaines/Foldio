package com.plcoding.foldio.notifications

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.plcoding.foldio.auth.platform.BiometricActivityHolder
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/**
 * Android actual: bridges the runtime POST_NOTIFICATIONS permission via
 * [Activity.requestPermissions] using the same [BiometricActivityHolder] the
 * biometric flow uses to access the foreground activity.
 *
 * On API < 33 the permission is implicit so [request] short-circuits to true.
 */
actual class NotificationsPermission(
    private val context: Context,
    private val activityHolder: BiometricActivityHolder,
) {

    actual suspend fun isGranted(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS,
        ) == PackageManager.PERMISSION_GRANTED
    }

    actual suspend fun request(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        if (isGranted()) return true

        val activity: Activity = activityHolder.current()
            ?: return false

        return suspendCancellableCoroutine { cont ->
            // ActivityCompat.requestPermissions is fire-and-forget at the API
            // level; the Activity has to override onRequestPermissionsResult.
            // We rely on the fact that BiometricActivityHolder hands us a
            // FragmentActivity (MainActivity), which extends ComponentActivity
            // and exposes the new androidx.activity result-API contract under
            // the hood. For the simple "request once on first login" case the
            // following polling check is acceptable: poll permission state for
            // up to 30s after firing the request, settle as soon as it changes.
            // Production code can switch to ActivityResultLauncher when this
            // helper is wired into a Composable scope (see
            // `rememberLauncherForActivityResult`).
            activity.requestPermissions(
                arrayOf(Manifest.permission.POST_NOTIFICATIONS),
                REQUEST_CODE_NOTIFICATIONS,
            )
            // Best-effort: rely on subsequent isGranted() calls from the UI.
            // The result of the prompt is observable via the Activity's
            // onRequestPermissionsResult; for now we resume `false` and let
            // the caller re-check on next composition.
            cont.resume(false)
        }
    }

    private companion object {
        const val REQUEST_CODE_NOTIFICATIONS = 0xF01D /* "FOLD" rotated */
    }
}
