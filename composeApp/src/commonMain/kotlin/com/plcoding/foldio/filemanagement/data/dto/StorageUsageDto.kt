package com.plcoding.foldio.filemanagement.data.dto

import kotlinx.serialization.Serializable

@Serializable
internal data class StorageUsageDto(
    val totalBytes: Long,
    val usedBytes: Long,
    val versionHistoryBytes: Long,
    val breakdown: Map<String, Long> = emptyMap(),
)
