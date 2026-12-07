package com.plcoding.foldio.downloads.data

import com.plcoding.foldio.core.database.DownloadEntity
import com.plcoding.foldio.core.domain.crypto.BackgroundDekPreparer
import com.plcoding.foldio.core.domain.crypto.FakeLocalDekSealer
import com.plcoding.foldio.core.domain.crypto.InMemoryMasterKeyVault
import com.plcoding.foldio.core.domain.crypto.MasterKey
import com.plcoding.foldio.core.domain.crypto.defaultChunkCipher
import com.plcoding.foldio.core.domain.crypto.generateDek
import com.plcoding.foldio.core.domain.crypto.wrapDek
import com.plcoding.foldio.core.domain.download.DownloadUrlInfo
import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.Result
import com.plcoding.foldio.downloads.domain.DownloadState
import com.plcoding.foldio.upload.data.FakeDownloadDao
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.time.Clock

/** ADR-038: the foreground half of an Android export resolves `wrappedDek` and seals a `localDek`. */
class ExportDekPreparerTest {

    private val cipher = defaultChunkCipher()
    private val masterKey = MasterKey(ByteArray(MasterKey.BYTES) { (it + 3).toByte() })
    private val vault = InMemoryMasterKeyVault().apply { set(masterKey) }
    private val sealer = FakeLocalDekSealer(cipher)
    private val downloadDao = FakeDownloadDao()

    private val dek = generateDek()
    private val wrappedDek = wrapDek(dek.copyOf(), masterKey.copyBytes(), cipher)

    @Test
    fun `completed cache row for the version supplies the wrappedDek without a network call`() = runTest {
        downloadDao.seed(downloadRow(state = DownloadState.COMPLETED, versionId = "v1", wrappedDek = wrappedDek))
        val api = StubApi(Result.Failure(DataError.Remote.NO_INTERNET))

        val prepared = preparer(api).prepare("file-1", "v1")

        assertEquals(wrappedDek, prepared.wrappedDek)
        assertContentEquals(dek, assertNotNull(sealer.open(prepared.localDek)))
        assertEquals(0, api.urlCalls)
    }

    @Test
    fun `cache row for another version falls back to the download URL wrappedDek`() = runTest {
        downloadDao.seed(downloadRow(state = DownloadState.COMPLETED, versionId = "v0", wrappedDek = "stale"))
        val api = StubApi(Result.Success(urlInfo(wrappedDek)))

        val prepared = preparer(api).prepare("file-1", "v1")

        assertEquals(wrappedDek, prepared.wrappedDek)
        assertContentEquals(dek, assertNotNull(sealer.open(prepared.localDek)))
        assertEquals(1, api.urlCalls)
    }

    @Test
    fun `unresolvable wrappedDek throws IllegalStateException`() = runTest {
        val api = StubApi(Result.Failure(DataError.Remote.NOT_FOUND))

        assertFailsWith<IllegalStateException> { preparer(api).prepare("file-1", "v1") }
    }

    @Test
    fun `locked vault throws IllegalStateException`() = runTest {
        vault.clear()
        val api = StubApi(Result.Success(urlInfo(wrappedDek)))

        assertFailsWith<IllegalStateException> { preparer(api).prepare("file-1", "v1") }
    }

    private fun preparer(api: DownloadApiService) = ExportDekPreparer(
        downloadDao = downloadDao,
        apiService = api,
        dekPreparer = BackgroundDekPreparer(vault, sealer, cipher),
    )

    private fun downloadRow(state: DownloadState, versionId: String, wrappedDek: String) = DownloadEntity(
        downloadId = "d-1",
        fileId = "file-1",
        versionId = versionId,
        displayName = "doc.txt",
        state = state.name,
        bytesDownloaded = 0L,
        totalBytes = null,
        localCiphertextPath = null,
        sizeBytes = 10L,
        createdAt = 1L,
        lastAccessedAt = null,
        errorReason = null,
        wrappedDek = wrappedDek,
    )

    private fun urlInfo(dek: String) = DownloadUrlInfo(
        url = "https://s3.example/x",
        expiresAt = Clock.System.now(),
        wrappedDek = dek,
        chunkSize = 1024,
        chunkCount = 1,
    )

    private class StubApi(
        private val urlResult: Result<DownloadUrlInfo, DataError>,
    ) : DownloadApiService(httpClient = HttpClient(MockEngine { respond("") })) {
        var urlCalls = 0
            private set

        override suspend fun getDownloadUrl(fileId: String, versionId: String): Result<DownloadUrlInfo, DataError> {
            urlCalls++
            return urlResult
        }
    }
}
