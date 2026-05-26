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
     * Backed by Room + `FilesRemoteMediator`: emits cached rows immediately,
     * refreshes from the API, and exposes LoadState for the UI to render.
     *
     * [sortBy] / [sortOrder] / [kindFilter] are forwarded to
     * `GET /files` via the mediator (UPG-002-013). [kindFilter] = null
     * means "All" — the `kind` query param is omitted and folders are
     * included in the result. Folders always sort before files per the
     * server contract, regardless of [sortBy] / [sortOrder].
     *
     * Default parameter values keep existing callers like
     * `pagedItems(parentId)` source-compatible; only the new sort/filter
     * UI passes the optional arguments.
     *
     * UPG-016 Pattern A — when [filesOnly] is true, the paged stream
     * excludes folders. Used by the tablet two-pane content stream so the
     * rail (folders-only) and the content (files-only) don't render the
     * same entries twice. Phone single-pane keeps `filesOnly = false` so
     * the mixed list with folders-pinned-first is preserved (no
     * regression). Default `false` keeps every existing caller
     * source-compatible.
     */
    fun pagedItems(
        parentId: String?,
        sortBy: SortBy = SortBy.NAME,
        sortOrder: SortOrder = SortOrder.ASC,
        kindFilter: FileKind? = null,
        filesOnly: Boolean = false,
    ): Flow<PagingData<Item>>

    /**
     * Remote-only paged stream of search results. The returned Flow is scoped
     * to a single ([query], [parentId]) pair — callers re-key the Flow on
     * either input changing.
     *
     * When [parentId] is non-null the search is scoped recursively to the
     * subtree rooted at that folder (per `docs/backend-api/07-search.md`);
     * when null the search runs across the whole user tree.
     */
    fun searchPaged(
        query: String,
        parentId: String? = null,
    ): Flow<PagingData<Item>>

    /**
     * Remote-only paged stream of the user's recents (`GET /files/recents`).
     * Backs the W7 standalone Recents tab. Items are upserted into the local
     * Room cache as a side effect on each successful page fetch so the
     * existing offline-cached surfaces (browser / move-picker) stay warm —
     * but the Recents UI itself reads from the network through the paging
     * source (no `RemoteMediator`, no Room-backed `PagingSource`).
     *
     * The non-paged [getRecents] remains for the Home strip, which consumes
     * a flat 5-item list and does not paginate.
     */
    fun pagedRecents(): Flow<PagingData<Item>>

    // Non-paged reads (used by MovePicker folder tree + Recents fixed list)

    suspend fun getItems(
        parentId: String?,
        cursor: String?,
        limit: Int = 50,
    ): Result<PaginatedItems, DataError>

    /**
     * UPG-011 BUG FIX (rail/content same-source): observe FOLDER children of
     * [parentId] from the local Room cache. Updates whenever the Room
     * `items` table changes (e.g. when content-pane paging fetches a new
     * page, RemoteMediator writes folders, or the user creates/renames/
     * deletes a folder). The tablet rail subscribes to this so it reacts
     * at the same Room-tick as the content pane.
     *
     * Does NOT trigger a network fetch on its own — the rail relies on the
     * content pane's paging to keep the underlying Room data fresh.
     */
    fun observeFolderChildren(parentId: String?): Flow<List<Item>>

    suspend fun getItem(id: String): Result<Item, DataError>

    /**
     * W5a — cache-only single-item read. Returns the locally cached [Item]
     * for [id] or `null` if it isn't in Room. Never touches the network,
     * unlike [getItem] (which is network-first with a cache fallback).
     *
     * Intended for cheap label resolution where a stale-but-present name is
     * preferable to a network round-trip — e.g. the Sync transfer row
     * resolving a `parentId` to its folder display name. The parent folder
     * is virtually always already cached (you can't upload into a folder you
     * haven't navigated to), so this stays offline-safe and jank-free.
     */
    suspend fun getCachedItem(id: String): Item?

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

    // --- Batch operations (UPG-002 R3) ---
    //
    // Routing rule (UPG-002-027): selections of ≤ [BATCH_SYNC_THRESHOLD] items
    // use the sync endpoints; larger selections fall through to async with an
    // operationId the UI can track via SSE / polling.

    /**
     * Sync batch delete (≤ [BATCH_SYNC_THRESHOLD] items). Blocks until the
     * server returns 204 No Content; cache cleanup happens on success.
     */
    suspend fun batchDelete(itemIds: List<String>): EmptyResult<DataError>

    /**
     * Sync batch move (≤ [BATCH_SYNC_THRESHOLD] items).
     */
    suspend fun batchMove(itemIds: List<String>, targetParentId: String?): EmptyResult<DataError>

    /**
     * Async batch delete (use for selections > [BATCH_SYNC_THRESHOLD]).
     * Returns an operationId the caller subscribes to via SSE / polls via
     * [pollBatchOperation]. Local cache is NOT invalidated here — the SSE
     * `ITEM_DELETED` per-item events drive that as they arrive.
     */
    suspend fun batchDeleteAsync(itemIds: List<String>): Result<BatchOperationHandle, DataError>

    /**
     * Async batch move (use for selections > [BATCH_SYNC_THRESHOLD]).
     */
    suspend fun batchMoveAsync(
        itemIds: List<String>,
        targetParentId: String?,
    ): Result<BatchOperationHandle, DataError>

    /**
     * Poll an async batch-delete operation. SSE-fallback per UPG-002-030.
     */
    suspend fun pollBatchDeleteStatus(operationId: String): Result<BatchOperationStatus, DataError>

    /**
     * Poll an async batch-move operation.
     */
    suspend fun pollBatchMoveStatus(operationId: String): Result<BatchOperationStatus, DataError>

    companion object {
        /**
         * The server caps both sync and async batch endpoints at 100 items
         * per request (`docs/backend-api/03-items.md`). The client uses the
         * same value as the sync-vs-async routing threshold per UPG-002-027:
         * at-or-below the threshold = sync, anything larger must use async.
         * Callers should reject selections > 100 client-side before calling
         * the data layer (UPG-002-031).
         */
        const val BATCH_SYNC_THRESHOLD: Int = 100
    }

    /**
     * Cheap count of locally-cached child items under [parentId]. Used by the
     * delete flow (AC-002-041) to pick the empty-folder vs with-contents
     * confirmation body. Returns what Room knows right now — no network call.
     * A value of 0 means "no cached children"; the caller may still want to
     * treat unknown state conservatively (default to the with-contents body).
     */
    suspend fun countChildren(parentId: String): Int

    // --- Cache invalidation (Wave 3 — driven by SyncEventDispatcher) ---

    /**
     * Drops the single cached row for [itemId] plus its remote-keys entry.
     *
     * Called from SSE `ITEM_CREATED` / `ITEM_UPDATED` / `ITEM_DELETED` handlers in
     * `SyncEventDispatcher`. Because Room auto-invalidates any `PagingSource` whose
     * underlying query result changed, deleting the row is enough to make the paged
     * browser re-query; the `FilesRemoteMediator` will then re-fetch the affected
     * parent's page on the next load.
     *
     * Silently no-ops if [itemId] is not in the cache.
     */
    suspend fun invalidateItem(itemId: String)

    /**
     * Drops every cached item plus every remote-keys row. Called from SSE
     * `FULL_SYNC_REQUIRED` handling (AC-006-080/-084). The next paged read will
     * trigger a full mediator REFRESH and repopulate from the server.
     */
    suspend fun invalidateAll()
}
