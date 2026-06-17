package com.plcoding.foldio.downloads.domain

/**
 * An in-flight pinned refresh of an already-offline file (#282).
 *
 * The file's `downloads` row stays COMPLETED (the old version remains readable)
 * while the proactive refresh runs in `refresh_budget`; this model carries the
 * `fileId` joined with the COMPLETED row's [displayName] / [versionNumber] so the
 * unified Sync feed can surface the refresh as an indeterminate "Updating…" row
 * (a refresh is atomic — there is no progress fraction).
 */
data class RefreshingDownload(
    val fileId: String,
    val displayName: String,
    val versionNumber: Int? = null,
)
