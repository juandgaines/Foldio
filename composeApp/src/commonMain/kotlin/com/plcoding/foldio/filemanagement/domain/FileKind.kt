package com.plcoding.foldio.filemanagement.domain

/**
 * Typed file-kind filter for `GET /api/v1/files?kind=<FileKind>` (UPG-002-014).
 * Wire values are uppercase — they match the backend enum exactly, see
 * `docs/backend-api/00-overview.md` and `docs/backend-api/08-storage.md`.
 *
 * Filtering by [FileKind] excludes folders by definition (folders are not
 * a `FileKind`). The "All" / no-filter state is represented by `null`
 * at the API boundary; `kind` is omitted from the query string in that
 * case.
 */
enum class FileKind(val wire: String) {
    IMAGE("IMAGE"),
    VIDEO("VIDEO"),
    AUDIO("AUDIO"),
    DOCUMENT("DOCUMENT"),
    ARCHIVE("ARCHIVE"),
    OTHER("OTHER"),
    ;

    companion object {
        /**
         * Tap-open policy (Issue 4): true for text/office docs (tap → ACTION_EDIT);
         * false for media/archives/unknown AND PDFs (most PDF apps don't register
         * ACTION_EDIT, so a tap would dead-end on "no app to edit"). Kebab Edit is
         * unaffected — it always forces the editor.
         */
        fun editsByDefaultOnTap(mimeType: String?): Boolean {
            if (fromMimeType(mimeType) != DOCUMENT) return false
            return mimeType?.trim()?.lowercase() != "application/pdf"
        }

        /**
         * Client-side `mimeType → FileKind` classifier mirroring the backend's
         * computation (the wire never echoes a per-item `kind`; the server
         * derives it from `mimeType` — see `docs/backend-api/00-overview.md`).
         *
         * We persist the result on `ItemEntity.kind` so the Room paging query
         * can filter the canonical cache locally (instant + offline) instead of
         * relying on a server round-trip. Folders are not a `FileKind`, so the
         * entity mapper stores `null` for them rather than calling this.
         *
         * A `null`/blank or unrecognised `mimeType` falls back to [OTHER]; this
         * function is total (never returns null) for that reason.
         */
        fun fromMimeType(mimeType: String?): FileKind {
            val mime = mimeType?.trim()?.lowercase().orEmpty()
            if (mime.isEmpty()) return OTHER
            return when {
                mime.startsWith("image/") -> IMAGE
                mime.startsWith("video/") -> VIDEO
                mime.startsWith("audio/") -> AUDIO
                mime.startsWith("text/") -> DOCUMENT
                mime in DOCUMENT_MIMES -> DOCUMENT
                DOCUMENT_VND_HINTS.any { mime.contains(it) } -> DOCUMENT
                mime in ARCHIVE_MIMES -> ARCHIVE
                else -> OTHER
            }
        }

        private val DOCUMENT_MIMES = setOf(
            "application/pdf",
            "application/rtf",
            "application/msword",
            "application/json",
            "application/xml",
        )

        // Substrings present in Office Open XML / OpenDocument mime types.
        private val DOCUMENT_VND_HINTS = listOf(
            "word",
            "document",
            "spreadsheet",
            "excel",
            "presentation",
            "powerpoint",
            "opendocument",
        )

        private val ARCHIVE_MIMES = setOf(
            "application/zip",
            "application/x-zip-compressed",
            "application/x-rar-compressed",
            "application/vnd.rar",
            "application/x-7z-compressed",
            "application/x-tar",
            "application/gzip",
            "application/x-gzip",
        )
    }
}
