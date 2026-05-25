package com.plcoding.foldio.core.presentation.filepicker

/**
 * Pure URI-list → [PickResult] mapper for the multi-file picker (Android).
 *
 * Extracted from the `@Composable actual` so the picker's per-URI policy
 * can be unit-tested without spinning up a real `ActivityResultContracts`
 * launcher or a real `ContentResolver`. Tests pass a list of opaque
 * `String` URI tokens plus fake [resolveMetadata] / [takePersistGrant]
 * lambdas; the production composable passes `Uri.toString()` plus
 * lambdas that hit `ContentResolver` and `takePersistableUriPermission`.
 *
 * Per-URI policy (AC-R5-2d-009 / AC-R5-2d-010 / AC-R5-2d-011 /
 * AC-R5-2d-012):
 *
 *  1. If `uris.size > maxBatch` → emit [PickResult.BatchTooLarge]
 *     immediately. Do NOT call [takePersistGrant] for any URI and do
 *     NOT call [resolveMetadata] for any URI — over-cap picks have no
 *     side effects.
 *  2. If `uris.isEmpty()` (user dismissed without selecting) → emit
 *     [PickResult.Cancelled], never `PickedBatch(emptyList())`.
 *  3. For each URI in pick order:
 *     a. Best-effort call [takePersistGrant]; ANY exception is
 *        swallowed (Photo Picker URIs throw `SecurityException` per
 *        feedback_saf_photo_picker_persistable_grants). The grant
 *        attempt is independent from metadata resolution — a failed
 *        grant does NOT skip the file from the batch.
 *     b. Call [resolveMetadata]; if it returns `null` or throws, the
 *        file is skipped from the resulting batch but siblings continue
 *        (AC-R5-2d-020 sibling isolation).
 *  4. If at least one file survived metadata resolution → emit
 *     [PickResult.PickedBatch] with the surviving files in pick order.
 *     If every file failed metadata → emit [PickResult.Unreadable]
 *     (the user DID pick files but none could be read; we do NOT
 *     collapse to [PickResult.Cancelled] because that variant means
 *     "user dismissed", not "files unreadable").
 */
internal fun <T> mapMultiPickToResult(
    uris: List<T>,
    maxBatch: Int = MAX_BATCH_FILES,
    takePersistGrant: (T) -> Unit,
    resolveMetadata: (T) -> PickedFile?,
): PickResult {
    if (uris.size > maxBatch) {
        return PickResult.BatchTooLarge(picked = uris.size, max = maxBatch)
    }
    if (uris.isEmpty()) {
        return PickResult.Cancelled
    }
    val survivors = ArrayList<PickedFile>(uris.size)
    for (uri in uris) {
        runCatching { takePersistGrant(uri) }
        val metadata = runCatching { resolveMetadata(uri) }.getOrNull()
        if (metadata != null) {
            survivors += metadata
        }
    }
    if (survivors.isEmpty()) {
        return PickResult.Unreadable("Could not read any of the selected files")
    }
    return PickResult.PickedBatch(files = survivors)
}
