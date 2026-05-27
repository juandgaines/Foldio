package com.plcoding.foldio.downloads.data.dto

import com.plcoding.foldio.downloads.domain.DownloadUrlInfo
import kotlinx.serialization.Serializable
import kotlin.time.Instant

/**
 * Response body of
 * `GET /content-items/{fileId}/versions/{versionId}/download-url` per
 * `docs/backend-api/06-versions.md`. The presigned URL field is `signedUrl`
 * (the current-version `GET /files/{id}/download` variant calls it
 * `downloadUrl` — we use the version-specific endpoint here).
 */
@Serializable
internal data class VersionDownloadUrlDto(
    val signedUrl: String,
    val expiresAt: String,
)

/** Maps the wire DTO to the domain [DownloadUrlInfo], parsing the ISO expiry. */
internal fun VersionDownloadUrlDto.toDomain(): DownloadUrlInfo = DownloadUrlInfo(
    url = signedUrl,
    expiresAt = Instant.parse(expiresAt),
)
