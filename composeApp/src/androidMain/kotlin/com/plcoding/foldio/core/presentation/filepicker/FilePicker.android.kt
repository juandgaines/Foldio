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

/**
 * Android multi-file picker actual. Wraps
 * `ActivityResultContracts.OpenMultipleDocuments` (NOT `PickVisualMedia`
 * or `OpenDocument`) configured with the wildcard MIME array.
 *
 * Result delivery:
 *  - Empty list (user dismissed) → [PickResult.Cancelled]
 *    (AC-R5-2d-012).
 *  - More than [MAX_BATCH_FILES] URIs → [PickResult.BatchTooLarge]
 *    BEFORE any persistable URI grant or metadata read happens — no
 *    partial side-effects on over-cap pick (AC-R5-2d-011).
 *  - Otherwise per-URI: best-effort `takePersistableUriPermission` in
 *    its OWN runCatching (Photo Picker URIs throw `SecurityException`
 *    on persistable grants — must NOT abort the batch, per
 *    feedback_saf_photo_picker_persistable_grants), followed by an
 *    independent runCatching for metadata resolution. Files that fail
 *    metadata are skipped from the resulting [PickResult.PickedBatch];
 *    siblings continue unaffected.
 *
 * The per-URI policy lives in [mapMultiPickToResult] so it can be
 * unit-tested without a real launcher.
 */
@Composable
actual fun rememberMultiFilePickerLauncher(
    onResult: (PickResult) -> Unit,
): FilePickerLauncher {
    val context = LocalContext.current
    val activityLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris: List<Uri> ->
        val resolver = context.contentResolver
        val result = mapMultiPickToResult(
            uris = uris,
            maxBatch = MAX_BATCH_FILES,
            takePersistGrant = { uri ->
                resolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            },
            resolveMetadata = { uri -> resolvePickedFile(resolver, uri) },
        )
        onResult(result)
    }
    return remember(activityLauncher) {
        FilePickerLauncher(onLaunch = { activityLauncher.launch(arrayOf("*/*")) })
    }
}
