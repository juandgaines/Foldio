package com.plcoding.foldio.filemanagement.data

import com.plcoding.foldio.core.database.ItemEntity
import com.plcoding.foldio.filemanagement.data.dto.BatchDeleteAcceptedDto
import com.plcoding.foldio.filemanagement.data.dto.BatchDeleteStatusDto
import com.plcoding.foldio.filemanagement.data.dto.BatchFailedItemDto
import com.plcoding.foldio.filemanagement.data.dto.BatchMoveAcceptedDto
import com.plcoding.foldio.filemanagement.data.dto.BatchMoveStatusDto
import com.plcoding.foldio.filemanagement.data.dto.ContentItemDto
import com.plcoding.foldio.filemanagement.data.dto.FolderCopyAcceptedDto
import com.plcoding.foldio.filemanagement.data.dto.FolderCopyStatusDto
import com.plcoding.foldio.filemanagement.data.dto.PaginatedItemsDto
import com.plcoding.foldio.filemanagement.domain.BatchFailedItem
import com.plcoding.foldio.filemanagement.domain.BatchFailureKind
import com.plcoding.foldio.filemanagement.domain.BatchOperationHandle
import com.plcoding.foldio.filemanagement.domain.BatchOperationStatus
import com.plcoding.foldio.filemanagement.domain.BatchStatus
import com.plcoding.foldio.filemanagement.domain.FileKind
import com.plcoding.foldio.filemanagement.domain.FileType
import com.plcoding.foldio.filemanagement.domain.FolderCopyStatus
import com.plcoding.foldio.filemanagement.domain.FolderCrumb
import com.plcoding.foldio.filemanagement.domain.Item
import com.plcoding.foldio.filemanagement.domain.PaginatedItems
import kotlin.time.Instant

internal fun ContentItemDto.toDomain(): Item = Item(
    id = id,
    name = name,
    type = parseFileType(type),
    parentId = parentId,
    mimeType = mimeType,
    sizeBytes = sizeBytes,
    currentVersionId = currentVersionId,
    createdAt = Instant.parse(createdAt),
    updatedAt = Instant.parse(updatedAt),
)

internal fun PaginatedItemsDto.toDomain(): PaginatedItems = PaginatedItems(
    items = items.map { it.toDomain() },
    nextCursor = nextCursor,
    hasMore = hasMore,
    breadcrumb = breadcrumb.map { FolderCrumb(id = it.id, name = it.name) },
)

internal fun Item.toEntity(): ItemEntity = ItemEntity(
    id = id,
    name = name,
    type = type.name,
    parentId = parentId,
    mimeType = mimeType,
    sizeBytes = sizeBytes,
    currentVersionId = currentVersionId,
    createdAt = createdAt.toEpochMilliseconds(),
    updatedAt = updatedAt.toEpochMilliseconds(),
    // Folders are not a FileKind → null; files get the classifier result so
    // the local (offline) file-type filter can query `kind` directly.
    kind = if (type == FileType.FOLDER) null else FileKind.fromMimeType(mimeType).wire,
)

internal fun ItemEntity.toDomain(): Item = Item(
    id = id,
    name = name,
    type = parseFileType(type),
    parentId = parentId,
    mimeType = mimeType,
    sizeBytes = sizeBytes,
    currentVersionId = currentVersionId,
    createdAt = Instant.fromEpochMilliseconds(createdAt),
    updatedAt = Instant.fromEpochMilliseconds(updatedAt),
)

/**
 * Single source of truth for `String → FileType` resolution — both the DTO
 * and the Room entity carry the type as a raw string, so keep the mapping
 * centralized.
 *
 * Dual-read for the legacy `"FILE"` discriminator: rows cached before the
 * type-column migration ran still carry `"FILE"` in `ItemEntity.type`.
 * Map those to `REGULAR` so cached reads don't crash or fall through to
 * the catch branch during the transition window (UPG-002-007).
 *
 * An unknown value (e.g. a backend adding SHORTCUT/LINK later) falls back
 * to REGULAR explicitly; flip the fallback to `error(...)` if we ever want
 * unknowns to be a fatal signal.
 */
private fun parseFileType(raw: String): FileType {
    if (raw == "FILE") return FileType.REGULAR
    return runCatching { FileType.valueOf(raw) }.getOrDefault(FileType.REGULAR)
}

// StorageUsageDto.toDomain() now lives next to the DTO in
// com.plcoding.foldio.core.data.storage (Phase 6c — moved out of this
// feature-mapper to break the cross-feature coupling).

internal fun BatchDeleteAcceptedDto.toDomain(): BatchOperationHandle =
    BatchOperationHandle(operationId = operationId, totalItems = totalItems)

internal fun BatchMoveAcceptedDto.toDomain(): BatchOperationHandle =
    BatchOperationHandle(operationId = operationId, totalItems = totalItems)

internal fun BatchDeleteStatusDto.toDomain(): BatchOperationStatus = BatchOperationStatus(
    operationId = operationId,
    status = parseBatchStatus(status),
    totalItems = totalItems,
    processedItems = processedItems,
    failedItemsCount = failedItems,
    failureKind = parseBatchFailureKind(failureKind),
    errorCode = errorCode,
    failedItems = failedItemsDetail.map { it.toDomain() },
)

internal fun BatchMoveStatusDto.toDomain(): BatchOperationStatus = BatchOperationStatus(
    operationId = operationId,
    status = parseBatchStatus(status),
    totalItems = totalItems,
    processedItems = processedItems,
    failedItemsCount = failedItems,
    failureKind = parseBatchFailureKind(failureKind),
    errorCode = errorCode,
    failedItems = failedItemsDetail.map { it.toDomain() },
)

internal fun BatchFailedItemDto.toDomain(): BatchFailedItem = BatchFailedItem(
    itemId = itemId,
    errorCode = errorCode,
    name = name,
)

internal fun FolderCopyAcceptedDto.toDomain(): BatchOperationHandle =
    // PR #195 audit (third DTO retest atop `bd83992`): `totalItems` IS on
    // the wire — pre-fix the DTO declared `sourceFolderId` (a client
    // invention) and was MISSING `totalItems`, so the mapper hardcoded 0
    // and the UI never had the real count. Now threads the server-supplied
    // value through to `BatchOperationHandle.totalItems`.
    BatchOperationHandle(operationId = operationId, totalItems = totalItems)

internal fun FolderCopyStatusDto.toDomain(): FolderCopyStatus =
    FolderCopyStatus(
        operationId = operationId,
        status = parseBatchStatus(status),
        totalItems = totalItems,
        processedItems = processedItems,
        failedItemsCount = failedItems,
        failureKind = parseBatchFailureKind(failureKind),
        errorCode = errorCode,
        failedItems = failedItemsDetail.map { it.toDomain() },
    )

private fun parseBatchStatus(raw: String): BatchStatus =
    runCatching { BatchStatus.valueOf(raw) }.getOrDefault(BatchStatus.UNKNOWN)

private fun parseBatchFailureKind(raw: String?): BatchFailureKind? {
    if (raw == null) return null
    return runCatching { BatchFailureKind.valueOf(raw) }.getOrDefault(BatchFailureKind.UNKNOWN)
}
