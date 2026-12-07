package com.plcoding.foldio.upload.data

import com.plcoding.foldio.auth.test.FakeMasterKeyStore
import com.plcoding.foldio.auth.test.FakeMasterKeyVault
import com.plcoding.foldio.core.data.network.NetworkObserver
import com.plcoding.foldio.core.database.PendingUploadDao
import com.plcoding.foldio.core.database.PendingUploadEntity
import com.plcoding.foldio.core.domain.crypto.ChunkCipher
import com.plcoding.foldio.core.domain.crypto.MasterKey
import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.Result
import com.plcoding.foldio.filemanagement.domain.Item
import com.plcoding.foldio.upload.domain.ActiveUpload
import com.plcoding.foldio.upload.domain.BatchUploadEntry
import com.plcoding.foldio.upload.domain.SourceFile
import com.plcoding.foldio.upload.domain.UploadError
import com.plcoding.foldio.upload.domain.UploadProgress
import com.plcoding.foldio.upload.domain.UploadRepository
import com.plcoding.foldio.sync.data.WifiOnlySyncGate
import com.plcoding.foldio.sync.domain.SyncPreferences
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf

/** Shared fakes for the PR4a upload-URLSession engine tests. No NSURLSession / filesystem. */

@OptIn(ExperimentalForeignApi::class)
internal class RecordingUploadTransfer(
    var nextTaskId: Long = 10L,
) : UploadTransfer {
    val created = mutableListOf<Created>()
    val resumed = mutableListOf<Long>()
    var cancelAllCount = 0
        private set
    val cancelled = mutableListOf<String>()

    override suspend fun createUpload(
        request: platform.Foundation.NSURLRequest,
        fromFilePath: String,
        uploadId: String,
        chunkIndex: Int,
    ): Long {
        created += Created(fromFilePath, uploadId, chunkIndex)
        return nextTaskId
    }

    override suspend fun resume(taskId: Long) { resumed += taskId }
    override suspend fun cancelAll() { cancelAllCount++ }
    override suspend fun cancel(uploadId: String) { cancelled += uploadId }

    data class Created(val fromFilePath: String, val uploadId: String, val chunkIndex: Int)
}

/**
 * Records [UploadHandoffCoordinator] calls and faithfully reproduces the prod defer logic (no UIKit): a
 * [begin] increments pending, [end] decrements + flushes the deferred finish when it drains, and
 * [onFinishEvents] runs immediately only when no handoff is in flight. Lets the ordering test assert that
 * a simulated "app about to re-suspend" (finishEvents) can't precede the N+1 handoff.
 */
internal class RecordingHandoffCoordinator : UploadHandoffCoordinator {
    var beginCount = 0
        private set
    var endCount = 0
        private set
    private var pending = 0
    private var deferredFinish: (() -> Unit)? = null

    override fun begin(label: String): Long {
        beginCount++
        pending++
        return beginCount.toLong()
    }

    override fun end(token: Long) {
        endCount++
        if (pending > 0) pending--
        if (pending == 0) {
            val f = deferredFinish
            deferredFinish = null
            f?.invoke()
        }
    }

    override fun onFinishEvents(finish: () -> Unit) {
        if (pending == 0) finish() else deferredFinish = finish
    }
}

@OptIn(ExperimentalForeignApi::class)
internal class StubChunkRequestFactory(
    var token: String? = "live-token",
) : ChunkRequestFactory {
    var refreshCount = 0
        private set

    override suspend fun requestFor(uploadId: String, chunkIndex: Int, checksumHex: String): platform.Foundation.NSURLRequest? {
        if (token == null) return null
        val url = platform.Foundation.NSURL.URLWithString("https://example.com/uploads/$uploadId/chunks/$chunkIndex")!!
        return platform.Foundation.NSURLRequest.requestWithURL(url)
    }

    override suspend fun refreshCredentials() {
        refreshCount++
        token = "refreshed-token"
    }
}

/**
 * In-memory [TempCipherStore]. `mem://<name>` handles + per-handle byte buffers; `read(offset,length)`
 * slices — enough to exercise the engine's chunk-slice + scratch-file dance without real POSIX I/O.
 */
internal class FakeTempCipherStore : TempCipherStore {
    val buffers = mutableMapOf<String, ByteArray>()
    val deleted = mutableListOf<String>()

    fun seedEnvelope(handle: String, bytes: ByteArray) { buffers[handle] = bytes }

    override suspend fun allocate(uploadId: String): String {
        val handle = "mem://$uploadId.bin"
        buffers[handle] = ByteArray(0)
        return handle
    }
    override suspend fun append(handle: String, bytes: ByteArray) {
        buffers[handle] = (buffers[handle] ?: ByteArray(0)) + bytes
    }
    override suspend fun read(handle: String, offset: Long, length: Int): ByteArray {
        val src = buffers[handle] ?: error("no buffer for $handle")
        return src.copyOfRange(offset.toInt(), offset.toInt() + length)
    }
    override suspend fun size(handle: String): Long = (buffers[handle]?.size ?: 0).toLong()
    override suspend fun delete(handle: String) { buffers.remove(handle); deleted += handle }
    override suspend fun listHandles(): List<String> = buffers.keys.toList()
    override suspend fun lastModifiedEpochMs(handle: String): Long? = null
}

/** Minimal [UploadRepository] fake — only [resumeUpload] (the engine's finalize hand-off) is exercised. */
internal class FakeUploadRepository : UploadRepository {
    val resumeUploadCalls = mutableListOf<String>()
    var nextResumeResult: Result<Item, UploadError> = Result.Success(SAMPLE_ITEM)

    override suspend fun resumeUpload(uploadId: String, masterKey: MasterKey): Result<Item, UploadError> {
        resumeUploadCalls += uploadId
        return nextResumeResult
    }

    override suspend fun upload(
        source: SourceFile,
        parentId: String?,
        baseVersionId: String?,
        keepBothToken: String?,
        existingFileId: String?,
        overwrite: Boolean,
    ): Result<String, UploadError> = Result.Success("noop")

    override suspend fun uploadBatch(
        sources: List<SourceFile>,
        parentId: String?,
        onEachEnqueued: suspend (BatchUploadEntry) -> Unit,
    ): Result<List<BatchUploadEntry>, UploadError> = Result.Success(emptyList())

    override suspend fun resume(uploadId: String): Result<Item, UploadError> = nextResumeResult

    override suspend fun uploadExternalEdit(
        source: SourceFile,
        parentId: String?,
        baseVersionId: String,
        existingFileId: String,
        dek: ByteArray,
        wrappedDek: String,
    ): Result<String, UploadError> = Result.Success("noop")

    override suspend fun reinitiate(uploadId: String): Result<String, UploadError> = Result.Success(uploadId)
    override suspend fun clearErrorCode(uploadId: String) = Unit
    override suspend fun cancel(uploadId: String): Result<Unit, UploadError> = Result.Success(Unit)
    override suspend fun listActiveUploads(): Result<List<ActiveUpload>, DataError> = Result.Success(emptyList())
    override suspend fun cancelRemote(uploadId: String): Result<Unit, UploadError> = Result.Success(Unit)
    override suspend fun cancelAllUploads() = Unit
    override fun observeProgress(correlationId: String): Flow<UploadProgress> = flowOf()

    private companion object {
        val SAMPLE_ITEM = Item(
            id = "file",
            name = "f.bin",
            type = com.plcoding.foldio.filemanagement.domain.FileType.REGULAR,
            parentId = null,
            mimeType = "application/octet-stream",
            sizeBytes = 1L,
            currentVersionId = "v",
            createdAt = kotlin.time.Instant.fromEpochMilliseconds(0),
            updatedAt = kotlin.time.Instant.fromEpochMilliseconds(0),
        )
    }
}

/** In-memory [PendingUploadDao]. */
internal class InMemoryPendingUploadDao : PendingUploadDao {
    val rows = mutableMapOf<String, PendingUploadEntity>()
    private val flow = MutableStateFlow<List<PendingUploadEntity>>(emptyList())
    private fun publish() { flow.value = rows.values.sortedBy { it.createdAt } }

    override suspend fun upsert(entity: PendingUploadEntity) { rows[entity.uploadId] = entity; publish() }
    override suspend fun findById(uploadId: String): PendingUploadEntity? = rows[uploadId]
    override suspend fun findByFileId(fileId: String): PendingUploadEntity? =
        rows.values.filter { it.fileId == fileId }.maxByOrNull { it.createdAt }
    override suspend fun findAll(): List<PendingUploadEntity> = rows.values.sortedBy { it.createdAt }
    override suspend fun findAllByStatus(status: String): List<PendingUploadEntity> =
        rows.values.filter { it.status == status }.sortedBy { it.createdAt }
    override suspend fun findAllWithBaseVersionId(): List<PendingUploadEntity> =
        rows.values.filter { it.baseVersionId != null }
    override fun observeAll(): Flow<List<PendingUploadEntity>> = flow
    override suspend fun setLastSuccessfulChunk(uploadId: String, index: Int) {
        rows[uploadId]?.let { rows[uploadId] = it.copy(lastSuccessfulChunk = index); publish() }
    }
    override suspend fun setLastErrorCode(uploadId: String, code: String?) {
        rows[uploadId]?.let { rows[uploadId] = it.copy(lastErrorCode = code); publish() }
    }
    override suspend fun setStatus(uploadId: String, status: String) {
        rows[uploadId]?.let { rows[uploadId] = it.copy(status = status); publish() }
    }
    override suspend fun delete(uploadId: String) { rows.remove(uploadId); publish() }
}

/** A pending row with [chunkCount] chunks; bytes present in the seeded envelope. */
internal fun pendingRow(
    uploadId: String,
    chunkCount: Int,
    chunkSize: Int = 8,
    lastSuccessfulChunk: Int = -1,
    tempHandle: String = "mem://$uploadId.env.bin",
    status: String = PendingUploadEntity.STATUS_IN_FLIGHT,
): PendingUploadEntity = PendingUploadEntity(
    uploadId = uploadId,
    fileId = "file-$uploadId",
    versionId = "ver-$uploadId",
    plaintextSize = chunkSize.toLong() * chunkCount,
    chunkSize = chunkSize,
    chunkCount = chunkCount,
    lastSuccessfulChunk = lastSuccessfulChunk,
    temporaryCipherFilePath = tempHandle,
    displayName = "$uploadId.bin",
    mimeType = "application/octet-stream",
    parentId = null,
    baseVersionId = null,
    keepBothToken = null,
    expectedCiphertextSha256 = "deadbeef",
    expiresAt = "2099-01-01T00:00:00Z",
    createdAt = 0L,
    wrappedDek = "wrapped",
    status = status,
)

/** Deterministic envelope bytes matching [pendingRow]'s geometry (each chunk = chunkSize+OVERHEAD). */
internal fun envelopeFor(chunkCount: Int, chunkSize: Int = 8): ByteArray {
    val perChunk = chunkSize + ChunkCipher.OVERHEAD_BYTES
    return ByteArray(perChunk * chunkCount) { (it % 251).toByte() }
}

/**
 * Real [WorkerMasterKeyProvider] over public [FakeMasterKeyStore] / [FakeMasterKeyVault] — the same
 * ADR-011 dependency the engine holds in production, seeded with a slot [key] so finalize proceeds.
 * Pass `key = null` to model the true-background-after-death case (both slot + vault empty).
 */
internal fun fakeWorkerMasterKeyProvider(
    key: MasterKey? = MasterKey(ByteArray(32)),
): WorkerMasterKeyProvider = WorkerMasterKeyProvider(
    masterKeyStore = FakeMasterKeyStore(initialWorkerSlot = key),
    masterKeyVault = FakeMasterKeyVault(),
)

/**
 * Real [WifiOnlySyncGate] over trivial [SyncPreferences] / [NetworkObserver] doubles. [allowed]=true
 * lets every enqueue proceed; false models Wi-Fi-only ON + a metered link (the #145 defer).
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
