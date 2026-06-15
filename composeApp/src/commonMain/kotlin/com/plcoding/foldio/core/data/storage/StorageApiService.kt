package com.plcoding.foldio.core.data.storage

import com.plcoding.foldio.core.data.network.get
import com.plcoding.foldio.core.domain.storage.StorageUsage
import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.Result
import com.plcoding.foldio.core.domain.util.map
import io.ktor.client.HttpClient
import kotlinx.serialization.Serializable

/**
 * `GET /storage/usage` — shared core data-layer client. Sits in `core/data`
 * because two features ([com.plcoding.foldio.settings.data.StorageRepositoryImpl]
 * and [com.plcoding.foldio.filemanagement.data.FileRepositoryImpl] +
 * [com.plcoding.foldio.home.data.HomeRepositoryImpl]) hit the same endpoint.
 *
 * Settings used to delegate through `FileRepository.getStorageUsage`, creating
 * a hard cross-feature import from `settings.data` to `filemanagement.domain`.
 * That coupling is removed by routing every consumer through this single core
 * service instead. (Phase 6c review finding on PR #125.)
 */
internal class StorageApiService(
    private val httpClient: HttpClient,
) {

    suspend fun getStorageUsage(): Result<StorageUsage, DataError.Remote> =
        httpClient.get<StorageUsageDto>(route = "/storage/usage").map { it.toDomain() }
}

@Serializable
internal data class StorageUsageDto(
    val totalBytes: Long,
    val usedBytes: Long,
    val versionHistoryBytes: Long,
    // Server also returns `breakdown: Map<String, Long>` keyed by FileKind.wire;
    // no UI surface renders it today, so we accept-and-drop rather than couple
    // this core layer to the feature-side FileKind enum. See [StorageUsage].
    val breakdown: Map<String, Long> = emptyMap(),
    // Additive in-flight upload reservation fields. Defaulted so payloads from
    // an older server (or fixtures) still deserialize.
    val reservedBytes: Long = 0L,
    val availableBytes: Long = 0L,
    val activeUploadCount: Int = 0,
)

internal fun StorageUsageDto.toDomain(): StorageUsage = StorageUsage(
    totalBytes = totalBytes,
    usedBytes = usedBytes,
    versionHistoryBytes = versionHistoryBytes,
    // Pass the breakdown through wire-keyed (FileKind.wire strings). Consumers
    // that need typed keys decode them locally — keeps this core layer free of
    // the file-management FileKind enum.
    breakdown = breakdown,
    reservedBytes = reservedBytes,
    availableBytes = availableBytes,
    activeUploadCount = activeUploadCount,
)
