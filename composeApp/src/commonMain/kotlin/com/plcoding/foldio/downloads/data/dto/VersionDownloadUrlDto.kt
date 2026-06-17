package com.plcoding.foldio.downloads.data.dto

import com.plcoding.foldio.core.domain.download.DownloadUrlInfo
import kotlinx.serialization.Serializable
import kotlin.time.Instant

/**
 * Response body of
 * `GET /content-items/{fileId}/versions/{versionId}/download-url` per
 * `docs/backend-api/06-versions.md`.
 *
 * Post-ADR-023 the response carries the per-version [wrappedDek] plus the
 * chunking geometry ([chunkSize] / [chunkCount]) the client needs to compute
 * Range fetch offsets and decrypt the envelope.
 *
 * Note on the related `GET /files/{id}/download` endpoint: `signedUrl` matches
 * the per-version `download-url` endpoint we use exclusively for downloads.
 * The shorter `GET /files/{id}/download` endpoint exists on the backend and
 * would carry a `downloadUrl` field (vs. our `signedUrl`) plus the same
 * wrappedDek/chunkSize/chunkCount geometry, but **this client never calls it**
 * — every download path resolves the current `versionId` first via list/sync
 * and then hits the version-specific endpoint. AC-DEK-DTO-004's `DownloadDto`
 * is therefore intentionally OOS for this rollout; see Finding 2 of
 * `docs/reviews/dek-migration-code-review.md`.
 */
// TODO(dek-followup): if a non-versioned download path is added later, create
//  DownloadDto with downloadUrl/expiresAt/wrappedDek/chunkSize/chunkCount and
//  wire it through DownloadApiService.
@Serializable
internal data class VersionDownloadUrlDto(
    val signedUrl: String,
    val expiresAt: String,
    val wrappedDek: String,
    val chunkSize: Int,
    val chunkCount: Int,
)

/** Maps the wire DTO to the domain [DownloadUrlInfo], parsing the ISO expiry. */
internal fun VersionDownloadUrlDto.toDomain(): DownloadUrlInfo = DownloadUrlInfo(
    url = signedUrl,
    expiresAt = Instant.parse(expiresAt),
    wrappedDek = wrappedDek,
    chunkSize = chunkSize,
    chunkCount = chunkCount,
)
