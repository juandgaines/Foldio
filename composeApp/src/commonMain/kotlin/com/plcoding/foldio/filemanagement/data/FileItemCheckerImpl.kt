package com.plcoding.foldio.filemanagement.data

import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.Result
import com.plcoding.foldio.filemanagement.domain.FileItemChecker

/**
 * Thin adapter binding the filemanagement data-layer [FilesApiService] to
 * the published domain [FileItemChecker] contract. Cross-feature consumers
 * (sync.data.SyncEventDispatcher's D2 Path III reconcile) inject the
 * interface and never touch the concrete API service — mirrors the
 * `PendingUploadQueryImpl` pattern introduced for EXT-007 / EXT-008.
 *
 * `GET /files/{id}` returns:
 *  - 200 with a `ContentItemDto` body → `Success(true)` — item still there;
 *  - 404 `NOT_FOUND` → `Success(false)` — the D2 condition that drives a
 *    `DeletedElsewhere` synthesis on the sync side;
 *  - any other remote error → `Failure(<original DataError.Remote>)`, so
 *    the caller can log + skip without losing the error subtype.
 *
 * The DTO body on the 200 path is intentionally dropped — `SyncEventDispatcher`
 * only branches on "still there vs gone", and exposing the DTO would re-leak
 * a data-layer type into sync's domain dependency.
 */
internal class FileItemCheckerImpl(
    private val filesApiService: FilesApiService,
) : FileItemChecker {

    override suspend fun exists(fileId: String): Result<Boolean, DataError.Remote> =
        when (val r = filesApiService.getItem(fileId)) {
            is Result.Success -> Result.Success(true)
            is Result.Failure -> when (r.error) {
                DataError.Remote.NOT_FOUND -> Result.Success(false)
                else -> Result.Failure(r.error)
            }
        }
}
