package com.plcoding.foldio.core.presentation.filepicker

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext

actual class FilePickerLauncher internal constructor(
    private val onLaunch: () -> Unit,
) {
    actual fun launch() = onLaunch()
}

@Composable
actual fun rememberFilePickerLauncher(
    onResult: (PickResult) -> Unit,
): FilePickerLauncher {
    val context = LocalContext.current
    val activityLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        if (uri == null) {
            onResult(PickResult.Cancelled)
            return@rememberLauncherForActivityResult
        }
        val resolver = context.contentResolver
        // Best-effort persistable read grant — only needed so the R5.2c
        // Worker can re-open the URI after process death. Android 13+
        // routes media files (images, video) through the Photo Picker,
        // whose URIs are NOT persistable (`SecurityException` on
        // takePersistableUriPermission). When that happens, the foreground
        // encryption pass still works (it uses the OS-granted temporary
        // read), and Worker resume on process kill is degraded — best
        // trade-off vs hard-failing every video / photo upload.
        runCatching {
            resolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION,
            )
        }
        val outcome = runCatching { resolvePickedFile(resolver, uri) }
        outcome.fold(
            onSuccess = { onResult(PickResult.Picked(it)) },
            onFailure = { e ->
                onResult(PickResult.Unreadable(e.message ?: "Could not read file"))
            },
        )
    }
    return remember(activityLauncher) {
        FilePickerLauncher(onLaunch = { activityLauncher.launch(arrayOf("*/*")) })
    }
}
