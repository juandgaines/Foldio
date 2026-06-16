package com.plcoding.foldio.filemanagement.data

import androidx.paging.ExperimentalPagingApi
import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import androidx.paging.map
import com.plcoding.foldio.core.data.storage.StorageApiService
import com.plcoding.foldio.core.database.FoldioDatabase
import com.plcoding.foldio.core.database.pagination.RemoteKeysDao
import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.EmptyResult
import com.plcoding.foldio.core.domain.util.Result
import com.plcoding.foldio.core.domain.util.map
import com.plcoding.foldio.core.domain.util.onSuccess
import com.plcoding.foldio.core.database.ItemDao
import com.plcoding.foldio.filemanagement.data.dto.CopyFileRequest
import com.plcoding.foldio.filemanagement.data.dto.CreateItemRequest
import com.plcoding.foldio.filemanagement.data.dto.UpdateItemRequest
import com.plcoding.foldio.filemanagement.domain.BatchOperationHandle
import com.plcoding.foldio.filemanagement.domain.BatchOperationStatus
import com.plcoding.foldio.filemanagement.domain.CopyOutcome
import com.plcoding.foldio.filemanagement.domain.FileKind
import com.plcoding.foldio.filemanagement.domain.FileRepository
import com.plcoding.foldio.filemanagement.domain.FileType
import com.plcoding.foldio.filemanagement.domain.FolderCopyStatus
import com.plcoding.foldio.filemanagement.domain.Item
import com.plcoding.foldio.filemanagement.domain.PaginatedItems
import com.plcoding.foldio.filemanagement.domain.SortBy
import com.plcoding.foldio.filemanagement.domain.SortOrder
import com.plcoding.foldio.core.domain.storage.StorageUsage
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

internal class FileRepositoryImpl(
    private val filesApiService: FilesApiService,
    private val storageApiService: StorageApiService,
    private val itemDao: ItemDao,
    private val remoteKeysDao: RemoteKeysDao,
    private val database: FoldioDatabase,
) : FileRepository {

    // --- Paged reads (Paging 3) ---

    @OptIn(ExperimentalPagingApi::class)
    override fun pagedItems(
        parentId: String?,
        sortBy: SortBy,
        sortOrder: SortOrder,
        kindFilter: FileKind?,
        filesOnly: Boolean,
    ): Flow<PagingData<Item>> {
        return Pager(
            config = PagingConfig(
                pageSize = PAGE_SIZE,
                prefetchDistance = 5,
                initialLoadSize = PAGE_SIZE * 2,
                enablePlaceholders = false,
            ),
            // The mediator deliberately does NOT pass `kind` to the server: the
            // main fetch must pull every FileKind so the Room cache stays
            // canonical (all kinds for a parent). The file-type filter is
            // applied locally at the DAO read layer (below), which makes it
            // react instantly + offline. Server-side kind filtering lives in
            // the dedicated `refreshKind` freshness top-up instead.
            remoteMediator = FilesRemoteMediator(
                parentId = parentId,
                filesApiService = filesApiService,
                database = database,
                itemDao = itemDao,
                remoteKeysDao = remoteKeysDao,
                sort = sortBy.wire,
                order = sortOrder.wire,
            ),
            pagingSourceFactory = {
                // Room's @Query SQL is compile-time, so we pick the right DAO
                // method per (SortBy, SortOrder) and pass the kind predicate as
                // a bind param. The cache is canonical (all kinds), so the
                // predicate alone decides what the current filter shows.
                when (sortBy) {
                    SortBy.NAME -> if (sortOrder == SortOrder.ASC) {
                        itemDao.pagingSourceByNameAsc(parentId, filesOnly, kindFilter?.wire)
                    } else {
                        itemDao.pagingSourceByNameDesc(parentId, filesOnly, kindFilter?.wire)
                    }
                    SortBy.DATE -> if (sortOrder == SortOrder.ASC) {
                        itemDao.pagingSourceByDateAsc(parentId, filesOnly, kindFilter?.wire)
                    } else {
                        itemDao.pagingSourceByDateDesc(parentId, filesOnly, kindFilter?.wire)
                    }
                    SortBy.SIZE -> if (sortOrder == SortOrder.ASC) {
                        itemDao.pagingSourceBySizeAsc(parentId, filesOnly, kindFilter?.wire)
                    } else {
                        itemDao.pagingSourceBySizeDesc(parentId, filesOnly, kindFilter?.wire)
                    }
                    SortBy.TYPE -> if (sortOrder == SortOrder.ASC) {
                        itemDao.pagingSourceByTypeAsc(parentId, filesOnly, kindFilter?.wire)
                    } else {
                        itemDao.pagingSourceByTypeDesc(parentId, filesOnly, kindFilter?.wire)
                    }
                }
            },
        ).flow.map { pagingData ->
            pagingData.map { entity -> entity.toDomain() }
        }
    }

    override fun searchPaged(
        query: String,
        parentId: String?,
    ): Flow<PagingData<Item>> {
        return Pager(
            config = PagingConfig(
                pageSize = SEARCH_PAGE_SIZE,
                prefetchDistance = 5,
                initialLoadSize = SEARCH_PAGE_SIZE,
                enablePlaceholders = false,
            ),
            pagingSourceFactory = {
                SearchPagingSource(
                    query = query,
                    filesApiService = filesApiService,
                    parentId = parentId,
                )
            },
        ).flow
    }

    override fun pagedRecents(): Flow<PagingData<Item>> {
        return Pager(
            config = PagingConfig(
                pageSize = RECENTS_PAGE_SIZE,
                prefetchDistance = 5,
                initialLoadSize = RECENTS_PAGE_SIZE,
                enablePlaceholders = false,
            ),
            pagingSourceFactory = {
                RecentsPagingSource(
                    filesApiService = filesApiService,
                    itemDao = itemDao,
                )
            },
        ).flow
    }

    // --- Non-paged reads ---
    //
    // No withContext wrappers: Ktor suspend calls manage their own threading,
    // and Room KMP DAOs are main-safe for suspend queries. Wrapping in
    // `dispatchers.io` here is a context switch for nothing (flagged in
    // PR #12 review).

    override suspend fun getItems(
        parentId: String?,
        cursor: String?,
        limit: Int,
    ): Result<PaginatedItems, DataError> {
        return filesApiService.getItems(parentId, cursor, limit)
            .map { it.toDomain() }
            .onSuccess { paginated ->
                itemDao.upsertAll(paginated.items.map { it.toEntity() })
            }
    }

    override fun observeFolderChildren(parentId: String?): Flow<List<Item>> =
        itemDao.observeFoldersByParentId(parentId)
            .map { entities -> entities.map { it.toDomain() } }

    override suspend fun getCachedChildren(parentId: String?): List<Item> =
        itemDao.getByParentId(parentId).map { it.toDomain() }

    override suspend fun getItem(
        id: String,
    ): Result<Item, DataError> {
        return when (val apiResult = filesApiService.getItem(id)) {
            is Result.Success -> {
                val item = apiResult.data.toDomain()
                itemDao.upsert(item.toEntity())
                Result.Success(item)
            }
            is Result.Failure -> {
                // Cache fallback — offline read should return the last-known
                // state instead of an error if we have it.
                val cached = itemDao.getById(id)
                if (cached != null) {
                    Result.Success(cached.toDomain())
                } else {
                    apiResult
                }
            }
        }
    }

    override suspend fun getCachedItem(id: String): Item? =
        itemDao.getById(id)?.toDomain()

    override fun observeOfflineAvailableItems(limit: Int): Flow<List<Item>> =
        database.offlineFilesDao().observeOfflineAvailableItems(limit)
            .map { rows -> rows.mapNotNull { it.item?.toDomain() } }

    override suspend fun getRecents(
        limit: Int,
    ): Result<List<Item>, DataError> {
        return filesApiService.getRecents(limit)
            .map { list -> list.map { it.toDomain() } }
            .onSuccess { items ->
                // Warm the Room cache with the FULL projection (folders
                // included) so the browser / move-picker stay offline-readable.
                itemDao.upsertAll(items.map { it.toEntity() })
            }
            // Home "Recent" surfaces FILES only — folders are excluded (the
            // recents endpoint has no server-side type filter, so we drop them
            // here, after warming the cache above).
            .map { items -> items.filter { it.type != FileType.FOLDER } }
    }

    override suspend fun getStorageUsage(): Result<StorageUsage, DataError> {
        // The core StorageApiService maps DTO → StorageUsage internally now;
        // no `.toDomain()` needed at this site (Phase 6c — moved out of the
        // feature data layer to break the cross-feature coupling on PR #125).
        return storageApiService.getStorageUsage()
    }

    // --- Write operations ---

    override suspend fun createFolder(
        name: String,
        parentId: String?,
    ): Result<Item, DataError> {
        val request = CreateItemRequest(
            name = name,
            type = "FOLDER",
            parentId = parentId,
        )
        return filesApiService.createItem(request)
            .map { it.toDomain() }
            .onSuccess { item -> itemDao.upsert(item.toEntity()) }
    }

    override suspend fun renameItem(
        id: String,
        name: String,
        baseVersionId: String?,
    ): Result<Item, DataError> {
        val request = UpdateItemRequest(
            name = name,
            baseVersionId = baseVersionId,
        )
        return filesApiService.updateItem(id, request)
            .map { it.toDomain() }
            .onSuccess { item -> itemDao.upsert(item.toEntity()) }
    }

    override suspend fun moveItem(
        id: String,
        targetParentId: String,
        baseVersionId: String?,
    ): Result<Item, DataError> {
        val request = UpdateItemRequest(
            parentId = targetParentId,
            baseVersionId = baseVersionId,
        )
        return filesApiService.updateItem(id, request)
            .map { it.toDomain() }
            .onSuccess { item ->
                itemDao.upsert(item.toEntity())
                // #112: mirror batchMoveAsync — repoint to the KNOWN target so the row
                // drops from the source PagingSource at once (PATCH may not echo parentId).
                itemDao.updateParentId(id, targetParentId)
                // Drop the item's remote-keys row: after a move, the RemoteKeysDao
                // JOIN-on-parentId would let the old parent's cursor history bleed
                // into the new parent's paging (PR #12 review).
                remoteKeysDao.deleteById(id)
            }
    }

    override suspend fun moveItemRenamed(
        id: String,
        targetParentId: String,
        newName: String,
        baseVersionId: String?,
    ): Result<Item, DataError> {
        // Keep-both on a move name collision: PATCH sets `name` + `parentId`
        // together so the item lands renamed in the target folder.
        val request = UpdateItemRequest(
            name = newName,
            parentId = targetParentId,
            baseVersionId = baseVersionId,
        )
        return filesApiService.updateItem(id, request)
            .map { it.toDomain() }
            .onSuccess { item ->
                itemDao.upsert(item.toEntity())
                // Mirror moveItem: repoint to the known target so the row drops
                // from the source PagingSource immediately (PATCH may not echo parentId).
                itemDao.updateParentId(id, targetParentId)
                remoteKeysDao.deleteById(id)
            }
    }

    override suspend fun countChildren(parentId: String): Int =
        itemDao.countByParent(parentId)

    override suspend fun deleteItem(
        id: String,
    ): EmptyResult<DataError> {
        return when (val apiResult = filesApiService.deleteItem(id)) {
            is Result.Success -> {
                itemDao.deleteById(id)
                // Clear the corresponding remote_keys row so orphans don't
                // accumulate / interfere with paging if the id is reused.
                remoteKeysDao.deleteById(id)
                Result.Success(Unit)
            }
            is Result.Failure -> apiResult
        }
    }

    // --- Batch operations (UPG-002 R3) ---
    //
    // The server exposes only the async batch endpoints; both return an
    // operationId the UI follows via SSE / poll. The repository does NOT
    // enforce the 100-item cap (the ViewModel keeps selections within it).

    override suspend fun batchDeleteAsync(
        itemIds: List<String>,
    ): Result<BatchOperationHandle, DataError> {
        return filesApiService.batchDeleteAsync(itemIds)
            // Optimistic UI for the initiating device: as soon as the
            // server has *accepted* the async batch (HTTP 202), drop
            // the rows from Room so the source folder's PagingSource
            // refreshes immediately. Waiting for the server's SSE
            // `ITEM_DELETED` round-trip means the user stares at rows
            // they just tapped "delete" on — confusing UX even on
            // sub-second networks. The eventual SSE event is
            // idempotent: re-deleting an already-gone row is a no-op.
            // Same parallel-DAO pattern as `batchDelete` above.
            .onSuccess {
                coroutineScope {
                    itemIds.map { id ->
                        async {
                            itemDao.deleteById(id)
                            remoteKeysDao.deleteById(id)
                        }
                    }.awaitAll()
                }
            }
            .map { it.toDomain() }
    }

    override suspend fun batchMoveAsync(
        itemIds: List<String>,
        targetParentId: String?,
    ): Result<BatchOperationHandle, DataError> {
        return filesApiService.batchMoveAsync(itemIds, targetParentId)
            // Optimistic UI mirror of `batchDeleteAsync` above. On
            // accept we eagerly relocate every moved row to the new
            // parent so it disappears from the source folder's
            // PagingSource (and would appear in the destination if
            // the user navigates there before SSE catches up). We
            // also clear remote-keys to prevent the old parent's
            // cursor history bleeding into the new parent's paging
            // (same hazard as `moveItem` / sync `batchMove` above).
            // SSE `ITEM_UPDATED` arriving later is idempotent — the
            // upsert will refresh the row with the same parentId.
            .onSuccess {
                coroutineScope {
                    itemIds.map { id ->
                        async {
                            itemDao.updateParentId(id, targetParentId)
                            remoteKeysDao.deleteById(id)
                        }
                    }.awaitAll()
                }
            }
            .map { it.toDomain() }
    }

    override suspend fun pollBatchDeleteStatus(
        operationId: String,
    ): Result<BatchOperationStatus, DataError> {
        return filesApiService.pollBatchDelete(operationId).map { it.toDomain() }
    }

    override suspend fun pollBatchMoveStatus(
        operationId: String,
    ): Result<BatchOperationStatus, DataError> {
        return filesApiService.pollBatchMove(operationId).map { it.toDomain() }
    }

    // --- Copy (ADR-023) ---

    override suspend fun copyFile(
        sourceFileId: String,
        sourceVersionId: String?,
        parentId: String?,
        name: String?,
    ): Result<CopyOutcome, DataError> {
        val request = CopyFileRequest(
            sourceVersionId = sourceVersionId,
            parentId = parentId,
            name = name,
            deviceName = null,
        )
        return when (val r = filesApiService.copyFile(sourceFileId, request)) {
            is Result.Success -> when (val outcome = r.data) {
                is CopyFileApiOutcome.Sync -> {
                    // PR #195 device-test correction: the wire response is
                    // {fileId, versionId, createdAt} — NOT a full ContentItem.
                    // The full item is materialised into Room asynchronously
                    // by the SSE `ItemCreated` handler (which fetches
                    // `GET /files/{fileId}` and upserts). No eager upsert
                    // here — there's nothing to upsert from this DTO, and
                    // doubling up on the SSE-driven row would be redundant.
                    Result.Success(
                        CopyOutcome.SyncFileCopy(
                            fileId = outcome.dto.fileId,
                            newVersionId = outcome.dto.versionId,
                            createdAt = outcome.dto.createdAt,
                        ),
                    )
                }
                is CopyFileApiOutcome.Async -> {
                    Result.Success(CopyOutcome.AsyncFolderCopy(handle = outcome.dto.toDomain()))
                }
            }
            is Result.Failure -> Result.Failure(r.error)
        }
    }

    override suspend fun pollCopyAsyncStatus(
        operationId: String,
    ): Result<FolderCopyStatus, DataError> {
        return filesApiService.getCopyAsyncStatus(operationId).map { it.toDomain() }
    }

    // --- Cache invalidation (Wave 3) ---

    override suspend fun invalidateItem(itemId: String) {
        itemDao.deleteById(itemId)
        remoteKeysDao.deleteById(itemId)
    }

    /**
     * Refetch-then-upsert path used by SSE ITEM_CREATED / ITEM_UPDATED so
     * Paging observes the change as a single in-place row update instead of
     * the older delete-then-reappear flicker (issue #155).
     *
     * Fall-throughs:
     * - **404** → server says the item is gone. Fall back to [invalidateItem]
     *   so local state matches; return `Result.Failure(NOT_FOUND)`.
     * - **Network / other** → do NOT touch the local row; surface the failure
     *   to the caller. The next REFRESH will reconcile.
     */
    override suspend fun refreshItem(itemId: String): Result<Item, DataError> {
        return when (val apiResult = filesApiService.getItem(itemId)) {
            is Result.Success -> {
                val item = apiResult.data.toDomain()
                itemDao.upsert(item.toEntity())
                Result.Success(item)
            }
            is Result.Failure -> {
                if (apiResult.error == DataError.Remote.NOT_FOUND) {
                    invalidateItem(itemId)
                }
                Result.Failure(apiResult.error)
            }
        }
    }

    override suspend fun refreshKind(parentId: String?, kind: FileKind): EmptyResult<DataError> {
        // Server-side filter as a freshness top-up: fetch the first page of this
        // kind and MERGE (upsert) it into the canonical cache. Crucially we do
        // NOT clearByParent and do NOT touch remoteKeys — those belong to the
        // full-folder paging stream — so other kinds and the paging cursor stay
        // intact. The local DAO predicate then surfaces the freshened rows.
        return when (
            val apiResult = filesApiService.getItems(
                parentId = parentId,
                cursor = null,
                limit = PAGE_SIZE,
                kind = kind.wire,
            )
        ) {
            is Result.Success -> {
                val entities = apiResult.data.items.map { it.toDomain().toEntity() }
                itemDao.upsertAll(entities)
                Result.Success(Unit)
            }
            is Result.Failure -> Result.Failure(apiResult.error)
        }
    }

    override suspend fun invalidateAll() {
        itemDao.clearAll()
        remoteKeysDao.clearAll()
    }

    private companion object {
        const val PAGE_SIZE = 20
        const val SEARCH_PAGE_SIZE = 30
        // W7: recents endpoint defaults to limit=20 server-side
        // (`docs/backend-api/03-items.md`). 30 matches the search page
        // size so the first paint covers a full viewport (~11 visible
        // rows on a Pixel 4 / 6 portrait phone, ~14 on tablet portrait).
        const val RECENTS_PAGE_SIZE = 30
    }
}
