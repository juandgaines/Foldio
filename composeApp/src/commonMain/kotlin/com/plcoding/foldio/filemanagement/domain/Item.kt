package com.plcoding.foldio.filemanagement.domain

import kotlin.time.Instant

data class Item(
    val id: String,
    val name: String,
    val type: FileType,
    val parentId: String?,
    val mimeType: String?,
    val sizeBytes: Long?,
    val currentVersionId: String?,
    val createdAt: Instant,
    val updatedAt: Instant,
)

enum class FileType { REGULAR, FOLDER }
