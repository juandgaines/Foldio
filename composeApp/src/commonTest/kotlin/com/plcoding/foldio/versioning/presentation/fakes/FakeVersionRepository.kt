package com.plcoding.foldio.versioning.presentation.fakes

import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.Result
import com.plcoding.foldio.core.domain.download.DownloadUrlInfo
import com.plcoding.foldio.versioning.domain.Version
import com.plcoding.foldio.versioning.domain.VersionRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/**
 * Minimal shared [VersionRepository] fake for ViewModel tests that only need
 * the VM's `resolveVersionNumber` lookup to no-op (returns null → the VM passes
 * `versionNumber = null` to `queueDownload`, the prior behavior). Defaults keep
 * existing assertions intact; tests that care about the version label can supply
 * [cachedVersions]. MockK / Mockito are not KMP-compatible, hence a hand-rolled
 * fake.
 */
internal class FakeVersionRepository(
    private val cachedVersions: List<Version> = emptyList(),
) : VersionRepository {

    override fun observeVersions(fileId: String): Flow<List<Version>> = flowOf(cachedVersions)

    override suspend fun getCachedVersions(fileId: String): List<Version> = cachedVersions

    override suspend fun refreshVersions(fileId: String): Result<Unit, DataError> =
        Result.Success(Unit)

    override suspend fun onItemUpdated(fileId: String) = Unit

    override suspend fun getDownloadUrl(
        fileId: String,
        versionId: String,
    ): Result<DownloadUrlInfo, DataError> = Result.Failure(DataError.Remote.UNKNOWN)

    override suspend fun restoreVersion(
        fileId: String,
        versionId: String,
    ): Result<Unit, DataError> = Result.Success(Unit)

    override suspend fun setPinned(
        fileId: String,
        versionId: String,
        pinned: Boolean,
    ): Result<Unit, DataError> = Result.Success(Unit)

    override suspend fun deleteVersion(
        fileId: String,
        versionId: String,
    ): Result<Unit, DataError> = Result.Success(Unit)

    override suspend fun cleanupNonPinnedVersions(fileId: String): Result<Int, DataError> =
        Result.Success(0)
}
