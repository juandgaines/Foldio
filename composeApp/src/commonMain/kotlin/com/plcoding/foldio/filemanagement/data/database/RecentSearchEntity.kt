package com.plcoding.foldio.filemanagement.data.database

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * `query` is the primary key so re-submitting an existing search upserts the
 * row (refreshing `lastUsedAt`) instead of duplicating it. The `lastUsedAt`
 * index backs the recency-ordered `observeRecent` query.
 *
 * Stored at-rest inside the SQLCipher-encrypted FoldioDatabase — search
 * queries are user-typed and treated as sensitive per spec §SEC-004.
 */
@Entity(
    tableName = "recent_searches",
    indices = [Index("lastUsedAt")],
)
data class RecentSearchEntity(
    @PrimaryKey val query: String,
    val lastUsedAt: Long,
)
