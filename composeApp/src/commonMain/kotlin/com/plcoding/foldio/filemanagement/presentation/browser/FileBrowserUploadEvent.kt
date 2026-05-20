package com.plcoding.foldio.filemanagement.presentation.browser

import com.plcoding.foldio.core.presentation.util.UiText

/**
 * R5.2a: one-time upload-related events emitted by [FileBrowserViewModel]
 * for the Screen to consume via the `ObserveAsEvents` pattern. Kept
 * separate from [FileBrowserEvent] so the upload channel and the file-CRUD
 * channel can be observed independently (the upload channel's terminal
 * progress observation may emit while a CRUD event is mid-flight).
 *
 * Snackbar mapping per `docs/design-cache/r5-2a-upload-trigger.md`:
 *  - [OpenUploadPicker] — Screen invokes `rememberFilePickerLauncher().launch()`.
 *    No snackbar.
 *  - [UploadStarted] — `FoldioSnackbarKind.INFO` with template
 *    "Uploading <name>…".
 *  - [UploadCompleted] — `FoldioSnackbarKind.SUCCESS` with
 *    `snackbar_upload_success` ("File uploaded").
 *  - [UploadFailed] — `FoldioSnackbarKind.ERROR` with
 *    `snackbar_upload_failed_template` body + "Retry" action that fires
 *    [FileBrowserAction.RetryUpload].
 */
sealed interface FileBrowserUploadEvent {
    data object OpenUploadPicker : FileBrowserUploadEvent
    data class UploadStarted(val displayName: String) : FileBrowserUploadEvent
    data class UploadCompleted(val displayName: String) : FileBrowserUploadEvent
    data class UploadFailed(
        val displayName: String,
        val reason: UiText,
    ) : FileBrowserUploadEvent
}
