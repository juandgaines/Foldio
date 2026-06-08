package com.plcoding.foldio.upload.data

import com.plcoding.foldio.core.data.crypto.DefaultFileDecryptor
import com.plcoding.foldio.core.domain.crypto.ChunkCipher
import com.plcoding.foldio.core.domain.crypto.MasterKey
import com.plcoding.foldio.core.domain.crypto.defaultChunkCipher
import com.plcoding.foldio.core.domain.util.Result
import com.plcoding.foldio.core.test.TestDispatcherProvider
import com.plcoding.foldio.auth.test.FakeNetworkObserver
import com.plcoding.foldio.downloads.data.database.DownloadEntity
import com.plcoding.foldio.downloads.domain.DownloadState
import com.plcoding.foldio.externaledit.domain.EnvelopeKey
import com.plcoding.foldio.upload.data.dto.CompleteUploadDto
import com.plcoding.foldio.upload.data.dto.InitiateUploadResponse
import com.plcoding.foldio.upload.data.dto.UploadStatusDto
import com.plcoding.foldio.upload.domain.InMemorySourceFile
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Phase E / Gap E (ADR-026) — save-back promotion tests for
 * [UploadRepositoryImpl.finalize]'s success branch. On `/complete 200` the
 * temp ciphertext (V_new's exact envelope) is promoted into the persistent
 * (pinned) or warm (unpinned) cache instead of being wiped, so a
 * single-device offline-edit-after-save finds the just-saved version cached.
 *
 * The fixture mirrors [UploadRepositoryImplTest] but injects the four
 * inspectable promotion fakes ([FakeDownloadDao], [FakeDownloadCacheStore],
 * [FakeEditEnvelopeDao], [FakeEditEnvelopeCacheStore]) so each test can assert
 * exactly which cache received the bytes, the version key used, and the
 * wrappedDek carried.
 */
class UploadRepositorySaveBackPromotionTest {

    // Deterministic ids — uuidFactory yields fileId then client versionId.
    private val clientFileId = "aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa"
    private val clientVersionId = "bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb"

    // The server-authoritative version id echoed by /complete — deliberately
    // distinct from clientVersionId to prove promotion keys on currentVersionId.
    private val serverVersionId = "cccccccc-cccc-cccc-cccc-cccccccccccc"

    // The version a pre-existing pin was sitting at before this save.
    private val oldPinnedVersionId = "dddddddd-dddd-dddd-dddd-dddddddddddd"

    private val dispatchers = TestDispatcherProvider()
    private val cipher: ChunkCipher = defaultChunkCipher()
    private val masterKey = MasterKey(ByteArray(32) { it.toByte() })
    // Use the public auth-test vault fake; the same-package one in
    // UploadRepositoryImplTest is file-private and unreachable here.
    private val vault = com.plcoding.foldio.auth.test.FakeMasterKeyVault(initial = masterKey)
    private val dao = FakePendingUploadDao()
    private val tempStore = InMemoryTempCipherStore()
    private val api = FakeUploadApiService()
    private val networkObserver = FakeNetworkObserver(initial = true)
    private val scheduler = FakeBackgroundUploadScheduler()
    private val deviceInfoProvider = FakeDeviceInfoProvider(deviceName = "TestDevice")
    private val conflictRepo = RecordingConflictRepository()

    private val downloadDao = FakeDownloadDao()
    private val downloadCacheStore = FakeDownloadCacheStore()
    private val editEnvelopeDao = FakeEditEnvelopeDao()
    private val editEnvelopeCacheStore = FakeEditEnvelopeCacheStore()

    private val uuidPool = mutableListOf(clientFileId, clientVersionId)
    private val uuidIterator = object {
        var index = 0
        fun next(): String = uuidPool[index++]
    }

    private val applicationScope = kotlinx.coroutines.CoroutineScope(
        kotlinx.coroutines.SupervisorJob() + dispatchers.io,
    )

    private val repo = UploadRepositoryImpl(
        apiService = api,
        chunkCipher = cipher,
        masterKeyVault = vault,
        pendingUploadDao = dao,
        tempCipherStore = tempStore,
        downloadDao = downloadDao,
        downloadCacheStore = downloadCacheStore,
        editEnvelopeDao = editEnvelopeDao,
        editEnvelopeCacheStore = editEnvelopeCacheStore,
        dispatchers = dispatchers,
        networkObserver = networkObserver,
        backgroundUploadScheduler = scheduler,
        deviceInfoProvider = deviceInfoProvider,
        conflictRepositoryProvider = { conflictRepo },
        applicationScope = applicationScope,
        logger = com.plcoding.foldio.sync.data.fakes.NoOpLogger,
        uuidFactory = { uuidIterator.next() },
    )

    private val payload = "phase-e save-back".encodeToByteArray()
    private val tempHandle get() = "mem://tmp-$clientFileId"

    private fun primeApi() {
        api.initiateResponse = Result.Success(
            InitiateUploadResponse(
                uploadId = "upload-1",
                chunkSize = ChunkCipher.CHUNK_SIZE_BYTES,
                totalChunks = 1,
                expiresAt = "2026-12-31T00:00:00Z",
            ),
        )
        api.statusResponse = Result.Success(
            UploadStatusDto("upload-1", "IN_PROGRESS", -1, 1, "2026-12-31T00:00:00Z"),
        )
        api.completeResponse = Result.Success(
            CompleteUploadDto(
                fileId = clientFileId,
                fileName = "doc.txt",
                sizeBytes = payload.size.toLong() + ChunkCipher.OVERHEAD_BYTES,
                currentVersionId = serverVersionId,
                versionNumber = 2,
                downloadUrl = null,
                downloadUrlExpiresAt = null,
                plaintextSize = payload.size.toLong(),
                chunkSize = ChunkCipher.CHUNK_SIZE_BYTES,
                chunkCount = 1,
            ),
        )
    }

    private fun source() =
        InMemorySourceFile(payload, displayName = "doc.txt", mimeType = "text/plain")

    private fun seedPin(versionId: String) {
        downloadDao.seed(
            DownloadEntity(
                downloadId = "dl-1",
                fileId = clientFileId,
                versionId = versionId,
                displayName = "doc.txt",
                state = DownloadState.COMPLETED.name,
                bytesDownloaded = 10L,
                totalBytes = 10L,
                localCiphertextPath = "file://download/$clientFileId/$versionId.bin",
                sizeBytes = 8L,
                createdAt = 1_000L,
                lastAccessedAt = 2_000L,
                errorReason = null,
                wrappedDek = "OLD_WRAP_DO_NOT_USE",
            ),
        )
    }

    /** Runs upload→resume; returns (result, wrappedDek captured before finalize wiped the row). */
    private suspend fun runAndCaptureWrap(): Pair<Result<*, *>, String> {
        val enqueue = repo.upload(
            source = source(),
            parentId = null,
            baseVersionId = oldPinnedVersionId,
            keepBothToken = null,
        )
        val uploadId = (enqueue as Result.Success).data
        val wrappedDek = dao.findById(uploadId)!!.wrappedDek
        val result = repo.resumeUpload(uploadId, masterKey)
        return result to wrappedDek
    }

    @Test
    fun `pinned file promotes new version to persistent cache and advances pin in place`() = runTest {
        primeApi()
        seedPin(oldPinnedVersionId)

        val (result, wrappedDek) = runAndCaptureWrap()

        assertIs<Result.Success<*>>(result)

        // Bytes landed in the PERSISTENT cache at the server versionId.
        assertContains(downloadCacheStore.writes, EnvelopeKey(clientFileId, serverVersionId))
        assertEquals(
            payload.size + ChunkCipher.OVERHEAD_BYTES,
            downloadCacheStore.read(clientFileId, serverVersionId)!!.size,
        )
        // Nothing written to the warm cache for a pinned file.
        assertTrue(editEnvelopeCacheStore.writes.isEmpty())

        // The pin advanced in place: same downloadId, new version, V_new wrap.
        val row = downloadDao.byFileId(clientFileId)
        assertNotNull(row)
        assertEquals("dl-1", row.downloadId)
        assertEquals(serverVersionId, row.versionId)
        assertEquals(DownloadState.COMPLETED.name, row.state)
        assertEquals(wrappedDek, row.wrappedDek)
        assertEquals(payload.size.toLong(), row.sizeBytes)

        // The superseded version's bytes were dropped.
        assertContains(downloadCacheStore.deletes, EnvelopeKey(clientFileId, oldPinnedVersionId))

        // Temp blob wiped after promotion.
        assertFalse(tempStore.present(tempHandle))
    }

    @Test
    fun `unpinned file promotes new version to warm cache`() = runTest {
        primeApi()
        // No seeded pin → downloadDao empty → unpinned route.

        val (result, wrappedDek) = runAndCaptureWrap()

        assertIs<Result.Success<*>>(result)

        // Bytes landed in the WARM cache at the server versionId.
        assertContains(editEnvelopeCacheStore.writes, EnvelopeKey(clientFileId, serverVersionId))
        // Persistent cache untouched.
        assertTrue(downloadCacheStore.writes.isEmpty())

        val warmRow = editEnvelopeDao.byFileVersion(clientFileId, serverVersionId)
        assertNotNull(warmRow)
        assertEquals(wrappedDek, warmRow.wrappedDek)
        assertEquals((payload.size + ChunkCipher.OVERHEAD_BYTES).toLong(), warmRow.byteSize)

        // No persistent download row was created for an unpinned file.
        assertNull(downloadDao.byFileId(clientFileId))

        assertFalse(tempStore.present(tempHandle))
    }

    @Test
    fun `promotion keys on server currentVersionId not client versionId`() = runTest {
        primeApi()
        seedPin(oldPinnedVersionId)

        runAndCaptureWrap()

        // The cache + row use the server's currentVersionId...
        assertContains(downloadCacheStore.writes, EnvelopeKey(clientFileId, serverVersionId))
        assertEquals(serverVersionId, downloadDao.byFileId(clientFileId)!!.versionId)
        // ...never the client-generated versionId.
        assertFalse(downloadCacheStore.writes.any { it.versionId == clientVersionId })
        assertNull(downloadCacheStore.read(clientFileId, clientVersionId))
    }

    @Test
    fun `promoted persistent bytes decrypt back to the original plaintext`() = runTest {
        primeApi()
        seedPin(oldPinnedVersionId)

        val (_, wrappedDek) = runAndCaptureWrap()

        // The strongest proof of the Phase E crypto claim: the promoted
        // ciphertext is decryptable under the masterKey + the V_new wrap, with
        // the cache coordinate playing no part in the AEAD.
        val promoted = downloadCacheStore.read(clientFileId, serverVersionId)
        assertNotNull(promoted)
        val decryptor = DefaultFileDecryptor(cipher, vault, dispatchers)
        val plaintext = decryptor.decrypt(
            fileId = clientFileId,
            versionId = serverVersionId,
            wrappedDek = wrappedDek,
            ciphertext = promoted,
        )
        assertEquals(payload.decodeToString(), plaintext.decodeToString())
    }

    @Test
    fun `promoted warm bytes decrypt back to the original plaintext`() = runTest {
        primeApi()
        // No seeded pin → unpinned → warm cache.

        val (_, wrappedDek) = runAndCaptureWrap()

        val promoted = editEnvelopeCacheStore.read(clientFileId, serverVersionId)
        assertNotNull(promoted)
        val decryptor = DefaultFileDecryptor(cipher, vault, dispatchers)
        val plaintext = decryptor.decrypt(
            fileId = clientFileId,
            versionId = serverVersionId,
            wrappedDek = wrappedDek,
            ciphertext = promoted,
        )
        assertEquals(payload.decodeToString(), plaintext.decodeToString())
    }

    @Test
    fun `unpinned promotion writes the warm cache before the temp blob is deleted`() = runTest {
        primeApi()
        // No seeded pin → unpinned → warm route.
        var tempPresentAtWrite: Boolean? = null
        editEnvelopeCacheStore.onWrite = { tempPresentAtWrite = tempStore.present(tempHandle) }

        runAndCaptureWrap()

        // Same ordering invariant as the pinned path, on the else-branch: the
        // warm write observed the temp still present, so write/upsert precede
        // the temp delete.
        assertEquals(true, tempPresentAtWrite)
        assertFalse(tempStore.present(tempHandle))
    }

    @Test
    fun `promotion failure degrades to temp-wipe and still returns Success`() = runTest {
        primeApi()
        seedPin(oldPinnedVersionId)
        downloadCacheStore.failOnWrite = true

        val (result, _) = runAndCaptureWrap()

        // The server already has V_new — a failed local promote must NOT fail
        // the upload.
        assertIs<Result.Success<*>>(result)
        // No bytes promoted; the pin is untouched (still at the old version).
        assertTrue(downloadCacheStore.writes.isEmpty())
        assertEquals(oldPinnedVersionId, downloadDao.byFileId(clientFileId)!!.versionId)
        // Temp still wiped — degraded to exactly the pre-Phase-E behaviour.
        assertFalse(tempStore.present(tempHandle))
    }

    @Test
    fun `promotion writes the cache before the temp blob is deleted`() = runTest {
        primeApi()
        seedPin(oldPinnedVersionId)
        var tempPresentAtWrite: Boolean? = null
        downloadCacheStore.onWrite = { tempPresentAtWrite = tempStore.present(tempHandle) }

        runAndCaptureWrap()

        // Ordering invariant: the cache write observed the temp still on disk,
        // i.e. the write/upsert precede the temp delete. A crash between write
        // and delete therefore leaves a recoverable cache entry, never an
        // undecryptable orphan.
        assertEquals(true, tempPresentAtWrite)
        assertFalse(tempStore.present(tempHandle))
    }
}
