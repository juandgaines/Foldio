package com.plcoding.foldio.home.domain

import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.Result
import com.plcoding.foldio.filemanagement.domain.Item
import com.plcoding.foldio.filemanagement.domain.StorageUsage

interface HomeRepository {

    suspend fun getStorageSummary(): Result<StorageUsage, DataError>

    suspend fun getRecentFiles(limit: Int = DEFAULT_RECENT_LIMIT): Result<List<Item>, DataError>

    companion object {
        const val DEFAULT_RECENT_LIMIT: Int = 10
    }
}
