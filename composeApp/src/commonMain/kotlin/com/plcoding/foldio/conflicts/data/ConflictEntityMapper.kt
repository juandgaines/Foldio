package com.plcoding.foldio.conflicts.data

import com.plcoding.foldio.conflicts.data.database.ConflictEntity
import com.plcoding.foldio.conflicts.domain.ConflictRecord

internal fun ConflictRecord.toEntity(): ConflictEntity = ConflictEntity(
    fileId = fileId,
    mineVersionId = mineVersionId,
    theirsVersionId = theirsVersionId,
    kind = kind,
    status = status,
    detectedAt = detectedAt,
    mineDeviceName = mineDeviceName,
    theirsDeviceName = theirsDeviceName,
    mineSizeBytes = mineSizeBytes,
    theirsSizeBytes = theirsSizeBytes,
)

internal fun ConflictEntity.toDomain(): ConflictRecord = ConflictRecord(
    fileId = fileId,
    mineVersionId = mineVersionId,
    theirsVersionId = theirsVersionId,
    kind = kind,
    status = status,
    detectedAt = detectedAt,
    mineDeviceName = mineDeviceName,
    theirsDeviceName = theirsDeviceName,
    mineSizeBytes = mineSizeBytes,
    theirsSizeBytes = theirsSizeBytes,
)
