package com.plcoding.foldio.filemanagement.data

import androidx.paging.ExperimentalPagingApi
import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import androidx.paging.map
import com.plcoding.foldio.core.database.FoldioDatabase
import com.plcoding.foldio.core.database.pagination.RemoteKeysDao
import com.plcoding.foldio.core.domain.coroutines.DispatcherProvider
import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.EmptyResult
import com.plcoding.foldio.core.domain.util.Result
import com.plcoding.foldio.filemanagement.data.database.ItemDao
import com.plcoding.foldio.filemanagement.data.dto.CreateItemRequest
import com.plcoding.foldio.filemanagement.data.dto.UpdateItemRequest
import com.plcoding.foldio.filemanagement.domain.FileRepository
import com.plcoding.foldio.filemanagement.domain.Item
import com.plcoding.foldio.filemanagement.domain.PaginatedItems
import com.plcoding.foldio.filemanagement.domain.StorageUsage
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

internal class FileRepositoryImpl(
    private val itemsApiService: ItemsApiService,
    private val storageApiService: StorageApiService,
    private val itemDao: ItemDao,
    private val remoteKeysDao: RemoteKeysDao,
    private val database: FoldioDatabase,
    private val dispatchers: DispatcherProvider,
) : FileRepository {

    // --- Paged reads (Paging 3) ---

    @OptIn(ExperimentalPagingApi::class)
    override fun pagedItems(parentId: String?): Flow<PagingData<Item>> {
        return Pager(
            config = PagingConfig(
                pageSize = PAGE_SIZE,
                prefetchDistance = 5,
                initialLoadSize = PAGE_SIZE * 2,
                enablePlaceholders = false,
            ),
            remoteMediator = ItemsRemoteMediator(
                parentId = parentId,
                itemsApiService = itemsApiService,
                database = database,
                itemDao = itemDao,
                remoteKeysDao = remoteKeysDao,
            ),
            pagingSourceFactory = { itemDao.pagingSource(parentId) },
        ).flow.map { pagingData ->
            pagingData.map { entity -> entity.toDomain() }
        }
    }

    override fun searchPaged(query: String): Flow<PagingData<Item>> {
        return Pager(
            config = PagingConfig(
                pageSize = SEARCH_PAGE_SIZE,
                prefetchDistance = 5,
                initialLoadSize = SEARCH_PAGE_SIZE,
                enablePlaceholders = false,
            ),
            pagingSourceFactory = { SearchPagingSource(query, itemsApiService) },
        ).flow
    }

    // --- Non-paged reads ---

    override suspend fun getItems(
        parentId: String?,
        cursor: String?,
        limit: Int,
    ): Result<PaginatedItems, DataError> = withContext(dispatchers.io) {
        when (val apiResult = itemsApiService.getItems(parentId, cursor, limit)) {
            is Result.Success -> {
                val paginated = apiResult.data.toDomain()
                itemDao.upsertAll(paginated.items.map { it.toEntity() })
                Result.Success(paginated)
            }
            is Result.Failure -> apiResult
        }
    }

    override suspend fun getItem(
        id: String,
    ): Result<Item, DataError> = withContext(dispatchers.io) {
        when (val apiResult = itemsApiService.getItem(id)) {
            is Result.Success -> {
                val item = apiResult.data.toDomain()
                itemDao.upsert(item.toEntity())
                Result.Success(item)
            }
            is Result.Failure -> {
                val cached = itemDao.getById(id)
                if (cached != null) {
                    Result.Success(cached.toDomain())
                } else {
                    apiResult
                }
            }
        }
    }

    override suspend fun getRecents(
        limit: Int,
    ): Result<List<Item>, DataError> = withContext(dispatchers.io) {
        when (val apiResult = itemsApiService.getRecents(limit)) {
            is Result.Success -> {
                val items = apiResult.data.map { it.toDomain() }
                itemDao.upsertAll(items.map { it.toEntity() })
                Result.Success(items)
            }
            is Result.Failure -> apiResult
        }
    }

    override suspend fun getStorageUsage(): Result<StorageUsage, DataError> =
        withContext(dispatchers.io) {
            when (val apiResult = storageApiService.getStorageUsage()) {
                is Result.Success -> Result.Success(apiResult.data.toDomain())
                is Result.Failure -> apiResult
            }
        }

    // --- Write operations ---

    override suspend fun createFolder(
        name: String,
        parentId: String?,
    ): Result<Item, DataError> = withContext(dispatchers.io) {
        val request = CreateItemRequest(
            name = name,
            type = "FOLDER",
            parentId = parentId,
        )
        when (val apiResult = itemsApiService.createItem(request)) {
            is Result.Success -> {
                val item = apiResult.data.toDomain()
                itemDao.upsert(item.toEntity())
                Result.Success(item)
            }
            is Result.Failure -> apiResult
        }
    }

    override suspend fun renameItem(
        id: String,
        name: String,
        baseVersionId: String?,
    ): Result<Item, DataError> = withContext(dispatchers.io) {
        val request = UpdateItemRequest(
            name = name,
            baseVersionId = baseVersionId,
        )
        when (val apiResult = itemsApiService.updateItem(id, request)) {
            is Result.Success -> {
                val item = apiResult.data.toDomain()
                itemDao.upsert(item.toEntity())
                Result.Success(item)
            }
            is Result.Failure -> apiResult
        }
    }

    override suspend fun moveItem(
        id: String,
        targetParentId: String,
        baseVersionId: String?,
    ): Result<Item, DataError> = withContext(dispatchers.io) {
        val request = UpdateItemRequest(
            parentId = targetParentId,
            baseVersionId = baseVersionId,
        )
        when (val apiResult = itemsApiService.updateItem(id, request)) {
            is Result.Success -> {
                val item = apiResult.data.toDomain()
                itemDao.upsert(item.toEntity())
                Result.Success(item)
            }
            is Result.Failure -> apiResult
        }
    }

    override suspend fun deleteItem(
        id: String,
    ): EmptyResult<DataError> = withContext(dispatchers.io) {
        when (val apiResult = itemsApiService.deleteItem(id)) {
            is Result.Success -> {
                itemDao.deleteById(id)
                Result.Success(Unit)
            }
            is Result.Failure -> apiResult
        }
    }

    private companion object {
        const val PAGE_SIZE = 20
        const val SEARCH_PAGE_SIZE = 30
    }
}
