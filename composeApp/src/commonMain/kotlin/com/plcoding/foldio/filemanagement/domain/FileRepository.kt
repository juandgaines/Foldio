package com.plcoding.foldio.filemanagement.domain

import androidx.paging.PagingData
import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.EmptyResult
import com.plcoding.foldio.core.domain.util.Result
import kotlinx.coroutines.flow.Flow

interface FileRepository {

    // Paged reads (Paging 3)

    /**
     * Offline-first paged stream of items at [parentId] (null = root).
     * Backed by Room + `ItemsRemoteMediator`: emits cached rows immediately,
     * refreshes from the API, and exposes LoadState for the UI to render.
     */
    fun pagedItems(parentId: String?): Flow<PagingData<Item>>

    /**
     * Remote-only paged stream of search results. The returned Flow is scoped
     * to a single [query] — on query change, the caller creates a new Flow.
     */
    fun searchPaged(query: String): Flow<PagingData<Item>>

    // Non-paged reads (used by MovePicker folder tree + Recents fixed list)

    suspend fun getItems(
        parentId: String?,
        cursor: String?,
        limit: Int = 50,
    ): Result<PaginatedItems, DataError>

    suspend fun getItem(id: String): Result<Item, DataError>

    suspend fun getRecents(limit: Int = 20): Result<List<Item>, DataError>

    suspend fun getStorageUsage(): Result<StorageUsage, DataError>

    // Write

    suspend fun createFolder(
        name: String,
        parentId: String?,
    ): Result<Item, DataError>

    suspend fun renameItem(
        id: String,
        name: String,
        baseVersionId: String?,
    ): Result<Item, DataError>

    suspend fun moveItem(
        id: String,
        targetParentId: String,
        baseVersionId: String?,
    ): Result<Item, DataError>

    suspend fun deleteItem(id: String): EmptyResult<DataError>

    /**
     * Cheap count of locally-cached child items under [parentId]. Used by the
     * delete flow (AC-002-041) to pick the empty-folder vs with-contents
     * confirmation body. Returns what Room knows right now — no network call.
     * A value of 0 means "no cached children"; the caller may still want to
     * treat unknown state conservatively (default to the with-contents body).
     */
    suspend fun countChildren(parentId: String): Int
}
