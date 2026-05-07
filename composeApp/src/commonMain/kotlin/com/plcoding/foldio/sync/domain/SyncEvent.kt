package com.plcoding.foldio.sync.domain

/**
 * Domain representation of a single Server-Sent Event received on `/sync/events`.
 *
 * Models the nine `SyncEventType` values defined by the backend (see
 * `docs/backend-api/05-sse-events.md`) plus an [Unknown] safety valve so an
 * unrecognized `eventType` from a future server version cannot crash the client
 * (AC-006-140 / ERR-001).
 *
 * Every variant carries the server-assigned [eventId] so the repository can persist
 * it as `Last-Event-ID` for reconnect replay (AC-006-011).
 *
 * Wave 3 Step 3.1 scope: all nine types are parsed here; [UploadProgress],
 * [OperationProgress], [OperationCompleted], and [OperationFailed] are DEFERRED to
 * Wave 4 (no UI consumer yet) but must still deserialize cleanly so replay or live
 * bursts do not break the stream (AC-006-062, AC-006-073).
 */
sealed interface SyncEvent {

    /** Server-assigned monotonic event ID; stored as `Last-Event-ID` on reconnect. */
    val eventId: String

    data class ItemCreated(
        val itemId: String,
        val parentId: String?,
        override val eventId: String,
    ) : SyncEvent

    data class ItemUpdated(
        val itemId: String,
        val parentId: String?,
        override val eventId: String,
    ) : SyncEvent

    data class ItemDeleted(
        val itemId: String,
        override val eventId: String,
    ) : SyncEvent

    /** Parsed but not yet consumed (Wave 4 upload UI). */
    data class UploadProgress(
        val uploadId: String,
        val progress: Int,
        override val eventId: String,
    ) : SyncEvent

    /** Parsed but not yet consumed (Wave 4 batch-ops UI). */
    data class OperationProgress(
        val operationId: String,
        val progress: Int,
        override val eventId: String,
    ) : SyncEvent

    /** Parsed but not yet consumed (Wave 4 batch-ops UI). */
    data class OperationCompleted(
        val operationId: String,
        override val eventId: String,
    ) : SyncEvent

    /** Parsed but not yet consumed (Wave 4 batch-ops UI). */
    data class OperationFailed(
        val operationId: String,
        val reason: String,
        override val eventId: String,
    ) : SyncEvent

    /**
     * Server cannot replay missed events (e.g. gone past the 5-minute retention window).
     * Consumer should call GET /sync/status + paginate GET /items to rebuild the cache
     * (AC-006-080..084).
     */
    data class FullSyncRequired(
        override val eventId: String,
    ) : SyncEvent

    /**
     * User was logged out elsewhere. The server immediately closes the SSE connection
     * after sending this; the client must clear auth state (AC-006-090..094).
     */
    data class SessionRevoked(
        override val eventId: String,
    ) : SyncEvent

    /**
     * Unrecognized `eventType` — future-proof safety valve. Silently discarded downstream
     * (ERR-001) with a debug log; the SSE connection stays open.
     */
    data class Unknown(
        val raw: String,
        override val eventId: String,
    ) : SyncEvent
}
