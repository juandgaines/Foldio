package com.plcoding.foldio.filemanagement.domain

data class PaginatedItems(
    val items: List<Item>,
    val nextCursor: String?,
    val hasMore: Boolean,
)
