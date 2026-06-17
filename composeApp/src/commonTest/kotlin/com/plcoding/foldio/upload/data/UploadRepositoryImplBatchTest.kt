package com.plcoding.foldio.upload.data

import com.plcoding.foldio.upload.domain.BackgroundUploadScheduler

import com.plcoding.foldio.auth.test.FakeNetworkObserver
import com.plcoding.foldio.core.domain.crypto.ChunkCipher
import com.plcoding.foldio.deviceinfo.domain.DeviceInfo
import com.plcoding.foldio.deviceinfo.domain.DeviceInfoProvider
import com.plcoding.foldio.core.domain.crypto.MasterKey
import com.plcoding.foldio.core.domain.crypto.MasterKeyVault
import com.plcoding.foldio.core.domain.crypto.defaultChunkCipher
import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.Result
import com.plcoding.foldio.core.test.TestDispatcherProvider
import com.plcoding.foldio.core.database.PendingUploadDao
import com.plcoding.foldio.core.database.PendingUploadEntity
import com.plcoding.foldio.upload.data.dto.ChunkDto
import com.plcoding.foldio.upload.data.dto.CompleteUploadDto
import com.plcoding.foldio.upload.data.dto.CompleteUploadRequest
import com.plcoding.foldio.upload.data.dto.InitiateUploadRequest
import com.plcoding.foldio.upload.data.dto.InitiateUploadResponse
import com.plcoding.foldio.upload.data.dto.UploadStatusDto
import com.plcoding.foldio.upload.domain.InMemorySourceFile
import com.plcoding.foldio.upload.domain.SourceFile
import com.plcoding.foldio.upload.domain.UploadError
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * R5.2d unit tests for [UploadRepositoryImpl.uploadBatch].
 *
 * Covers:
 *  - AC-R5-2d-018 — returns `List<uploadId>` in pick order
 *  - AC-R5-2d-019 — N PendingUploadEntity rows + N scheduler.enqueue calls
 *  - AC-R5-2d-020 — one-failure-doesn't-affect-siblings (siblings continue)
 *  - AC-R5-2d-021 — single-file [upload] external behaviour unchanged
 *  - AC-R5-2d-022 — fake scheduler receives exactly N calls in pick order
 *  - AC-R5-2d-023 — when source 1 fails, scheduler is NOT called for it
 *    but IS called for sources 0 and 2 (siblings continue)
 */
class UploadRepositoryImplBatchTest {

    private val dispatchers = TestDispatcherProvider()
    private val cipher: ChunkCipher = defaultChunkCipher()
    private val masterKey = MasterKey(ByteArray(32) { it.toByte() })
    private val vault = BatchFakeMasterKeyVault().apply { set(masterKey) }
    private val dao = BatchFakePendingUploadDao()
    private val tempStore = InMemoryTempCipherStore()
    private val api = BatchFakeUploadApiService()
    private val networkObserver = FakeNetworkObserver(initial = true)
    private val scheduler = BatchFakeBackgroundUploadScheduler()

    private val uploadIdQueue = mutableListOf(
        "upload-0", "upload-1", "upload-2", "upload-3", "upload-4",
    )
    private val uuidIterator = object {
        var index = 0
        val pool = mutableListOf(
            // 2 UUIDs per call to upload() (fileId, versionId) × 5 sources max.
            "f0000000-0000-0000-0000-000000000000", "v0000000-0000-0000-0000-000000000000",
            "f1111111-1111-1111-1111-111111111111", "v1111111-1111-1111-1111-111111111111",
            "f2222222-2222-2222-2222-222222222222", "v2222222-2222-2222-2222-222222222222",
            "f3333333-3333-3333-3333-333333333333", "v3333333-3333-3333-3333-333333333333",
            "f4444444-4444-4444-4444-444444444444", "v4444444-4444-4444-4444-444444444444",
        )
        fun next(): String = pool[index++]
    }

    private val repo = UploadRepositoryImpl(
        apiService = api,
        chunkCipher = cipher,
        masterKeyVault = vault,
        pendingUploadDao = dao,
        tempCipherStore = tempStore,
        downloadDao = FakeDownloadDao(),
        downloadCacheStore = FakeDownloadCacheStore(),
        editEnvelopeDao = FakeEditEnvelopeDao(),
        editEnvelopeCacheStore = FakeEditEnvelopeCacheStore(),
        dispatchers = dispatchers,
        networkObserver = networkObserver,
        backgroundUploadScheduler = scheduler,
        deviceInfoProvider = BatchFakeDeviceInfoProvider(),
        // D2 Path II is not exercised by uploadBatch tests; a no-op
        // conflict repo + silent logger satisfy the new constructor.
        conflictRepositoryProvider = { BatchNoOpConflictRepository },
        applicationScope = kotlinx.coroutines.CoroutineScope(
            kotlinx.coroutines.SupervisorJob() + dispatchers.io,
        ),
        logger = com.plcoding.foldio.sync.data.fakes.NoOpLogger,
        uuidFactory = { uuidIterator.next() },
    )

    private fun seedInitiateQueue(count: Int) {
        api.initiateResponseQueue = (0 until count).map { i ->
            Result.Success(
                InitiateUploadResponse(
                    uploadId = uploadIdQueue[i],
                    chunkSize = ChunkCipher.CHUNK_SIZE_BYTES,
                    totalChunks = 1,
                    expiresAt = "2026-12-31T00:00:00Z",
                )
            )
        }.toMutableList()
    }

    // ---------- AC-R5-2d-018, AC-R5-2d-019, AC-R5-2d-022 ----------

    @Test
    fun `uploadBatch enqueues N Workers and returns uploadIds in pick order`() = runTest {
        seedInitiateQueue(3)
        val sources: List<SourceFile> = listOf(
            InMemorySourceFile("aaa".encodeToByteArray(), displayName = "a.bin"),
            InMemorySourceFile("bbb".encodeToByteArray(), displayName = "b.bin"),
            InMemorySourceFile("ccc".encodeToByteArray(), displayName = "c.bin"),
        )

        val result = repo.uploadBatch(sources, parentId = "parent-1")

        val success = assertIs<Result.Success<List<com.plcoding.foldio.upload.domain.BatchUploadEntry>>>(result)
        // AC-R5-2d-018 — uploadIds returned in pick order, paired with
        // originating source displayNames so the VM can render rows
        // without re-aligning by positional index.
        assertEquals(
            listOf("upload-0", "upload-1", "upload-2"),
            success.data.map { it.uploadId },
        )
        assertEquals(
            listOf("a.bin", "b.bin", "c.bin"),
            success.data.map { it.displayName },
        )
        // AC-R5-2d-019 / AC-R5-2d-022 — exactly N enqueue calls in pick order.
        assertEquals(listOf("upload-0", "upload-1", "upload-2"), scheduler.enqueueCalls)
        // AC-R5-2d-019 — exactly N PendingUploadEntity rows persisted.
        val rows = dao.findAll()
        assertEquals(3, rows.size)
        assertEquals(
            listOf("upload-0", "upload-1", "upload-2"),
            rows.map { it.uploadId },
        )
        // Each row references its source's displayName so the VM doesn't
        // have to re-look up against the picker result.
        assertEquals(
            listOf("a.bin", "b.bin", "c.bin"),
            rows.map { it.displayName },
        )
        // Same parent applied to every row.
        assertTrue(rows.all { it.parentId == "parent-1" })
    }

    // ---------- AC-R5-2d-020, AC-R5-2d-023 ----------

    @Test
    fun `uploadBatch one failure does not affect siblings`() = runTest {
        // Three sources; the middle one's initiate fails with a non-retryable
        // typed error. Sources 0 and 2 must still enqueue.
        api.initiateResponseQueue = mutableListOf(
            Result.Success(
                InitiateUploadResponse(
                    "upload-0", ChunkCipher.CHUNK_SIZE_BYTES, 1, "2026-12-31T00:00:00Z",
                )
            ),
            Result.Failure(UploadErrorCode.KeepBothTokenInvalid),
            Result.Success(
                InitiateUploadResponse(
                    "upload-2", ChunkCipher.CHUNK_SIZE_BYTES, 1, "2026-12-31T00:00:00Z",
                )
            ),
        )
        val sources: List<SourceFile> = listOf(
            InMemorySourceFile("aaa".encodeToByteArray(), displayName = "a.bin"),
            InMemorySourceFile("bbb".encodeToByteArray(), displayName = "b.bin"),
            InMemorySourceFile("ccc".encodeToByteArray(), displayName = "c.bin"),
        )

        val result = repo.uploadBatch(sources, parentId = null)

        // AC-R5-2d-020 — the returned list contains the 2 successful entries,
        // in pick order, skipping the failed one. Each entry pairs the
        // uploadId with the originating source's displayName — this is the
        // contract that prevents the post-failure misalignment bug
        // (ARCH-001).
        val success = assertIs<Result.Success<List<com.plcoding.foldio.upload.domain.BatchUploadEntry>>>(result)
        assertEquals(
            listOf("upload-0", "upload-2"),
            success.data.map { it.uploadId },
        )
        assertEquals(
            listOf("a.bin", "c.bin"),
            success.data.map { it.displayName },
            "Post-failure displayName pairing must NOT shift — c.bin must stay paired with upload-2, not b.bin",
        )
        // AC-R5-2d-023 — scheduler called exactly twice (not 3 times).
        assertEquals(listOf("upload-0", "upload-2"), scheduler.enqueueCalls)
        // AC-R5-2d-020 — DAO has exactly 2 rows, no row for the failed
        // source.
        val rows = dao.findAll()
        assertEquals(2, rows.size)
        assertEquals(
            listOf("upload-0", "upload-2"),
            rows.map { it.uploadId },
        )
    }

    @Test
    fun `uploadBatch returns Failure only when every source fails`() = runTest {
        // Every initiate fails — no row should persist, no scheduler call,
        // and the result must surface the first error.
        api.initiateResponseQueue = mutableListOf(
            Result.Failure(UploadErrorCode.KeepBothTokenInvalid),
            Result.Failure(DataError.Remote.SERVER_ERROR),
        )
        val sources: List<SourceFile> = listOf(
            InMemorySourceFile("aaa".encodeToByteArray()),
            InMemorySourceFile("bbb".encodeToByteArray()),
        )

        val result = repo.uploadBatch(sources, parentId = null)

        val failure = assertIs<Result.Failure<UploadError>>(result)
        // First error surfaced.
        assertEquals(UploadError.KeepBothTokenInvalid, failure.error)
        // No scheduler activity for the all-failed batch.
        assertEquals(emptyList<String>(), scheduler.enqueueCalls)
        assertEquals(emptyList(), dao.findAll())
    }

    // ---------- AC-R5-2d-021 — single-file upload() externally unchanged ----------

    @Test
    fun `single-file upload still enqueues exactly one Worker and returns one id`() = runTest {
        seedInitiateQueue(1)
        val source: SourceFile = InMemorySourceFile("solo".encodeToByteArray())

        val result = repo.upload(source, parentId = null)

        val success = assertIs<Result.Success<String>>(result)
        assertEquals("upload-0", success.data)
        assertEquals(listOf("upload-0"), scheduler.enqueueCalls)
        assertEquals(1, dao.findAll().size)
    }

    // ---------- cancelAllUploads cancels every uploadId in the batch (via scheduler) ----------

    @Test
    fun `cancelAllUploads after uploadBatch invokes scheduler cancelAll once`() = runTest {
        seedInitiateQueue(3)
        val sources: List<SourceFile> = listOf(
            InMemorySourceFile("a".encodeToByteArray()),
            InMemorySourceFile("b".encodeToByteArray()),
            InMemorySourceFile("c".encodeToByteArray()),
        )
        repo.uploadBatch(sources, parentId = null)
        assertEquals(3, scheduler.enqueueCalls.size)

        repo.cancelAllUploads()

        // Single batch-wide cancel — relies on the Android tag policy
        // (all Workers tagged "upload") and the iOS BGTask single-id
        // policy. Verifying per-id cancel happens in the platform tests
        // (AND-003 / IOS-001 instrumented).
        assertEquals(1, scheduler.cancelAllUploadsCallCount)
    }
}

/* ----------------------- Fakes ----------------------- */

private class BatchFakeMasterKeyVault : MasterKeyVault {
    private val ref = MutableStateFlow<MasterKey?>(null)
    private val unlocked = MutableStateFlow(false)
    override val isUnlocked: StateFlow<Boolean> get() = unlocked
    override fun set(masterKey: MasterKey) { ref.value = masterKey; unlocked.value = true }
    override fun get(): MasterKey? = ref.value
    override fun clear() { ref.value = null; unlocked.value = false }
}

private class BatchFakePendingUploadDao : PendingUploadDao {
    private val rows = mutableMapOf<String, PendingUploadEntity>()
    override suspend fun upsert(entity: PendingUploadEntity) { rows[entity.uploadId] = entity }
    override suspend fun findById(uploadId: String): PendingUploadEntity? = rows[uploadId]
    override suspend fun findByFileId(fileId: String): PendingUploadEntity? =
        rows.values.filter { it.fileId == fileId }.maxByOrNull { it.createdAt }
    override suspend fun findAll(): List<PendingUploadEntity> = rows.values.sortedBy { it.createdAt }
    override suspend fun findAllByStatus(status: String): List<PendingUploadEntity> =
        rows.values.filter { it.status == status }.sortedBy { it.createdAt }
    override suspend fun findAllWithBaseVersionId(): List<PendingUploadEntity> =
        rows.values.filter { it.baseVersionId != null }
    override fun observeAll(): kotlinx.coroutines.flow.Flow<List<PendingUploadEntity>> =
        kotlinx.coroutines.flow.flowOf(rows.values.sortedBy { it.createdAt })
    override suspend fun setLastSuccessfulChunk(uploadId: String, index: Int) {
        rows[uploadId] = rows[uploadId]!!.copy(lastSuccessfulChunk = index)
    }
    override suspend fun setLastErrorCode(uploadId: String, code: String?) {
        rows[uploadId] = rows[uploadId]!!.copy(lastErrorCode = code)
    }
    override suspend fun setStatus(uploadId: String, status: String) {
        rows[uploadId]?.let { rows[uploadId] = it.copy(status = status) }
    }
    override suspend fun delete(uploadId: String) { rows.remove(uploadId) }
}

private class BatchFakeDeviceInfoProvider : DeviceInfoProvider {
    override fun getDeviceInfo(): DeviceInfo =
        DeviceInfo(
            deviceName = "TestDevice",
            osVersion = "Test 1.0",
            platformName = "Test",
        )
}

private class BatchFakeBackgroundUploadScheduler : BackgroundUploadScheduler {
    val enqueueCalls = mutableListOf<String>()
    val cancelCalls = mutableListOf<String>()
    var cancelAllUploadsCallCount: Int = 0
        private set
    var throwOnEnqueueFor: String? = null

    override suspend fun enqueueUpload(uploadId: String) {
        if (uploadId == throwOnEnqueueFor) error("simulated scheduler failure for $uploadId")
        enqueueCalls += uploadId
    }

    override suspend fun cancelUpload(uploadId: String) {
        cancelCalls += uploadId
    }

    override suspend fun cancelAllUploads() {
        cancelAllUploadsCallCount++
    }

    override suspend fun enqueueExternalEditUpload(
        existingFileId: String,
        tempFilePath: String,
        baseVersionId: String,
    ) = Unit

    override suspend fun rescheduleActiveWork() = Unit
}

private class BatchFakeUploadApiService : UploadApiService(io.ktor.client.HttpClient { }) {
    var initiateResponseQueue: MutableList<Result<InitiateUploadResponse, DataError>> = mutableListOf()
    var completeResponse: Result<CompleteUploadDto, DataError> = Result.Failure(DataError.Remote.UNKNOWN)
    var statusResponse: Result<UploadStatusDto, DataError.Remote> = Result.Failure(DataError.Remote.UNKNOWN)
    var chunkResponseQueue: MutableList<Result<ChunkDto, DataError>> = mutableListOf()

    val initiateRequests = mutableListOf<InitiateUploadRequest>()
    val chunkUploads = mutableListOf<Pair<Int, ByteArray>>()
    val completeRequests = mutableListOf<CompleteUploadRequest>()

    override suspend fun initiate(request: InitiateUploadRequest): Result<InitiateUploadResponse, DataError> {
        initiateRequests += request
        return if (initiateResponseQueue.isNotEmpty()) {
            initiateResponseQueue.removeAt(0)
        } else {
            Result.Failure(DataError.Remote.UNKNOWN)
        }
    }

    override suspend fun putChunk(
        uploadId: String,
        chunkIndex: Int,
        encryptedBytes: ByteArray,
        chunkChecksumHex: String,
    ): Result<ChunkDto, DataError> {
        chunkUploads += chunkIndex to encryptedBytes
        if (chunkResponseQueue.isNotEmpty()) return chunkResponseQueue.removeAt(0)
        return Result.Success(ChunkDto(chunkIndex, chunkIndex + 1, chunkIndex))
    }

    override suspend fun status(uploadId: String): Result<UploadStatusDto, DataError.Remote> = statusResponse

    override suspend fun complete(
        uploadId: String,
        request: CompleteUploadRequest,
    ): Result<CompleteUploadDto, DataError> {
        completeRequests += request
        return completeResponse
    }

    override suspend fun cancel(uploadId: String): com.plcoding.foldio.core.domain.util.EmptyResult<DataError.Remote> =
        Result.Success(Unit)
}

/** Quiet conflict-repo stand-in for batch tests — `uploadBatch` doesn't
 *  trigger D2 Path II. Every member returns a benign success. */
private object BatchNoOpConflictRepository : com.plcoding.foldio.conflicts.domain.ConflictRepository {
    override suspend fun upsertConflict(conflict: com.plcoding.foldio.conflicts.domain.ConflictRecord) = Unit
    override suspend fun deleteConflict(fileId: String) = Unit
    override fun observeConflicts() =
        kotlinx.coroutines.flow.flowOf(emptyList<com.plcoding.foldio.conflicts.domain.ConflictRecord>())
    override suspend fun keepMine(fileId: String) = Result.Success(Unit)
    override suspend fun discardLocal(fileId: String) = Result.Success(Unit)
    override suspend fun saveAsNew(fileId: String) = Result.Success(Unit)
    override suspend fun synthesizeDeletedElsewhere(fileId: String) =
        Result.Success(com.plcoding.foldio.conflicts.domain.ConflictStatus.NO_CONFLICT)
    override suspend fun recordEditEditConflict(
        fileId: String,
        theirsVersionId: String,
        mineVersionId: String?,
        mineDeviceName: String?,
        theirsDeviceName: String?,
        mineSizeBytes: Long?,
        theirsSizeBytes: Long?,
    ) = Result.Success(Unit)
}
