package com.plcoding.foldio.sync.data

import com.plcoding.foldio.sync.domain.SyncEvent
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Shared JSON parser for SSE event `payload` strings. Configured to match the
 * app-wide Ktor content-negotiation instance: lenient + ignores unknown keys so a
 * new server-side payload field cannot crash the stream.
 */
private val payloadJson = Json {
    ignoreUnknownKeys = true
    isLenient = true
}

/**
 * Maps the wire-format [SyncEventDto] to the domain [SyncEvent] sealed hierarchy.
 *
 * - Unrecognized `eventType` → [SyncEvent.Unknown] (ERR-001). The SSE stream is not
 *   closed; the caller logs the raw type at debug level and moves on.
 * - Malformed `payload` for progress events → conservatively returns [SyncEvent.Unknown]
 *   rather than crashing.
 *
 * The event types with no payload (ITEM_*, FULL_SYNC_REQUIRED, SESSION_REVOKED) are
 * mapped directly from top-level DTO fields. The two spec-015+ conflict events prefer
 * `typedPayload` (UPG-R4-002); if it is null they fall back to parsing the legacy
 * `payload` string for backward compatibility.
 */
internal fun SyncEventDto.toDomain(): SyncEvent {
    val id = eventId.toString()
    return when (eventType) {
        "ITEM_CREATED" -> {
            val item = itemId
            if (item == null) SyncEvent.Unknown(eventType, id)
            else SyncEvent.ItemCreated(itemId = item, parentId = parentId, eventId = id)
        }

        "ITEM_UPDATED" -> {
            val item = itemId
            if (item == null) SyncEvent.Unknown(eventType, id)
            else SyncEvent.ItemUpdated(itemId = item, parentId = parentId, eventId = id)
        }

        "ITEM_DELETED" -> {
            val item = itemId
            if (item == null) SyncEvent.Unknown(eventType, id)
            else SyncEvent.ItemDeleted(itemId = item, eventId = id)
        }

        // Wave 4 — consumers deferred but must parse cleanly (AC-006-062).
        "UPLOAD_PROGRESS" -> parseUploadProgress(id)

        // Wave 4 — consumers deferred but must parse cleanly (AC-006-073).
        "OPERATION_PROGRESS" -> parseOperationProgress(id)

        "OPERATION_COMPLETED" -> {
            val op = operationId
            if (op == null) SyncEvent.Unknown(eventType, id)
            else SyncEvent.OperationCompleted(operationId = op, eventId = id)
        }

        "OPERATION_FAILED" -> parseOperationFailed(id)

        // UPG-R4: spec-010 per-item failure inside an async batch. The doc shows
        // only `payload` is populated for this event, so we don't consult
        // `typedPayload` here (per GAP-R4-004 resolution).
        "ITEM_OPERATION_FAILED" -> parseItemOperationFailed(id)

        // UPG-R4: spec-015+ conflict events. Prefer `typedPayload` per the
        // client-implementation-guide item 8; fall back to `payload` if only the
        // legacy field is present (the alias window populates both).
        "FILE_VERSION_CONFLICT_DETECTED" -> parseConflictDetected(id)
        "FILE_VERSION_CONFLICT_RESOLVED" -> parseConflictResolved(id)

        "FULL_SYNC_REQUIRED" -> SyncEvent.FullSyncRequired(eventId = id)

        "SESSION_REVOKED" -> SyncEvent.SessionRevoked(eventId = id)

        else -> SyncEvent.Unknown(raw = eventType, eventId = id)
    }
}

private fun SyncEventDto.parseUploadProgress(id: String): SyncEvent {
    val upload = uploadId ?: payloadString("uploadId")
    val pct = progress ?: computeUploadPercent()
    return if (upload != null && pct != null) {
        SyncEvent.UploadProgress(uploadId = upload, progress = pct, eventId = id)
    } else {
        SyncEvent.Unknown(raw = "UPLOAD_PROGRESS", eventId = id)
    }
}

private fun SyncEventDto.parseOperationProgress(id: String): SyncEvent {
    val op = operationId ?: payloadString("operationId")
    val pct = progress ?: computeOperationPercent()
    return if (op != null && pct != null) {
        SyncEvent.OperationProgress(operationId = op, progress = pct, eventId = id)
    } else {
        SyncEvent.Unknown(raw = "OPERATION_PROGRESS", eventId = id)
    }
}

private fun SyncEventDto.parseOperationFailed(id: String): SyncEvent {
    val op = operationId ?: payloadString("operationId")
    val why = reason ?: payloadString("error") ?: ""
    return if (op != null) {
        SyncEvent.OperationFailed(operationId = op, reason = why, eventId = id)
    } else {
        SyncEvent.Unknown(raw = "OPERATION_FAILED", eventId = id)
    }
}

private fun SyncEventDto.parseItemOperationFailed(id: String): SyncEvent {
    val item = itemId ?: return SyncEvent.Unknown("ITEM_OPERATION_FAILED", id)
    val op = operationId ?: return SyncEvent.Unknown("ITEM_OPERATION_FAILED", id)
    val parsed = payload?.let { raw ->
        runCatching {
            payloadJson.decodeFromString(ItemOperationFailedPayload.serializer(), raw)
        }.getOrNull()
    } ?: return SyncEvent.Unknown("ITEM_OPERATION_FAILED", id)
    return SyncEvent.ItemOperationFailed(
        itemId = item,
        operationId = op,
        errorCode = parsed.errorCode,
        eventId = id,
    )
}

private fun SyncEventDto.parseConflictDetected(id: String): SyncEvent {
    val parsed = decodePayload(ConflictDetectedPayload.serializer())
        ?: return SyncEvent.Unknown("FILE_VERSION_CONFLICT_DETECTED", id)
    return SyncEvent.FileVersionConflictDetected(
        fileId = parsed.fileId,
        mineVersionId = parsed.mine?.versionId,
        mineDeviceName = parsed.mine?.deviceName,
        mineModifiedAt = parsed.mine?.modifiedAt,
        mineSizeBytes = parsed.mine?.sizeBytes,
        theirsVersionId = parsed.theirs.versionId
            ?: return SyncEvent.Unknown("FILE_VERSION_CONFLICT_DETECTED", id),
        theirsDeviceName = parsed.theirs.deviceName,
        theirsModifiedAt = parsed.theirs.modifiedAt,
        theirsSizeBytes = parsed.theirs.sizeBytes,
        eventId = id,
    )
}

private fun SyncEventDto.parseConflictResolved(id: String): SyncEvent {
    val parsed = decodePayload(ConflictResolvedPayload.serializer())
        ?: return SyncEvent.Unknown("FILE_VERSION_CONFLICT_RESOLVED", id)
    return SyncEvent.FileVersionConflictResolved(
        fileId = parsed.fileId,
        kind = parsed.kind,
        keepBothState = parsed.keepBothState,
        newFileId = parsed.newFileId,
        eventId = id,
    )
}

/**
 * Prefer `typedPayload` per UPG-R4-002; fall back to the legacy `payload` JSON
 * string when only it is populated (alias window or older replay). Returns null
 * if neither field carries decodable content.
 */
private fun <T> SyncEventDto.decodePayload(
    serializer: kotlinx.serialization.KSerializer<T>,
): T? {
    val fromTyped = typedPayload?.let { element ->
        runCatching { payloadJson.decodeFromJsonElement(serializer, element) }.getOrNull()
    }
    if (fromTyped != null) return fromTyped
    val raw = payload ?: return null
    return runCatching { payloadJson.decodeFromString(serializer, raw) }.getOrNull()
}

private fun SyncEventDto.payloadString(key: String): String? {
    val raw = payload ?: return null
    return runCatching {
        payloadJson.parseToJsonElement(raw)
            .jsonObject[key]
            ?.jsonPrimitive
            ?.content
    }.getOrNull()
}

private fun SyncEventDto.computeUploadPercent(): Int? {
    val raw = payload ?: return null
    return runCatching {
        val obj = payloadJson.parseToJsonElement(raw).jsonObject
        val chunk = obj["chunkIndex"]?.jsonPrimitive?.content?.toIntOrNull() ?: return null
        val total = obj["totalChunks"]?.jsonPrimitive?.content?.toIntOrNull()?.takeIf { it > 0 }
            ?: return null
        ((chunk + 1) * 100 / total).coerceIn(0, 100)
    }.getOrNull()
}

private fun SyncEventDto.computeOperationPercent(): Int? {
    val raw = payload ?: return null
    return runCatching {
        val obj = payloadJson.parseToJsonElement(raw).jsonObject
        val processed = obj["processed"]?.jsonPrimitive?.content?.toIntOrNull() ?: return null
        val total = obj["total"]?.jsonPrimitive?.content?.toIntOrNull()?.takeIf { it > 0 }
            ?: return null
        (processed * 100 / total).coerceIn(0, 100)
    }.getOrNull()
}
