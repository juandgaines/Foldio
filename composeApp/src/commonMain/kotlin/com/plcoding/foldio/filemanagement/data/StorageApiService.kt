package com.plcoding.foldio.filemanagement.data

import com.plcoding.foldio.core.data.network.get
import com.plcoding.foldio.core.domain.coroutines.DispatcherProvider
import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.Result
import com.plcoding.foldio.filemanagement.data.dto.StorageUsageDto
import io.ktor.client.HttpClient
import kotlinx.coroutines.withContext

internal class StorageApiService(
    private val httpClient: HttpClient,
    private val dispatchers: DispatcherProvider,
) {

    suspend fun getStorageUsage(): Result<StorageUsageDto, DataError.Remote> =
        withContext(dispatchers.io) {
            httpClient.get<StorageUsageDto>(route = "/storage/usage")
        }
}
