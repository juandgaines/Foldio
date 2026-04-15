package com.plcoding.foldio.filemanagement.data.dto

import kotlinx.serialization.Serializable

@Serializable
internal data class UpdateItemRequest(
    val name: String? = null,
    val parentId: String? = null,
    val baseVersionId: String? = null,
)
