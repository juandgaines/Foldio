package com.plcoding.foldio.conflicts.data

import com.plcoding.foldio.core.database.ConflictDao
import com.plcoding.foldio.core.database.ConflictEntity
import com.plcoding.foldio.conflicts.domain.ConflictResolutionError
import com.plcoding.foldio.core.domain.crypto.MasterKey
import com.plcoding.foldio.core.domain.crypto.MasterKeyVault
import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.Result
import com.plcoding.foldio.sync.data.fakes.NoOpLogger
import com.plcoding.foldio.upload.domain.BackgroundUploadScheduler
import com.plcoding.foldio.upload.domain.BatchUploadEntry
import com.plcoding.foldio.upload.domain.PendingUpload
import com.plcoding.foldio.upload.domain.PendingUploadQuery
import com.plcoding.foldio.upload.domain.PreservedTempDecoder
import com.plcoding.foldio.upload.domain.SourceFile
import com.plcoding.foldio.upload.domain.UploadError
import com.plcoding.foldio.upload.domain.UploadProgress
import com.plcoding.foldio.upload.domain.UploadRepository
import com.plcoding.foldio.filemanagement.domain.Item
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * ADR-025 + fix-loop 1r — Keep Mine routes through
 * `UploadRepository.upload(...)` with `overwrite = true`, the same
 * `fileId`, and `baseVersionId = conflict.theirsVersionId` (server's
 * current at conflict-detect time). `overwrite=true` skips the OCC check
 * on `/initiate`, but `baseVersionId` is still required at `/complete`
 * for the version-chain metadata. The preserved temp blob is decrypted
 * first via [PreservedTempDecoder].
 */
class ConflictRepositoryKeepMineTest {

    private val fileId = "f-1"
    private val plaintext = "hello".encodeToByteArray()

    private val pendingQuery = RecordingPendingUploadQuery().apply {
        rows[fileId] = pending(fileId)
    }
    private val conflictDao = RecordingConflictDao().apply {
        rows[fileId] = ConflictEntity(
            fileId = fileId,
            mineVersionId = "v-mine",
            theirsVersionId = "v-theirs",
            detectionKind = "EDIT_EDIT",
            kind = null,
            status = "DETECTED",
            detectedAt = "2026-06-03T00:00:00Z",
            mineDeviceName = null,
            theirsDeviceName = null,
            mineSizeBytes = null,
            theirsSizeBytes = null,
        )
    }
    private val uploadRepo = RecordingUploadRepository().apply {
        nextUploadResult = Result.Success("upload-id-1")
    }
    private val scheduler = NoOpBackgroundUploadScheduler
    private val decoder = StaticPreservedTempDecoder(plaintext)
    private val vault = AlwaysUnlockedVault()
    private val deviceIdProvider = FakeDeviceIdProvider

    private val repo = ConflictRepositoryImpl(
        dao = conflictDao,
        pendingUploads = pendingQuery,
        uploadRepository = uploadRepo,
        scheduler = scheduler,
        preservedTempDecoder = decoder,
        masterKeyVault = vault,
        deviceIdProvider = deviceIdProvider,
        logger = NoOpLogger,
    )

    @Test
    fun `keepMine reads preserved temp and calls upload with overwrite true`() = runTest {
        val result = repo.keepMine(fileId)
        assertIs<Result.Success<Unit>>(result)

        // The upload call must use the SAME fileId, overwrite=true, and
        // baseVersionId == the conflict's theirsVersionId (the server's
        // current at conflict-detect time — required at /complete per
        // fix-loop 1r). No keepBothToken.
        val call = uploadRepo.uploadCalls.single()
        assertEquals(fileId, call.existingFileId, "Keep Mine targets the same fileId")
        assertEquals(true, call.overwrite, "Keep Mine must set overwrite=true")
        assertEquals(
            "v-theirs",
            call.baseVersionId,
            "Keep Mine sends the conflict's theirsVersionId as baseVersionId (fix-loop 1r)",
        )
        assertNull(call.keepBothToken, "Keep Mine must NOT carry a keepBothToken")
        // Decoder was consulted exactly once for the preserved temp.
        assertEquals(1, decoder.calls.size, "Keep Mine decrypts the preserved temp once")
        // Conflict row + pending row are torn down after a successful upload
        // enqueue (cancelPendingUploadFor goes through uploadRepository.cancel,
        // which the fake nukes by uploadId).
        assertNull(conflictDao.rows[fileId], "conflict row must be deleted on success")
    }

    @Test
    fun `keepMine missing pending row maps to LocalSourceMissing`() = runTest {
        pendingQuery.rows.clear()
        val result = repo.keepMine(fileId)
        assertIs<Result.Failure<*>>(result)
        assertEquals(ConflictResolutionError.LocalSourceMissing, result.error)
    }

    @Test
    fun `keepMine locked vault maps to LocalSourceMissing`() = runTest {
        vault.set(null)
        val result = repo.keepMine(fileId)
        assertIs<Result.Failure<*>>(result)
        assertEquals(ConflictResolutionError.LocalSourceMissing, result.error)
    }

    @Test
    fun `keepMine decoder failure maps to LocalSourceMissing`() = runTest {
        decoder.returnNull = true
        val result = repo.keepMine(fileId)
        assertIs<Result.Failure<*>>(result)
        assertEquals(ConflictResolutionError.LocalSourceMissing, result.error)
        assertTrue(uploadRepo.uploadCalls.isEmpty(), "must not call upload when decryption fails")
    }

    @Test
    fun `keepMine upload Network failure maps to ConflictResolutionError Network`() = runTest {
        uploadRepo.nextUploadResult =
            Result.Failure(UploadError.Network(DataError.Remote.SERVER_ERROR))
        val result = repo.keepMine(fileId)
        assertIs<Result.Failure<*>>(result)
        assertEquals(ConflictResolutionError.Network, result.error)
    }

    private fun pending(fileId: String): PendingUpload = PendingUpload(
        uploadId = "u-$fileId",
        fileId = fileId,
        baseVersionId = "v-base",
        parentId = "parent-x",
        displayName = "report.pdf",
        mimeType = "application/pdf",
        plaintextSize = plaintext.size.toLong(),
        wrappedDek = "wrapped-dek-test",
        temporaryCipherFilePath = "/tmp/$fileId.bin",
        chunkSize = 5_242_880,
        chunkCount = 1,
    )
}

// region Fakes shared with ConflictRepositorySaveAsNewTempTest -------------

internal class RecordingPendingUploadQuery : PendingUploadQuery {
    val rows: MutableMap<String, PendingUpload> = mutableMapOf()

    override suspend fun findByFileId(fileId: String): PendingUpload? = rows[fileId]
    override suspend fun findAllWithBaseVersionId(): List<PendingUpload> =
        rows.values.filter { it.baseVersionId != null }
    override suspend fun findByUploadId(uploadId: String): PendingUpload? =
        rows.values.firstOrNull { it.uploadId == uploadId }
}

internal class RecordingConflictDao : ConflictDao {
    val rows: MutableMap<String, ConflictEntity> = mutableMapOf()
    override suspend fun upsert(entity: ConflictEntity) { rows[entity.fileId] = entity }
    override suspend fun delete(fileId: String) { rows.remove(fileId) }
    override fun observeAll(): Flow<List<ConflictEntity>> = flowOf(rows.values.toList())
    override suspend fun findByFileId(fileId: String): ConflictEntity? = rows[fileId]
}

internal data class UploadCall(
    val parentId: String?,
    val baseVersionId: String?,
    val keepBothToken: String?,
    val existingFileId: String?,
    val overwrite: Boolean,
    val displayName: String,
    val mimeType: String,
    val length: Long,
)

internal class RecordingUploadRepository : UploadRepository {
    val uploadCalls = mutableListOf<UploadCall>()
    var nextUploadResult: Result<String, UploadError> = Result.Success("upload-id")
    val cancelCalls = mutableListOf<String>()

    override suspend fun upload(
        source: SourceFile,
        parentId: String?,
        baseVersionId: String?,
        keepBothToken: String?,
        existingFileId: String?,
        overwrite: Boolean,
    ): Result<String, UploadError> {
        uploadCalls += UploadCall(
            parentId = parentId,
            baseVersionId = baseVersionId,
            keepBothToken = keepBothToken,
            existingFileId = existingFileId,
            overwrite = overwrite,
            displayName = source.displayName,
            mimeType = source.mimeType,
            length = source.length,
        )
        return nextUploadResult
    }

    override suspend fun uploadBatch(
        sources: List<SourceFile>,
        parentId: String?,
        onEachEnqueued: suspend (BatchUploadEntry) -> Unit,
    ): Result<List<BatchUploadEntry>, UploadError> = Result.Success(emptyList())

    override suspend fun resume(uploadId: String): Result<Item, UploadError> =
        Result.Failure(UploadError.SessionExpired)

    override suspend fun resumeUpload(
        uploadId: String,
        masterKey: MasterKey,
    ): Result<Item, UploadError> = Result.Failure(UploadError.SessionExpired)

    override suspend fun uploadExternalEdit(
        source: SourceFile,
        parentId: String?,
        baseVersionId: String,
        existingFileId: String,
        dek: ByteArray,
        wrappedDek: String,
    ): Result<String, UploadError> = Result.Success("ext-edit")

    override suspend fun reinitiate(uploadId: String): Result<String, UploadError> =
        Result.Success("reinit-id")

    override suspend fun clearErrorCode(uploadId: String) = Unit

    override suspend fun cancel(uploadId: String): Result<Unit, UploadError> {
        cancelCalls += uploadId
        return Result.Success(Unit)
    }

    override suspend fun listActiveUploads():
        Result<List<com.plcoding.foldio.upload.domain.ActiveUpload>, DataError> =
        Result.Success(emptyList())

    override suspend fun cancelRemote(uploadId: String): Result<Unit, UploadError> =
        Result.Success(Unit)

    override suspend fun cancelAllUploads() = Unit
    override fun observeProgress(correlationId: String): Flow<UploadProgress> = emptyFlow()
}

internal object NoOpBackgroundUploadScheduler : BackgroundUploadScheduler {
    override suspend fun enqueueUpload(uploadId: String) = Unit
    override suspend fun cancelUpload(uploadId: String) = Unit
    override suspend fun cancelAllUploads() = Unit
    override suspend fun enqueueExternalEditUpload(
        existingFileId: String,
        tempFilePath: String,
        baseVersionId: String,
    ) = Unit
    override suspend fun rescheduleActiveWork() = Unit
}

internal class StaticPreservedTempDecoder(
    private val plaintext: ByteArray,
) : PreservedTempDecoder {
    val calls = mutableListOf<PendingUpload>()
    var returnNull: Boolean = false
    override suspend fun decryptPreservedTemp(
        row: PendingUpload,
        masterKey: MasterKey,
    ): ByteArray? {
        calls += row
        return if (returnNull) null else plaintext
    }
}

internal class AlwaysUnlockedVault : MasterKeyVault {
    private var ref: MasterKey? = MasterKey(ByteArray(32) { it.toByte() })
    private val unlocked = kotlinx.coroutines.flow.MutableStateFlow(true)
    override val isUnlocked: kotlinx.coroutines.flow.StateFlow<Boolean> get() = unlocked
    override fun set(masterKey: MasterKey) {
        ref = masterKey
        unlocked.value = true
    }
    fun set(masterKey: MasterKey?) {
        ref = masterKey
        unlocked.value = masterKey != null
    }
    override fun get(): MasterKey? = ref
    override fun clear() {
        ref = null
        unlocked.value = false
    }
}

internal object FakeDeviceIdProvider : com.plcoding.foldio.core.data.network.DeviceIdProvider {
    override val platform: com.plcoding.foldio.core.domain.DevicePlatform =
        com.plcoding.foldio.core.domain.DevicePlatform.ANDROID
    override fun deviceId(): String = "test-device-id"
}

// endregion
