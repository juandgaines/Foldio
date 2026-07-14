package com.plcoding.foldio.downloads.data

import com.plcoding.foldio.core.data.lifecycle.AppLifecycleObserver
import com.plcoding.foldio.core.data.network.NetworkObserver
import com.plcoding.foldio.core.database.DownloadDao
import com.plcoding.foldio.core.database.DownloadEntity
import com.plcoding.foldio.core.domain.DiskSpaceProbe
import com.plcoding.foldio.core.domain.download.DownloadUrlInfo
import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.Result
import com.plcoding.foldio.downloads.domain.DownloadCacheStore
import com.plcoding.foldio.downloads.domain.DownloadState
import com.plcoding.foldio.sync.data.WifiOnlySyncGate
import com.plcoding.foldio.sync.domain.SyncPreferences
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlin.time.Clock

/** Shared fakes for the PR2 download-URLSession engine + scheduler tests. */

internal class RecordingDownloadTransfer(
    private val nextTaskId: Long = 7L,
    var active: Set<String> = emptySet(),
    // fileIds that have a persisted resume-data blob → resumeWithData returns a task id for them.
    var resumeDataFor: Set<String> = emptySet(),
) : DownloadTransfer {
    val created = mutableListOf<CreatedTask>()
    val resumed = mutableListOf<Long>()
    val resumedWithData = mutableListOf<String>()
    val clearedResumeData = mutableListOf<String>()
    val cancelled = mutableListOf<String>()
    var cancelAllCount = 0
        private set

    // Keys of tasks this fake has created/resumed — real getAllTasks would report them as in-flight,
    // so activeKeys unions them with any injected [active] (models the CRIT-002 concurrent guard).
    private val started = mutableSetOf<String>()

    override suspend fun createDownload(url: String, fileId: String, versionId: String): Long {
        created += CreatedTask(url, fileId, versionId)
        started += DownloadTransfer.key(fileId, versionId)
        return nextTaskId
    }

    override suspend fun resume(taskId: Long) { resumed += taskId }

    override suspend fun resumeWithData(fileId: String, versionId: String): Long =
        if (fileId in resumeDataFor) {
            resumedWithData += fileId
            started += DownloadTransfer.key(fileId, versionId)
            nextTaskId
        } else {
            DownloadTransfer.NO_TASK
        }

    override suspend fun clearResumeData(fileId: String) { clearedResumeData += fileId }
    override suspend fun activeKeys(): Set<String> = active + started
    override suspend fun cancel(fileId: String) { cancelled += fileId }
    override suspend fun cancelAll() { cancelAllCount++ }

    data class CreatedTask(val url: String, val fileId: String, val versionId: String)
}

internal class InMemoryDownloadDao : DownloadDao {
    val rows = mutableMapOf<String, DownloadEntity>() // keyed by fileId
    private val flow = MutableStateFlow<List<DownloadEntity>>(emptyList())

    override suspend fun upsert(entity: DownloadEntity) {
        rows[entity.fileId] = entity
        flow.value = rows.values.sortedBy { it.createdAt }
    }

    override fun observeAll(): Flow<List<DownloadEntity>> = flow
    override suspend fun byFileId(fileId: String): DownloadEntity? = rows[fileId]
    override suspend fun touchLastAccessed(fileId: String, timestamp: Long) = Unit
    override suspend fun completedSizeBytes(): Long = 0L
    override suspend fun updateDisplayNameIfPresent(fileId: String, displayName: String) = Unit
    override suspend fun delete(fileId: String) {
        rows.remove(fileId)
        flow.value = rows.values.sortedBy { it.createdAt }
    }
}

internal class UrlDownloadCacheStore(var partial: Long = 0L) : DownloadCacheStore {
    val promoted = mutableListOf<Pair<String, String>>()
    val deletedPartials = mutableListOf<Pair<String, String>>()

    override suspend fun write(fileId: String, versionId: String, envelope: ByteArray) = "file:///$fileId"
    override suspend fun read(fileId: String, versionId: String): ByteArray? = null
    override suspend fun size(fileId: String, versionId: String): Long? = null
    override suspend fun delete(fileId: String, versionId: String) = Unit
    override suspend fun appendPartial(fileId: String, versionId: String, bytes: ByteArray) = Unit
    override suspend fun partialSize(fileId: String, versionId: String): Long = partial
    override suspend fun promotePartial(fileId: String, versionId: String): String {
        promoted += fileId to versionId
        return "file:///download_cipher_cache/${fileId}_$versionId.bin"
    }
    override suspend fun deletePartial(fileId: String, versionId: String) { deletedPartials += fileId to versionId }
}

internal class StubDownloadApi(
    private val urlResult: Result<DownloadUrlInfo, DataError> =
        Result.Success(DownloadUrlInfo("https://s3.example/env", Clock.System.now(), "dek", 1024, 1)),
) : DownloadApiService(httpClient = NoopHttpClient) {
    override suspend fun getDownloadUrl(fileId: String, versionId: String) = urlResult
    override suspend fun fetchCiphertext(url: String): Result<ByteArray, DataError> =
        Result.Failure(DataError.Remote.UNKNOWN)

    companion object {
        val NoopHttpClient = HttpClient(MockEngine { respond("") })
    }
}

internal class UrlDiskSpaceProbe(private val bytes: Long = Long.MAX_VALUE) : DiskSpaceProbe {
    override suspend fun availableBytes(): Long = bytes
}

internal class FakeAppLifecycleObserver(foreground: Boolean) : AppLifecycleObserver {
    override val isInForeground: Flow<Boolean> = MutableStateFlow(foreground)
}

internal fun urlQueuedRow(fileId: String, versionId: String) = DownloadEntity(
    downloadId = "dl-$fileId",
    fileId = fileId,
    versionId = versionId,
    displayName = "doc.txt",
    state = DownloadState.QUEUED.name,
    bytesDownloaded = 0L,
    totalBytes = null,
    localCiphertextPath = null,
    sizeBytes = null,
    createdAt = 1L,
    lastAccessedAt = null,
    errorReason = null,
    wrappedDek = "",
)

/**
 * Real [WifiOnlySyncGate] over trivial [SyncPreferences] / [NetworkObserver] doubles — the same
 * dependency the engine/scheduler use in production, driven by fakes instead of a suspend lambda.
 * [allowed]=true lets every enqueue proceed; false models Wi-Fi-only ON + a metered link (#145 defer).
 */
internal fun fakeWifiOnlySyncGate(allowed: Boolean): WifiOnlySyncGate = WifiOnlySyncGate(
    syncPreferences = FakeGateSyncPreferences(wifiOnly = !allowed),
    networkObserver = FakeGateNetworkObserver(onWifi = allowed),
)

private class FakeGateSyncPreferences(wifiOnly: Boolean) : SyncPreferences {
    override val lastEventId = flowOf<String?>(null)
    override val syncWifiOnly = flowOf(wifiOnly)
    override val autoRefreshOffline = flowOf(true)
    override suspend fun setLastEventId(eventId: String) = Unit
    override suspend fun clearLastEventId() = Unit
    override suspend fun setSyncWifiOnly(enabled: Boolean) = Unit
    override suspend fun setAutoRefreshOffline(enabled: Boolean) = Unit
}

private class FakeGateNetworkObserver(onWifi: Boolean) : NetworkObserver {
    override val isConnected = MutableStateFlow(true)
    override val isOnWifi = MutableStateFlow(onWifi)
}
