package com.plcoding.foldio.core.presentation.filepicker

import androidx.compose.runtime.Composable

/**
 * Maximum number of files a user may pick in a single batch via
 * [rememberMultiFilePickerLauncher] (R5.2d). The cap is INCLUSIVE: a pick of
 * exactly 50 succeeds; a pick of 51 returns [PickResult.BatchTooLarge].
 *
 * Source of truth for both the Android and iOS platform actuals — neither
 * platform should declare its own copy. The number is conservative enough
 * that:
 *  - Per-file temp cipher disk usage (1 GB / file worst case) is bounded,
 *  - WorkManager / BGTask queue depth stays manageable,
 *  - The `BatchUploadProgressSheet` remains jank-free per `PERF-002`.
 *
 * See `docs/acceptance/r5-2d-multi-file-batch.md` AC-R5-2d-003 and
 * AC-R5-2d-011 / AC-R5-2d-016 for the cap semantics.
 */
const val MAX_BATCH_FILES: Int = 50

/**
 * Platform-agnostic representation of a file the user selected via the OS picker.
 *
 *  - [reference]: opaque string the platform actual can re-open later.
 *    Android = `content://` URI string; iOS = a pick token (a path cannot
 *    carry the security scope the actual needs to re-open the file).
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
 * Result returned to the [rememberFilePickerLauncher] /
 * [rememberMultiFilePickerLauncher] callback.
 *
 *  - [Picked] — user selected a single file via the single-file picker
 *    (R5.2a path). Multi-file callers never see this.
 *  - [PickedBatch] — user selected one or more files via the multi-file
 *    picker (R5.2d). Even a batch of size 1 produces a `PickedBatch`; the
 *    ViewModel decides whether to route to the snackbar (size == 1) or the
 *    progress sheet (size > 1) per AC-R5-2d-045.
 *  - [Cancelled] — user cancelled the picker (back press / outside tap).
 *    Treat as a neutral user action; do NOT surface an error snackbar
 *    (AC-R5-2a-007, AC-R5-2a-020). The multi-file picker MUST return
 *    `Cancelled` for an empty selection rather than `PickedBatch(emptyList())`
 *    per AC-R5-2d-012 / AC-R5-2d-017.
 *  - [Unreadable] — selected file could not be opened (e.g. the file was
 *    deleted between pick and read, or platform permissions were revoked).
 *    Surface an actionable snackbar (AC-R5-2a-021).
 *  - [BatchTooLarge] — user picked more than [MAX_BATCH_FILES] files
 *    (R5.2d AC-R5-2d-002). [picked] carries the actual count so the UI can
 *    render a precise error such as
 *    "Selected 51 files — maximum is 50.". No metadata is resolved for any
 *    of the over-cap files (AC-R5-2d-011 / AC-R5-2d-016).
 */
sealed interface PickResult {
    data class Picked(val file: PickedFile) : PickResult
    data class PickedBatch(val files: List<PickedFile>) : PickResult
    data object Cancelled : PickResult
    data class Unreadable(val message: String) : PickResult
    data class BatchTooLarge(val picked: Int, val max: Int) : PickResult
}

/**
 * Launcher returned by [rememberFilePickerLauncher] /
 * [rememberMultiFilePickerLauncher]. Call [launch] to open the OS picker.
 * Result is delivered to the `onResult` callback supplied when the launcher
 * was registered.
 *
 * The launcher owns the platform-specific activity-result / delegate
 * plumbing. Common code only holds the [launch] handle.
 */
expect class FilePickerLauncher {
    fun launch()
}

/**
 * Registers a platform single-file picker and returns a [FilePickerLauncher].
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

/**
 * Registers a platform multi-file picker and returns a [FilePickerLauncher]
 * (R5.2d). The picker is configured for multi-file selection across all
 * MIME types:
 *
 *  - **Android:** `ActivityResultContracts.OpenMultipleDocuments` with the
 *    wildcard MIME array (all types accepted) (AC-R5-2d-008).
 *  - **iOS:** `UIDocumentPickerViewController` with `UTType.item` and
 *    `allowsMultipleSelection = true` (AC-R5-2d-013).
 *
 * Results are delivered via [onResult]:
 *  - Single OS callback with N files → `PickResult.PickedBatch(files)` where
 *    `files.size in 1..MAX_BATCH_FILES`.
 *  - More than [MAX_BATCH_FILES] picked → `PickResult.BatchTooLarge` BEFORE
 *    resolving per-file metadata (AC-R5-2d-011, AC-R5-2d-016).
 *  - Empty result / user cancelled → `PickResult.Cancelled` (NOT
 *    `PickedBatch(emptyList())`; AC-R5-2d-012, AC-R5-2d-017).
 *
 * Per-file failures during metadata resolution (e.g. one URI cannot be
 * persisted) MUST NOT abort the batch — the failing file is silently
 * skipped (AC-R5-2d-010, AC-R5-2d-015).
 *
 * This composable does NOT hold upload results in `remember` state; all
 * state lives in the ViewModel (AC-R5-2d-007).
 */
@Composable
expect fun rememberMultiFilePickerLauncher(
    onResult: (PickResult) -> Unit,
): FilePickerLauncher
