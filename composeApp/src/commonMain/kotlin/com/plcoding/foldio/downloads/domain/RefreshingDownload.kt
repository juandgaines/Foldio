package com.plcoding.foldio.downloads.domain

/**
 * An in-flight pinned refresh of an already-offline file (#282). The `downloads`
 * row stays COMPLETED (old version stays readable) while the refresh runs; surfaced
 * in the Sync feed as an indeterminate "Updating…" row (refresh is atomic).
 */
data class RefreshingDownload(
    val fileId: String,
    val displayName: String,
    val versionNumber: Int? = null,
)
