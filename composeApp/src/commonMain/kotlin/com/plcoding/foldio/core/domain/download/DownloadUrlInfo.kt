package com.plcoding.foldio.core.domain.download

import kotlin.time.Instant

/**
 * Domain view of a presigned download URL + per-version envelope metadata for
 * a file version's encrypted bytes (R5.4 / ADR-019 + ADR-023).
 *
 * - [url] / [expiresAt] — the presigned S3 URL and its 15-minute TTL. Callers
 *   that hold the URL past expiry must re-request before fetching.
 * - [wrappedDek] — base64-encoded per-version DEK envelope (ADR-023). The
 *   client unwraps this under the in-memory masterKey to recover the DEK
 *   that decrypts the chunks of this version.
 * - [chunkSize] / [chunkCount] — chunking geometry the client uses to compute
 *   Range fetch offsets and to size the per-chunk AAD reconstruction.
 */
data class DownloadUrlInfo(
    val url: String,
    val expiresAt: Instant,
    val wrappedDek: String,
    val chunkSize: Int,
    val chunkCount: Int,
)
