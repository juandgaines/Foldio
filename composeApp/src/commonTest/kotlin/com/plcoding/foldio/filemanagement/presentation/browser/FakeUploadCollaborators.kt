package com.plcoding.foldio.filemanagement.presentation.browser

import com.plcoding.foldio.upload.domain.UploadActivity

import com.plcoding.foldio.upload.domain.UploadRunningProgress

import com.plcoding.foldio.core.domain.crypto.MasterKey
import com.plcoding.foldio.core.domain.util.Result
import com.plcoding.foldio.core.presentation.filepicker.PickedFile
import com.plcoding.foldio.filemanagement.domain.FileType
import com.plcoding.foldio.filemanagement.domain.Item
import com.plcoding.foldio.upload.domain.UploadProgressObserver
import com.plcoding.foldio.upload.domain.UploadProgressSource
import com.plcoding.foldio.upload.domain.UploadTerminalEvent
import com.plcoding.foldio.upload.domain.BatchUploadEntry
import com.plcoding.foldio.upload.domain.SourceFile
import com.plcoding.foldio.upload.domain.SourceFileFactory
import com.plcoding.foldio.upload.domain.UploadError
import com.plcoding.foldio.upload.domain.UploadProgress
import com.plcoding.foldio.upload.domain.UploadActivityStatus
import com.plcoding.foldio.upload.domain.UploadRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flow
import kotlin.time.Instant

/**
 * Test double for [UploadRepository] used by [FileBrowserViewModel] tests.
 * Defaults to a successful upload returning a stub [Item]; tests can flip
 * [nextUploadResult] to exercise the failure paths.
 */
internal class FakeUploadRepository : UploadRepository {

    val uploadCalls = mutableListOf<UploadCall>()
    var nextUploadResult: Result<String, UploadError> =
        Result.Success("uploaded-item-id")

    /**
     * Optional per-call result override. When non-null it is consulted with the
     * recorded [UploadCall] BEFORE falling back to [nextUploadResult]; lets a
     * name-collision test return `DuplicateName` on the first (new-file) attempt
     * and `Success` on the Replace / Keep-both re-upload.
     */
    var uploadResultFor: ((UploadCall) -> Result<String, UploadError>)? = null

    var cancelAllUploadsCallCount: Int = 0
        private set

    override suspend fun upload(
        source: SourceFile,
        parentId: String?,
        baseVersionId: String?,
        keepBothToken: String?,
        existingFileId: String?,
        overwrite: Boolean,
    ): Result<String, UploadError> {
        val call = UploadCall(
            displayName = source.displayName,
            mimeType = source.mimeType,
            length = source.length,
            parentId = parentId,
            baseVersionId = baseVersionId,
            keepBothToken = keepBothToken,
            existingFileId = existingFileId,
        )
        uploadCalls += call
        return uploadResultFor?.invoke(call) ?: nextUploadResult
    }

    /**
     * R5.2d test seam — defers to `upload()` per source so that the existing
     * `uploadCalls` ledger and `nextUploadResult` knob keep working for
     * batch-aware tests. Aborts on the first failure rather than continuing
     * (siblings-continue) because today no VM test exercises that path.
     */
    override suspend fun uploadBatch(
        sources: List<SourceFile>,
        parentId: String?,
        onEachEnqueued: suspend (BatchUploadEntry) -> Unit,
    ): Result<List<BatchUploadEntry>, UploadError> {
        val entries = mutableListOf<BatchUploadEntry>()
        for (source in sources) {
            when (val r = upload(source, parentId)) {
                is Result.Success -> {
                    val entry = BatchUploadEntry(
                        uploadId = r.data,
                        displayName = source.displayName,
                    )
                    entries += entry
                    onEachEnqueued(entry)
                }
                is Result.Failure -> return r
            }
        }
        return Result.Success(entries)
    }

    override suspend fun resume(uploadId: String): Result<Item, UploadError> =
        Result.Failure(UploadError.SessionExpired)

    override suspend fun resumeUpload(
        uploadId: String,
        masterKey: MasterKey,
    ): Result<Item, UploadError> = Result.Failure(UploadError.SessionExpired)

    data class ExternalEditCall(
        val displayName: String,
        val parentId: String?,
        val baseVersionId: String,
        val existingFileId: String,
    )
    val externalEditCalls = mutableListOf<ExternalEditCall>()
    var nextExternalEditResult: Result<String, UploadError> = Result.Success("upload-external-edit-1")

    override suspend fun uploadExternalEdit(
        source: SourceFile,
        parentId: String?,
        baseVersionId: String,
        existingFileId: String,
        dek: ByteArray,
        wrappedDek: String,
    ): Result<String, UploadError> {
        externalEditCalls += ExternalEditCall(source.displayName, parentId, baseVersionId, existingFileId)
        return nextExternalEditResult
    }

    override suspend fun reinitiate(uploadId: String): Result<String, UploadError> =
        Result.Success("reinitiated-upload-id")

    override suspend fun clearErrorCode(uploadId: String) = Unit

    // #299 — the quota-recovery flow cancels via cancel() (full local + remote
    // teardown). Track calls + allow a test to force a failure.
    val cancelCalls = mutableListOf<String>()
    var cancelHandler: (String) -> Result<Unit, UploadError> = { Result.Success(Unit) }

    override suspend fun cancel(uploadId: String): Result<Unit, UploadError> {
        cancelCalls += uploadId
        return cancelHandler(uploadId)
    }

    // #299 — controllable seams for the quota-recovery flow. Defaults preserve
    // the prior behaviour (empty list / cancel-succeeds) so existing tests are
    // unaffected; the handler is a lambda so a test can return a shrinking list
    // across the cancel→reload cycle.
    var listActiveUploadsHandler:
        suspend () -> Result<List<com.plcoding.foldio.upload.domain.ActiveUpload>, com.plcoding.foldio.core.domain.util.DataError> =
        { Result.Success(emptyList()) }
    val cancelRemoteCalls = mutableListOf<String>()
    var cancelRemoteHandler: (String) -> Result<Unit, UploadError> = { Result.Success(Unit) }

    override suspend fun listActiveUploads():
        Result<List<com.plcoding.foldio.upload.domain.ActiveUpload>, com.plcoding.foldio.core.domain.util.DataError> =
        listActiveUploadsHandler()

    override suspend fun cancelRemote(uploadId: String): Result<Unit, UploadError> {
        cancelRemoteCalls += uploadId
        return cancelRemoteHandler(uploadId)
    }

    override suspend fun cancelAllUploads() {
        cancelAllUploadsCallCount++
    }

    override fun observeProgress(correlationId: String): Flow<UploadProgress> = flow { /* no-op */ }

    // #280 — per-fileId upload-activity feed driving the in-row badge. Tests
    // push a map via [emitUploadActivity]; the default empty map means "no
    // existing-file upload in flight" (matches the prod default).
    private val uploadActivity = MutableStateFlow<Map<String, UploadActivityStatus>>(emptyMap())
    fun emitUploadActivity(activity: Map<String, UploadActivityStatus>) { uploadActivity.value = activity }
    override fun observeUploadsByFileId(): Flow<Map<String, UploadActivityStatus>> =
        uploadActivity.asStateFlow()

    data class UploadCall(
        val displayName: String,
        val mimeType: String,
        val length: Long,
        val parentId: String?,
        val baseVersionId: String?,
        val keepBothToken: String?,
        val existingFileId: String?,
    )
}

/**
 * Test double for [SourceFileFactory] used by [FileBrowserViewModel] tests.
 * Default behaviour: return a stub [SourceFile] echoing the picked metadata.
 * Tests can override [nextResult] to force an `UploadError.SourceUnreadable`.
 */
internal class FakeSourceFileFactory : SourceFileFactory {

    val createCalls = mutableListOf<PickedFile>()
    var nextResult: ((PickedFile) -> Result<SourceFile, UploadError.SourceUnreadable>)? = null

    override suspend fun create(
        picked: PickedFile,
    ): Result<SourceFile, UploadError.SourceUnreadable> {
        createCalls += picked
        nextResult?.let { return it(picked) }
        return Result.Success(StubSourceFile(picked))
    }
}

private class StubSourceFile(picked: PickedFile) : SourceFile {
    override val displayName: String = picked.displayName
    override val mimeType: String = picked.mimeType
    override val length: Long = picked.plaintextSize
    var closed: Boolean = false
        private set

    override suspend fun readChunk(offset: Long, length: Int): ByteArray = ByteArray(0)
    override fun close() {
        closed = true
    }
}

/**
 * Test seam for [UploadProgressObserver]. Backs the observer with a
 * hot SharedFlow the test can push terminal events onto. Pass the
 * result of [asObserver] into the ViewModel; call [emitCompleted] /
 * [emitFailed] from the test body to simulate Worker / BGTask terminal
 * transitions.
 */
internal class FakeUploadProgressObserver {

    private val events = MutableSharedFlow<UploadTerminalEvent>(
        replay = 0,
        extraBufferCapacity = 16,
    )
    private val runningSamples = MutableSharedFlow<com.plcoding.foldio.upload.domain.UploadRunningProgress>(
        replay = 0,
        extraBufferCapacity = 64,
    )

    private val source = object : UploadProgressSource {
        override fun observe(): Flow<UploadTerminalEvent> = events.asSharedFlow()
        override fun observeRunning(): Flow<com.plcoding.foldio.upload.domain.UploadRunningProgress> =
            runningSamples.asSharedFlow()
        override fun observeActivity(): Flow<List<com.plcoding.foldio.upload.domain.UploadActivity>> =
            kotlinx.coroutines.flow.flowOf(emptyList())
    }

    fun asObserver(): UploadProgressObserver = UploadProgressObserver(source)

    suspend fun emitCompleted(uploadId: String, displayName: String) {
        events.emit(UploadTerminalEvent.Completed(uploadId, displayName))
    }

    suspend fun emitFailed(
        uploadId: String,
        displayName: String,
        error: UploadError? = null,
    ) {
        events.emit(UploadTerminalEvent.Failed(uploadId, displayName, error))
    }
}

private fun stubUploadedItem(): Item = Item(
    id = "uploaded-item-id",
    name = "uploaded.bin",
    type = FileType.REGULAR,
    parentId = null,
    mimeType = "application/octet-stream",
    sizeBytes = 0L,
    currentVersionId = "v1",
    createdAt = Instant.fromEpochMilliseconds(0),
    updatedAt = Instant.fromEpochMilliseconds(0),
)
