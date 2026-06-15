package com.plcoding.foldio.sync.domain

import com.plcoding.foldio.conflicts.domain.ConflictKind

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

    /**
     * Per-chunk upload progress emitted by the backend on `PUT /uploads/{id}/chunks/{i}`.
     *
     * R5.1 introduces the encrypted upload pipeline in `upload/data/UploadRepositoryImpl`,
     * which emits its own local [com.plcoding.foldio.upload.domain.UploadProgress] flow
     * for the device performing the upload. This SSE event is the multi-device
     * mirror.
     *
     * Currently parsed but NOT consumed: in-flight upload progress is a local
     * concern (ADR-016 + DEV-W5a-2-003), so the Sync tab does not surface other
     * devices' in-flight uploads. Other-device uploads appear only once
     * committed (via `ItemCreated`). The wire `payload` still carries a
     * `fileName`, but there is no consumer that needs it, so it is not modelled
     * here.
     */
    data class UploadProgress(
        val uploadId: String,
        val progress: Int,
        override val eventId: String,
    ) : SyncEvent

    /**
     * #299 — the server cancelled an in-flight upload session. Either its
     * destination folder was deleted ([UploadCancellationReason.PARENT_DELETED])
     * or the user cancelled it from another device via `DELETE /uploads/{id}`
     * ([UploadCancellationReason.USER_CANCELLED]).
     *
     * [uploadId] is the cancelled session id (NOT a `content_items` id).
     * [parentId] is nullable (root-level uploads). The dispatcher uses
     * [uploadId] to stop a matching LOCAL in-flight upload so a cross-device
     * cancel halts this device's run.
     */
    data class UploadCancelled(
        val uploadId: String,
        val parentId: String?,
        // Nullable: the server may omit it and the dispatcher doesn't use it
        // (it stops the local Worker by [uploadId] alone).
        val fileName: String?,
        val reason: UploadCancellationReason,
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
     * A specific item within an async batch operation failed (spec 010).
     * Distinct from [OperationFailed] which fires for the whole operation —
     * UPG-R4 keeps these as separate sealed subtypes so per-item conflict
     * rendering doesn't collapse with operation-level errors. `errorCode` is
     * a raw string (not an enum) so future server-side codes don't crash the
     * client (UPG-R4-004).
     */
    data class ItemOperationFailed(
        val itemId: String,
        val operationId: String,
        val errorCode: String,
        override val eventId: String,
    ) : SyncEvent

    /**
     * A version conflict was detected for [fileId] (spec 016). The dispatcher
     * writes a row to the `conflicts` table; W5' resolution UI consumes it.
     */
    data class FileVersionConflictDetected(
        val fileId: String,
        val mineVersionId: String?,
        val mineDeviceName: String?,
        val mineModifiedAt: String?,
        val mineSizeBytes: Long?,
        val theirsVersionId: String,
        val theirsDeviceName: String?,
        val theirsModifiedAt: String?,
        val theirsSizeBytes: Long?,
        override val eventId: String,
    ) : SyncEvent

    /**
     * Cross-device fan-out that a conflict on [fileId] has been resolved
     * (spec 016). The dispatcher clears the matching `conflicts` row. The
     * KEEP_BOTH `PENDING` → `FINALIZED` progression is delivered as two
     * separate events; `newFileId` is only populated on the FINALIZED step.
     */
    data class FileVersionConflictResolved(
        val fileId: String,
        val kind: ConflictKind,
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

/**
 * #299 — why an [SyncEvent.UploadCancelled] fired. The wire `reason` is an open
 * enum (the server may add causes without breaking the contract), so the mapper
 * tolerates unknown values by folding them to [SyncEvent.Unknown] rather than
 * adding an `UNKNOWN` member here — keeping every modelled value actionable.
 */
enum class UploadCancellationReason {
    /** Destination folder was deleted (folder-delete race). */
    PARENT_DELETED,

    /** Cancelled from another device via `DELETE /uploads/{id}`. */
    USER_CANCELLED,
}
