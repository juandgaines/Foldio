package com.plcoding.foldio.filemanagement.domain

import kotlin.time.Instant

data class RecentSearch(
    val query: String,
    val lastUsedAt: Instant,
)
