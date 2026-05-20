package com.plcoding.foldio.core.presentation.filepicker

import androidx.compose.runtime.Composable

/**
 * Platform-agnostic representation of a file the user selected via the OS picker.
 *
 *  - [reference]: opaque string the platform actual can re-open later.
 *    Android = `content://` URI string; iOS = absolute file path string.
 *    Common code must not parse or interpret this value.
 *  - [mimeType]: best-effort MIME (defaults to `application/octet-stream`
 *    when the platform cannot resolve one).
 *  - [plaintextSize]: file size in bytes BEFORE chunk encryption.
 *  - [displayName]: filename suitable for showing in UI / sending to backend.
 */
data class PickedFile(
    val reference: String,
    val mimeType: String,
    val plaintextSize: Long,
    val displayName: String,
)

/**
 * Result returned to the [rememberFilePickerLauncher] callback.
 *
 *  - [Picked] — user selected a file. Single-file only per AC-R5-2a-008.
 *  - [Cancelled] — user cancelled the picker (back press / outside tap).
 *    Treat as a neutral user action; do NOT surface an error snackbar
 *    (AC-R5-2a-007, AC-R5-2a-020).
 *  - [Unreadable] — selected file could not be opened (e.g. the file was
 *    deleted between pick and read, or platform permissions were revoked).
 *    Surface an actionable snackbar (AC-R5-2a-021).
 */
sealed interface PickResult {
    data class Picked(val file: PickedFile) : PickResult
    data object Cancelled : PickResult
    data class Unreadable(val message: String) : PickResult
}

/**
 * Launcher returned by [rememberFilePickerLauncher]. Call [launch] to open
 * the OS picker. Result is delivered to the `onResult` callback supplied
 * to [rememberFilePickerLauncher].
 *
 * The launcher owns the platform-specific activity-result / delegate
 * plumbing. Common code only holds the [launch] handle.
 */
expect class FilePickerLauncher {
    fun launch()
}

/**
 * Registers a platform file picker and returns a [FilePickerLauncher].
 *
 * The picker is configured for single-file selection across all MIME types:
 *
 *  - **Android:** `ActivityResultContracts.OpenDocument` configured with the
 *    wildcard MIME array (all types accepted).
 *  - **iOS:** `UIDocumentPickerViewController` initialised with
 *    `UTType.item` (all file types), `allowsMultipleSelection = false`.
 *
 * The composable must be called inside an `@Composable` scope so the
 * platform launcher can be registered against the current activity /
 * view-controller lifecycle. Do NOT hoist this above
 * `setContent { ... }` — it relies on Compose's local owners.
 */
@Composable
expect fun rememberFilePickerLauncher(
    onResult: (PickResult) -> Unit,
): FilePickerLauncher
