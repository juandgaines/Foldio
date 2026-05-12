package com.plcoding.foldio.filemanagement.domain

/**
 * Sort key for `GET /api/v1/files` (UPG-002-014). Wire values are lowercase
 * (`name | date | size | type`); `wire` is the value sent on the query string.
 *
 * Folders always sort before files regardless of the active sort — see the
 * server contract in `docs/backend-api/03-items.md`. The client-side
 * `ItemDao.pagingSource` ORDER BY mirrors that for the offline / back-nav
 * case (AC-002-002, UPG-002-018).
 */
enum class SortBy(val wire: String) {
    NAME("name"),
    DATE("date"),
    SIZE("size"),

    /**
     * Groups regular files by [FileKind] in the order
     * IMAGE → VIDEO → AUDIO → DOCUMENT → ARCHIVE → OTHER, alphabetical by
     * `name` within each group. The grouping is performed server-side
     * (`docs/backend-api/03-items.md`); the client renders the response
     * as received — no further resorting in the mapper or ViewModel.
     */
    TYPE("type"),
}
