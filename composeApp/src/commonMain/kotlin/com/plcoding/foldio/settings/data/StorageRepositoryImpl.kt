package com.plcoding.foldio.settings.data

import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.Result
import com.plcoding.foldio.filemanagement.domain.FileRepository
import com.plcoding.foldio.filemanagement.domain.StorageUsage
import com.plcoding.foldio.settings.domain.StorageRepository

/**
 * Delegates to the file-management [FileRepository.getStorageUsage], which
 * already owns the `GET /storage/usage` Ktor service, its DTO, and the
 * DTO→[StorageUsage] mapper. Wrapping it (rather than re-implementing a second
 * `StorageApiService`) keeps a single source of truth for the storage endpoint
 * and matches how `HomeRepositoryImpl` reuses the same call.
 */
internal class StorageRepositoryImpl(
    private val fileRepository: FileRepository,
) : StorageRepository {

    override suspend fun getUsage(): Result<StorageUsage, DataError> =
        fileRepository.getStorageUsage()
}
