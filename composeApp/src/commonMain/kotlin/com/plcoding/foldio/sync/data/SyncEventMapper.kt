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
 *   rather than crashing. Progress UI is Wave 4 scope, so lossy parsing here is OK
 *   for Wave 3.
 *
 * The event types with no payload (ITEM_*, FULL_SYNC_REQUIRED, SESSION_REVOKED) are
 * mapped directly from top-level DTO fields.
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

        "FULL_SYNC_REQUIRED" -> SyncEvent.FullSyncRequired(eventId = id)

        "SESSION_REVOKED" -> SyncEvent.SessionRevoked(eventId = id)

        else -> SyncEvent.Unknown(raw = eventType, eventId = id)
    }
}

private fun SyncEventDto.parseUploadProgress(id: String): SyncEvent {
    // Per 05-sse-events.md: payload carries `{uploadId, chunkIndex, totalChunks, fileName}`.
    // Prefer top-level `uploadId`/`progress` if the server populates them directly;
    // otherwise fall back to the payload JSON.
    val upload = uploadId ?: payloadString("uploadId")
    val pct = progress ?: computeUploadPercent()
    return if (upload != null && pct != null) {
        SyncEvent.UploadProgress(uploadId = upload, progress = pct, eventId = id)
    } else {
        SyncEvent.Unknown(raw = "UPLOAD_PROGRESS", eventId = id)
    }
}

private fun SyncEventDto.parseOperationProgress(id: String): SyncEvent {
    // Payload: `{processed, failed, total}`. Progress = processed / total * 100.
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
