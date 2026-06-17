package com.plcoding.foldio.core.domain

import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.Result

/** Narrow port so features can request an in-place refresh of a single file
 *  row without depending on the filemanagement feature's FileRepository
 *  (Clean-Arch boundary — GitHub #173). Bound to a FileRepository-backed
 *  adapter in DI. */
fun interface FileRowRefresher {
    /** Re-fetch [itemId] from the server and upsert the local row. Best-effort;
     *  callers treat failure as non-fatal (SSE will reconcile). */
    suspend fun refreshItem(itemId: String): Result<Unit, DataError>
}
