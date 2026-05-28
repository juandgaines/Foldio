package com.plcoding.foldio.settings.data

import com.plcoding.foldio.core.data.storage.StorageApiService
import com.plcoding.foldio.core.domain.storage.StorageUsage
import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.Result
import com.plcoding.foldio.settings.domain.StorageRepository

/**
 * Calls the shared core [StorageApiService] for `GET /storage/usage`. Settings
 * intentionally does NOT depend on the file-management feature — both Settings
 * and File Management route through the same core data-layer service so there
 * is exactly one Ktor call, one DTO, one mapper.
 *
 * (Phase 6c review finding on PR #125 — `StorageRepositoryImpl` previously
 * injected `FileRepository` from `com.plcoding.foldio.filemanagement.domain`,
 * a sibling feature's domain interface, which violated the cross-feature
 * dependency rule.)
 */
internal class StorageRepositoryImpl(
    private val storageApiService: StorageApiService,
) : StorageRepository {

    override suspend fun getUsage(): Result<StorageUsage, DataError> =
        storageApiService.getStorageUsage()
}
