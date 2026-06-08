package com.plcoding.foldio.conflicts.domain

/**
 * Outcome marker returned by [ConflictRepository.synthesizeDeletedElsewhere].
 *
 * Distinguishes "we wrote a row" from "skipped — preconditions not met" so
 * callers can log / branch without re-querying the DAO. A synthesis failure
 * is represented as [com.plcoding.foldio.core.domain.util.Result.Failure]
 * instead, NOT as a third enum constant — the helper is best-effort and
 * `NO_CONFLICT` strictly means "this fileId does not warrant a
 * DeletedElsewhere row".
 */
enum class ConflictStatus {
    /** A `ConflictRecord` with `Detection.DeletedElsewhere` was upserted. */
    CONFLICT,

    /**
     * No upsert was performed because the preconditions failed:
     *  - no pending upload row exists for the fileId, OR
     *  - the pending row's `baseVersionId` is null (brand-new file upload —
     *    nothing to conflict against).
     */
    NO_CONFLICT,
}
