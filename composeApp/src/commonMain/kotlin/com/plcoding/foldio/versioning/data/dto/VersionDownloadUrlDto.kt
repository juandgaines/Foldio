package com.plcoding.foldio.versioning.data.dto

import com.plcoding.foldio.core.domain.download.DownloadUrlInfo
import kotlinx.serialization.Serializable
import kotlin.time.Instant

/**
 * Response body for
 * `GET /content-items/{fileId}/versions/{versionId}/download-url` per
 * `docs/backend-api/06-versions.md`. The 15-minute TTL on [expiresAt] is the
 * AC-005-013 silent-retry trigger.
 *
 * Mirrors the structurally-identical
 * `downloads.data.dto.VersionDownloadUrlDto` — the two DTOs intentionally
 * stay separate (per-feature ownership) and both map to the shared
 * [DownloadUrlInfo] domain type.
 *
 * Post-ADR-023 the response carries `wrappedDek` (the per-version DEK envelope)
 * + `chunkSize` / `chunkCount` (chunking geometry for Range fetches).
 */
@Serializable
internal data class VersionDownloadUrlDto(
    val signedUrl: String,
    val expiresAt: String,
    val wrappedDek: String,
    val chunkSize: Int,
    val chunkCount: Int,
)

internal fun VersionDownloadUrlDto.toDomain(): DownloadUrlInfo = DownloadUrlInfo(
    url = signedUrl,
    expiresAt = Instant.parse(expiresAt),
    wrappedDek = wrappedDek,
    chunkSize = chunkSize,
    chunkCount = chunkCount,
)
