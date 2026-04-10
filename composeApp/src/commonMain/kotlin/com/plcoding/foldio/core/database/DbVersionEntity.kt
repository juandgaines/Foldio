package com.plcoding.foldio.core.database

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Bootstrap entity required by Room (a database must have at least one entity).
 * Tracks the last successful sync timestamp for cache invalidation.
 *
 * This will be replaced or supplemented by feature entities as they are implemented.
 */
@Entity(tableName = "db_metadata")
data class DbVersionEntity(
    @PrimaryKey
    val key: String,
    val value: String
)
