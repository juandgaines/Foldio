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
 *    "Uploading <name>…". Single-file uploads only.
 *  - [UploadFailed] — `FoldioSnackbarKind.ERROR` with
 *    `snackbar_upload_failed_template` body + "Retry" action that fires
 *    [FileBrowserAction.RetryUpload].
 *
 * There is no upload-success event: the uploaded row appears in the list on
 * its own, so a success snackbar is redundant (and, for multi-file batches,
 * caused a FAB-blocking snackbar storm). Batch progress + failures are owned
 * by the global ops pill (`GlobalBatchUploadSheetHost`) instead.
 */
sealed interface FileBrowserUploadEvent {
    data object OpenUploadPicker : FileBrowserUploadEvent
    data class UploadStarted(val displayName: String) : FileBrowserUploadEvent
    data class UploadFailed(
        val displayName: String,
        val reason: UiText,
    ) : FileBrowserUploadEvent
}
