package com.plcoding.foldio.sync.data

import com.plcoding.foldio.core.data.network.get
import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.Result
import io.ktor.client.HttpClient

/**
 * Ktor-backed client for `GET /sync/status`. The SSE stream itself is opened by
 * [KtorSyncRepository] directly via `httpClient.sse { ... }` — this service handles
 * only the REST-shaped status endpoint used by the `FULL_SYNC_REQUIRED` flow
 * (AC-006-120..123).
 *
 * Step 3.3 will consume [getStatus] when it receives a [com.plcoding.foldio.sync.domain.SyncEvent.FullSyncRequired]
 * event to obtain `latestEventId` before paginating `GET /items` to rebuild the cache.
 */
internal class SyncApiService(
    private val httpClient: HttpClient,
) {

    /**
     * @param afterEventId optional: when provided, response's `pendingEventCount` is
     *                     scoped to events after this id; omit for full-window stats
     *                     (AC-006-122).
     */
    suspend fun getStatus(afterEventId: Long? = null): Result<SyncStatusDto, DataError.Remote> {
        return httpClient.get<SyncStatusDto>(
            route = "/sync/status",
            queryParams = buildMap {
                afterEventId?.let { put("afterEventId", it) }
            },
        )
    }
}
