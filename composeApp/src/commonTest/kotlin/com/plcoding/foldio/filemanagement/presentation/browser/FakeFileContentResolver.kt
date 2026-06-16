package com.plcoding.foldio.filemanagement.presentation.browser

import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.Result
import com.plcoding.foldio.downloads.domain.EnvelopeAndPlaintext
import com.plcoding.foldio.downloads.domain.FileContentResolver

/**
 * Test double for [FileContentResolver] used by [FileBrowserViewModel] tests.
 * Records `loadPlaintext` calls and returns [nextPlaintext] (default: a small
 * benign blob) so the rename "Replace" migrate flow has content to upload.
 */
internal class FakeFileContentResolver(
    var nextPlaintext: Result<ByteArray, DataError> = Result.Success(byteArrayOf(1, 2, 3)),
) : FileContentResolver {

    val loadCalls = mutableListOf<Pair<String, String>>()

    override suspend fun loadPlaintext(
        fileId: String,
        versionId: String,
    ): Result<ByteArray, DataError> {
        loadCalls += fileId to versionId
        return nextPlaintext
    }

    override suspend fun loadEnvelopeAndPlaintext(
        fileId: String,
        versionId: String,
    ): Result<EnvelopeAndPlaintext, DataError> = Result.Failure(DataError.Remote.UNKNOWN)
}
