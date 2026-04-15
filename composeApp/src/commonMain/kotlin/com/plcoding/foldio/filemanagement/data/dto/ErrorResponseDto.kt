package com.plcoding.foldio.filemanagement.data.dto

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

@Serializable
internal data class ErrorResponseDto(
    val code: String,
    val message: String,
    val details: JsonObject? = null,
)
