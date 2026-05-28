package com.plcoding.foldio.versioning.data

import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.Result
import com.plcoding.foldio.versioning.domain.Version
import com.plcoding.foldio.versioning.domain.VersionRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

/**
 * [FUTURE-PHASE] STUB — not for end-user use.
 *
 * Scaffold-only implementation registered in `versioningModule` so the
 * Koin graph compiles. Every method TODOs except `observeVersions`, which
 * returns an empty flow so the placeholder screen renders without
 * crashing the navigator. Replaced by the real impl during the Versioning
 * pipeline run.
 */
internal class VersionRepositoryImpl(
    @Suppress("unused") private val apiService: VersionsApiService,
) : VersionRepository {

    override fun observeVersions(fileId: String): Flow<List<Version>> = emptyFlow()

    override suspend fun getDownloadUrl(
        fileId: String,
        versionId: String,
    ): Result<String, DataError> = TODO("pipeline")

    override suspend fun restoreVersion(
        fileId: String,
        versionId: String,
    ): Result<Unit, DataError> = TODO("pipeline")

    override suspend fun pinVersion(
        fileId: String,
        versionId: String,
    ): Result<Unit, DataError> = TODO("pipeline")

    override suspend fun unpinVersion(
        fileId: String,
        versionId: String,
    ): Result<Unit, DataError> = TODO("pipeline")

    override suspend fun cleanupNonPinnedVersions(fileId: String): Result<Int, DataError> =
        TODO("pipeline")
}
