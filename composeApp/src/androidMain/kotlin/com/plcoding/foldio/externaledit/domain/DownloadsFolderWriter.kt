package com.plcoding.foldio.externaledit.domain

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore

/**
 * Creates destination entries in the device's public Downloads collection so
 * [AndroidExternalEditor.download] can place decrypted exports DIRECTLY into
 * `Download/Foldio/` — Google-Drive style — instead of popping a SAF "Save as"
 * picker (#298).
 *
 * Why MediaStore + a pending entry, not a raw file path:
 *  - Scoped storage (minSdk 29): the app cannot write arbitrary paths under the
 *    public Downloads dir, but it CAN own its own MediaStore entries there with
 *    no `WRITE_EXTERNAL_STORAGE` permission.
 *  - The `IS_PENDING` two-phase write hides the half-written file from other
 *    apps until the copy succeeds (then [finalizePending] publishes it); a
 *    failed copy is removed via [abandon] so no 0-byte ghost is left behind.
 *
 * This is a transient export — it intentionally does NOT go through the
 * download Worker / `downloads` pin table, so no Offline-list pin row is
 * created (avoids the Unit 5 pin-leak the team removed).
 *
 * `MediaStore` auto-deduplicates display-name collisions in the same
 * `RELATIVE_PATH` on API 29+ (appends " (1)", " (2)") so no manual collision
 * handling is needed here.
 */
internal class DownloadsFolderWriter(
    private val context: Context,
) {

    /**
     * Insert a PENDING entry into the public Downloads collection under
     * `Download/Foldio/` and return its content [Uri] (the destination an
     * `openOutputStream` writes into). Returns `null` if the insert fails — the
     * caller maps that to a download failure.
     */
    fun newDownloadDestination(displayName: String, mimeType: String): Uri? {
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, displayName)
            put(MediaStore.Downloads.MIME_TYPE, mimeType)
            // Sub-folder keeps Foldio exports grouped + out of the noisy
            // Downloads root. API 29+ creates the dir on first insert.
            put(
                MediaStore.Downloads.RELATIVE_PATH,
                "${Environment.DIRECTORY_DOWNLOADS}/Foldio",
            )
            // Hide the row until the copy completes; published by finalizePending.
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        return context.contentResolver.insert(
            MediaStore.Downloads.EXTERNAL_CONTENT_URI,
            values,
        )
    }

    /**
     * Clear `IS_PENDING` so the freshly-written file becomes visible to other
     * apps. Call ONLY after the copy succeeded.
     */
    fun finalizePending(uri: Uri) {
        val values = ContentValues().apply {
            put(MediaStore.Downloads.IS_PENDING, 0)
        }
        context.contentResolver.update(uri, values, null, null)
    }

    /**
     * Best-effort removal of a pending entry whose copy failed, so a 0-byte
     * ghost is not left in Downloads. Swallows failure — the export already
     * failed; a leftover pending row is the lesser problem and must not mask
     * the original error.
     */
    fun abandon(uri: Uri) {
        try {
            context.contentResolver.delete(uri, null, null)
        } catch (_: Exception) {
            // Intentionally ignored — cleanup is best-effort.
        }
    }
}
