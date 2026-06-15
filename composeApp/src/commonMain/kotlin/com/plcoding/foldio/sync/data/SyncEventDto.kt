package com.plcoding.foldio.sync.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

/**
 * Wire format of a single SSE `data:` payload on `/sync/events`. Field shape matches
 * the backend's `SyncEventDto` (see `docs/backend-api/05-sse-events.md#SyncEventDto`):
 *
 * ```
 * { "eventId": 12345, "eventType": "ITEM_CREATED", "itemId": "uuid",
 *   "operationId": null, "payload": null, "typedPayload": null,
 *   "timestamp": "2024-01-01T00:00:00Z" }
 * ```
 *
 * `payload` is the legacy JSON-encoded-string field used by every event introduced
 * before spec 015. We keep it as a `String?` so the mapper can parse it lazily —
 * most event types have `null` payloads and paying the JSON cost on every event
 * would be wasteful.
 *
 * `typedPayload` is the structured field used by spec-015+ events
 * (`FILE_VERSION_CONFLICT_DETECTED`, `FILE_VERSION_CONFLICT_RESOLVED`). For pre-015
 * events the server sends `null`. The mapper prefers `typedPayload` when both are
 * present (UPG-R4-002).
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
    val typedPayload: JsonElement? = null,
    val timestamp: String? = null,
)

/**
 * Spec-015+ structured payload for `FILE_VERSION_CONFLICT_DETECTED`. The `_type`
 * discriminator is captured for schema-shape validation only — it is not
 * propagated to the domain model.
 */
@Serializable
internal data class ConflictDetectedPayload(
    val fileId: String,
    val mine: ConflictSidePayload? = null,
    val theirs: ConflictSidePayload,
)

@Serializable
internal data class ConflictSidePayload(
    val versionId: String? = null,
    val deviceName: String? = null,
    val modifiedAt: String? = null,
    val sizeBytes: Long? = null,
)

/**
 * Spec-015+ structured payload for `FILE_VERSION_CONFLICT_RESOLVED`. `kind` is one
 * of `KEEP_MINE` / `KEEP_THEIRS` / `KEEP_BOTH`; `keepBothState` and `newFileId` are
 * only populated for the `KEEP_BOTH` two-step progression.
 */
@Serializable
internal data class ConflictResolvedPayload(
    val fileId: String,
    val kind: String,
    val keepBothState: String? = null,
    val newFileId: String? = null,
)

/**
 * Legacy `payload` shape for `ITEM_OPERATION_FAILED` (spec 010). The `name` field
 * is documented but not yet consumed by the dispatcher — kept here so future
 * consumers can opt in without re-parsing the payload string.
 */
@Serializable
internal data class ItemOperationFailedPayload(
    val errorCode: String,
    val name: String? = null,
)

/**
 * #299 — `typedPayload` shape for `UPLOAD_CANCELLED` (see
 * `docs/backend-api/05-sse-events.md#upload_cancelled`).
 *
 * Every field is optional so a server-omitted / partially-populated payload
 * doesn't throw `MissingFieldException` — `decodePayload` swallows that, which
 * would silently drop the whole Worker-stop event. The mapper resolves
 * `uploadId` with a fallback to the top-level `itemId`, defaults an unknown /
 * missing `reason`, and ignores `fileName` (unused by the handler).
 */
@Serializable
internal data class UploadCancelledPayload(
    val uploadId: String? = null,
    val parentId: String? = null,
    val fileName: String? = null,
    val reason: String? = null,
)

/**
 * Response body of `GET /sync/status`. See `docs/backend-api/05-sse-events.md#Sync
 * Status` — three fields, all mapped (AC-006-121).
 */
@Serializable
internal data class SyncStatusDto(
    val pendingEventCount: Long,
    val latestEventTimestamp: String?,
    // Nullable — the server returns `null` for both timestamp and id when there
    // are no events in the retention window (e.g. after a >5-min disconnect that
    // outlived every event). Declaring this non-null made kotlinx.serialization
    // throw on `null` → `getStatus` failed with UNKNOWN → FULL_SYNC re-anchor
    // never ran → the client looped on FULL_SYNC_REQUIRED forever (#199).
    val latestEventId: Long?,
)
