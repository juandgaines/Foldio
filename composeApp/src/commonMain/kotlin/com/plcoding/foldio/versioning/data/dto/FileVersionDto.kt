package com.plcoding.foldio.versioning.data.dto

import com.plcoding.foldio.versioning.data.database.VersionEntity
import com.plcoding.foldio.versioning.domain.Version
import kotlinx.serialization.Serializable
import kotlin.time.Instant

/**
 * Wire shape for a single version row returned by
 * `GET /content-items/{fileId}/versions` per `docs/backend-api/06-versions.md`.
 *
 * `createdAt` is ISO-8601 on the wire; we parse it with `Instant.parse` at the
 * domain boundary so the rest of the code only deals with kotlin.time.Instant.
 * The DTO is internal — never exposed past the data layer (kmp-architecture
 * rule).
 *
 * Mapper failure contract (ext-review item K, discussion r3324894957):
 * [toDomain] / [toEntity] propagate `IllegalArgumentException` from
 * `Instant.parse` on a malformed timestamp. Callers MUST catch the exception
 * and surface it as `DataError.Remote.SERIALIZATION` so a single bad row
 * from the server doesn't poison the entire refresh (the previous shape let
 * the exception escape `applicationScope.launch` with no handler, leaving
 * the VM stuck on the loading skeleton). See
 * [com.plcoding.foldio.versioning.data.VersionRepositoryImpl.refreshVersions]
 * for the catch site.
 */
@Serializable
internal data class FileVersionDto(
    val versionId: String,
    val versionNumber: Int,
    val sizeBytes: Long,
    val deviceName: String? = null,
    val isPinned: Boolean,
    val isCurrent: Boolean,
    val createdAt: String,
    val plaintextSize: Long,
    val chunkSize: Int,
    val chunkCount: Int,
    // ADR-023: per-version DEK envelope. Always present on new uploads under
    // the per-version DEK model — the server never strips or rewrites this
    // field. Carried on every version row alongside the encrypted bytes.
    val wrappedDek: String,
)

/**
 * Page wrapper for `GET /content-items/{fileId}/versions`. Pagination uses
 * `page` + `hasMore` (no opaque cursor) per the endpoint spec.
 */
@Serializable
internal data class FileVersionListDto(
    val items: List<FileVersionDto>,
    val page: Int,
    val hasMore: Boolean,
)

/**
 * Response body for `POST /content-items/{fileId}/versions/{versionId}/restore`.
 * Only `newVersionId` is currently consumed (logged for diagnostics);
 * `restoredAt` is captured for future audit-style surfaces.
 */
@Serializable
internal data class RestoreVersionDto(
    val newVersionId: String,
    val restoredAt: String,
)

/**
 * Response body for `POST /content-items/{fileId}/versions/cleanup`. The
 * `deletedCount` drives the success snackbar (AC-005-028).
 */
@Serializable
internal data class BulkCleanupDto(
    val deletedCount: Int,
)

/**
 * Request body for `PATCH /content-items/{fileId}/versions/{versionId}`.
 * Field name matches the wire contract (`isPinned`, not `pinned`).
 */
@Serializable
internal data class PinPatchBody(
    val isPinned: Boolean,
)

internal fun FileVersionDto.toDomain(fileId: String): Version = Version(
    id = versionId,
    fileId = fileId,
    versionNumber = versionNumber,
    sizeBytes = sizeBytes,
    plaintextSize = plaintextSize,
    chunkSize = chunkSize,
    chunkCount = chunkCount,
    createdAt = Instant.parse(createdAt),
    deviceName = deviceName,
    isPinned = isPinned,
    isCurrent = isCurrent,
    wrappedDek = wrappedDek,
)

internal fun FileVersionDto.toEntity(fileId: String): VersionEntity = VersionEntity(
    versionId = versionId,
    fileId = fileId,
    versionNumber = versionNumber,
    sizeBytes = sizeBytes,
    plaintextSize = plaintextSize,
    chunkSize = chunkSize,
    chunkCount = chunkCount,
    createdAt = Instant.parse(createdAt).toEpochMilliseconds(),
    deviceName = deviceName,
    isPinned = isPinned,
    isCurrent = isCurrent,
    wrappedDek = wrappedDek,
)

internal fun VersionEntity.toDomain(): Version = Version(
    id = versionId,
    fileId = fileId,
    versionNumber = versionNumber,
    sizeBytes = sizeBytes,
    plaintextSize = plaintextSize,
    chunkSize = chunkSize,
    chunkCount = chunkCount,
    createdAt = Instant.fromEpochMilliseconds(createdAt),
    deviceName = deviceName,
    isPinned = isPinned,
    isCurrent = isCurrent,
    // Empty string for pre-migration rows (wrappedDek = null); the version
    // history UI gates decrypt on a non-empty wrappedDek per ADR-023.
    wrappedDek = wrappedDek.orEmpty(),
)
