package com.plcoding.foldio.filemanagement.presentation.browser

/**
 * Computes the next non-colliding name for the "Keep both" action by appending
 * a ` (n)` suffix before the extension: `report.pdf` → `report (1).pdf` →
 * `report (2).pdf`, … until the result is not in [existingNames].
 *
 * Extension is the final `.`-delimited segment (matching the app's own
 * `name.substringAfterLast('.')` convention); a leading-dot name like
 * `.gitignore` is treated as all-base. This is a best-effort local default —
 * the server's `409 FILE_DUPLICATE_NAME` remains the authoritative guard, so if
 * a stale cache lets a guessed name still collide, the dialog simply re-opens.
 */
internal fun nextAvailableName(desired: String, existingNames: Set<String>): String {
    if (desired !in existingNames) return desired

    val dot = desired.lastIndexOf('.')
    val base: String
    val ext: String
    if (dot > 0) {
        base = desired.substring(0, dot)
        ext = desired.substring(dot) // includes the leading '.'
    } else {
        base = desired
        ext = ""
    }

    var n = 1
    while (true) {
        val candidate = "$base ($n)$ext"
        if (candidate !in existingNames) return candidate
        n++
    }
}
