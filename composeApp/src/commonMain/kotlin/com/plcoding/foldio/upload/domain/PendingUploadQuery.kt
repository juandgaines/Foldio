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
     *  - `ConflictRepositoryImpl.synthesizeDeletedElsewhere` for D2 Paths X
     *    (SSE `ITEM_DELETED`) and II (initiate 404) — looks up the pending
     *    row to read `baseVersionId` + `plaintextSize` for the conflict row;
     *  - `ConflictRepositoryImpl.discardLocal` / `.saveAsNew` to recover the
     *    pending row's metadata before / after cancelling it;
     *  - `ConflictRepositoryImpl.keepBoth` to fall back to the pending row's
     *    metadata when the cached `Item` is missing fields.
     */
    suspend fun findByFileId(fileId: String): PendingUpload?

    /**
     * Returns every pending UPDATE upload (`baseVersionId != null`) currently
     * in the queue. Used by `SyncEventDispatcher.handleFullSync` to drive
     * the D2 Path III reconcile after `FULL_SYNC_REQUIRED` — each row's
     * fileId is probed with `GET /files/{id}` and a 404 triggers a
     * `DeletedElsewhere` synthesis.
     *
     * Typical N is 0-3 rows; ordering is unspecified because the reconcile
     * fan-out is concurrent.
     */
    suspend fun findAllWithBaseVersionId(): List<PendingUpload>

    /**
     * #299 — returns the local pending upload session for [uploadId], or `null`
     * when none is queued on this device. Used by
     * `SyncEventDispatcher` to decide whether an `UPLOAD_CANCELLED` SSE refers
     * to a LOCAL in-flight upload (stop it) or a remote-only one (log only).
     */
    suspend fun findByUploadId(uploadId: String): PendingUpload?
}
