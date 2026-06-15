package com.plcoding.foldio.filemanagement.data

import androidx.paging.PagingSource
import androidx.paging.PagingState
import com.plcoding.foldio.core.data.paging.DataErrorException
import com.plcoding.foldio.core.domain.util.Result
import com.plcoding.foldio.core.database.ItemDao
import com.plcoding.foldio.filemanagement.domain.FileType
import com.plcoding.foldio.filemanagement.domain.Item

/**
 * Remote-only `PagingSource` for the `GET /files/recents` endpoint backing
 * the W7 standalone Recents tab.
 *
 * Mirrors [SearchPagingSource]: recents is a transient view (server-side
 * `updatedAt DESC` ordering) and we do not maintain a Room-backed cache as
 * the canonical source. The page is upserted into Room on each successful
 * fetch so that the existing offline-cache surface (browser / move-picker)
 * stays warm, but the Recents UI itself reads from the network through this
 * source — there is no `RemoteMediator` because the recents list is not a
 * persisted query result, just a transient projection that can change with
 * any modification to any item.
 *
 * Key type is `String` because the API returns opaque cursors (per
 * `docs/backend-api/03-items.md`); we never decode or compute cursors
 * client-side. `getRefreshKey` returns null so a refresh always restarts
 * from page 1 — the server's `updatedAt DESC` ordering means a midpoint
 * cursor would not be stable across refreshes anyway.
 */
internal class RecentsPagingSource(
    private val filesApiService: FilesApiService,
    private val itemDao: ItemDao,
) : PagingSource<String, Item>() {

    override fun getRefreshKey(state: PagingState<String, Item>): String? = null

    override suspend fun load(
        params: LoadParams<String>,
    ): LoadResult<String, Item> {
        val cursor = params.key
        val apiResult = filesApiService.getRecentsPaged(
            cursor = cursor,
            limit = params.loadSize,
        )

        return when (apiResult) {
            is Result.Success -> {
                val page = apiResult.data
                val allItems = page.items.map { it.toDomain() }
                // AC-W7-023 / AC-W7-035: warm the Room cache with the FULL page
                // (folders included) so the file browser / move-picker stay
                // offline-readable. Recents itself reads from the network (this
                // source), but the metadata is the same projection — upsert
                // keeps the cache current without scheduling a separate refresh.
                if (allItems.isNotEmpty()) {
                    itemDao.upsertAll(allItems.map { it.toEntity() })
                }
                // Recents surfaces FILES only — folders are excluded from the
                // tab (the recents endpoint has no server-side type filter, so
                // we drop them here after warming the cache above). Pagination
                // continues via the server cursor regardless of how many files
                // a page yields.
                val files = allItems.filter { it.type != FileType.FOLDER }
                LoadResult.Page(
                    data = files,
                    prevKey = null, // forward-only cursor pagination
                    nextKey = if (page.hasMore) page.nextCursor else null,
                )
            }

            is Result.Failure -> LoadResult.Error(DataErrorException(apiResult.error))
        }
    }
}
