package com.plcoding.foldio.filemanagement.domain

data class StorageUsage(
    val totalBytes: Long,
    val usedBytes: Long,
    val versionHistoryBytes: Long,
    val breakdown: Map<FileKind, Long> = emptyMap(),
)
