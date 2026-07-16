package com.plcoding.foldio.filemanagement.domain

import androidx.paging.PagingData
import com.plcoding.foldio.core.domain.storage.StorageUsage
import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.EmptyResult
import com.plcoding.foldio.core.domain.util.Result
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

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
     * Server-side file-type filter, used as a *freshness top-up* for the local
     * filter. Fetches the first page of [kind] under [parentId] and **merges**
     * (upserts) it into the canonical Room cache without clearing other kinds
     * or disturbing the full-folder paging cursor. Best-effort: callers fire it
     * when the filter changes and ignore failures (offline shows the cache).
     *
     * The instant/offline reaction comes from the local DAO predicate on the
     * canonical cache (see [pagedItems]); this only freshens the result set when
     * online — e.g. surfacing items of [kind] added on another device.
     *
     * Defaults to a no-op success so non-browser implementations (fakes, stubs)
     * don't have to implement it; [FileRepositoryImpl] provides the real fetch.
     */
    suspend fun refreshKind(parentId: String?, kind: FileKind): EmptyResult<DataError> =
        Result.Success(Unit)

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

    /**
     * Cache-only read of ALL children (files AND folders) under [parentId].
     * Never touches the network. Unlike [observeFolderChildren] (folders only,
     * for the tablet rail), this includes files — used by the upload
     * name-collision "Keep both" flow to pick the next free `name (n)` against
     * the real sibling set. Default empty so test fakes need no override.
     */
    suspend fun getCachedChildren(parentId: String?): List<Item> = emptyList()

    suspend fun getRecents(limit: Int = 20): Result<List<Item>, DataError>

    /**
     * Reactive list of the user's offline-available items — files with a
     * COMPLETED download — joined to their full cached [Item] metadata, newest
     * pinned first, capped at [limit]. Backed by a local JOIN (items ⨝
     * downloads), so it resolves fully offline and carries real metadata (no
     * synthesizing). Drives Home's "Available offline" section.
     *
     * Defaults to an empty stream so non-file-cache implementations (fakes,
     * stubs) don't have to implement it; [FileRepositoryImpl] provides the real
     * query.
     */
    fun observeOfflineAvailableItems(limit: Int = 20): Flow<List<Item>> = flowOf(emptyList())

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

    /**
     * Move + rename in a single PATCH — the "Keep both" resolution of a move
     * name-collision (`409 FILE_DUPLICATE_NAME` from [moveItem]): the item lands
     * in [targetParentId] under the non-colliding [newName]. Default impl
     * delegates to [moveItem] (ignoring [newName]) so test fakes need no
     * override; [com.plcoding.foldio.filemanagement.data.FileRepositoryImpl]
     * sends `name` + `parentId` together.
     */
    suspend fun moveItemRenamed(
        id: String,
        targetParentId: String,
        newName: String,
        baseVersionId: String?,
    ): Result<Item, DataError> = moveItem(id, targetParentId, baseVersionId)

    suspend fun deleteItem(id: String): EmptyResult<DataError>

    // --- Batch operations (UPG-002 R3) ---
    //
    // The server exposes ONLY the async batch endpoints (POST
    // /files/batch-{move,delete}-async); there is no sync variant. Both batch
    // ops return an operationId the UI tracks via SSE (OPERATION_* / ITEM_*) and
    // can poll as an SSE fallback.

    /**
     * Async batch delete. Returns an operationId the caller subscribes to via
     * SSE / polls via [pollBatchDeleteStatus]. Local cache is NOT invalidated
     * here — the SSE `ITEM_DELETED` per-item events drive that as they arrive.
     */
    suspend fun batchDeleteAsync(itemIds: List<String>): Result<BatchOperationHandle, DataError>

    /**
     * Async batch move. Same operationId / SSE contract as [batchDeleteAsync].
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

    // --- Copy (dual-mode sync FILE / async FOLDER, ADR-023 §Consequences) ---

    /**
     * `POST /files/{sourceFileId}/copy` — server-side byte-copy of the
     * encrypted version (and its `wrappedDek`) onto a new file row. The
     * client does **no** re-encryption because the per-version DEK envelope
     * (ADR-023) is AAD-free — the byte-copied ciphertext + wrappedDek
     * decrypt cleanly on the new row.
     *
     * Dual-mode response: a single file source returns inline
     * ([CopyOutcome.SyncFileCopy]); a folder source returns an
     * [CopyOutcome.AsyncFolderCopy] handle the caller follows via SSE
     * `OPERATION_*` events with `operationType = "COPY"` or polls via
     * [pollCopyAsyncStatus].
     *
     * @param sourceVersionId Copy a specific past version; null = current.
     * @param parentId Destination folder; null = same folder as source.
     * @param name New filename; null = server picks a default.
     */
    suspend fun copyFile(
        sourceFileId: String,
        sourceVersionId: String? = null,
        parentId: String? = null,
        name: String? = null,
    ): Result<CopyOutcome, DataError>

    /**
     * Poll an async folder-copy operation. SSE-fallback per the same
     * pattern as [pollBatchDeleteStatus] / [pollBatchMoveStatus].
     */
    suspend fun pollCopyAsyncStatus(operationId: String): Result<FolderCopyStatus, DataError>

    companion object {
        /**
         * The server caps each async batch request at 100 items
         * (`docs/backend-api/03-items.md`). Callers should keep selections at
         * or below this per request.
         */
        const val BATCH_MAX_ITEMS: Int = 100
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
     * Called from SSE `ITEM_DELETED` handlers in `SyncEventDispatcher` (and
     * `FULL_SYNC_REQUIRED` via [invalidateAll]). The DELETE path is the only
     * one that should drop the row outright — for CREATED / UPDATED use
     * [refreshItem] instead, which keeps the row alive across the swap so
     * Paging never observes a delete-then-reappear flicker (issue #155).
     *
     * Silently no-ops if [itemId] is not in the cache.
     */
    suspend fun invalidateItem(itemId: String)

    /**
     * Fetches the canonical state of [itemId] from the server and **upserts**
     * it into the local Room cache. Used for SSE `ITEM_CREATED` /
     * `ITEM_UPDATED` instead of the older delete-then-refetch path: an upsert
     * is a single atomic Room emission that Paging observes as the same row
     * with updated fields (e.g. `currentVersionId`, `parentId`, `name`,
     * `updatedAt`), so the UI does **not** dip to "row absent" between events.
     *
     * Returns the fresh [Item] so callers can react to derived state (e.g.
     * the downloads aligner updating `downloads.displayName` on rename). On
     * 404 the server says the item is genuinely gone — the impl falls back
     * to [invalidateItem] and returns `Result.Failure(DataError.Remote.NOT_FOUND)`
     * so the caller can decide whether to surface it.
     *
     * (Phase 6c device triage, issue #155 — file briefly disappears during
     * edit save-back because [invalidateItem] was being used for UPDATED.)
     */
    suspend fun refreshItem(itemId: String): Result<Item, DataError>

    /**
     * Drops every cached item plus every remote-keys row. Called from SSE
     * `FULL_SYNC_REQUIRED` handling (AC-006-080/-084). The next paged read will
     * trigger a full mediator REFRESH and repopulate from the server.
     */
    suspend fun invalidateAll()
}
