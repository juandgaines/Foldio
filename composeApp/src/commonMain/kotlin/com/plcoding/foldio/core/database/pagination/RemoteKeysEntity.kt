package com.plcoding.foldio.core.database.pagination

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "remote_keys")
data class RemoteKeysEntity(
    @PrimaryKey val itemId: String,
    val prevCursor: String?,
    val nextCursor: String?
)
