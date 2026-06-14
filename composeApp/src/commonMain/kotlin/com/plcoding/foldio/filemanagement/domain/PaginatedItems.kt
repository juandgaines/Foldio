package com.plcoding.foldio.filemanagement.domain

data class PaginatedItems(
    val items: List<Item>,
    val nextCursor: String?,
    val hasMore: Boolean,
    // #106: ordered root→current folder ancestors from the server, so clients
    // render a full breadcrumb without walking the parent chain. Empty at root.
    val breadcrumb: List<FolderCrumb> = emptyList(),
)

/** One folder in a breadcrumb trail (root-first). */
data class FolderCrumb(
    val id: String,
    val name: String,
)
