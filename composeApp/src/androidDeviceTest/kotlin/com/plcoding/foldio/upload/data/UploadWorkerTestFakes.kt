package com.plcoding.foldio.upload.data

import com.plcoding.foldio.core.domain.crypto.EnrolmentKind
import com.plcoding.foldio.core.domain.crypto.MasterKey
import com.plcoding.foldio.core.domain.crypto.MasterKeyStore
import com.plcoding.foldio.core.domain.util.Result as DomainResult
import com.plcoding.foldio.filemanagement.domain.FileType
import com.plcoding.foldio.filemanagement.domain.Item
import com.plcoding.foldio.upload.domain.BatchUploadEntry
import com.plcoding.foldio.upload.domain.SourceFile
import com.plcoding.foldio.upload.domain.UploadError
import com.plcoding.foldio.upload.domain.UploadProgress
import com.plcoding.foldio.upload.domain.UploadRepository
import kotlin.time.Instant
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

/**
 * Shared test doubles for `androidDeviceTest`. Extracted from
 * `UploadWorkerInstrumentedTest` per PR #105 code review
 * (juandgaines, comment ids 3280851761 + 3280853967) — fakes belong in
 * their own file so multiple test classes can share them and stay DRY.
 *
 * - [FakeUploadRepository] — `UploadRepository` that records
 *   `resumeUpload` invocations and returns a caller-set [resumeResult].
 * - [FakeMasterKeyStore] — `MasterKeyStore` that exposes only the
 *   `workerKey` slot (the only one [UploadWorker] reads); all other
 *   ops throw to fail loudly if a test accidentally exercises them.
 * - [stubItem] — provider function for the canonical [Item] returned
 *   from a successful [FakeUploadRepository.resumeUpload].
 */
internal class FakeUploadRepository : UploadRepository {

    var resumeResult: DomainResult<Item, UploadError> =
        DomainResult.Failure(UploadError.SourceUnreadable())
    var lastUploadId: String? = null

    override suspend fun upload(
        source: SourceFile,
        parentId: String?,
        baseVersionId: String?,
        keepBothToken: String?,
        existingFileId: String?,
        overwrite: Boolean,
    ): DomainResult<String, UploadError> =
        DomainResult.Failure(UploadError.SourceUnreadable())

    override suspend fun uploadBatch(
        sources: List<SourceFile>,
        parentId: String?,
        onEachEnqueued: suspend (BatchUploadEntry) -> Unit,
    ): DomainResult<List<BatchUploadEntry>, UploadError> =
        DomainResult.Failure(UploadError.SourceUnreadable())

    override suspend fun resume(uploadId: String): DomainResult<Item, UploadError> =
        DomainResult.Failure(UploadError.SourceUnreadable())

    override suspend fun resumeUpload(
        uploadId: String,
        masterKey: MasterKey,
    ): DomainResult<Item, UploadError> {
        lastUploadId = uploadId
        return resumeResult
    }

    override suspend fun uploadExternalEdit(
        source: SourceFile,
        parentId: String?,
        baseVersionId: String,
        existingFileId: String,
        dek: ByteArray,
        wrappedDek: String,
    ): DomainResult<String, UploadError> =
        DomainResult.Failure(UploadError.SourceUnreadable())

    override suspend fun reinitiate(uploadId: String): DomainResult<String, UploadError> =
        DomainResult.Failure(UploadError.SourceUnreadable())

    override suspend fun clearErrorCode(uploadId: String) = Unit

    override suspend fun cancel(uploadId: String): DomainResult<Unit, UploadError> =
        DomainResult.Success(Unit)

    override suspend fun listActiveUploads():
        DomainResult<List<com.plcoding.foldio.upload.domain.ActiveUpload>, com.plcoding.foldio.core.domain.util.DataError> =
        DomainResult.Success(emptyList())

    override suspend fun cancelRemote(uploadId: String): DomainResult<Unit, UploadError> =
        DomainResult.Success(Unit)

    override suspend fun cancelAllUploads() = Unit

    override fun observeProgress(correlationId: String): Flow<UploadProgress> = emptyFlow()
}

internal class FakeMasterKeyStore : MasterKeyStore {

    var workerKey: MasterKey? = null

    override suspend fun isBiometricAvailable(): Boolean = false
    override suspend fun enrolledKind(): EnrolmentKind? = null
    override suspend fun enroll(masterKey: MasterKey, kind: EnrolmentKind) = Unit
    override suspend fun unwrap(): MasterKey =
        error("unwrap() not used in UploadWorker tests")
    override suspend fun clear() = Unit
    override suspend fun enrollWorkerKey(masterKey: MasterKey) {
        workerKey = masterKey
    }
    override suspend fun unwrapWorkerKey(): MasterKey? = workerKey
    override suspend fun clearWorkerKey() {
        workerKey = null
    }
}

internal fun stubItem(): Item = Item(
    id = "stub-id",
    name = "stub.txt",
    type = FileType.REGULAR,
    parentId = null,
    mimeType = "text/plain",
    sizeBytes = 0L,
    currentVersionId = "v0",
    createdAt = Instant.fromEpochMilliseconds(0L),
    updatedAt = Instant.fromEpochMilliseconds(0L),
)
