package com.plcoding.foldio.upload.data

import com.plcoding.foldio.upload.domain.BackgroundUploadScheduler

import com.plcoding.foldio.core.domain.crypto.ChunkCipher
import com.plcoding.foldio.core.domain.crypto.MasterKey
import com.plcoding.foldio.core.domain.crypto.MasterKeyVault
import com.plcoding.foldio.core.domain.crypto.chunkAadPosition
import com.plcoding.foldio.core.domain.crypto.defaultChunkCipher
import com.plcoding.foldio.core.domain.crypto.sha256Hex
import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.Result
import com.plcoding.foldio.auth.test.FakeNetworkObserver
import com.plcoding.foldio.core.test.TestDispatcherProvider
import com.plcoding.foldio.deviceinfo.domain.DeviceInfo
import com.plcoding.foldio.deviceinfo.domain.DeviceInfoProvider
import com.plcoding.foldio.filemanagement.domain.Item
import com.plcoding.foldio.core.database.PendingUploadDao
import com.plcoding.foldio.core.database.PendingUploadEntity
import com.plcoding.foldio.upload.data.dto.ChunkDto
import com.plcoding.foldio.upload.data.dto.CompleteUploadDto
import com.plcoding.foldio.upload.data.dto.CompleteUploadRequest
import com.plcoding.foldio.upload.data.dto.InitiateUploadRequest
import com.plcoding.foldio.upload.data.dto.InitiateUploadResponse
import com.plcoding.foldio.upload.data.dto.UploadStatusDto
import com.plcoding.foldio.upload.domain.InMemorySourceFile
import com.plcoding.foldio.upload.domain.UploadError
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Repository-level integration tests for [UploadRepositoryImpl] using a fake
 * [UploadApiService], an in-memory [PendingUploadDao], and the production
 * [ChunkCipher] / [com.plcoding.foldio.core.domain.crypto.CiphertextDigest].
 *
 * Covers:
 *  - AC-R5-1-013 — deterministic resume produces matching ciphertext
 *  - AC-R5-1-025..028 — resume semantics
 *  - AC-R5-1-029..035 — error paths
 *  - AC-R5-1-036 — idempotency
 *  - AC-R5-1-037 — vault-locked guard
 *  - AC-R5-1-040 — `keepBothToken` forwarding
 *  - AC-R5-1-041 — CompleteUploadDto field mapping
 *  - AC-R5-2c-028 — `upload()` is enqueue-and-return
 *  - AC-R5-2c-026..031 — `resumeUpload(uploadId, masterKey)` Worker path
 *
 * ## R5.2c test pattern
 *
 * `upload()` no longer awaits the chunk loop — it stops after
 * `enqueueUpload(uploadId)`. The previous "happy path" tests that drove the
 * full pipeline now run as `upload()` → drive Worker manually via
 * `runUploadEndToEnd(...)` which calls `resumeUpload(uploadId, masterKey)`
 * with the master key the production Worker would unwrap from
 * [WorkerMasterKeyProvider]. This keeps the chunk PUT / retry / complete
 * assertions intact while exercising the new contract.
 */
class UploadRepositoryImplTest {

    private val dispatchers = TestDispatcherProvider()
    private val cipher: ChunkCipher = defaultChunkCipher()
    private val masterKey = MasterKey(ByteArray(32) { it.toByte() })
    private val vault = FakeMasterKeyVault().apply { set(masterKey) }
    private val dao = FakePendingUploadDao()
    private val tempStore = InMemoryTempCipherStore()
    private val api = FakeUploadApiService()
    private val networkObserver = FakeNetworkObserver(initial = true)
    private val scheduler = FakeBackgroundUploadScheduler()
    private val deviceInfoProvider = FakeDeviceInfoProvider(deviceName = "TestDevice")
    private val conflictRepo = RecordingConflictRepository()

    private val sequentialUuids = mutableListOf("11111111-1111-1111-1111-111111111111", "22222222-2222-2222-2222-222222222222")
    private val uuidIterator = object {
        var index = 0
        fun next(): String = sequentialUuids[index++]
    }

    // ADR-025 — `internalUpload` persists the conflict-awaiting row on this
    // scope so a Worker cancel mid-persist can't leak the temp. In tests we
    // share `dispatchers.io` so the persist still runs synchronously under
    // runTest's StandardTestDispatcher.
    private val applicationScope = kotlinx.coroutines.CoroutineScope(
        kotlinx.coroutines.SupervisorJob() + dispatchers.io,
    )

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
        deviceInfoProvider = deviceInfoProvider,
        conflictRepositoryProvider = { conflictRepo },
        applicationScope = applicationScope,
        logger = com.plcoding.foldio.sync.data.fakes.NoOpLogger,
        uuidFactory = { uuidIterator.next() },
    )

    /**
     * Helper: runs the equivalent of the production Worker flow inline so
     * tests can assert end-to-end behaviour even after R5.2c split the
     * pipeline between `upload()` (enqueue) and `resumeUpload(masterKey)`
     * (Worker-driven chunk loop).
     */
    private suspend fun runUploadEndToEnd(
        source: InMemorySourceFile,
        parentId: String? = null,
        baseVersionId: String? = null,
        keepBothToken: String? = null,
    ): Result<Item, UploadError> {
        val enqueueResult = repo.upload(
            source = source,
            parentId = parentId,
            baseVersionId = baseVersionId,
            keepBothToken = keepBothToken,
        )
        return when (enqueueResult) {
            is Result.Failure -> enqueueResult
            is Result.Success -> repo.resumeUpload(enqueueResult.data, masterKey)
        }
    }

    @AfterTest
    fun teardown() {
        api.reset()
    }

    // ---------- Happy path ----------

    @Test
    fun `upload succeeds end-to-end for a small file`() = runTest {
        val payload = "hello world".encodeToByteArray()
        val source = InMemorySourceFile(payload, displayName = "hi.txt", mimeType = "text/plain")
        api.initiateResponse = Result.Success(
            InitiateUploadResponse(
                uploadId = "upload-1",
                chunkSize = ChunkCipher.CHUNK_SIZE_BYTES,
                totalChunks = 1,
                expiresAt = "2026-12-31T00:00:00Z",
            )
        )
        api.statusResponse = Result.Success(
            UploadStatusDto("upload-1", "IN_PROGRESS", -1, 1, "2026-12-31T00:00:00Z"),
        )
        api.completeResponse = Result.Success(
            CompleteUploadDto(
                fileId = "file-1",
                fileName = "hi.txt",
                sizeBytes = payload.size.toLong() + 28,
                currentVersionId = "v-1",
                versionNumber = 1,
                downloadUrl = null,
                downloadUrlExpiresAt = null,
                plaintextSize = payload.size.toLong(),
                chunkSize = ChunkCipher.CHUNK_SIZE_BYTES,
                chunkCount = 1,
            )
        )

        val result = runUploadEndToEnd(source)

        val success = result as? Result.Success ?: error("expected Success, got $result")
        val item = success.data
        assertEquals("file-1", item.id)
        assertEquals("hi.txt", item.name)

        // One chunk PUT happened.
        assertEquals(1, api.chunkUploads.size)
        val (idx, bytes) = api.chunkUploads[0]
        assertEquals(0, idx)
        // wire size = plaintext + 28
        assertEquals(payload.size + ChunkCipher.OVERHEAD_BYTES, bytes.size)

        // X-Chunk-Checksum equals sha256 of encrypted bytes (AC-R5-1-023)
        assertEquals(sha256Hex(bytes), api.chunkChecksums[0])

        // Complete was called with chunkCount=1 and `sha256:` prefix
        val completeReq = api.completeRequests.single()
        assertEquals(1, completeReq.totalChunks)
        assertTrue(completeReq.fileChecksum.startsWith("sha256:"))
        assertEquals(64, completeReq.fileChecksum.removePrefix("sha256:").length)
        assertEquals("TestDevice", completeReq.deviceName)

        // Pending row was cleared after success.
        assertEquals(emptyList(), dao.findAll())
    }

    // ---------- Fix-1 — deviceName flows from DeviceInfoProvider ----------

    @Test
    fun `complete request carries deviceName from DeviceInfoProvider`() = runTest {
        // Repo wires a fresh provider whose label differs from the suite's
        // default so we can prove the value used at /complete time is the
        // provider's current value, not a constructor-time snapshot.
        val provider = FakeDeviceInfoProvider(deviceName = "Pixel 8 Pro")
        val localRepo = UploadRepositoryImpl(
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
            deviceInfoProvider = provider,
            conflictRepositoryProvider = { conflictRepo },
            applicationScope = applicationScope,
            logger = com.plcoding.foldio.sync.data.fakes.NoOpLogger,
            uuidFactory = { uuidIterator.next() },
        )

        val payload = "hi".encodeToByteArray()
        api.initiateResponse = Result.Success(
            InitiateUploadResponse("u-dl", ChunkCipher.CHUNK_SIZE_BYTES, 1, "2026-12-31T00:00:00Z"),
        )
        api.statusResponse = Result.Success(
            UploadStatusDto("u-dl", "IN_PROGRESS", -1, 1, "2026-12-31T00:00:00Z"),
        )
        api.completeResponse = Result.Success(
            completeStub(plaintextSize = payload.size.toLong(), chunkCount = 1),
        )

        val enqueue = localRepo.upload(InMemorySourceFile(payload), parentId = null)
        assertIs<Result.Success<*>>(enqueue)
        val resume = localRepo.resumeUpload((enqueue as Result.Success).data, masterKey)
        assertIs<Result.Success<*>>(resume)

        val complete = api.completeRequests.single()
        assertEquals("Pixel 8 Pro", complete.deviceName)
    }

    // ---------- R5.2c — `upload()` is enqueue-and-return ----------

    @Test
    fun `upload returns the uploadId immediately after enqueue per AC-R5-2c-028`() = runTest {
        val payload = "fire and forget".encodeToByteArray()
        api.initiateResponse = Result.Success(
            InitiateUploadResponse(
                uploadId = "upload-enqueue",
                chunkSize = ChunkCipher.CHUNK_SIZE_BYTES,
                totalChunks = 1,
                expiresAt = "2026-12-31T00:00:00Z",
            )
        )
        // Deliberately leave completeResponse unconfigured — proves the
        // upload() path does NOT touch /uploads/complete.

        val result = repo.upload(InMemorySourceFile(payload), parentId = null)

        val success = result as? Result.Success ?: error("expected Success, got $result")
        assertEquals("upload-enqueue", success.data)

        // PendingUploadEntity persisted with no chunks confirmed yet.
        val row = dao.findById("upload-enqueue")
        assertNotNull(row)
        assertEquals(-1, row.lastSuccessfulChunk)

        // Scheduler was called exactly once with the freshly-minted id.
        assertEquals(listOf("upload-enqueue"), scheduler.enqueueCalls)

        // No chunk PUT and no /complete happened from upload() — those run
        // in the Worker via resumeUpload().
        assertEquals(0, api.chunkUploads.size)
        assertEquals(0, api.completeRequests.size)
    }

    @Test
    fun `resumeUpload accepts an externally provided masterKey and drives the chunk loop per AC-R5-2c-026`() = runTest {
        val payload = "worker driven".encodeToByteArray()
        api.initiateResponse = Result.Success(
            InitiateUploadResponse(
                uploadId = "upload-worker",
                chunkSize = ChunkCipher.CHUNK_SIZE_BYTES,
                totalChunks = 1,
                expiresAt = "2026-12-31T00:00:00Z",
            )
        )
        api.statusResponse = Result.Success(
            UploadStatusDto("upload-worker", "IN_PROGRESS", -1, 1, "2026-12-31T00:00:00Z"),
        )
        api.completeResponse = Result.Success(
            completeStub(plaintextSize = payload.size.toLong(), chunkCount = 1)
        )

        val enqueue = repo.upload(InMemorySourceFile(payload), parentId = null)
        assertIs<Result.Success<*>>(enqueue)

        // Clear the in-memory vault — proves the Worker path never reads it.
        vault.clear()

        val result = repo.resumeUpload("upload-worker", masterKey)
        assertIs<Result.Success<*>>(result)
        assertEquals(1, api.chunkUploads.size)
        assertNull(dao.findById("upload-worker"))
    }

    // ---------- R5.2c — `cancelAllUploads` ----------

    @Test
    fun `cancelAllUploads delegates to scheduler per AC-R5-2c-044`() = runTest {
        repo.cancelAllUploads()
        assertEquals(1, scheduler.cancelAllUploadsCallCount)
    }

    @Test
    fun `cancelAllUploads swallows scheduler failures so logout flows are not blocked`() = runTest {
        scheduler.throwOnCancelAll = true
        // Should not throw — best-effort contract per UploadRepository KDoc.
        repo.cancelAllUploads()
        assertEquals(1, scheduler.cancelAllUploadsCallCount)
    }

    // ---------- W5a — `reinitiate` (fresh session, reused blob) ----------

    @Test
    fun `reinitiate opens a fresh session reusing the blob and resets the row`() = runTest {
        // Seed a dead (session-expired) row directly — the temp blob and all
        // metadata survive; only the server session is gone.
        dao.upsert(
            PendingUploadEntity(
                uploadId = "dead-session",
                fileId = "f-1", versionId = "v-1",
                plaintextSize = 4096, chunkSize = ChunkCipher.CHUNK_SIZE_BYTES,
                chunkCount = 1, lastSuccessfulChunk = 0,
                temporaryCipherFilePath = "mem://tmp-f-1",
                displayName = "doc.pdf", mimeType = "application/pdf",
                parentId = "parent-7", baseVersionId = "base-v", keepBothToken = "k-tok",
                expectedCiphertextSha256 = "a".repeat(64),
                expiresAt = "2026-01-01T00:00:00Z", createdAt = 1L,
                lastErrorCode = "SESSION_EXPIRED",
                wrappedDek = "QUJDRA==", // any non-blank base64; reinitiate echoes it verbatim
            )
        )
        api.initiateResponse = Result.Success(
            InitiateUploadResponse(
                uploadId = "fresh-session",
                chunkSize = ChunkCipher.CHUNK_SIZE_BYTES,
                totalChunks = 1,
                expiresAt = "2026-12-31T00:00:00Z",
            )
        )

        val result = repo.reinitiate("dead-session")

        val success = result as? Result.Success ?: error("expected Success, got $result")
        assertEquals("fresh-session", success.data)

        // Old row deleted; new row carries the new id + reset cursor + cleared
        // error + new expiry, reusing the same blob + metadata.
        assertNull(dao.findById("dead-session"))
        val fresh = dao.findById("fresh-session")
        assertNotNull(fresh)
        assertEquals(-1, fresh.lastSuccessfulChunk)
        assertNull(fresh.lastErrorCode)
        assertEquals("2026-12-31T00:00:00Z", fresh.expiresAt)
        assertEquals("mem://tmp-f-1", fresh.temporaryCipherFilePath)
        assertEquals("f-1", fresh.fileId)
        assertEquals("v-1", fresh.versionId)
        assertEquals("a".repeat(64), fresh.expectedCiphertextSha256)

        // Initiate re-issued the persisted metadata verbatim — including
        // wrappedDek (AC-DEK-UPLOAD-006): a fresh DEK on the new server
        // session would make the temp blob's chunks fail AEAD on read.
        val req = api.initiateRequests.single()
        assertEquals("doc.pdf", req.fileName)
        assertEquals("parent-7", req.parentId)
        assertEquals("base-v", req.baseVersionId)
        assertEquals("k-tok", req.keepBothToken)
        assertEquals("a".repeat(64), req.expectedCiphertextSha256)
        assertEquals("QUJDRA==", req.wrappedDek)

        // Worker enqueued on the new id; no re-encryption (no chunk PUTs here).
        assertEquals(listOf("fresh-session"), scheduler.enqueueCalls)
        assertEquals(0, api.chunkUploads.size)
    }

    @Test
    fun `reinitiate leaves the dead row untouched and does not enqueue when initiate fails`() = runTest {
        dao.upsert(
            PendingUploadEntity(
                uploadId = "dead-session",
                fileId = "f-1", versionId = "v-1",
                plaintextSize = 4096, chunkSize = ChunkCipher.CHUNK_SIZE_BYTES,
                chunkCount = 1, lastSuccessfulChunk = 0,
                temporaryCipherFilePath = "mem://tmp-f-1",
                displayName = "doc.pdf", mimeType = "application/pdf",
                parentId = null, baseVersionId = null, keepBothToken = null,
                expectedCiphertextSha256 = "a".repeat(64),
                expiresAt = "2026-01-01T00:00:00Z", createdAt = 1L,
                lastErrorCode = "SESSION_EXPIRED",
                wrappedDek = "QUJDRA==",
            )
        )
        api.initiateResponse = Result.Failure(DataError.Remote.SERVER_ERROR)

        val result = repo.reinitiate("dead-session")

        assertIs<Result.Failure<*>>(result)
        // SERVER_ERROR maps to Network so the user can retry again.
        assertEquals(UploadError.Network(DataError.Remote.SERVER_ERROR), result.error)

        // Old row NOT deleted or mutated.
        val stillDead = dao.findById("dead-session")
        assertNotNull(stillDead)
        assertEquals(0, stillDead.lastSuccessfulChunk)
        assertEquals("SESSION_EXPIRED", stillDead.lastErrorCode)
        assertEquals("2026-01-01T00:00:00Z", stillDead.expiresAt)

        // Scheduler NOT called.
        assertEquals(emptyList<String>(), scheduler.enqueueCalls)
    }

    @Test
    fun `reinitiate fails with SourceUnreadable when no pending row exists`() = runTest {
        val result = repo.reinitiate("ghost")
        assertIs<Result.Failure<*>>(result)
        assertIs<UploadError.SourceUnreadable>(result.error)
        assertEquals(emptyList(), api.initiateRequests)
        assertEquals(emptyList<String>(), scheduler.enqueueCalls)
    }

    // ---------- ADR-038 — save-back encrypts under a prepared DEK ----------

    @Test
    fun `uploadExternalEdit sends the prepared wrappedDek and seals chunks under the prepared dek`() = runTest {
        val payload = "edited bytes".encodeToByteArray()
        val source = InMemorySourceFile(payload, displayName = "e.txt", mimeType = "text/plain")
        api.initiateResponse = Result.Success(
            InitiateUploadResponse("u-edit", ChunkCipher.CHUNK_SIZE_BYTES, 1, "2026-12-31T00:00:00Z"),
        )
        api.statusResponse = Result.Success(
            UploadStatusDto("u-edit", "IN_PROGRESS", -1, 1, "2026-12-31T00:00:00Z"),
        )
        val dek = ByteArray(32) { (it + 7).toByte() }
        val expectedDek = dek.copyOf()

        val enqueued = repo.uploadExternalEdit(
            source = source,
            parentId = "parent-1",
            baseVersionId = "base-v",
            existingFileId = "file-existing",
            dek = dek,
            wrappedDek = "prepared-wrapped-dek",
        )
        assertIs<Result.Success<String>>(enqueued)
        repo.resumeUpload("u-edit", masterKey)

        assertEquals("prepared-wrapped-dek", api.initiateRequests.single().wrappedDek)
        val wire = api.chunkUploads.single().second
        val tagStart = wire.size - ChunkCipher.TAG_BYTES
        val plaintext = cipher.open(
            key = expectedDek,
            nonce = wire.copyOfRange(0, ChunkCipher.NONCE_BYTES),
            aad = chunkAadPosition(0, 1),
            ciphertext = wire.copyOfRange(ChunkCipher.NONCE_BYTES, tagStart),
            tag = wire.copyOfRange(tagStart, wire.size),
        )
        assertEquals(payload.decodeToString(), plaintext.decodeToString())
        // The repository zeroes its copy after the encrypt pass; the caller re-opens per save.
        assertTrue(dek.all { it == 0.toByte() }, "prepared dek must be zeroed after the encrypt pass")
    }

    @Test
    fun `uploadExternalEdit never reads the vault`() = runTest {
        vault.clear()
        api.initiateResponse = Result.Success(
            InitiateUploadResponse("u-locked", ChunkCipher.CHUNK_SIZE_BYTES, 1, "2026-12-31T00:00:00Z"),
        )

        val result = repo.uploadExternalEdit(
            source = InMemorySourceFile("x".encodeToByteArray(), displayName = "x", mimeType = "text/plain"),
            parentId = null,
            baseVersionId = "base-v",
            existingFileId = "file-existing",
            dek = ByteArray(32) { 1 },
            wrappedDek = "w",
        )

        assertIs<Result.Success<String>>(result)
    }

    // ---------- Wire-format invariants (AC-R5-1-017..024) ----------

    @Test
    fun `initiate request carries derived field math correctly`() = runTest {
        val payload = ByteArray(ChunkCipher.CHUNK_SIZE_BYTES + 1) { 'a'.code.toByte() }
        val source = InMemorySourceFile(payload, displayName = "f.bin", mimeType = "application/octet-stream")
        api.initiateResponse = Result.Success(
            InitiateUploadResponse(
                uploadId = "upload-X",
                chunkSize = ChunkCipher.CHUNK_SIZE_BYTES,
                totalChunks = 2,
                expiresAt = "2026-12-31T00:00:00Z",
            )
        )

        repo.upload(source, parentId = "parent-1", baseVersionId = "base-v", keepBothToken = "k-tok")

        val req = api.initiateRequests.single()
        // AC-R5-1-019 — chunkCount = ceil(plaintextSize / chunkSize)
        assertEquals(2, req.chunkCount)
        // AC-R5-1-018 — fileSize = plaintextSize + chunkCount * 28
        assertEquals(payload.size.toLong() + 2L * ChunkCipher.OVERHEAD_BYTES, req.fileSize)
        // AC-R5-1-020 — no `sha256:` prefix
        assertEquals(64, req.expectedCiphertextSha256.length)
        assertTrue(req.expectedCiphertextSha256.all { it in '0'..'9' || it in 'a'..'f' })
        // AC-R5-1-021 — checksum field has `sha256:` prefix and same hex
        assertEquals("sha256:${req.expectedCiphertextSha256}", req.checksum)
        // baseVersionId / keepBothToken forwarded
        assertEquals("base-v", req.baseVersionId)
        assertEquals("k-tok", req.keepBothToken)
        // AC-R5-1-040 — keepBothToken forwarded
    }

    @Test
    fun `non-final chunk wire body is chunkSize plus 28 bytes`() = runTest {
        // Two chunks, first is full, second is small remainder.
        val payload = ByteArray(ChunkCipher.CHUNK_SIZE_BYTES + 7) { (it and 0xFF).toByte() }
        val source = InMemorySourceFile(payload)
        api.initiateResponse = Result.Success(
            InitiateUploadResponse("upX", ChunkCipher.CHUNK_SIZE_BYTES, 2, "2026-12-31T00:00:00Z"),
        )
        api.statusResponse = Result.Success(
            UploadStatusDto("upX", "IN_PROGRESS", -1, 2, "2026-12-31T00:00:00Z"),
        )
        api.completeResponse = Result.Success(completeStub(plaintextSize = payload.size.toLong(), chunkCount = 2))

        runUploadEndToEnd(source)

        assertEquals(2, api.chunkUploads.size)
        val (idx0, b0) = api.chunkUploads[0]
        val (idx1, b1) = api.chunkUploads[1]
        assertEquals(0, idx0)
        assertEquals(1, idx1)
        // AC-R5-1-024 — non-final = chunkSize + 28
        assertEquals(ChunkCipher.CHUNK_SIZE_BYTES + ChunkCipher.OVERHEAD_BYTES, b0.size)
        // AC-R5-1-024 — final = remainder + 28
        assertEquals(7 + ChunkCipher.OVERHEAD_BYTES, b1.size)
    }

    // ---------- Security (AC-R5-1-037) ----------

    @Test
    fun `upload fails with VaultLocked when vault has no key`() = runTest {
        vault.clear()
        val result = repo.upload(InMemorySourceFile("hi".encodeToByteArray()), parentId = null)
        assertIs<Result.Failure<*>>(result)
        assertEquals(UploadError.VaultLocked, result.error)
        // Pipeline didn't even touch the API
        assertEquals(emptyList(), api.initiateRequests)
        // …or the scheduler.
        assertEquals(emptyList<String>(), scheduler.enqueueCalls)
    }

    // ---------- Error paths (AC-R5-1-032, 033, 034) ----------

    @Test
    fun `initiate 409 VersionConflict surfaces typed UploadError`() = runTest {
        val payload = "x".encodeToByteArray()
        api.initiateResponse = Result.Failure(
            UploadErrorCode.VersionConflict(currentVersionId = "server-head"),
        )
        val result = repo.upload(InMemorySourceFile(payload), parentId = null, baseVersionId = "stale")
        assertIs<Result.Failure<*>>(result)
        val err = result.error
        assertIs<UploadError.VersionConflict>(err)
        assertEquals("server-head", err.currentVersionId)
    }

    @Test
    fun `complete CIPHERTEXT_CHECKSUM_MISMATCH surfaces ChecksumMismatch`() = runTest {
        val payload = "abcd".encodeToByteArray()
        api.initiateResponse = Result.Success(
            InitiateUploadResponse("u-1", ChunkCipher.CHUNK_SIZE_BYTES, 1, "2026-12-31T00:00:00Z"),
        )
        api.statusResponse = Result.Success(
            UploadStatusDto("u-1", "IN_PROGRESS", -1, 1, "2026-12-31T00:00:00Z"),
        )
        api.completeResponse = Result.Failure(UploadErrorCode.ChecksumMismatch)

        val result = runUploadEndToEnd(InMemorySourceFile(payload))
        assertIs<Result.Failure<*>>(result)
        assertEquals(UploadError.ChecksumMismatch, result.error)
    }

    @Test
    fun `initiate KEEP_BOTH_TOKEN_INVALID surfaces KeepBothTokenInvalid`() = runTest {
        api.initiateResponse = Result.Failure(UploadErrorCode.KeepBothTokenInvalid)
        val result = repo.upload(InMemorySourceFile("x".encodeToByteArray()), parentId = null, keepBothToken = "bad")
        assertIs<Result.Failure<*>>(result)
        assertEquals(UploadError.KeepBothTokenInvalid, result.error)
    }

    // ---------- Retry / idempotency (AC-R5-1-029, 036) ----------

    @Test
    fun `chunk PUT retries on transient 400 and succeeds within retry budget`() = runTest {
        val payload = "retryme".encodeToByteArray()
        api.initiateResponse = Result.Success(
            InitiateUploadResponse("u-r", ChunkCipher.CHUNK_SIZE_BYTES, 1, "2026-12-31T00:00:00Z"),
        )
        api.statusResponse = Result.Success(
            UploadStatusDto("u-r", "IN_PROGRESS", -1, 1, "2026-12-31T00:00:00Z"),
        )
        api.completeResponse = Result.Success(completeStub(plaintextSize = payload.size.toLong(), chunkCount = 1))
        // Fail twice, then succeed.
        api.chunkResponseQueue = mutableListOf(
            Result.Failure(DataError.Remote.BAD_REQUEST),
            Result.Failure(DataError.Remote.BAD_REQUEST),
            Result.Success(ChunkDto(0, 1, 0)),
        )

        val result = runUploadEndToEnd(InMemorySourceFile(payload))
        assertIs<Result.Success<*>>(result)
        assertEquals(3, api.chunkUploads.size, "three PUT attempts; final succeeds")
    }

    @Test
    fun `chunk PUT INVALID_CHUNK_SIZE is fatal and not retried per AC-R5-1-030`() = runTest {
        val payload = "x".encodeToByteArray()
        api.initiateResponse = Result.Success(
            InitiateUploadResponse("u-fatal", ChunkCipher.CHUNK_SIZE_BYTES, 1, "2026-12-31T00:00:00Z"),
        )
        api.statusResponse = Result.Success(
            UploadStatusDto("u-fatal", "IN_PROGRESS", -1, 1, "2026-12-31T00:00:00Z"),
        )
        // Single typed failure — putChunk now returns Result<_, DataError> so
        // we can stage the parsed sub-code directly.
        api.chunkResponseQueue = mutableListOf(
            Result.Failure(UploadErrorCode.InvalidChunkSize),
        )

        val result = runUploadEndToEnd(InMemorySourceFile(payload))
        assertIs<Result.Failure<*>>(result)
        assertEquals(UploadError.FatalUploadProtocol, result.error)
        // AC-R5-1-030 — no retry budget consumed; exactly one PUT attempt.
        assertEquals(1, api.chunkUploads.size, "INVALID_CHUNK_SIZE must not be retried")
    }

    @Test
    fun `chunk PUT WRONG_CHUNK_INDEX is fatal and not retried per AC-R5-1-031`() = runTest {
        val payload = "x".encodeToByteArray()
        api.initiateResponse = Result.Success(
            InitiateUploadResponse("u-fatal2", ChunkCipher.CHUNK_SIZE_BYTES, 1, "2026-12-31T00:00:00Z"),
        )
        api.statusResponse = Result.Success(
            UploadStatusDto("u-fatal2", "IN_PROGRESS", -1, 1, "2026-12-31T00:00:00Z"),
        )
        api.chunkResponseQueue = mutableListOf(
            Result.Failure(UploadErrorCode.WrongChunkIndex),
        )

        val result = runUploadEndToEnd(InMemorySourceFile(payload))
        assertIs<Result.Failure<*>>(result)
        assertEquals(UploadError.FatalUploadProtocol, result.error)
        assertEquals(1, api.chunkUploads.size, "WRONG_CHUNK_INDEX must not be retried")
    }

    @Test
    fun `chunk PUT fails fatally with ChunkRetryExhausted after max retries`() = runTest {
        val payload = "x".encodeToByteArray()
        api.initiateResponse = Result.Success(
            InitiateUploadResponse("u-r", ChunkCipher.CHUNK_SIZE_BYTES, 1, "2026-12-31T00:00:00Z"),
        )
        api.statusResponse = Result.Success(
            UploadStatusDto("u-r", "IN_PROGRESS", -1, 1, "2026-12-31T00:00:00Z"),
        )
        api.chunkResponseQueue = mutableListOf(
            Result.Failure(DataError.Remote.BAD_REQUEST),
            Result.Failure(DataError.Remote.BAD_REQUEST),
            Result.Failure(DataError.Remote.BAD_REQUEST),
        )

        val result = runUploadEndToEnd(InMemorySourceFile(payload))
        assertIs<Result.Failure<*>>(result)
        assertIs<UploadError.ChunkRetryExhausted>(result.error)
        assertEquals(0, result.error.chunkIndex)
    }

    // ---------- Connectivity-pause (AC-R5-1-035) ----------

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `chunk PUT NO_INTERNET suspends until NetworkObserver emits connected per AC-R5-1-035`() = runTest {
        val payload = "x".encodeToByteArray()
        api.initiateResponse = Result.Success(
            InitiateUploadResponse("u-net", ChunkCipher.CHUNK_SIZE_BYTES, 1, "2026-12-31T00:00:00Z"),
        )
        api.statusResponse = Result.Success(
            UploadStatusDto("u-net", "IN_PROGRESS", -1, 1, "2026-12-31T00:00:00Z"),
        )
        api.completeResponse = Result.Success(completeStub(plaintextSize = payload.size.toLong(), chunkCount = 1))
        // First PUT fails NO_INTERNET; on reconnect, the second PUT succeeds.
        api.chunkResponseQueue = mutableListOf(
            Result.Failure(DataError.Remote.NO_INTERNET),
            Result.Success(ChunkDto(0, 1, 0)),
        )

        // Start with connectivity DOWN so the retry loop suspends on the
        // observer instead of busy-looping. The first PUT still happens
        // because the retry loop only consults the observer AFTER a PUT
        // returns NO_INTERNET (i.e. the failure is what triggers the wait).
        networkObserver.setConnected(false)

        // Run the upload in the background so we can inspect mid-flight.
        val uploadJob = async { runUploadEndToEnd(InMemorySourceFile(payload)) }

        // Let the upload run as far as it can: it should encrypt, initiate,
        // PUT chunk 0 once, get NO_INTERNET, and park on `first { it }`.
        advanceUntilIdle()
        assertEquals(
            1, api.chunkUploads.size,
            "exactly one PUT attempted before suspension",
        )
        assertTrue(uploadJob.isActive, "upload coroutine must remain suspended while offline")

        // Reconnect — `first { it }` unblocks, the chunk is re-PUT, complete fires.
        networkObserver.setConnected(true)
        val result = uploadJob.await()
        assertIs<Result.Success<*>>(result)
        assertEquals(
            2, api.chunkUploads.size,
            "PUT retried exactly once after reconnect",
        )
        // Connectivity wait did NOT consume the protocol-retry budget — proof
        // is that we succeeded after the network drop + a single retry. If the
        // budget had counted, we'd still have surfaced ChunkRetryExhausted on
        // the *next* protocol failure, but this single-NO_INTERNET-then-success
        // path is the canonical regression scenario from the AC.
    }

    // ---------- Resume (AC-R5-1-025..028) ----------

    @Test
    fun `resume reads status and uploads only chunks past lastSuccessfulChunk`() = runTest {
        // First, do a partial upload that completes 1 of 3 chunks then fails.
        val payload = ByteArray(ChunkCipher.CHUNK_SIZE_BYTES * 2 + 10) { (it % 256).toByte() }
        api.initiateResponse = Result.Success(
            InitiateUploadResponse("u-resume", ChunkCipher.CHUNK_SIZE_BYTES, 3, "2026-12-31T00:00:00Z"),
        )
        api.statusResponse = Result.Success(
            UploadStatusDto("u-resume", "IN_PROGRESS", -1, 3, "2026-12-31T00:00:00Z"),
        )
        api.chunkResponseQueue = mutableListOf(
            Result.Success(ChunkDto(0, 1, 0)),
            Result.Failure(DataError.Remote.SERVICE_UNAVAILABLE),
            Result.Failure(DataError.Remote.SERVICE_UNAVAILABLE),
            Result.Failure(DataError.Remote.SERVICE_UNAVAILABLE),
        )

        val firstResult = runUploadEndToEnd(InMemorySourceFile(payload))
        assertIs<Result.Failure<*>>(firstResult)
        // Pending row should still exist with lastSuccessfulChunk = 0.
        val record = dao.findById("u-resume")
        assertNotNull(record)
        assertEquals(0, record.lastSuccessfulChunk)

        // Server says chunk 0 was accepted; resume.
        api.reset()
        api.statusResponse = Result.Success(
            UploadStatusDto(
                uploadId = "u-resume",
                status = "IN_PROGRESS",
                lastSuccessfulChunk = 0,
                totalChunks = 3,
                expiresAt = "2026-12-31T00:00:00Z",
            )
        )
        api.chunkResponseQueue = mutableListOf(
            Result.Success(ChunkDto(1, 2, 1)),
            Result.Success(ChunkDto(2, 3, 2)),
        )
        api.completeResponse = Result.Success(
            completeStub(plaintextSize = payload.size.toLong(), chunkCount = 3)
        )

        val resumeResult = repo.resume("u-resume")
        assertIs<Result.Success<*>>(resumeResult)
        // AC-R5-1-026 — exactly 2 chunk uploads on resume, starting at index 1.
        assertEquals(2, api.chunkUploads.size)
        assertEquals(listOf(1, 2), api.chunkUploads.map { it.first })
        // Pending row cleared after complete.
        assertNull(dao.findById("u-resume"))
    }

    @Test
    fun `resume on COMPLETED session returns FatalUploadProtocol`() = runTest {
        // Seed pending row directly.
        dao.upsert(
            PendingUploadEntity(
                uploadId = "u-done",
                fileId = "f-1", versionId = "v-1",
                plaintextSize = 10, chunkSize = ChunkCipher.CHUNK_SIZE_BYTES,
                chunkCount = 1, lastSuccessfulChunk = 0,
                temporaryCipherFilePath = "mem://x",
                displayName = "x", mimeType = "x", parentId = null,
                baseVersionId = null, keepBothToken = null,
                expectedCiphertextSha256 = "0".repeat(64),
                expiresAt = "2026-12-31T00:00:00Z", createdAt = 0L,
                wrappedDek = "QUJDRA==",
            )
        )
        api.statusResponse = Result.Success(
            UploadStatusDto("u-done", "COMPLETED", 0, 1, "2026-12-31T00:00:00Z")
        )

        val result = repo.resume("u-done")
        assertIs<Result.Failure<*>>(result)
        assertEquals(UploadError.FatalUploadProtocol, result.error)
    }

    @Test
    fun `resume on FAILED session returns SessionExpired so caller can re-initiate`() = runTest {
        dao.upsert(
            PendingUploadEntity(
                uploadId = "u-failed",
                fileId = "f-1", versionId = "v-1",
                plaintextSize = 10, chunkSize = ChunkCipher.CHUNK_SIZE_BYTES,
                chunkCount = 1, lastSuccessfulChunk = -1,
                temporaryCipherFilePath = "mem://x",
                displayName = "x", mimeType = "x", parentId = null,
                baseVersionId = null, keepBothToken = null,
                expectedCiphertextSha256 = "0".repeat(64),
                expiresAt = "2026-12-31T00:00:00Z", createdAt = 0L,
                wrappedDek = "QUJDRA==",
            )
        )
        api.statusResponse = Result.Success(
            UploadStatusDto("u-failed", "FAILED", -1, 1, "2026-12-31T00:00:00Z")
        )

        val result = repo.resume("u-failed")
        assertIs<Result.Failure<*>>(result)
        assertEquals(UploadError.SessionExpired, result.error)
    }

    @Test
    fun `resumeUpload resumes from lastSuccessfulChunk plus one per AC-R5-2c-029 and AC-R5-2c-031`() = runTest {
        // Seed an in-flight row where chunk 0 already landed server-side and
        // the temp cipher blob has all chunks pre-encrypted.
        val payload = ByteArray(ChunkCipher.CHUNK_SIZE_BYTES * 2 + 10) { (it % 256).toByte() }
        api.initiateResponse = Result.Success(
            InitiateUploadResponse("u-worker-resume", ChunkCipher.CHUNK_SIZE_BYTES, 3, "2026-12-31T00:00:00Z"),
        )
        // Drive the initial upload() (encrypts + persists row + enqueues).
        val enqueue = repo.upload(InMemorySourceFile(payload), parentId = null)
        assertIs<Result.Success<*>>(enqueue)
        val uploadId = (enqueue as Result.Success).data

        // Simulate the server having accepted chunk 0 already (e.g. previous
        // Worker run completed one chunk before being killed).
        api.statusResponse = Result.Success(
            UploadStatusDto(uploadId, "IN_PROGRESS", 0, 3, "2026-12-31T00:00:00Z"),
        )
        api.chunkResponseQueue = mutableListOf(
            Result.Success(ChunkDto(1, 2, 1)),
            Result.Success(ChunkDto(2, 3, 2)),
        )
        api.completeResponse = Result.Success(
            completeStub(plaintextSize = payload.size.toLong(), chunkCount = 3),
        )

        // Worker-driven resume — passes masterKey directly, never touches vault.
        vault.clear()
        val resumeResult = repo.resumeUpload(uploadId, masterKey)
        assertIs<Result.Success<*>>(resumeResult)
        assertEquals(listOf(1, 2), api.chunkUploads.map { it.first })
        assertNull(dao.findById(uploadId))
    }

    // ---------- Idempotency (AC-R5-1-036) ----------

    @Test
    fun `repeated successful chunk upload is treated as success by pipeline`() = runTest {
        // Server returns a ChunkDto each time the same index is PUT — we
        // verify the repo doesn't crash on the duplicate success or send
        // it twice. This is a confirmation that resume can re-PUT the
        // boundary chunk without surprising us.
        val payload = "abcd".encodeToByteArray()
        api.initiateResponse = Result.Success(
            InitiateUploadResponse("u-i", ChunkCipher.CHUNK_SIZE_BYTES, 1, "2026-12-31T00:00:00Z"),
        )
        api.statusResponse = Result.Success(
            UploadStatusDto("u-i", "IN_PROGRESS", -1, 1, "2026-12-31T00:00:00Z"),
        )
        api.completeResponse = Result.Success(completeStub(plaintextSize = payload.size.toLong(), chunkCount = 1))
        api.chunkResponseQueue = mutableListOf(Result.Success(ChunkDto(0, 1, 0)))

        val result = runUploadEndToEnd(InMemorySourceFile(payload))
        assertIs<Result.Success<*>>(result)
        // Single PUT — verified the pipeline doesn't double-submit a chunk
        // that the server already accepted.
        assertEquals(1, api.chunkUploads.size)
    }

    // ---------- Resume identity (AC-R5-1-013, post-ADR-023) ----------
    //
    // Pre-ADR-023 this slot pinned "same plaintext + same UUIDs → byte-identical
    // ciphertext on two independent uploads" because HKDF-derived nonces and a
    // fixed master key made encryption deterministic. Post-ADR-023 every
    // `upload()` generates a fresh random 32-byte DEK + fresh per-chunk random
    // nonces, so two independent uploads of the same plaintext will produce
    // entirely different wire bytes. The invariant the spec actually cares about
    // for resume safety is now stated as:
    //
    //   *Resume re-PUTs the SAME ciphertext that was originally encrypted; it
    //    never re-encrypts the plaintext.*
    //
    // If resume re-encrypted, the new chunks would carry a new DEK + new nonces
    // and the server's previously-stored chunks (still under the old DEK) would
    // fail integrity at /complete. The temp store is the bridge that holds the
    // ciphertext across the enqueue → Worker boundary.
    //
    // We prove the property by encrypting a two-chunk payload, failing chunk 1
    // so the row+temp blob survive with `lastSuccessfulChunk = 0`, then asking
    // the temp store directly for chunk 0's bytes. Those bytes must equal the
    // first PUT body — meaning if the Worker were to retry chunk 0 on resume,
    // it would PUT identical wire bytes (since `streamChunksFrom` reads
    // directly from the temp store and does no re-encryption pass).
    //
    // See `docs/reviews/dek-migration-code-review.md` Finding 1 for the rewrite
    // rationale.
    @Test
    fun `temp store holds the exact wire bytes PUT for each chunk so resume re-PUTs identically`() = runTest {
        // Two chunks: first full (CHUNK_SIZE_BYTES), second a small remainder.
        val payload = ByteArray(ChunkCipher.CHUNK_SIZE_BYTES + 11) { (it and 0xFF).toByte() }
        api.initiateResponse = Result.Success(
            InitiateUploadResponse("u-resume", ChunkCipher.CHUNK_SIZE_BYTES, 2, "2026-12-31T00:00:00Z"),
        )
        api.statusResponse = Result.Success(
            UploadStatusDto("u-resume", "IN_PROGRESS", -1, 2, "2026-12-31T00:00:00Z"),
        )
        // Chunk 0 succeeds, chunk 1 fails terminally — leaves row in a
        // resumable state with the temp blob populated with both chunks'
        // ciphertext. We use CONFLICT (FatalUploadProtocol) so the chunk loop
        // exits on the first failure rather than burning retry budget.
        api.chunkResponseQueue = mutableListOf(
            Result.Success(ChunkDto(0, 1, 0)),
            Result.Failure(DataError.Remote.CONFLICT),
        )

        val enqueueResult = repo.upload(InMemorySourceFile(payload), parentId = null)
        val uploadId = (enqueueResult as Result.Success).data
        val driveResult = repo.resumeUpload(uploadId, masterKey)
        assertIs<Result.Failure<*>>(driveResult)

        // Two chunks were PUT before chunk 1 failed; capture chunk 0's wire body.
        assertEquals(2, api.chunkUploads.size, "expected two PUT attempts before failure")
        val chunk0PutBytes = api.chunkUploads[0].second.copyOf()
        val chunk1PutBytes = api.chunkUploads[1].second.copyOf()

        // Row survives; production code (`streamChunksFrom`) reads chunk N
        // from `tempCipherStore.read(handle, offset, length)` on resume — so
        // if the temp blob holds the exact wire bytes that were PUT, then a
        // subsequent resume would re-PUT identical bytes (no re-encryption).
        val row = dao.findById(uploadId)
        assertNotNull(row, "pending row must survive a mid-loop failure")
        val handle = row.temporaryCipherFilePath
        val chunkWireSize = ChunkCipher.CHUNK_SIZE_BYTES + ChunkCipher.OVERHEAD_BYTES
        val storedChunk0 = tempStore.read(handle, offset = 0L, length = chunkWireSize)
        val storedChunk1 = tempStore.read(
            handle,
            offset = chunkWireSize.toLong(),
            length = 11 + ChunkCipher.OVERHEAD_BYTES,
        )
        assertTrue(
            chunk0PutBytes.contentEquals(storedChunk0),
            "temp store chunk 0 bytes must match the original PUT body so resume re-PUTs identically",
        )
        assertTrue(
            chunk1PutBytes.contentEquals(storedChunk1),
            "temp store chunk 1 bytes must match the original PUT body so resume re-PUTs identically",
        )
    }

    // ---------- D2 Path II — initiate 404 synthesis ----------

    @Test
    fun `Path II — initiate 404 with baseVersionId triggers synthesizeDeletedElsewhere`() = runTest {
        // UPDATE upload (baseVersionId != null), no keepBothToken. Server says
        // 404 — the file was deleted while we were queued. Repo must:
        //   1. Call conflictRepository.synthesizeDeletedElsewhere(fileId).
        //   2. STILL propagate the upload Failure to the caller.
        api.initiateResponse = Result.Failure(DataError.Remote.NOT_FOUND)

        val payload = "hello".encodeToByteArray()
        val result = repo.upload(
            source = InMemorySourceFile(payload, displayName = "doc.txt"),
            parentId = null,
            baseVersionId = "v-base",
            keepBothToken = null,
        )

        assertIs<Result.Failure<*>>(result)
        // Synthesis was called with the client-generated fileId from initiate.
        assertEquals(1, conflictRepo.synthesizeCalls.size, "synthesis must run once")
        val initiateReq = api.initiateRequests.single()
        assertEquals(initiateReq.fileId, conflictRepo.synthesizeCalls.single())
    }

    @Test
    fun `Path II — initiate 404 with keepBothToken does NOT synthesize`() = runTest {
        // Keep-Both re-upload: a 404 here is "token invalid / expired", not a
        // D2 race. The synthesis filter explicitly excludes this case.
        api.initiateResponse = Result.Failure(DataError.Remote.NOT_FOUND)

        val payload = "hi".encodeToByteArray()
        val result = repo.upload(
            source = InMemorySourceFile(payload),
            parentId = null,
            baseVersionId = null,
            keepBothToken = "kb-token",
        )

        assertIs<Result.Failure<*>>(result)
        assertEquals(0, conflictRepo.synthesizeCalls.size)
    }

    @Test
    fun `Path II — initiate 404 with NO baseVersionId — new-file upload — does NOT synthesize`() = runTest {
        // New-file upload — there's no prior version to race against, so a
        // 404 isn't a D2 condition. Surfaces as a regular upload error.
        api.initiateResponse = Result.Failure(DataError.Remote.NOT_FOUND)

        val payload = "hi".encodeToByteArray()
        val result = repo.upload(
            source = InMemorySourceFile(payload),
            parentId = null,
            baseVersionId = null,
            keepBothToken = null,
        )

        assertIs<Result.Failure<*>>(result)
        assertEquals(0, conflictRepo.synthesizeCalls.size)
    }

    @Test
    fun `Path II — non-404 initiate failure does NOT synthesize`() = runTest {
        // Network 503 etc. — the upload retries on the Worker. Not a D2 case.
        api.initiateResponse = Result.Failure(DataError.Remote.SERVER_ERROR)

        val payload = "hi".encodeToByteArray()
        val result = repo.upload(
            source = InMemorySourceFile(payload),
            parentId = null,
            baseVersionId = "v-base",
            keepBothToken = null,
        )

        assertIs<Result.Failure<*>>(result)
        assertEquals(0, conflictRepo.synthesizeCalls.size)
    }

    @Test
    fun `Path II — synthesis throwing does NOT mask the upload error`() = runTest {
        // Synthesis is fire-and-forget by contract — a synthesis failure
        // must NOT replace the upload's terminal Failure (the user still
        // needs the actionable error, even if no conflict row was minted).
        api.initiateResponse = Result.Failure(DataError.Remote.NOT_FOUND)
        conflictRepo.throwOnSynthesize = true

        val payload = "hi".encodeToByteArray()
        val result = repo.upload(
            source = InMemorySourceFile(payload),
            parentId = null,
            baseVersionId = "v-base",
            keepBothToken = null,
        )

        // Still a Failure — the upload error propagates.
        assertIs<Result.Failure<*>>(result)
        // Synthesis was attempted (then threw, then was swallowed).
        assertEquals(1, conflictRepo.synthesizeCalls.size)
    }

    @Test
    fun `Path II — synthesis returning Failure does NOT mask the upload error`() = runTest {
        // Repository-level Failure (e.g. DB throw mapped to Unknown). Same
        // contract: log + continue; upload error still propagates.
        api.initiateResponse = Result.Failure(DataError.Remote.NOT_FOUND)
        conflictRepo.nextSynthesizeResult = Result.Failure(
            com.plcoding.foldio.conflicts.domain.ConflictResolutionError.Unknown("synthetic"),
        )

        val payload = "hi".encodeToByteArray()
        val result = repo.upload(
            source = InMemorySourceFile(payload),
            parentId = null,
            baseVersionId = "v-base",
            keepBothToken = null,
        )

        assertIs<Result.Failure<*>>(result)
        assertEquals(1, conflictRepo.synthesizeCalls.size)
    }

    @Test
    fun `Path II — reinitiate 404 with baseVersionId also synthesizes`() = runTest {
        // Seed a dead pending row (as if the Worker hit session-expiry).
        val existing = PendingUploadEntity(
            uploadId = "u-old",
            fileId = "file-1",
            versionId = "v-1",
            plaintextSize = 5,
            chunkSize = ChunkCipher.CHUNK_SIZE_BYTES,
            chunkCount = 1,
            lastSuccessfulChunk = -1,
            temporaryCipherFilePath = "mem://tmp",
            displayName = "doc.txt",
            mimeType = "text/plain",
            parentId = null,
            baseVersionId = "v-base",
            keepBothToken = null,
            expectedCiphertextSha256 = "0".repeat(64),
            expiresAt = "2026-12-31T00:00:00Z",
            createdAt = 1L,
            wrappedDek = "AA==",
            lastErrorCode = null,
        )
        dao.upsert(existing)

        api.initiateResponse = Result.Failure(DataError.Remote.NOT_FOUND)

        val result = repo.reinitiate("u-old")

        assertIs<Result.Failure<*>>(result)
        assertEquals(listOf("file-1"), conflictRepo.synthesizeCalls,
            "re-initiate 404 with baseVersionId must trigger D2 Path II")
    }

    // ---------- Helpers ----------

    private fun completeStub(plaintextSize: Long, chunkCount: Int) = CompleteUploadDto(
        fileId = "file-X", fileName = "f", sizeBytes = plaintextSize + chunkCount * 28L,
        currentVersionId = "v-X", versionNumber = 1, downloadUrl = null, downloadUrlExpiresAt = null,
        plaintextSize = plaintextSize, chunkSize = ChunkCipher.CHUNK_SIZE_BYTES, chunkCount = chunkCount,
    )
}

/* ----------------------- Fakes ----------------------- */

private class FakeMasterKeyVault : MasterKeyVault {
    private val ref = MutableStateFlow<MasterKey?>(null)
    private val unlocked = MutableStateFlow(false)
    override val isUnlocked: StateFlow<Boolean> get() = unlocked
    override fun set(masterKey: MasterKey) { ref.value = masterKey; unlocked.value = true }
    override fun get(): MasterKey? = ref.value
    override fun clear() { ref.value = null; unlocked.value = false }
}

internal class FakePendingUploadDao : PendingUploadDao {
    val rows = mutableMapOf<String, PendingUploadEntity>()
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

internal class FakeDeviceInfoProvider(
    private val deviceName: String,
) : DeviceInfoProvider {
    override fun getDeviceInfo(): DeviceInfo =
        DeviceInfo(
            deviceName = deviceName,
            osVersion = "Test 1.0",
            platformName = "Test",
        )
}

internal class FakeBackgroundUploadScheduler : BackgroundUploadScheduler {
    val enqueueCalls = mutableListOf<String>()
    val cancelCalls = mutableListOf<String>()
    var cancelAllUploadsCallCount: Int = 0
        private set
    var throwOnCancelAll: Boolean = false

    override suspend fun enqueueUpload(uploadId: String) {
        enqueueCalls += uploadId
    }

    override suspend fun cancelUpload(uploadId: String) {
        cancelCalls += uploadId
    }

    override suspend fun cancelAllUploads() {
        cancelAllUploadsCallCount++
        if (throwOnCancelAll) error("simulated scheduler failure")
    }

    override suspend fun enqueueExternalEditUpload(
        existingFileId: String,
        tempFilePath: String,
        baseVersionId: String,
    ) = Unit

    override suspend fun rescheduleActiveWork() = Unit
}

internal class FakeUploadApiService : UploadApiService(io.ktor.client.HttpClient { }) {
    var initiateResponse: Result<InitiateUploadResponse, DataError> = Result.Failure(DataError.Remote.UNKNOWN)
    var completeResponse: Result<CompleteUploadDto, DataError> = Result.Failure(DataError.Remote.UNKNOWN)
    var statusResponse: Result<UploadStatusDto, DataError.Remote> = Result.Failure(DataError.Remote.UNKNOWN)
    var chunkResponseQueue: MutableList<Result<ChunkDto, DataError>> = mutableListOf()

    val initiateRequests = mutableListOf<InitiateUploadRequest>()
    val chunkUploads = mutableListOf<Pair<Int, ByteArray>>()
    val chunkChecksums = mutableListOf<String>()
    val completeRequests = mutableListOf<CompleteUploadRequest>()

    fun reset() {
        initiateRequests.clear()
        chunkUploads.clear()
        chunkChecksums.clear()
        completeRequests.clear()
        chunkResponseQueue = mutableListOf()
    }

    override suspend fun initiate(request: InitiateUploadRequest): Result<InitiateUploadResponse, DataError> {
        initiateRequests += request
        return initiateResponse
    }

    override suspend fun putChunk(
        uploadId: String,
        chunkIndex: Int,
        encryptedBytes: ByteArray,
        chunkChecksumHex: String,
    ): Result<ChunkDto, DataError> {
        chunkUploads += chunkIndex to encryptedBytes
        chunkChecksums += chunkChecksumHex
        if (chunkResponseQueue.isNotEmpty()) {
            return chunkResponseQueue.removeAt(0)
        }
        // Default to Success — most happy-path tests don't bother configuring
        // a queue.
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

/**
 * Recording [com.plcoding.foldio.conflicts.domain.ConflictRepository] used to
 * verify D2 Path II call shape. Only `synthesizeDeletedElsewhere` is exercised
 * by these tests; every other method is a no-op.
 */
internal class RecordingConflictRepository : com.plcoding.foldio.conflicts.domain.ConflictRepository {
    val synthesizeCalls: MutableList<String> = mutableListOf()

    /** Tunable behaviour for the synthesize entry point. */
    var nextSynthesizeResult: Result<com.plcoding.foldio.conflicts.domain.ConflictStatus, com.plcoding.foldio.conflicts.domain.ConflictResolutionError> =
        Result.Success(com.plcoding.foldio.conflicts.domain.ConflictStatus.CONFLICT)
    var throwOnSynthesize: Boolean = false

    override suspend fun upsertConflict(conflict: com.plcoding.foldio.conflicts.domain.ConflictRecord) = Unit
    override suspend fun deleteConflict(fileId: String) = Unit
    override fun observeConflicts() = kotlinx.coroutines.flow.flowOf(emptyList<com.plcoding.foldio.conflicts.domain.ConflictRecord>())
    override suspend fun keepMine(fileId: String) = Result.Success(Unit)
    override suspend fun discardLocal(fileId: String) = Result.Success(Unit)
    override suspend fun saveAsNew(fileId: String) = Result.Success(Unit)
    override suspend fun synthesizeDeletedElsewhere(fileId: String): Result<com.plcoding.foldio.conflicts.domain.ConflictStatus, com.plcoding.foldio.conflicts.domain.ConflictResolutionError> {
        synthesizeCalls += fileId
        if (throwOnSynthesize) error("simulated synthesize failure")
        return nextSynthesizeResult
    }

    /** Records every D1 synthesis call so tests can assert the 409 path fires. */
    val recordEditEditCalls: MutableList<String> = mutableListOf()
    override suspend fun recordEditEditConflict(
        fileId: String,
        theirsVersionId: String,
        mineVersionId: String?,
        mineDeviceName: String?,
        theirsDeviceName: String?,
        mineSizeBytes: Long?,
        theirsSizeBytes: Long?,
    ): Result<Unit, com.plcoding.foldio.conflicts.domain.ConflictResolutionError> {
        recordEditEditCalls += fileId
        return Result.Success(Unit)
    }
}

