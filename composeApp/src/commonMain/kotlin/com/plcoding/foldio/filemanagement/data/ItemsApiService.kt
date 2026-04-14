package com.plcoding.foldio.filemanagement.data

import com.plcoding.foldio.core.data.network.constructRoute
import com.plcoding.foldio.core.data.network.deleteEmpty
import com.plcoding.foldio.core.data.network.get
import com.plcoding.foldio.core.data.network.platformSafeCall
import com.plcoding.foldio.core.data.network.post
import com.plcoding.foldio.core.data.network.responseToResult
import com.plcoding.foldio.core.domain.coroutines.DispatcherProvider
import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.EmptyResult
import com.plcoding.foldio.core.domain.util.Result
import com.plcoding.foldio.filemanagement.data.dto.ContentItemDto
import com.plcoding.foldio.filemanagement.data.dto.CreateItemRequest
import com.plcoding.foldio.filemanagement.data.dto.ErrorResponseDto
import com.plcoding.foldio.filemanagement.data.dto.PaginatedItemsDto
import com.plcoding.foldio.filemanagement.data.dto.UpdateItemRequest
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.patch
import io.ktor.client.request.setBody
import io.ktor.client.request.url
import io.ktor.client.statement.HttpResponse
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.jsonPrimitive

internal class ItemsApiService(
    private val httpClient: HttpClient,
    private val dispatchers: DispatcherProvider,
) {

    suspend fun getItems(
        parentId: String?,
        cursor: String?,
        limit: Int,
        sort: String = "name",
    ): Result<PaginatedItemsDto, DataError.Remote> = withContext(dispatchers.io) {
        httpClient.get<PaginatedItemsDto>(
            route = "/items",
            queryParams = buildMap {
                parentId?.let { put("parentId", it) }
                cursor?.let { put("cursor", it) }
                put("limit", limit)
                put("sort", sort)
            },
        )
    }

    suspend fun getItem(
        id: String,
    ): Result<ContentItemDto, DataError.Remote> = withContext(dispatchers.io) {
        httpClient.get<ContentItemDto>(route = "/items/$id")
    }

    suspend fun getRecents(
        limit: Int,
    ): Result<List<ContentItemDto>, DataError.Remote> = withContext(dispatchers.io) {
        httpClient.get<List<ContentItemDto>>(
            route = "/items/recents",
            queryParams = mapOf("limit" to limit),
        )
    }

    suspend fun search(
        query: String,
        cursor: String?,
        limit: Int,
    ): Result<PaginatedItemsDto, DataError.Remote> = withContext(dispatchers.io) {
        httpClient.get<PaginatedItemsDto>(
            route = "/search",
            queryParams = buildMap {
                put("q", query)
                cursor?.let { put("cursor", it) }
                put("limit", limit)
            },
        )
    }

    suspend fun createItem(
        request: CreateItemRequest,
    ): Result<ContentItemDto, DataError.Remote> = withContext(dispatchers.io) {
        httpClient.post<CreateItemRequest, ContentItemDto>(
            route = "/items",
            body = request,
        )
    }

    /**
     * Updates an item (rename/move). Handles 409 responses by parsing the error body
     * to return typed [DataError.ItemConflict] variants instead of generic CONFLICT.
     *
     * Uses [platformSafeCall] for network error handling. For 409 responses, the
     * response body is parsed to determine the specific conflict type.
     */
    suspend fun updateItem(
        id: String,
        request: UpdateItemRequest,
    ): Result<ContentItemDto, DataError> = withContext(dispatchers.io) {
        var capturedResponse: HttpResponse? = null

        val result = platformSafeCall(
            execute = {
                httpClient.patch {
                    url(constructRoute("/items/$id"))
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

        if (result is Result.Failure && result.error == DataError.Remote.CONFLICT) {
            capturedResponse?.let { parseConflictError(it) }
                ?: Result.Failure(DataError.Remote.CONFLICT)
        } else {
            result
        }
    }

    suspend fun deleteItem(
        id: String,
    ): EmptyResult<DataError.Remote> = withContext(dispatchers.io) {
        httpClient.deleteEmpty(route = "/items/$id")
    }

    private suspend fun parseConflictError(
        response: HttpResponse,
    ): Result.Failure<DataError> {
        return try {
            val errorBody = response.body<ErrorResponseDto>()
            when (errorBody.code) {
                "DUPLICATE_NAME" -> Result.Failure(DataError.ItemConflict.DuplicateName)
                "CIRCULAR_MOVE" -> Result.Failure(DataError.ItemConflict.CircularMove)
                "ACTIVE_UPLOAD" -> Result.Failure(DataError.ItemConflict.ActiveUpload)
                "VERSION_CONFLICT" -> {
                    val currentVersionId = errorBody.details
                        ?.get("currentVersionId")
                        ?.jsonPrimitive
                        ?.content
                        ?: ""
                    Result.Failure(
                        DataError.ItemConflict.VersionConflict(currentVersionId)
                    )
                }
                else -> Result.Failure(DataError.Remote.CONFLICT)
            }
        } catch (_: Exception) {
            Result.Failure(DataError.Remote.CONFLICT)
        }
    }
}
