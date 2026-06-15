package com.plcoding.foldio.filemanagement.data

import androidx.paging.ExperimentalPagingApi
import androidx.paging.LoadType
import androidx.paging.PagingState
import androidx.paging.RemoteMediator
import androidx.room.immediateTransaction
import androidx.room.useWriterConnection
import com.plcoding.foldio.core.data.paging.DataErrorException
import com.plcoding.foldio.core.database.FoldioDatabase
import com.plcoding.foldio.core.database.pagination.RemoteKeysDao
import com.plcoding.foldio.core.database.pagination.RemoteKeysEntity
import com.plcoding.foldio.core.domain.util.Result
import com.plcoding.foldio.core.database.ItemDao
import com.plcoding.foldio.core.database.ItemEntity

/**
 * Offline-first paging bridge for the `items` table, scoped to a single parent folder.
 *
 * Room is the single source of truth the UI observes. This mediator populates Room
 * from the Ktor API when Paging asks for more data (REFRESH / APPEND). Because
 * pagination is per-folder, REFRESH clears only the rows at [parentId] — siblings
 * in other folders stay cached.
 *
 * Error handling uses Paging 3's own model (`MediatorResult.Error`). We do NOT
 * convert API results to the project's `Result<D, E>` inside paging flows — the
 * UI consumes `LoadState.Error` and Paging surfaces retry for us.
 *
 * No `kind` filter is sent: this mediator always fetches the FULL folder so the
 * Room cache stays canonical (every `FileKind`). The file-type filter is applied
 * locally by the DAO read query; server-side kind filtering lives in
 * `FileRepository.refreshKind` (a merge-only freshness top-up).
 */
@OptIn(ExperimentalPagingApi::class)
internal class FilesRemoteMediator(
    private val parentId: String?,
    private val filesApiService: FilesApiService,
    private val database: FoldioDatabase,
    private val itemDao: ItemDao,
    private val remoteKeysDao: RemoteKeysDao,
    private val sort: String = "name",
    private val order: String = "asc",
) : RemoteMediator<Int, ItemEntity>() {

    override suspend fun initialize(): InitializeAction {
        // Cache-first: when this parent already has rows in Room (user is
        // back-navigating, switching folders, or cold-starting offline), serve
        // them immediately instead of forcing a network REFRESH that could
        // wipe-and-replace them with a stale API fetch (AC-002-004, -080, -087).
        // User-initiated pull-to-refresh still triggers REFRESH explicitly via
        // `LazyPagingItems.refresh()` — SKIP only affects the auto-refresh on
        // attach.
        return if (itemDao.countByParent(parentId) > 0) {
            InitializeAction.SKIP_INITIAL_REFRESH
        } else {
            InitializeAction.LAUNCH_INITIAL_REFRESH
        }
    }

    override suspend fun load(
        loadType: LoadType,
        state: PagingState<Int, ItemEntity>,
    ): MediatorResult {
        val cursor: String? = when (loadType) {
            LoadType.REFRESH -> null

            LoadType.PREPEND -> {
                // Forward-only cursor feed — there is no prev page to load.
                return MediatorResult.Success(endOfPaginationReached = true)
            }

            LoadType.APPEND -> {
                val lastCursor = remoteKeysDao.getLastNextCursorForParent(parentId)
                    ?: return MediatorResult.Success(endOfPaginationReached = true)
                lastCursor
            }
        }

        val apiResult = filesApiService.getItems(
            parentId = parentId,
            cursor = cursor,
            limit = state.config.pageSize,
            sort = sort,
            order = order,
        )

        return when (apiResult) {
            is Result.Success -> {
                val page = apiResult.data
                val endOfPagination = !page.hasMore || page.nextCursor == null

                database.useWriterConnection { connection ->
                    connection.immediateTransaction {
                        if (loadType == LoadType.REFRESH) {
                            remoteKeysDao.clearByParent(parentId)
                            itemDao.clearByParent(parentId)
                        }

                        val entities = page.items.map { it.toDomain().toEntity() }
                        val keys = page.items.map { dto ->
                            RemoteKeysEntity(
                                itemId = dto.id,
                                prevCursor = null,
                                nextCursor = page.nextCursor,
                            )
                        }

                        itemDao.upsertAll(entities)
                        remoteKeysDao.insert(keys)
                    }
                }

                MediatorResult.Success(endOfPaginationReached = endOfPagination)
            }

            is Result.Failure -> MediatorResult.Error(DataErrorException(apiResult.error))
        }
    }
}
