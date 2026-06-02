package com.plcoding.foldio.conflicts.data

import com.plcoding.foldio.conflicts.data.database.ConflictEntity
import com.plcoding.foldio.conflicts.domain.ConflictRecord
import com.plcoding.foldio.conflicts.domain.ConflictRecord.Detection

internal fun ConflictRecord.toEntity(): ConflictEntity {
    val detectionKind = when (detection) {
        is Detection.EditEdit -> ConflictRecord.DETECTION_EDIT_EDIT
        is Detection.DeletedElsewhere -> ConflictRecord.DETECTION_DELETED_ELSEWHERE
    }
    val theirs = (detection as? Detection.EditEdit)?.theirsVersionId
    return ConflictEntity(
        fileId = fileId,
        mineVersionId = mineVersionId,
        theirsVersionId = theirs,
        detectionKind = detectionKind,
        kind = kind,
        status = status,
        detectedAt = detectedAt,
        mineDeviceName = mineDeviceName,
        theirsDeviceName = theirsDeviceName,
        mineSizeBytes = mineSizeBytes,
        theirsSizeBytes = theirsSizeBytes,
    )
}

internal fun ConflictEntity.toDomain(): ConflictRecord {
    // Be defensive about persisted data — an unknown / malformed detectionKind
    // shouldn't crash the dispatcher loop. Default to EditEdit (the legacy R4
    // shape) when we can salvage a theirsVersionId; otherwise treat it as a
    // DeletedElsewhere row so the surface stays functional.
    val detection: Detection = when (detectionKind) {
        ConflictRecord.DETECTION_DELETED_ELSEWHERE -> Detection.DeletedElsewhere
        ConflictRecord.DETECTION_EDIT_EDIT -> {
            val theirs = theirsVersionId
            if (theirs.isNullOrBlank()) {
                // Malformed row — fall back to DeletedElsewhere so the UI can
                // at least render the local-only D2 path.
                Detection.DeletedElsewhere
            } else {
                Detection.EditEdit(theirs)
            }
        }
        else -> {
            val theirs = theirsVersionId
            if (!theirs.isNullOrBlank()) Detection.EditEdit(theirs)
            else Detection.DeletedElsewhere
        }
    }
    return ConflictRecord(
        fileId = fileId,
        mineVersionId = mineVersionId,
        detection = detection,
        kind = kind,
        status = status,
        detectedAt = detectedAt,
        mineDeviceName = mineDeviceName,
        theirsDeviceName = theirsDeviceName,
        mineSizeBytes = mineSizeBytes,
        theirsSizeBytes = theirsSizeBytes,
    )
}
