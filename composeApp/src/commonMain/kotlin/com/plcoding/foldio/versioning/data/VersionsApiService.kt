package com.plcoding.foldio.versioning.data

import com.plcoding.foldio.core.data.network.constructRoute
import com.plcoding.foldio.core.data.network.deleteEmpty
import com.plcoding.foldio.core.data.network.get
import com.plcoding.foldio.core.data.network.patch
import com.plcoding.foldio.core.data.network.safeCall
import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.Result
import com.plcoding.foldio.versioning.data.dto.BulkCleanupDto
import com.plcoding.foldio.versioning.data.dto.FileVersionDto
import com.plcoding.foldio.versioning.data.dto.FileVersionListDto
import com.plcoding.foldio.versioning.data.dto.PinPatchBody
import com.plcoding.foldio.versioning.data.dto.RestoreVersionDto
import com.plcoding.foldio.versioning.data.dto.VersionDownloadUrlDto
import io.ktor.client.HttpClient
import io.ktor.client.request.post
import io.ktor.client.request.url

/**
 * Ktor client for the six `/content-items/{fileId}/versions/...` endpoints
 * (`docs/backend-api/06-versions.md`). All calls return raw DTOs +
 * [DataError.Remote] — DTO → domain mapping and 409-subtype refinement live
 * in [VersionRepositoryImpl] so the API service stays a thin transport.
 *
 * The route prefix is `/content-items/{fileId}/versions` per spec 015 /
 * FR-015 (intentionally NOT `/files/{fileId}/...`).
 *
 * Ktor + Room are main-safe (project memory `feedback_data_layer_patterns`):
 * no `withContext(io)` wrapping in the API surface or repository — the
 * underlying engines dispatch off-main themselves.
 */
internal class VersionsApiService(
    private val httpClient: HttpClient,
) {

    /** `GET /content-items/{fileId}/versions` — page-based pagination. */
    suspend fun listVersions(
        fileId: String,
        page: Int = 0,
        limit: Int = 50,
    ): Result<FileVersionListDto, DataError.Remote> = httpClient.get(
        route = "/content-items/$fileId/versions",
        queryParams = mapOf("page" to page, "limit" to limit),
    )

    /** `GET /content-items/{fileId}/versions/{versionId}/download-url`. */
    suspend fun getDownloadUrl(
        fileId: String,
        versionId: String,
    ): Result<VersionDownloadUrlDto, DataError.Remote> = httpClient.get(
        route = "/content-items/$fileId/versions/$versionId/download-url",
    )

    /**
     * `POST /content-items/{fileId}/versions/{versionId}/restore`.
     *
     * The endpoint takes no request body, so the [post] / [HttpClient.post]
     * shape from `HttpClientExt` (which insists on a `Request : Any` body
     * generic) doesn't fit — using the raw [HttpClient.post] + [safeCall]
     * keeps the request body absent without inventing a sentinel DTO.
     */
    suspend fun restoreVersion(
        fileId: String,
        versionId: String,
    ): Result<RestoreVersionDto, DataError.Remote> = safeCall {
        httpClient.post {
            url(constructRoute("/content-items/$fileId/versions/$versionId/restore"))
        }
    }

    /**
     * `PATCH /content-items/{fileId}/versions/{versionId}` — pin / unpin.
     * Body is `{"isPinned": <pinned>}`. Returns the updated row so the
     * repository can take the server's canonical view of the row rather than
     * patching the cached one locally.
     */
    suspend fun setPinned(
        fileId: String,
        versionId: String,
        pinned: Boolean,
    ): Result<FileVersionDto, DataError.Remote> = httpClient.patch(
        route = "/content-items/$fileId/versions/$versionId",
        body = PinPatchBody(isPinned = pinned),
    )

    /**
     * `DELETE /content-items/{fileId}/versions/{versionId}` — returns
     * `204 No Content`. Uses the [deleteEmpty] helper that inspects status
     * only, never attempts to deserialize a body.
     */
    suspend fun deleteVersion(
        fileId: String,
        versionId: String,
    ): Result<Unit, DataError.Remote> = httpClient.deleteEmpty(
        route = "/content-items/$fileId/versions/$versionId",
    )

    /**
     * `POST /content-items/{fileId}/versions/cleanup`. Same no-request-body
     * shape as [restoreVersion].
     */
    suspend fun cleanupNonPinnedVersions(
        fileId: String,
    ): Result<BulkCleanupDto, DataError.Remote> = safeCall {
        httpClient.post {
            url(constructRoute("/content-items/$fileId/versions/cleanup"))
        }
    }
}
