package com.plcoding.foldio.filemanagement.data

import com.plcoding.foldio.filemanagement.data.database.ItemEntity
import com.plcoding.foldio.filemanagement.data.dto.ContentItemDto
import com.plcoding.foldio.filemanagement.data.dto.PaginatedItemsDto
import com.plcoding.foldio.filemanagement.data.dto.StorageUsageDto
import com.plcoding.foldio.filemanagement.domain.Item
import com.plcoding.foldio.filemanagement.domain.ItemType
import com.plcoding.foldio.filemanagement.domain.PaginatedItems
import com.plcoding.foldio.filemanagement.domain.StorageUsage
import kotlin.time.Instant

internal fun ContentItemDto.toDomain(): Item = Item(
    id = id,
    name = name,
    type = parseItemType(type),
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
)

internal fun ItemEntity.toDomain(): Item = Item(
    id = id,
    name = name,
    type = parseItemType(type),
    parentId = parentId,
    mimeType = mimeType,
    sizeBytes = sizeBytes,
    currentVersionId = currentVersionId,
    createdAt = Instant.fromEpochMilliseconds(createdAt),
    updatedAt = Instant.fromEpochMilliseconds(updatedAt),
)

/**
 * Single source of truth for `String → ItemType` resolution — both the DTO
 * and the Room entity carry the type as a raw string, so keep the mapping
 * centralized. An unknown value (e.g. a backend adding SHORTCUT/LINK later)
 * falls back to FILE explicitly; if we ever want this to be a fatal
 * signal instead, flip the `else` to `error(...)` here and callers see it.
 */
private fun parseItemType(raw: String): ItemType =
    runCatching { ItemType.valueOf(raw) }.getOrDefault(ItemType.FILE)

internal fun StorageUsageDto.toDomain(): StorageUsage = StorageUsage(
    totalBytes = totalBytes,
    usedBytes = usedBytes,
    versionHistoryBytes = versionHistoryBytes,
)
