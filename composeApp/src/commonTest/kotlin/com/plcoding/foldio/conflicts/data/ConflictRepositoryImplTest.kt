package com.plcoding.foldio.conflicts.data

import com.plcoding.foldio.conflicts.data.database.ConflictDao
import com.plcoding.foldio.conflicts.data.database.ConflictEntity
import com.plcoding.foldio.conflicts.domain.ConflictResolutionError
import com.plcoding.foldio.core.domain.crypto.MasterKey
import com.plcoding.foldio.core.domain.storage.StorageUsage
import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.EmptyResult
import com.plcoding.foldio.core.domain.util.Result
import com.plcoding.foldio.downloads.domain.DownloadCacheStore
import com.plcoding.foldio.downloads.domain.FileContentResolver
import com.plcoding.foldio.filemanagement.domain.BatchOperationHandle
import com.plcoding.foldio.filemanagement.domain.BatchOperationStatus
import com.plcoding.foldio.filemanagement.domain.CopyOutcome
import com.plcoding.foldio.filemanagement.domain.FileKind
import com.plcoding.foldio.filemanagement.domain.FileRepository
import com.plcoding.foldio.filemanagement.domain.FolderCopyStatus
import com.plcoding.foldio.filemanagement.domain.Item
import com.plcoding.foldio.filemanagement.domain.PaginatedItems
import com.plcoding.foldio.filemanagement.domain.SortBy
import com.plcoding.foldio.filemanagement.domain.SortOrder
import com.plcoding.foldio.sync.data.fakes.NoOpLogger
import com.plcoding.foldio.upload.domain.BackgroundUploadScheduler
import com.plcoding.foldio.upload.domain.BatchUploadEntry
import com.plcoding.foldio.upload.domain.PendingUpload
import com.plcoding.foldio.upload.domain.PendingUploadQuery
import com.plcoding.foldio.upload.domain.SourceFile
import com.plcoding.foldio.upload.domain.UploadError
import com.plcoding.foldio.upload.domain.UploadProgress
import com.plcoding.foldio.upload.domain.UploadRepository
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import androidx.paging.PagingData
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Regression coverage for EXT-004 — `discardLocal` cache wipe was dead code in
 * Round 1 because `baseVersionId` was re-queried AFTER `cancelPendingUploadFor`
 * had already deleted the `pending_uploads` row. The fix captures
 * `baseVersionId` BEFORE the cancel, mirroring the order `saveAsNew` already
 * uses.
 */
class ConflictRepositoryImplTest {

    @Test
    fun `discardLocal wipes cached envelope for the pending upload's baseVersionId`() = runTest {
        val fileId = "f1"
        val baseVersionId = "v1"

        val pendingQuery = RecordingPendingUploadQuery().apply {
            rows[fileId] = pendingRow(uploadId = "u1", fileId = fileId, baseVersionId = baseVersionId)
        }
        val conflictDao = RecordingConflictDao().apply {
            rows[fileId] = ConflictEntity(
                fileId = fileId,
                mineVersionId = null,
                theirsVersionId = null,
                detectionKind = "DELETED_ELSEWHERE",
                kind = null,
                status = "DETECTED",
                detectedAt = "2026-06-02T00:00:00Z",
                mineDeviceName = null,
                theirsDeviceName = null,
                mineSizeBytes = null,
                theirsSizeBytes = null,
            )
        }
        val cache = RecordingDownloadCacheStore().apply {
            // Seed the envelope that discardLocal must remove.
            store["$fileId|$baseVersionId"] = byteArrayOf(0x42)
        }
        val repo = newRepository(
            pendingQuery = pendingQuery,
            conflictDao = conflictDao,
            downloadCacheStore = cache,
        )

        val result = repo.discardLocal(fileId)

        assertIs<Result.Success<Unit>>(result)
        assertNull(pendingQuery.rows[fileId], "pending row must be deleted")
        assertNull(conflictDao.rows[fileId], "conflict row must be deleted")
        assertTrue(
            cache.deletedKeys.contains(fileId to baseVersionId),
            "cache delete must run with the captured baseVersionId; got=${cache.deletedKeys}",
        )
        assertNull(
            cache.store["$fileId|$baseVersionId"],
            "cached envelope must be gone after discardLocal",
        )
    }

    @Test
    fun `discardLocal is a no-op on cache when pending upload has no baseVersionId`() = runTest {
        // A brand-new pending upload (no baseVersionId) has nothing to wipe —
        // make sure we don't fabricate a delete call.
        val fileId = "f2"
        val pendingQuery = RecordingPendingUploadQuery().apply {
            rows[fileId] = pendingRow(uploadId = "u2", fileId = fileId, baseVersionId = null)
        }
        val conflictDao = RecordingConflictDao()
        val cache = RecordingDownloadCacheStore()
        val repo = newRepository(
            pendingQuery = pendingQuery,
            conflictDao = conflictDao,
            downloadCacheStore = cache,
        )

        val result = repo.discardLocal(fileId)

        assertIs<Result.Success<Unit>>(result)
        assertTrue(cache.deletedKeys.isEmpty(), "no cache delete should run when baseVersionId is null")
    }

    private fun newRepository(
        pendingQuery: RecordingPendingUploadQuery,
        conflictDao: ConflictDao,
        downloadCacheStore: DownloadCacheStore,
        deviceIdProvider: com.plcoding.foldio.core.data.network.DeviceIdProvider = FakeDeviceIdProvider,
        clock: kotlin.time.Clock = kotlin.time.Clock.System,
    ): ConflictRepositoryImpl = ConflictRepositoryImpl(
        dao = conflictDao,
        conflictApiService = ConflictApiService(
            // discardLocal does NOT issue any network call — the engine is a
            // safety net that fails loudly if a future regression ever made
            // discardLocal hit the wire.
            httpClient = HttpClient(MockEngine { respond("") }),
        ),
        pendingUploads = pendingQuery,
        // After EXT-007 the belt-and-braces `pendingUploadDao.delete` in
        // cancelPendingUploadFor is gone; row removal happens only via
        // UploadRepository.cancel. The fake mirrors that contract so the
        // assertion `pending row must be deleted` still passes.
        uploadRepository = DeletingPendingNoOpUploadRepository(pendingQuery),
        scheduler = NoOpScheduler,
        fileContentResolver = NoOpFileContentResolver,
        downloadCacheStore = downloadCacheStore,
        fileRepository = NoOpFileRepository,
        deviceIdProvider = deviceIdProvider,
        logger = NoOpLogger,
        clock = clock,
    )

    // -------- D2 synthesizeDeletedElsewhere coverage (Path X / II / III shared) --------

    @Test
    fun `synthesizeDeletedElsewhere upserts row when pending update-upload exists`() = runTest {
        val fileId = "f-d2"
        val pendingQuery = RecordingPendingUploadQuery().apply {
            rows[fileId] = pendingRow(uploadId = "u-d2", fileId = fileId, baseVersionId = "v-base")
                .copy(plaintextSize = 999L)
        }
        val conflictDao = RecordingConflictDao()
        val repo = newRepository(
            pendingQuery = pendingQuery,
            conflictDao = conflictDao,
            downloadCacheStore = RecordingDownloadCacheStore(),
        )

        val result = repo.synthesizeDeletedElsewhere(fileId)

        assertIs<Result.Success<com.plcoding.foldio.conflicts.domain.ConflictStatus>>(result)
        assertEquals(com.plcoding.foldio.conflicts.domain.ConflictStatus.CONFLICT, result.data)

        val row = conflictDao.rows[fileId] ?: error("row must be upserted")
        assertEquals("v-base", row.mineVersionId)
        // detectionKind is the persisted wire value for Detection.DeletedElsewhere.
        assertEquals(
            com.plcoding.foldio.conflicts.domain.ConflictRecord.DETECTION_DELETED_ELSEWHERE,
            row.detectionKind,
        )
        assertEquals(com.plcoding.foldio.conflicts.domain.ConflictRecord.STATUS_DETECTED, row.status)
        assertEquals(999L, row.mineSizeBytes)
        assertNull(row.theirsSizeBytes, "no `theirs` side in a DeletedElsewhere conflict")
        assertNull(row.theirsVersionId)
        // EXT-014 — the D2 synthesis path persists the structured platform
        // identifier on `minePlatform` rather than generating a hardcoded
        // English `mineDeviceName` string. `FakeDeviceIdProvider` reports
        // ANDROID, so the persisted value must be "ANDROID" (the enum's
        // `.name`-encoded form). `mineDeviceName` must remain null — its
        // non-null shape is reserved for the D1 wire-string path.
        assertNull(row.mineDeviceName, "D2 row must not carry a hardcoded English label")
        assertEquals(
            com.plcoding.foldio.core.domain.DevicePlatform.ANDROID.name,
            row.minePlatform,
            "D2 synthesis must stamp the structured platform identifier",
        )
    }

    @Test
    fun `synthesizeDeletedElsewhere returns NO_CONFLICT when pending row is a new-file upload`() = runTest {
        // baseVersionId == null → not a D2 race; the upload was creating a
        // brand-new file. Skip without writing a row.
        val fileId = "f-new"
        val pendingQuery = RecordingPendingUploadQuery().apply {
            rows[fileId] = pendingRow(uploadId = "u-new", fileId = fileId, baseVersionId = null)
        }
        val conflictDao = RecordingConflictDao()
        val repo = newRepository(
            pendingQuery = pendingQuery,
            conflictDao = conflictDao,
            downloadCacheStore = RecordingDownloadCacheStore(),
        )

        val result = repo.synthesizeDeletedElsewhere(fileId)

        assertIs<Result.Success<com.plcoding.foldio.conflicts.domain.ConflictStatus>>(result)
        assertEquals(com.plcoding.foldio.conflicts.domain.ConflictStatus.NO_CONFLICT, result.data)
        assertNull(conflictDao.rows[fileId], "no row may be upserted")
    }

    @Test
    fun `synthesizeDeletedElsewhere returns NO_CONFLICT when no pending row exists`() = runTest {
        val conflictDao = RecordingConflictDao()
        val repo = newRepository(
            pendingQuery = RecordingPendingUploadQuery(),
            conflictDao = conflictDao,
            downloadCacheStore = RecordingDownloadCacheStore(),
        )

        val result = repo.synthesizeDeletedElsewhere("f-missing")

        assertIs<Result.Success<com.plcoding.foldio.conflicts.domain.ConflictStatus>>(result)
        assertEquals(com.plcoding.foldio.conflicts.domain.ConflictStatus.NO_CONFLICT, result.data)
        assertNull(conflictDao.rows["f-missing"])
    }

    @Test
    fun `synthesizeDeletedElsewhere rethrows CancellationException`() = runTest {
        val fileId = "f-cancel"
        val pendingQuery = object : PendingUploadQuery {
            override suspend fun findByFileId(fileId: String): PendingUpload? {
                throw kotlinx.coroutines.CancellationException("cancel")
            }
            override suspend fun findAllWithBaseVersionId(): List<PendingUpload> = emptyList()
        }
        val repo = newRepository(
            pendingQuery = RecordingPendingUploadQuery(), // unused — we pass our own below
            conflictDao = RecordingConflictDao(),
            downloadCacheStore = RecordingDownloadCacheStore(),
        ).let {
            // Rebuild with the throwing query — the helper only takes a
            // RecordingPendingUploadQuery for the existing tests.
            ConflictRepositoryImpl(
                dao = RecordingConflictDao(),
                conflictApiService = ConflictApiService(
                    httpClient = HttpClient(MockEngine { respond("") }),
                ),
                pendingUploads = pendingQuery,
                uploadRepository = DeletingPendingNoOpUploadRepository(RecordingPendingUploadQuery()),
                scheduler = NoOpScheduler,
                fileContentResolver = NoOpFileContentResolver,
                downloadCacheStore = RecordingDownloadCacheStore(),
                fileRepository = NoOpFileRepository,
                deviceIdProvider = FakeDeviceIdProvider,
                logger = NoOpLogger,
            )
        }

        var caught: Throwable? = null
        try {
            repo.synthesizeDeletedElsewhere(fileId)
        } catch (e: kotlinx.coroutines.CancellationException) {
            caught = e
        }
        assertTrue(
            caught is kotlinx.coroutines.CancellationException,
            "CancellationException must propagate, not be mapped to Result.Failure",
        )
    }
}

// region Fakes — recording variants where the test asserts on call ordering / set

/** PendingUploadQuery backed by an in-memory map keyed by fileId.
 *  The fake also exposes `delete(uploadId)` so the test's
 *  DeletingPendingNoOpUploadRepository can mirror real
 *  UploadRepositoryImpl.cancel — which unconditionally clears the
 *  pending_uploads row. The interface itself only exposes findByFileId. */
private class RecordingPendingUploadQuery : PendingUploadQuery {
    val rows: MutableMap<String, PendingUpload> = mutableMapOf()

    override suspend fun findByFileId(fileId: String): PendingUpload? = rows[fileId]

    override suspend fun findAllWithBaseVersionId(): List<PendingUpload> =
        rows.values.filter { it.baseVersionId != null }

    /** Simulates UploadRepository.cancel deleting the row by uploadId. */
    fun deleteByUploadId(uploadId: String) {
        val target = rows.values.firstOrNull { it.uploadId == uploadId } ?: return
        rows.remove(target.fileId)
    }
}

/** ConflictDao that records upserts and deletes for assertion. */
private class RecordingConflictDao : ConflictDao {
    val rows: MutableMap<String, ConflictEntity> = mutableMapOf()

    override suspend fun upsert(entity: ConflictEntity) {
        rows[entity.fileId] = entity
    }

    override suspend fun delete(fileId: String) {
        rows.remove(fileId)
    }

    override fun observeAll(): Flow<List<ConflictEntity>> = flowOf(rows.values.toList())
}

/** DownloadCacheStore fake that records every (fileId, versionId) passed to [delete]. */
private class RecordingDownloadCacheStore : DownloadCacheStore {
    val store: MutableMap<String, ByteArray> = mutableMapOf()
    val deletedKeys: MutableList<Pair<String, String>> = mutableListOf()

    override suspend fun write(fileId: String, versionId: String, envelope: ByteArray): String {
        store[key(fileId, versionId)] = envelope
        return "file://test/$fileId-$versionId"
    }

    override suspend fun read(fileId: String, versionId: String): ByteArray? =
        store[key(fileId, versionId)]

    override suspend fun size(fileId: String, versionId: String): Long? =
        store[key(fileId, versionId)]?.size?.toLong()

    override suspend fun delete(fileId: String, versionId: String) {
        deletedKeys += fileId to versionId
        store.remove(key(fileId, versionId))
    }

    private fun key(fileId: String, versionId: String) = "$fileId|$versionId"
}

private fun pendingRow(
    uploadId: String,
    fileId: String,
    baseVersionId: String?,
): PendingUpload = PendingUpload(
    uploadId = uploadId,
    fileId = fileId,
    baseVersionId = baseVersionId,
    parentId = null,
    displayName = "x.txt",
    mimeType = "text/plain",
    plaintextSize = 1L,
)

// endregion

// region NoOp dependencies — discardLocal never touches these on the success path

/** UploadRepository that mirrors the production `cancel` contract by removing
 *  the row from the recording PendingUploadQuery on cancel(uploadId). All
 *  other methods are no-ops/failures — discardLocal's success path never
 *  exercises them. */
private class DeletingPendingNoOpUploadRepository(
    private val pendingQuery: RecordingPendingUploadQuery,
) : UploadRepository {
    private val unknownNetwork = UploadError.Network(DataError.Remote.UNKNOWN)

    override suspend fun upload(
        source: SourceFile,
        parentId: String?,
        baseVersionId: String?,
        keepBothToken: String?,
        existingFileId: String?,
    ): Result<String, UploadError> = Result.Failure(unknownNetwork)

    override suspend fun uploadBatch(
        sources: List<SourceFile>,
        parentId: String?,
        onEachEnqueued: suspend (BatchUploadEntry) -> Unit,
    ): Result<List<BatchUploadEntry>, UploadError> = Result.Failure(unknownNetwork)

    override suspend fun resume(uploadId: String): Result<Item, UploadError> =
        Result.Failure(unknownNetwork)

    override suspend fun resumeUpload(
        uploadId: String,
        masterKey: MasterKey,
    ): Result<Item, UploadError> = Result.Failure(unknownNetwork)

    override suspend fun uploadExternalEdit(
        source: SourceFile,
        parentId: String?,
        baseVersionId: String,
        existingFileId: String,
        masterKey: MasterKey,
    ): Result<String, UploadError> = Result.Failure(unknownNetwork)

    override suspend fun reinitiate(uploadId: String): Result<String, UploadError> =
        Result.Failure(unknownNetwork)

    override suspend fun clearErrorCode(uploadId: String) = Unit

    /** discardLocal -> cancelPendingUploadFor -> uploadRepository.cancel: must succeed AND
     *  must remove the pending row (mirroring production semantics — see
     *  UploadRepositoryImpl.cancel where pendingUploadDao.delete is called
     *  unconditionally inside the withContext block). */
    override suspend fun cancel(uploadId: String): Result<Unit, UploadError> {
        pendingQuery.deleteByUploadId(uploadId)
        return Result.Success(Unit)
    }

    override suspend fun cancelAllUploads() = Unit

    override fun observeProgress(correlationId: String): Flow<UploadProgress> = emptyFlow()
}

private object NoOpScheduler : BackgroundUploadScheduler {
    override suspend fun enqueueUpload(uploadId: String) = Unit
    override suspend fun cancelUpload(uploadId: String) = Unit
    override suspend fun cancelAllUploads() = Unit
    override suspend fun enqueueExternalEditUpload(
        existingFileId: String,
        tempFilePath: String,
        baseVersionId: String,
    ) = Unit
}

private object NoOpFileContentResolver : FileContentResolver {
    override suspend fun loadPlaintext(
        fileId: String,
        versionId: String,
    ): Result<ByteArray, DataError> = Result.Failure(DataError.Remote.UNKNOWN)
}

private object NoOpFileRepository : FileRepository {
    override fun pagedItems(
        parentId: String?,
        sortBy: SortBy,
        sortOrder: SortOrder,
        kindFilter: FileKind?,
        filesOnly: Boolean,
    ): Flow<PagingData<Item>> = flowOf(PagingData.empty())

    override fun searchPaged(query: String, parentId: String?) = flowOf(PagingData.empty<Item>())
    override fun pagedRecents() = flowOf(PagingData.empty<Item>())

    override suspend fun getItems(parentId: String?, cursor: String?, limit: Int) =
        Result.Failure(DataError.Remote.UNKNOWN)

    override fun observeFolderChildren(parentId: String?) = flowOf(emptyList<Item>())

    override suspend fun getItem(id: String) = Result.Failure(DataError.Remote.UNKNOWN)
    override suspend fun getCachedItem(id: String): Item? = null
    override suspend fun getRecents(limit: Int) = Result.Failure(DataError.Remote.UNKNOWN)
    override suspend fun getStorageUsage(): Result<StorageUsage, DataError> =
        Result.Failure(DataError.Remote.UNKNOWN)

    override suspend fun createFolder(name: String, parentId: String?) =
        Result.Failure(DataError.Remote.UNKNOWN)

    override suspend fun renameItem(id: String, name: String, baseVersionId: String?) =
        Result.Failure(DataError.Remote.UNKNOWN)

    override suspend fun moveItem(id: String, targetParentId: String, baseVersionId: String?) =
        Result.Failure(DataError.Remote.UNKNOWN)

    override suspend fun deleteItem(id: String): EmptyResult<DataError> =
        Result.Failure(DataError.Remote.UNKNOWN)

    override suspend fun batchDeleteAsync(itemIds: List<String>): Result<BatchOperationHandle, DataError> =
        Result.Failure(DataError.Remote.UNKNOWN)

    override suspend fun batchMoveAsync(
        itemIds: List<String>,
        targetParentId: String?,
    ): Result<BatchOperationHandle, DataError> = Result.Failure(DataError.Remote.UNKNOWN)

    override suspend fun pollBatchDeleteStatus(operationId: String): Result<BatchOperationStatus, DataError> =
        Result.Failure(DataError.Remote.UNKNOWN)

    override suspend fun pollBatchMoveStatus(operationId: String): Result<BatchOperationStatus, DataError> =
        Result.Failure(DataError.Remote.UNKNOWN)

    override suspend fun copyFile(
        sourceFileId: String,
        sourceVersionId: String?,
        parentId: String?,
        name: String?,
    ): Result<CopyOutcome, DataError> = Result.Failure(DataError.Remote.UNKNOWN)

    override suspend fun pollCopyAsyncStatus(operationId: String): Result<FolderCopyStatus, DataError> =
        Result.Failure(DataError.Remote.UNKNOWN)

    override suspend fun countChildren(parentId: String): Int = 0
    override suspend fun invalidateItem(itemId: String) = Unit
    override suspend fun refreshItem(itemId: String): Result<Item, DataError> =
        Result.Failure(DataError.Remote.UNKNOWN)

    override suspend fun invalidateAll() = Unit
}

/** Test [com.plcoding.foldio.core.data.network.DeviceIdProvider] returning the
 *  ANDROID platform — the synthesizeDeletedElsewhere helper reads
 *  `platform` to stamp the persisted `ConflictRecord.minePlatform` field
 *  (EXT-014 — replaces the previous wireValue-string-derived label). */
private object FakeDeviceIdProvider : com.plcoding.foldio.core.data.network.DeviceIdProvider {
    override val platform: com.plcoding.foldio.core.domain.DevicePlatform =
        com.plcoding.foldio.core.domain.DevicePlatform.ANDROID
    override fun deviceId(): String = "test-device-id"
}

// endregion
