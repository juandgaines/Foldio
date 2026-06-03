package com.plcoding.foldio.filemanagement.domain

import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.Result

/**
 * Domain contract exposing a narrow existence-probe over the items API to
 * other features without crossing the data-layer boundary (EXT-012 — see
 * `docs/reviews/w5-prime-conflicts-external-review.md` Rounds 2-bis + 4).
 *
 * Before this interface, `sync.data.SyncEventDispatcher` reached into
 * `filemanagement.data.FilesApiService` for the D2 Path III
 * `FULL_SYNC_REQUIRED` reconcile — a cross-feature `data → data` coupling
 * forbidden by `kmp-architecture` and the same class as the EXT-007 /
 * EXT-008 `PendingUploadQuery` violation. The full API service stays
 * internal to the filemanagement data layer; this interface is the only
 * published cross-feature surface.
 *
 * The probe is intentionally narrow — `SyncEventDispatcher` only branches
 * on "still there vs gone", never on the full `ContentItemDto` payload —
 * so this contract returns a boolean and avoids leaking a domain `Item`
 * model into the sync feature. Add new methods here (with concrete
 * adapter updates) when a new cross-feature query is genuinely required.
 */
interface FileItemChecker {

    /**
     * Returns `Result.Success(true)` when `GET /files/{id}` succeeds
     * (the item is still present server-side), `Result.Success(false)`
     * when the server returns `NOT_FOUND` (the item has been deleted
     * elsewhere — the D2 condition for synthesizing a `DeletedElsewhere`
     * conflict), or `Result.Failure` for any other remote error
     * (network / 5xx / unknown — callers are expected to log + skip).
     */
    suspend fun exists(fileId: String): Result<Boolean, DataError.Remote>
}
