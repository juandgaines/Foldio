package com.plcoding.foldio.core.presentation.filepicker

import android.content.ContentResolver
import android.net.Uri
import android.provider.OpenableColumns

/**
 * Resolves an Android `content://` Uri (returned by SAF) into a platform-
 * agnostic [PickedFile]. Reads DISPLAY_NAME + SIZE via [OpenableColumns] and
 * the MIME type via [ContentResolver.getType]. Each field falls back to a
 * deterministic default when the cursor column is missing or null, so the
 * caller always receives a non-null [PickedFile].
 */
internal fun resolvePickedFile(resolver: ContentResolver, uri: Uri): PickedFile {
    var displayName = "unknown"
    var size = 0L
    resolver.query(
        uri,
        arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
        null,
        null,
        null,
    )?.use { cursor ->
        if (cursor.moveToFirst()) {
            val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
            if (nameIdx >= 0 && !cursor.isNull(nameIdx)) {
                displayName = cursor.getString(nameIdx)
            }
            if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                size = cursor.getLong(sizeIdx)
            }
        }
    }
    val mime = resolver.getType(uri) ?: "application/octet-stream"
    return PickedFile(
        reference = uri.toString(),
        mimeType = mime,
        plaintextSize = size,
        displayName = displayName,
    )
}
