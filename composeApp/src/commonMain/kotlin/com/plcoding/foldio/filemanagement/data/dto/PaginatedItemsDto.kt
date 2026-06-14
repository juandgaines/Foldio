package com.plcoding.foldio.filemanagement.data.dto

import kotlinx.serialization.Serializable

@Serializable
internal data class PaginatedItemsDto(
    val items: List<ContentItemDto>,
    val nextCursor: String?,
    val hasMore: Boolean,
    // #106: additive — root→current folder ancestors. Defaulted so older
    // fixtures / responses without the field still deserialize.
    val breadcrumb: List<BreadcrumbDto> = emptyList(),
)

@Serializable
internal data class BreadcrumbDto(
    val id: String,
    val name: String,
)
