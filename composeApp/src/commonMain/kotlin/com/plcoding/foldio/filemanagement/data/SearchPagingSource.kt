package com.plcoding.foldio.filemanagement.data

import androidx.paging.PagingSource
import androidx.paging.PagingState
import com.plcoding.foldio.core.data.paging.DataErrorException
import com.plcoding.foldio.core.domain.util.Result
import com.plcoding.foldio.filemanagement.domain.Item

/**
 * Remote-only `PagingSource` for the search endpoint.
 *
 * Unlike the file-browser (which uses `FilesRemoteMediator` + Room to cache pages),
 * search results are transient and not persisted — AC-002-056 requires clearing
 * the query to discard them. The `PagingSource` lifetime is scoped to a single
 * query; when the user changes the query, the `Pager` creates a fresh source.
 *
 * Key type is `String` because the API returns opaque cursors; we never decode
 * or compute cursors client-side.
 */
internal class SearchPagingSource(
    private val query: String,
    private val filesApiService: FilesApiService,
    private val parentId: String? = null,
) : PagingSource<String, Item>() {

    override fun getRefreshKey(state: PagingState<String, Item>): String? {
        // Opaque cursors — we cannot synthesize a "midpoint" refresh key, so we
        // restart from the beginning whenever Paging requests a refresh.
        return null
    }

    override suspend fun load(
        params: LoadParams<String>,
    ): LoadResult<String, Item> {
        if (query.isBlank()) {
            return LoadResult.Page(data = emptyList(), prevKey = null, nextKey = null)
        }

        val cursor = params.key
        val apiResult = filesApiService.search(
            query = query,
            cursor = cursor,
            limit = params.loadSize,
            parentId = parentId,
        )

        return when (apiResult) {
            is Result.Success -> {
                val page = apiResult.data
                LoadResult.Page(
                    data = page.items.map { it.toDomain() },
                    prevKey = null, // forward-only cursor pagination
                    nextKey = if (page.hasMore) page.nextCursor else null,
                )
            }

            is Result.Failure -> LoadResult.Error(DataErrorException(apiResult.error))
        }
    }
}
