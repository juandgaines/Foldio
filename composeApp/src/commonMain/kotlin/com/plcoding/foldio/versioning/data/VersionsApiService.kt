package com.plcoding.foldio.versioning.data

import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.Result
import io.ktor.client.HttpClient

/**
 * Ktor-backed access to the `/files/:fileId/versions/...` endpoints.
 *
 * [FUTURE-PHASE] STUB — scaffold only. One method per endpoint in
 * `docs/backend-api/06-versions.md`; bodies are `TODO()` until the
 * Versioning feature pipeline runs and fills in DTOs, mappers, and
 * `safeApiCall` wrappers (see `core/data/network/SafeApiCall.kt`).
 *
 * Bound via `versioningModule` so DI compiles today; consumers must not
 * inject this until the impl lands.
 */
internal class VersionsApiService(
    @Suppress("unused") private val httpClient: HttpClient,
) {

    /** `GET /files/:fileId/versions` */
    suspend fun listVersions(fileId: String): Result<Unit, DataError> = TODO("pipeline")

    /** `GET /files/:fileId/versions/:versionId/download-url` */
    suspend fun getDownloadUrl(
        fileId: String,
        versionId: String,
    ): Result<String, DataError> = TODO("pipeline")

    /** `POST /files/:fileId/versions/:versionId/restore` */
    suspend fun restoreVersion(
        fileId: String,
        versionId: String,
    ): Result<Unit, DataError> = TODO("pipeline")

    /** `POST /files/:fileId/versions/:versionId/pin` */
    suspend fun pinVersion(
        fileId: String,
        versionId: String,
    ): Result<Unit, DataError> = TODO("pipeline")

    /** `DELETE /files/:fileId/versions/:versionId/pin` */
    suspend fun unpinVersion(
        fileId: String,
        versionId: String,
    ): Result<Unit, DataError> = TODO("pipeline")

    /** `POST /files/:fileId/versions/cleanup` */
    suspend fun cleanupNonPinnedVersions(fileId: String): Result<Int, DataError> =
        TODO("pipeline")
}
