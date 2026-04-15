package com.plcoding.foldio.filemanagement.data.dto

import kotlinx.serialization.Serializable

@Serializable
internal data class PaginatedItemsDto(
    val items: List<ContentItemDto>,
    val nextCursor: String?,
    val hasMore: Boolean,
)
