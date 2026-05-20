package com.plcoding.foldio.filemanagement.presentation.browser

import com.plcoding.foldio.core.domain.util.Result
import com.plcoding.foldio.core.presentation.filepicker.PickedFile
import com.plcoding.foldio.filemanagement.domain.FileType
import com.plcoding.foldio.filemanagement.domain.Item
import com.plcoding.foldio.upload.domain.SourceFile
import com.plcoding.foldio.upload.domain.SourceFileFactory
import com.plcoding.foldio.upload.domain.UploadError
import com.plcoding.foldio.upload.domain.UploadProgress
import com.plcoding.foldio.upload.domain.UploadRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlin.time.Instant

/**
 * Test double for [UploadRepository] used by [FileBrowserViewModel] tests.
 * Defaults to a successful upload returning a stub [Item]; tests can flip
 * [nextUploadResult] to exercise the failure paths.
 */
internal class FakeUploadRepository : UploadRepository {

    val uploadCalls = mutableListOf<UploadCall>()
    var nextUploadResult: Result<Item, UploadError> =
        Result.Success(stubUploadedItem())

    override suspend fun upload(
        source: SourceFile,
        parentId: String?,
        baseVersionId: String?,
        keepBothToken: String?,
    ): Result<Item, UploadError> {
        uploadCalls += UploadCall(
            displayName = source.displayName,
            mimeType = source.mimeType,
            length = source.length,
            parentId = parentId,
            baseVersionId = baseVersionId,
            keepBothToken = keepBothToken,
        )
        return nextUploadResult
    }

    override suspend fun resume(uploadId: String): Result<Item, UploadError> =
        Result.Failure(UploadError.SessionExpired)

    override suspend fun cancel(uploadId: String): Result<Unit, UploadError> =
        Result.Success(Unit)

    override fun observeProgress(correlationId: String): Flow<UploadProgress> = flow { /* no-op */ }

    data class UploadCall(
        val displayName: String,
        val mimeType: String,
        val length: Long,
        val parentId: String?,
        val baseVersionId: String?,
        val keepBothToken: String?,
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
