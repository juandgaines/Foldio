package com.plcoding.foldio.filemanagement.data

import com.plcoding.foldio.core.data.network.constructRoute
import com.plcoding.foldio.core.data.network.get
import com.plcoding.foldio.core.data.network.platformSafeCall
import com.plcoding.foldio.core.data.network.post
import com.plcoding.foldio.core.data.network.postEmpty
import com.plcoding.foldio.core.data.network.responseToResult
import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.EmptyResult
import com.plcoding.foldio.core.domain.util.Result
import com.plcoding.foldio.core.domain.util.map
import com.plcoding.foldio.filemanagement.data.dto.BatchDeleteAcceptedDto
import com.plcoding.foldio.filemanagement.data.dto.BatchDeleteRequestDto
import com.plcoding.foldio.filemanagement.data.dto.BatchDeleteStatusDto
import com.plcoding.foldio.filemanagement.data.dto.BatchMoveAcceptedDto
import com.plcoding.foldio.filemanagement.data.dto.BatchMoveRequestDto
import com.plcoding.foldio.filemanagement.data.dto.BatchMoveStatusDto
import com.plcoding.foldio.core.data.network.dto.ErrorResponseDto
import com.plcoding.foldio.filemanagement.data.dto.ContentItemDto
import com.plcoding.foldio.filemanagement.data.dto.CopyFileRequest
import com.plcoding.foldio.filemanagement.data.dto.CopyFileResultDto
import com.plcoding.foldio.filemanagement.data.dto.CreateItemRequest
import com.plcoding.foldio.filemanagement.data.dto.FolderCopyAcceptedDto
import com.plcoding.foldio.filemanagement.data.dto.FolderCopyStatusDto
import com.plcoding.foldio.filemanagement.data.dto.PaginatedItemsDto
import com.plcoding.foldio.filemanagement.data.dto.UpdateItemRequest
import com.plcoding.foldio.filemanagement.domain.FileManagementError
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.delete
import io.ktor.client.request.patch
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.request.url
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.client.statement.HttpResponse
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

// `open` so commonTest can subclass with a recording fake (mirrors the
// `UploadApiService` open-for-testing pattern). Concrete production methods
// must individually carry `open` to be overridable.
internal open class FilesApiService(
    private val httpClient: HttpClient,
) {

    /**
     * Lists items at [parentId] (null = root) with cursor-based pagination.
     * Per `docs/backend-api/03-items.md` the server folds folders before
     * files regardless of [sort] / [order]; [kind] excludes folders by
     * definition. [kind] is omitted from the query string when null
     * (per UPG-002-012); the server then includes folders.
     */
    suspend fun getItems(
        parentId: String?,
        cursor: String?,
        limit: Int,
        sort: String = "name",
        order: String = "asc",
        kind: String? = null,
    ): Result<PaginatedItemsDto, DataError.Remote> =
        httpClient.get<PaginatedItemsDto>(
            route = "/files",
            queryParams = buildMap {
                parentId?.let { put("parentId", it) }
                cursor?.let { put("cursor", it) }
                put("limit", limit)
                put("sort", sort)
                put("order", order)
                kind?.let { put("kind", it) }
            },
        )

    open suspend fun getItem(
        id: String,
    ): Result<ContentItemDto, DataError.Remote> =
        httpClient.get<ContentItemDto>(route = "/files/$id")

    /**
     * GET `/files/recents` returns a paginated `FileListDto` envelope per
     * `docs/backend-api/03-items.md` — same shape as `GET /files`. The
     * Home strip consumes a flat list, so this method unwraps the
     * envelope and returns the items directly. Pagination cursors are
     * intentionally discarded for this call path (the Home strip caps at
     * 5 items and the underlying endpoint defaults to limit=20 — see
     * UPG-002 R3 PR1 commit 1 spec correction).
     *
     * The W7 Recents tab uses [getRecentsPaged] instead, which preserves
     * the cursor envelope for Paging 3.
     */
    suspend fun getRecents(
        limit: Int,
    ): Result<List<ContentItemDto>, DataError.Remote> =
        httpClient.get<PaginatedItemsDto>(
            route = "/files/recents",
            queryParams = mapOf("limit" to limit),
        ).map { it.items }

    /**
     * GET `/files/recents` with cursor-aware envelope return for the W7
     * standalone Recents tab. Mirrors the [search] shape — opaque server
     * cursors that the client never decodes. [cursor] is omitted from the
     * query string when null (initial page) so the server applies its
     * default ordering.
     */
    suspend fun getRecentsPaged(
        cursor: String?,
        limit: Int,
    ): Result<PaginatedItemsDto, DataError.Remote> =
        httpClient.get<PaginatedItemsDto>(
            route = "/files/recents",
            queryParams = buildMap {
                cursor?.let { put("cursor", it) }
                put("limit", limit)
            },
        )

    /**
     * Searches items by name. Per `docs/backend-api/07-search.md`:
     *   - When [parentId] is null, the search runs across the user's entire
     *     item tree.
     *   - When [parentId] is non-null, the search is scoped recursively to
     *     the subtree rooted at that folder; the folder itself is excluded.
     *     Cross-user IDs or non-folder IDs silently return an empty page.
     *
     * The `parentId` query parameter is omitted entirely when null so the
     * server applies the default "everywhere" scope (matches the contract
     * in the same backend doc).
     */
    suspend fun search(
        query: String,
        cursor: String?,
        limit: Int,
        parentId: String? = null,
    ): Result<PaginatedItemsDto, DataError.Remote> =
        httpClient.get<PaginatedItemsDto>(
            route = "/search",
            queryParams = buildMap {
                put("q", query)
                cursor?.let { put("cursor", it) }
                put("limit", limit)
                parentId?.let { put("parentId", it) }
            },
        )

    suspend fun createItem(
        request: CreateItemRequest,
    ): Result<ContentItemDto, DataError.Remote> =
        httpClient.post<CreateItemRequest, ContentItemDto>(
            route = "/files",
            body = request,
        )

    /**
     * Updates an item (rename/move). Handles 409 responses by parsing the error body
     * to return typed [FileManagementError] variants (DuplicateName / CircularMove /
     * VersionConflict / ActiveUpload) instead of generic CONFLICT.
     */
    suspend fun updateItem(
        id: String,
        request: UpdateItemRequest,
    ): Result<ContentItemDto, DataError> {
        var capturedResponse: HttpResponse? = null

        val result = platformSafeCall(
            execute = {
                httpClient.patch {
                    url(constructRoute("/files/$id"))
                    setBody(request)
                }
            },
            handleResponse = { response ->
                capturedResponse = response
                if (response.status.value == 409) {
                    Result.Failure(DataError.Remote.CONFLICT)
                } else {
                    responseToResult<ContentItemDto>(response)
                }
            },
        )

        return if (result is Result.Failure && result.error == DataError.Remote.CONFLICT) {
            capturedResponse?.let { parseConflictError(it) }
                ?: Result.Failure(DataError.Remote.CONFLICT)
        } else {
            result
        }
    }

    /**
     * Deletes an item. 409 responses are parsed like [updateItem] so the VM
     * can surface a specific [FileManagementError.ActiveUpload] instead of a
     * generic "conflict" (AC-002-045). Return type is [DataError] (not
     * [DataError.Remote]) because the typed conflict variants live in
     * [FileManagementError], which implements [DataError] from the feature
     * package.
     */
    suspend fun deleteItem(
        id: String,
    ): EmptyResult<DataError> {
        var capturedResponse: HttpResponse? = null

        val result: EmptyResult<DataError> = platformSafeCall(
            execute = {
                httpClient.delete {
                    url(constructRoute("/files/$id"))
                }
            },
            handleResponse = { response ->
                capturedResponse = response
                when (response.status.value) {
                    in 200..299 -> Result.Success(Unit)
                    409 -> Result.Failure(DataError.Remote.CONFLICT)
                    400 -> Result.Failure(DataError.Remote.BAD_REQUEST)
                    401 -> Result.Failure(DataError.Remote.UNAUTHORIZED)
                    403 -> Result.Failure(DataError.Remote.FORBIDDEN)
                    404 -> Result.Failure(DataError.Remote.NOT_FOUND)
                    408 -> Result.Failure(DataError.Remote.REQUEST_TIMEOUT)
                    413 -> Result.Failure(DataError.Remote.PAYLOAD_TOO_LARGE)
                    429 -> Result.Failure(DataError.Remote.TOO_MANY_REQUESTS)
                    500 -> Result.Failure(DataError.Remote.SERVER_ERROR)
                    503 -> Result.Failure(DataError.Remote.SERVICE_UNAVAILABLE)
                    else -> Result.Failure(DataError.Remote.UNKNOWN)
                }
            },
        )

        return if (result is Result.Failure && result.error == DataError.Remote.CONFLICT) {
            capturedResponse?.let { parseConflictError(it) }
                ?: Result.Failure(DataError.Remote.CONFLICT)
        } else {
            result
        }
    }

    // --- Batch operations (sync + async per `docs/backend-api/03-items.md`) ---

    /**
     * Asynchronous batch delete (`POST /files/batch-delete-async`). Server
     * returns `202 Accepted` with an operationId; progress is delivered via
     * SSE (`OPERATION_PROGRESS` / `OPERATION_COMPLETED` / `OPERATION_FAILED`)
     * and the same operationId is queryable via [pollBatchDelete] as a
     * fallback when SSE drops mid-batch.
     */
    suspend fun batchDeleteAsync(
        itemIds: List<String>,
    ): Result<BatchDeleteAcceptedDto, DataError.Remote> =
        httpClient.post<BatchDeleteRequestDto, BatchDeleteAcceptedDto>(
            route = "/files/batch-delete-async",
            body = BatchDeleteRequestDto(itemIds = itemIds),
        )

    /**
     * Asynchronous batch move (`POST /files/batch-move-async`). See
     * [batchDeleteAsync] for the operation-id / SSE contract.
     */
    suspend fun batchMoveAsync(
        itemIds: List<String>,
        targetParentId: String?,
    ): Result<BatchMoveAcceptedDto, DataError.Remote> =
        httpClient.post<BatchMoveRequestDto, BatchMoveAcceptedDto>(
            route = "/files/batch-move-async",
            body = BatchMoveRequestDto(itemIds = itemIds, targetParentId = targetParentId),
        )

    // --- Copy (dual-mode sync/async per `docs/backend-api/03-items.md`) ---

    /**
     * `POST /files/{sourceFileId}/copy` — dual-mode response:
     *  - **200 OK** for a FILE source: [CopyFileResultDto].
     *  - **202 Accepted** for a FOLDER source: [FolderCopyAcceptedDto] +
     *    SSE `OPERATION_*` events with `operationType = "COPY"`.
     *
     * The two shapes are discriminated by HTTP status code rather than by
     * eyeballing the response body. Errors:
     *  - 404 → [DataError.Remote.NOT_FOUND]
     *  - 409 → repository parses for FILE_DUPLICATE_NAME / STORAGE_QUOTA_EXCEEDED.
     */
    suspend fun copyFile(
        sourceFileId: String,
        request: CopyFileRequest,
    ): Result<CopyFileApiOutcome, DataError> {
        var capturedResponse: HttpResponse? = null

        val result: Result<CopyFileApiOutcome, DataError> = platformSafeCall(
            execute = {
                httpClient.post {
                    url(constructRoute("/files/$sourceFileId/copy"))
                    contentType(ContentType.Application.Json)
                    setBody(request)
                }
            },
            handleResponse = { response ->
                capturedResponse = response
                when (response.status.value) {
                    200 -> {
                        val dto = response.body<CopyFileResultDto>()
                        Result.Success(CopyFileApiOutcome.Sync(dto))
                    }
                    202 -> {
                        val dto = response.body<FolderCopyAcceptedDto>()
                        Result.Success(CopyFileApiOutcome.Async(dto))
                    }
                    400 -> Result.Failure(DataError.Remote.BAD_REQUEST)
                    401 -> Result.Failure(DataError.Remote.UNAUTHORIZED)
                    403 -> Result.Failure(DataError.Remote.FORBIDDEN)
                    404 -> Result.Failure(DataError.Remote.NOT_FOUND)
                    409 -> Result.Failure(DataError.Remote.CONFLICT)
                    429 -> Result.Failure(DataError.Remote.TOO_MANY_REQUESTS)
                    500 -> Result.Failure(DataError.Remote.SERVER_ERROR)
                    503 -> Result.Failure(DataError.Remote.SERVICE_UNAVAILABLE)
                    else -> Result.Failure(DataError.Remote.UNKNOWN)
                }
            },
        )

        return if (result is Result.Failure && result.error == DataError.Remote.CONFLICT) {
            capturedResponse?.let { parseConflictError(it) }
                ?: Result.Failure(DataError.Remote.CONFLICT)
        } else {
            result
        }
    }

    /**
     * `GET /files/copy-async/{operationId}` — poll status for an async
     * folder-copy operation. SSE-fallback per the same pattern as
     * [pollBatchDelete] / [pollBatchMove].
     */
    suspend fun getCopyAsyncStatus(
        operationId: String,
    ): Result<FolderCopyStatusDto, DataError.Remote> =
        httpClient.get<FolderCopyStatusDto>(
            route = "/files/copy-async/$operationId",
        )

    /**
     * Poll endpoint for an async batch-delete operation
     * (`GET /files/batch-delete-async/{operationId}`). Used as an SSE
     * fallback per UPG-002-030 when the live connection drops.
     */
    suspend fun pollBatchDelete(
        operationId: String,
    ): Result<BatchDeleteStatusDto, DataError.Remote> =
        httpClient.get<BatchDeleteStatusDto>(
            route = "/files/batch-delete-async/$operationId",
        )

    /**
     * Poll endpoint for an async batch-move operation
     * (`GET /files/batch-move-async/{operationId}`).
     */
    suspend fun pollBatchMove(
        operationId: String,
    ): Result<BatchMoveStatusDto, DataError.Remote> =
        httpClient.get<BatchMoveStatusDto>(
            route = "/files/batch-move-async/$operationId",
        )

    /**
     * Parses a 409 response body into a typed [FileManagementError]. Catches
     * [SerializationException] for malformed bodies only — [CancellationException]
     * is rethrown so structured concurrency isn't broken by an in-flight parse
     * getting cancelled.
     */
    private suspend fun parseConflictError(
        response: HttpResponse,
    ): Result.Failure<DataError> {
        return try {
            val errorBody = response.body<ErrorResponseDto>()
            when (errorBody.code) {
                "FILE_DUPLICATE_NAME" -> Result.Failure(
                    // Rename/move send the rich `details` (same shape as
                    // upload-initiate); create/single-copy send a bare 409 (null
                    // details → all fields null). Defensive parsing — never throw.
                    FileManagementError.DuplicateName(
                        existingFileId = errorBody.details?.get("existingFileId")
                            ?.jsonPrimitive?.content?.takeIf { it.isNotBlank() },
                        existingName = errorBody.details?.get("existingName")
                            ?.jsonPrimitive?.content?.takeIf { it.isNotBlank() },
                        currentVersionId = errorBody.details?.get("currentVersionId")
                            ?.jsonPrimitive?.content?.takeIf { it.isNotBlank() },
                        sizeBytes = errorBody.details?.get("size")?.jsonPrimitive?.longOrNull,
                    ),
                )
                "FILE_CIRCULAR_MOVE" -> Result.Failure(FileManagementError.CircularMove)
                "FILE_ACTIVE_UPLOAD" -> Result.Failure(FileManagementError.ActiveUpload)
                // AC-DEK-API-004: STORAGE_QUOTA_EXCEEDED on a copy 409 must
                // surface as a typed error so the VM can render the actionable
                // "you've used your storage limit" message instead of the
                // generic CONFLICT copy. Documented on `copyFile` KDoc above.
                "STORAGE_QUOTA_EXCEEDED" ->
                    Result.Failure(FileManagementError.StorageQuotaExceeded)
                "FILE_VERSION_CONFLICT" -> {
                    val currentVersionId = errorBody.details
                        ?.get("currentVersionId")
                        ?.jsonPrimitive
                        ?.content
                        ?.takeIf { it.isNotBlank() }

                    currentVersionId?.let {
                        Result.Failure(FileManagementError.VersionConflict(it))
                    } ?: Result.Failure(DataError.Remote.CONFLICT)
                }
                else -> Result.Failure(DataError.Remote.CONFLICT)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: SerializationException) {
            Result.Failure(DataError.Remote.CONFLICT)
        } catch (_: IllegalArgumentException) {
            Result.Failure(DataError.Remote.CONFLICT)
        }
    }
}

/**
 * API-layer discriminator for the dual-mode copy response. Mapped to the
 * domain [com.plcoding.foldio.filemanagement.domain.CopyOutcome] by the
 * repository so the ViewModel never sees DTOs.
 */
internal sealed interface CopyFileApiOutcome {
    data class Sync(val dto: CopyFileResultDto) : CopyFileApiOutcome
    data class Async(val dto: FolderCopyAcceptedDto) : CopyFileApiOutcome
}
