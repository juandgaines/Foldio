package com.plcoding.foldio.filemanagement.data.dto

import kotlinx.serialization.Serializable

@Serializable
internal data class ContentItemDto(
    val id: String,
    val type: String,
    val name: String,
    val parentId: String?,
    val mimeType: String?,
    val sizeBytes: Long?,
    val currentVersionId: String?,
    val createdAt: String,
    val updatedAt: String,
)
