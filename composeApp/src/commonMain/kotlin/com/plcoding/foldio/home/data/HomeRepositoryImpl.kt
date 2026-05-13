package com.plcoding.foldio.home.data

import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.Result
import com.plcoding.foldio.filemanagement.domain.FileRepository
import com.plcoding.foldio.filemanagement.domain.Item
import com.plcoding.foldio.filemanagement.domain.StorageUsage
import com.plcoding.foldio.home.domain.HomeRepository

internal class HomeRepositoryImpl(
    private val fileRepository: FileRepository,
) : HomeRepository {

    override suspend fun getStorageSummary(): Result<StorageUsage, DataError> =
        fileRepository.getStorageUsage()

    override suspend fun getRecentFiles(limit: Int): Result<List<Item>, DataError> =
        fileRepository.getRecents(limit)
}
