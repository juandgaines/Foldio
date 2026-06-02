package com.plcoding.foldio.versioning.presentation

import androidx.paging.PagingData
import com.plcoding.foldio.core.domain.storage.StorageUsage
import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.EmptyResult
import com.plcoding.foldio.core.domain.util.Result
import com.plcoding.foldio.filemanagement.domain.BatchOperationHandle
import com.plcoding.foldio.filemanagement.domain.BatchOperationStatus
import com.plcoding.foldio.filemanagement.domain.CopyOutcome
import com.plcoding.foldio.filemanagement.domain.FileKind
import com.plcoding.foldio.filemanagement.domain.FileRepository
import com.plcoding.foldio.filemanagement.domain.FolderCopyStatus
import com.plcoding.foldio.filemanagement.domain.Item
import com.plcoding.foldio.filemanagement.domain.PaginatedItems
import com.plcoding.foldio.filemanagement.domain.SortBy
import com.plcoding.foldio.filemanagement.domain.SortOrder
import kotlinx.coroutines.flow.flowOf

/**
 * Minimal [FileRepository] fake for FileVersionsViewModel tests. The VM only
 * reads `getCachedItem(fileId)` to resolve the mimeType + displayName for
 * `ExternalEditor.view/download`; every other method returns a benign empty
 * result. [cachedItem] lets a test stub the lookup; `null` (the default)
 * simulates a cache miss so the VM falls back to its constructor `fileName`.
 */
internal class FakeFileVersionsFileRepository(
    private val cachedItem: Item? = null,
) : FileRepository {

    override fun pagedItems(
        parentId: String?,
        sortBy: SortBy,
        sortOrder: SortOrder,
        kindFilter: FileKind?,
        filesOnly: Boolean,
    ) = flowOf(PagingData.empty<Item>())

    override fun searchPaged(query: String, parentId: String?) =
        flowOf(PagingData.empty<Item>())

    override fun pagedRecents() = flowOf(PagingData.empty<Item>())

    override fun observeFolderChildren(parentId: String?) = flowOf(emptyList<Item>())

    override suspend fun getItems(
        parentId: String?,
        cursor: String?,
        limit: Int,
    ): Result<PaginatedItems, DataError> =
        Result.Success(PaginatedItems(emptyList(), null, hasMore = false))

    override suspend fun getItem(id: String): Result<Item, DataError> =
        Result.Failure(DataError.Remote.NOT_FOUND)

    override suspend fun getCachedItem(id: String): Item? = cachedItem

    override suspend fun getRecents(limit: Int): Result<List<Item>, DataError> =
        Result.Success(emptyList())

    override suspend fun getStorageUsage(): Result<StorageUsage, DataError> =
        Result.Success(StorageUsage(totalBytes = 0, usedBytes = 0, versionHistoryBytes = 0))

    override suspend fun createFolder(name: String, parentId: String?): Result<Item, DataError> =
        Result.Failure(DataError.Remote.UNKNOWN)

    override suspend fun renameItem(
        id: String,
        name: String,
        baseVersionId: String?,
    ): Result<Item, DataError> = Result.Failure(DataError.Remote.UNKNOWN)

    override suspend fun moveItem(
        id: String,
        targetParentId: String,
        baseVersionId: String?,
    ): Result<Item, DataError> = Result.Failure(DataError.Remote.UNKNOWN)

    override suspend fun deleteItem(id: String): EmptyResult<DataError> = Result.Success(Unit)

    override suspend fun batchDeleteAsync(itemIds: List<String>): Result<BatchOperationHandle, DataError> =
        Result.Success(BatchOperationHandle("op", 0))

    override suspend fun batchMoveAsync(
        itemIds: List<String>,
        targetParentId: String?,
    ): Result<BatchOperationHandle, DataError> = Result.Success(BatchOperationHandle("op", 0))

    override suspend fun pollBatchDeleteStatus(operationId: String): Result<BatchOperationStatus, DataError> =
        Result.Failure(DataError.Remote.UNKNOWN)

    override suspend fun pollBatchMoveStatus(operationId: String): Result<BatchOperationStatus, DataError> =
        Result.Failure(DataError.Remote.UNKNOWN)

    override suspend fun copyFile(
        sourceFileId: String,
        sourceVersionId: String?,
        parentId: String?,
        name: String?,
    ): Result<CopyOutcome, DataError> = Result.Failure(DataError.Remote.UNKNOWN)

    override suspend fun pollCopyAsyncStatus(operationId: String): Result<FolderCopyStatus, DataError> =
        Result.Failure(DataError.Remote.UNKNOWN)

    override suspend fun countChildren(parentId: String): Int = 0

    override suspend fun invalidateItem(itemId: String) = Unit

    override suspend fun refreshItem(itemId: String): Result<Item, DataError> =
        Result.Failure(DataError.Remote.NOT_FOUND)

    override suspend fun invalidateAll() = Unit
}
