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
}
