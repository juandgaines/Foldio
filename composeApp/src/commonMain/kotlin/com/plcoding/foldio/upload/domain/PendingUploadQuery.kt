package com.plcoding.foldio.upload.domain

/**
 * Domain contract exposing pending-upload lookup to other features without
 * crossing the data-layer boundary (EXT-007 / EXT-008 — see
 * `docs/reviews/w5-prime-conflicts-external-review.md` Round 3).
 *
 * Before this interface, `conflicts.data.ConflictRepositoryImpl` and
 * `sync.data.SyncEventDispatcher` both reached into
 * `upload.data.database.PendingUploadDao` — a cross-feature `data → data`
 * coupling forbidden by `kmp-architecture`. The DAO stays internal to the
 * upload data layer; this interface is the only published cross-feature
 * surface.
 *
 * Today both consumers use only the single fileId → row lookup; the contract
 * is intentionally minimal. Add new methods here (with mapper updates) when a
 * new cross-feature query is genuinely required.
 */
interface PendingUploadQuery {

    /**
     * Returns the most-recent pending upload session bound to [fileId], or
     * `null` when none is queued.
     *
     * Used by:
     *  - `SyncEventDispatcher` to synthesize a `DeletedElsewhere` conflict on
     *    `FILE_DELETED` SSE events when a local update-upload exists
     *    (`baseVersionId != null`);
     *  - `ConflictRepositoryImpl.discardLocal` / `.saveAsNew` to recover the
     *    pending row's metadata before / after cancelling it;
     *  - `ConflictRepositoryImpl.keepBoth` to fall back to the pending row's
     *    metadata when the cached `Item` is missing fields.
     */
    suspend fun findByFileId(fileId: String): PendingUpload?
}
