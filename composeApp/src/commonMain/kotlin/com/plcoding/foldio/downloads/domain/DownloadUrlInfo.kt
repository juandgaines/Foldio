package com.plcoding.foldio.downloads.domain

import kotlin.time.Instant

/**
 * Domain view of a presigned download URL for a file version's encrypted
 * envelope (R5.4 / ADR-019). [expiresAt] is the 15-minute S3 TTL — callers
 * that hold the URL past expiry must re-request before fetching.
 */
data class DownloadUrlInfo(
    val url: String,
    val expiresAt: Instant,
)
