package com.plcoding.foldio.filemanagement.domain

/**
 * Sort direction for `GET /api/v1/files` (UPG-002-014). Wire values are
 * lowercase (`asc | desc`); `wire` is the value sent on the query string.
 *
 * Defaults per `docs/backend-api/03-items.md` (selected by the server when
 * the client omits `order`): name=asc, date=desc, size=desc, type=asc.
 */
enum class SortOrder(val wire: String) {
    ASC("asc"),
    DESC("desc"),
}
