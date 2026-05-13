package com.plcoding.foldio.conflicts.domain

/**
 * Type-safe kind of a `FILE_VERSION_CONFLICT_RESOLVED` SSE event. Replaces the
 * stringly-typed `kind: String` + `keepBothState: String?` + `newFileId: String?`
 * triple that existed during R4's initial drop.
 *
 * Wire-level "KEEP_BOTH PENDING" → [KeepBoth.Pending]; "KEEP_BOTH FINALIZED"
 * with a non-null `newFileId` → [KeepBoth.Finalized]. Any other shape (unknown
 * `kind`, FINALIZED without `newFileId`, malformed `keepBothState`) is rejected
 * upstream by [com.plcoding.foldio.sync.data.SyncEventMapper] and surfaces as
 * `SyncEvent.Unknown`.
 */
sealed interface ConflictKind {
    data object KeepMine : ConflictKind
    data object KeepTheirs : ConflictKind

    sealed interface KeepBoth : ConflictKind {
        data object Pending : KeepBoth
        data class Finalized(val newFileId: String) : KeepBoth
    }
}
