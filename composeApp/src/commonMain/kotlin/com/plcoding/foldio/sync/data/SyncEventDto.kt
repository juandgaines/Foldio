package com.plcoding.foldio.sync.data

import kotlinx.serialization.Serializable

/**
 * Wire format of a single SSE `data:` payload on `/sync/events`. Field shape matches
 * the backend's `SyncEventDto` (see `docs/backend-api/05-sse-events.md#SyncEventDto`):
 *
 * ```
 * { "eventId": 12345, "eventType": "ITEM_CREATED", "itemId": "uuid",
 *   "operationId": null, "payload": null, "timestamp": "2024-01-01T00:00:00Z" }
 * ```
 *
 * `payload` is an event-type-specific JSON blob (we keep it as a `String?` so the
 * mapper can parse it lazily — most event types have `null` payloads and paying the
 * JSON cost on every event would be wasteful).
 *
 * `eventId` is received as the SSE `id:` field on the wire (an already-string value
 * for us) and is always non-null for well-formed events.
 *
 * AC-006-121 requires all three status-endpoint fields to map; AC-006-143 requires
 * graceful null for `itemId` / `operationId` / `payload` depending on event type.
 */
@Serializable
internal data class SyncEventDto(
    val eventId: Long,
    val eventType: String,
    val itemId: String? = null,
    val operationId: String? = null,
    val uploadId: String? = null,
    val parentId: String? = null,
    val progress: Int? = null,
    val reason: String? = null,
    val payload: String? = null,
    val timestamp: String? = null,
)

/**
 * Response body of `GET /sync/status`. See `docs/backend-api/05-sse-events.md#Sync
 * Status` — three fields, all mapped (AC-006-121).
 */
@Serializable
internal data class SyncStatusDto(
    val pendingEventCount: Long,
    val latestEventTimestamp: String?,
    val latestEventId: Long,
)
