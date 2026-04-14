package com.plcoding.foldio.filemanagement.data.database

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "items")
data class ItemEntity(
    @PrimaryKey val id: String,
    val name: String,
    val type: String,
    val parentId: String?,
    val mimeType: String?,
    val sizeBytes: Long?,
    val currentVersionId: String?,
    val createdAt: Long,
    val updatedAt: Long,
)
