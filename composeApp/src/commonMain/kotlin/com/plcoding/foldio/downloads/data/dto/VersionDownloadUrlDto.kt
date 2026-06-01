package com.plcoding.foldio.downloads.data.dto

import com.plcoding.foldio.downloads.domain.DownloadUrlInfo
import kotlinx.serialization.Serializable
import kotlin.time.Instant

/**
 * Response body of
 * `GET /content-items/{fileId}/versions/{versionId}/download-url` per
 * `docs/backend-api/06-versions.md`.
 *
 * Post-ADR-023 the response carries the per-version [wrappedDek] plus the
 * chunking geometry ([chunkSize] / [chunkCount]) the client needs to compute
 * Range fetch offsets and decrypt the envelope. The presigned URL field is
 * `signedUrl` (the current-version `GET /files/{id}/download` variant calls it
 * `downloadUrl` — see [DownloadDto]).
 */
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
