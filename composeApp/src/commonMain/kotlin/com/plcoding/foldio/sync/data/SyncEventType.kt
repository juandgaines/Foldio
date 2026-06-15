package com.plcoding.foldio.sync.data

/**
 * Enum mirror of the `eventType` discriminator string used by [SyncEventDto].
 * Wire-level remains `String` (forward-compat — the server can ship a new event
 * type without crashing the stream); the mapper's `when` branches on this enum
 * so the compiler enforces exhaustiveness, and [fromWire] returns `null` for
 * unknown values which the mapper folds into `SyncEvent.Unknown`.
 */
internal enum class SyncEventType {
    ITEM_CREATED,
    ITEM_UPDATED,
    ITEM_DELETED,

    UPLOAD_PROGRESS,
    // #299 — server cancelled an in-flight upload session (folder deleted, or
    // user cancelled from another device via DELETE /uploads/{id}).
    UPLOAD_CANCELLED,

    OPERATION_PROGRESS,
    OPERATION_COMPLETED,
    OPERATION_FAILED,

    ITEM_OPERATION_FAILED,

    FILE_VERSION_CONFLICT_DETECTED,
    FILE_VERSION_CONFLICT_RESOLVED,

    FULL_SYNC_REQUIRED,
    SESSION_REVOKED;

    companion object {
        fun fromWire(name: String): SyncEventType? =
            entries.firstOrNull { it.name == name }
    }
}
