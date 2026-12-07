package com.plcoding.foldio.upload.data

import com.plcoding.foldio.core.domain.coroutines.DispatcherProvider
import com.plcoding.foldio.core.domain.crypto.MasterKey
import com.plcoding.foldio.core.domain.util.Result as DomainResult
import com.plcoding.foldio.filemanagement.domain.FileRepository
import com.plcoding.foldio.filemanagement.domain.FileType
import com.plcoding.foldio.filemanagement.domain.Item
import com.plcoding.foldio.upload.domain.BatchUploadEntry
import com.plcoding.foldio.upload.domain.SourceFile
import com.plcoding.foldio.upload.domain.UploadError
import com.plcoding.foldio.upload.domain.UploadProgress
import com.plcoding.foldio.upload.domain.UploadRepository
import kotlin.time.Instant
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher

/**
 * Shared test doubles for [ExternalEditUploadWorker] instrumented tests.
 * Mirrors [UploadWorkerTestFakes] for layout / naming but covers the
 * dependency surface unique to the edit save-back Worker
 * ([UploadRepository.uploadExternalEdit], [FileRepository.getCachedItem]).
 *
 *  - [FakeExternalEditUploadRepository] — only [uploadExternalEdit] is
 *    exercised by the Worker; the rest are no-op failures so misuse
 *    fails loudly. Kept separate from the existing [FakeUploadRepository]
 *    in [UploadWorkerTestFakes] because the latter records `resumeUpload`
 *    and would mask edit-specific assertions if reused here.
 *  - [FakeFileRepositoryForEdit] — returns a caller-tunable [Item] from
 *    [getCachedItem]; every other read / write throws so an accidental
 *    code path is caught loudly.
 *  - [FakeDispatcherProvider] — UnconfinedTestDispatcher on all dispatcher
 *    accessors so coroutines launched inside the Worker /
 *    [com.plcoding.foldio.externaledit.data.FileSourceFile.readChunk] run
 *    synchronously.
 *  - [stubItemForEdit] — canonical [Item] returned from `getCachedItem`.
 *  - [silentLoggerForEditTest] — anonymous-object [FoldioLogger] (inline
 *    pattern mirrors `ExternalEditInstrumentedTest.silentLogger`).
 *
 * The Worker calls `editTempStore.wipe(tempFile)` on most exit paths.
 * [EditTempStore] is a concrete class (not an interface) and its `wipe`
 * deletes the underlying file, so tests observe whether wipe ran by
 * checking `tempFile.exists()` post-Worker — no fake wrapper is needed.
 */
internal class FakeExternalEditUploadRepository : UploadRepository {

    /**
     * Tunable result for [uploadExternalEdit]. Defaults to Failure so any
     * test that forgets to set it fails loudly.
     */
    var nextExternalEditResult: DomainResult<String, UploadError> =
        DomainResult.Failure(UploadError.SourceUnreadable())

    /** Number of times [uploadExternalEdit] was called. */
    var externalEditCallCount: Int = 0
        private set

    var lastBaseVersionId: String? = null
        private set

    var lastExistingFileId: String? = null
        private set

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
    ): DomainResult<Item, UploadError> =
        DomainResult.Failure(UploadError.SourceUnreadable())

    override suspend fun uploadExternalEdit(
        source: SourceFile,
        parentId: String?,
        baseVersionId: String,
        existingFileId: String,
        dek: ByteArray,
        wrappedDek: String,
    ): DomainResult<String, UploadError> {
        externalEditCallCount++
        lastBaseVersionId = baseVersionId
        lastExistingFileId = existingFileId
        return nextExternalEditResult
    }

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

/**
 * Minimal [FileRepository] fake — only [getCachedItem] is wired. Every
 * other call throws so accidentally exercising a different code path
 * fails loudly during test development.
 */
internal class FakeFileRepositoryForEdit : FileRepository {

    /**
     * Tunable result for [getCachedItem]. Defaults to a stub item so the
     * happy path can run; tests can set null to exercise the
     * `item-vanished` early-return.
     */
    var nextGetCachedItem: Item? = stubItemForEdit()

    override fun pagedItems(
        parentId: String?,
        sortBy: com.plcoding.foldio.filemanagement.domain.SortBy,
        sortOrder: com.plcoding.foldio.filemanagement.domain.SortOrder,
        kindFilter: com.plcoding.foldio.filemanagement.domain.FileKind?,
        filesOnly: Boolean,
    ) = error("pagedItems not used in ExternalEditUploadWorker tests")

    override fun searchPaged(query: String, parentId: String?) =
        error("searchPaged not used in ExternalEditUploadWorker tests")

    override fun pagedRecents() =
        error("pagedRecents not used in ExternalEditUploadWorker tests")

    override suspend fun getItems(
        parentId: String?,
        cursor: String?,
        limit: Int,
    ) = error("getItems not used in ExternalEditUploadWorker tests")

    override fun observeFolderChildren(parentId: String?) =
        error("observeFolderChildren not used in ExternalEditUploadWorker tests")

    override suspend fun getItem(id: String) =
        error("getItem not used in ExternalEditUploadWorker tests")

    override suspend fun getCachedItem(id: String): Item? = nextGetCachedItem

    override suspend fun getRecents(limit: Int) =
        error("getRecents not used in ExternalEditUploadWorker tests")

    override suspend fun getStorageUsage() =
        error("getStorageUsage not used in ExternalEditUploadWorker tests")

    override suspend fun createFolder(name: String, parentId: String?) =
        error("createFolder not used in ExternalEditUploadWorker tests")

    override suspend fun renameItem(id: String, name: String, baseVersionId: String?) =
        error("renameItem not used in ExternalEditUploadWorker tests")

    override suspend fun moveItem(id: String, targetParentId: String, baseVersionId: String?) =
        error("moveItem not used in ExternalEditUploadWorker tests")

    override suspend fun deleteItem(id: String) =
        error("deleteItem not used in ExternalEditUploadWorker tests")

    override suspend fun batchDeleteAsync(itemIds: List<String>) =
        error("batchDeleteAsync not used in ExternalEditUploadWorker tests")

    override suspend fun batchMoveAsync(itemIds: List<String>, targetParentId: String?) =
        error("batchMoveAsync not used in ExternalEditUploadWorker tests")

    override suspend fun pollBatchDeleteStatus(operationId: String) =
        error("pollBatchDeleteStatus not used in ExternalEditUploadWorker tests")

    override suspend fun pollBatchMoveStatus(operationId: String) =
        error("pollBatchMoveStatus not used in ExternalEditUploadWorker tests")

    override suspend fun copyFile(
        sourceFileId: String,
        sourceVersionId: String?,
        parentId: String?,
        name: String?,
    ) = error("copyFile not used in ExternalEditUploadWorker tests")

    override suspend fun pollCopyAsyncStatus(operationId: String) =
        error("pollCopyAsyncStatus not used in ExternalEditUploadWorker tests")

    override suspend fun countChildren(parentId: String): Int = 0

    override suspend fun invalidateItem(itemId: String) = Unit

    override suspend fun refreshItem(itemId: String) =
        error("refreshItem not used in ExternalEditUploadWorker tests")

    override suspend fun invalidateAll() = Unit
}

/**
 * Test [DispatcherProvider] backed by [UnconfinedTestDispatcher] on all
 * three accessors. Kept local to androidDeviceTest (which has no
 * dependency on `core/test`'s `TestDispatcherProvider`).
 */
@OptIn(ExperimentalCoroutinesApi::class)
internal class FakeDispatcherProvider(
    dispatcher: CoroutineDispatcher = UnconfinedTestDispatcher(),
) : DispatcherProvider {
    override val default: CoroutineDispatcher = dispatcher
    override val io: CoroutineDispatcher = dispatcher
    override val main: CoroutineDispatcher = dispatcher
}

/**
 * Silent [com.plcoding.foldio.core.logging.FoldioLogger] for tests that
 * don't care about emissions. Anonymous-object inline form mirrors the
 * pattern in every other androidDeviceTest in this module
 * (see `ExternalEditInstrumentedTest.silentLogger`).
 */
internal val silentLoggerForEditTest: com.plcoding.foldio.core.logging.FoldioLogger =
    object : com.plcoding.foldio.core.logging.FoldioLogger {
        override fun debug(tag: String, message: String, throwable: Throwable?) = Unit
        override fun info(tag: String, message: String, throwable: Throwable?) = Unit
        override fun warn(tag: String, message: String, throwable: Throwable?) = Unit
        override fun error(tag: String, message: String, throwable: Throwable?) = Unit
    }

/**
 * Canonical [Item] for edit save-back tests. `currentVersionId` is
 * non-null so the Worker's "item vanished" early-return doesn't fire.
 */
internal fun stubItemForEdit(): Item = Item(
    id = "doc-1",
    name = "contract.docx",
    type = FileType.REGULAR,
    parentId = "parent-x",
    mimeType = "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
    sizeBytes = 0L,
    currentVersionId = "v-current",
    createdAt = Instant.fromEpochMilliseconds(0L),
    updatedAt = Instant.fromEpochMilliseconds(0L),
)
