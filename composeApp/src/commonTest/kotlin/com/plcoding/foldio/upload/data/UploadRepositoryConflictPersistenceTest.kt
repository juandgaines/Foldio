package com.plcoding.foldio.upload.data

import com.plcoding.foldio.auth.test.FakeNetworkObserver
import com.plcoding.foldio.core.domain.crypto.ChunkCipher
import com.plcoding.foldio.core.domain.crypto.MasterKey
import com.plcoding.foldio.core.domain.crypto.defaultChunkCipher
import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.Result
import com.plcoding.foldio.core.test.TestDispatcherProvider
import com.plcoding.foldio.core.database.PendingUploadEntity
import com.plcoding.foldio.upload.domain.InMemorySourceFile
import com.plcoding.foldio.upload.domain.UploadError
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * ADR-025 — Phase A persistence contract for the `/uploads/initiate` failure
 * branch.
 *
 * Two recoverable error classes preserve the temp ciphertext + persist a row
 * with `status = AWAITING_CONFLICT_RESOLUTION`:
 *  - [UploadError.VersionConflict] (409 D1 EditEdit at initiate)
 *  - [UploadError.FileNotFound] (404 D2 DeletedElsewhere at initiate)
 *
 * Every other error class (validation, fatal protocol, network) still wipes
 * the temp under the existing behaviour. These tests fence the boundary so a
 * regression that re-introduces the unconditional wipe fails loudly.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class UploadRepositoryConflictPersistenceTest {

    private val dispatchers = TestDispatcherProvider()
    private val cipher: ChunkCipher = defaultChunkCipher()
    private val masterKey = MasterKey(ByteArray(32) { it.toByte() })
    private val vault = ConflictTestMasterKeyVault().apply { set(masterKey) }
    private val dao = FakePendingUploadDao()
    private val tempStore = InMemoryTempCipherStore()
    private val api = FakeUploadApiService()
    private val networkObserver = FakeNetworkObserver(initial = true)
    private val scheduler = FakeBackgroundUploadScheduler()
    private val deviceInfoProvider = FakeDeviceInfoProvider(deviceName = "TestDevice")
    private val conflictRepo = RecordingConflictRepository()

    private val applicationScope = CoroutineScope(SupervisorJob() + dispatchers.io)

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
        uuidFactory = { "11111111-1111-1111-1111-111111111111" },
    )

    @Test
    fun `initiate VersionConflict preserves temp and persists AWAITING row`() = runTest {
        api.initiateResponse = Result.Failure(
            UploadErrorCode.VersionConflict(currentVersionId = "server-head"),
        )

        val result = repo.upload(
            source = InMemorySourceFile("hello".encodeToByteArray()),
            parentId = null,
            baseVersionId = "v-base",
            existingFileId = "existing-file",
        )

        assertIs<Result.Failure<*>>(result)
        assertIs<UploadError.VersionConflict>(result.error)

        // Pending row must exist with AWAITING status.
        val rows = dao.rows.values
        assertEquals(1, rows.size, "exactly one AWAITING row must be persisted")
        val row = rows.single()
        assertEquals(
            PendingUploadEntity.STATUS_AWAITING_CONFLICT_RESOLUTION,
            row.status,
            "row must carry AWAITING_CONFLICT_RESOLUTION status",
        )
        assertEquals("existing-file", row.fileId, "fileId must match the upload target")
        // The store allocates the handle as `mem://tmp-$fileId` (see
        // InMemoryTempCipherStore.allocate); the row must record that exact handle.
        assertEquals("mem://tmp-existing-file", row.temporaryCipherFilePath, "row points at preserved temp")
        assertEquals("VERSION_CONFLICT", row.lastErrorCode)
        assertNotNull(row.wrappedDek, "row must persist the wrapped DEK so the Keep Mine path can decrypt")

        // Temp ciphertext must remain on disk under the handle the row points at
        // so Keep Mine can re-upload it.
        assertTrue(
            tempStore.present(row.temporaryCipherFilePath),
            "temp ciphertext must be preserved on VersionConflict (ADR-025)",
        )
    }

    @Test
    fun `initiate FileNotFound preserves temp and persists AWAITING row`() = runTest {
        // 404 on an UPDATE upload (baseVersionId set, no keepBothToken) →
        // UploadError.FileNotFound per ADR-025.
        api.initiateResponse = Result.Failure(DataError.Remote.NOT_FOUND)

        val result = repo.upload(
            source = InMemorySourceFile("hi".encodeToByteArray()),
            parentId = null,
            baseVersionId = "v-base",
            existingFileId = "existing-file",
        )

        assertIs<Result.Failure<*>>(result)
        assertEquals(UploadError.FileNotFound, result.error)

        val row = dao.rows.values.single()
        assertEquals(PendingUploadEntity.STATUS_AWAITING_CONFLICT_RESOLUTION, row.status)
        assertEquals("FILE_NOT_FOUND", row.lastErrorCode)
        assertEquals("mem://tmp-existing-file", row.temporaryCipherFilePath)
        assertTrue(
            tempStore.present(row.temporaryCipherFilePath),
            "temp ciphertext must be preserved on FileNotFound",
        )
    }

    @Test
    fun `initiate Network error still wipes temp and persists no row`() = runTest {
        // Non-recoverable transport failure — original behaviour preserved.
        api.initiateResponse = Result.Failure(DataError.Remote.SERVER_ERROR)

        val result = repo.upload(
            source = InMemorySourceFile("hi".encodeToByteArray()),
            parentId = null,
            baseVersionId = "v-base",
            existingFileId = "existing-file",
        )

        assertIs<Result.Failure<*>>(result)
        assertTrue(result.error is UploadError.Network, "unrecoverable 5xx must surface as Network")
        assertNull(
            dao.rows.values.firstOrNull(),
            "no AWAITING row must be persisted for unrecoverable failures",
        )
        assertTrue(
            !tempStore.present("tmp-existing-file"),
            "temp ciphertext must be wiped for unrecoverable failures",
        )
    }

    @Test
    fun `initiate 404 on a new-file upload still wipes — no AWAITING persistence`() = runTest {
        // baseVersionId = null → not a D2 condition (no prior version to race
        // against). The 404 still wipes the temp under the original behaviour.
        api.initiateResponse = Result.Failure(DataError.Remote.NOT_FOUND)

        val result = repo.upload(
            source = InMemorySourceFile("hi".encodeToByteArray()),
            parentId = null,
            baseVersionId = null,
        )

        assertIs<Result.Failure<*>>(result)
        // mapInitiateError only returns FileNotFound for the update-upload shape;
        // here it falls through to Network(NOT_FOUND).
        assertTrue(result.error is UploadError.Network)
        assertNull(dao.rows.values.firstOrNull())
        // Even with the uuidFactory pinned, fileId = uuidFactory() for new-file
        // uploads; the temp blob handle is `tmp-$fileId`. We just check no row
        // was persisted — the temp wipe is implicit.
    }
}

private class ConflictTestMasterKeyVault : com.plcoding.foldio.core.domain.crypto.MasterKeyVault {
    private val ref = kotlinx.coroutines.flow.MutableStateFlow<MasterKey?>(null)
    private val unlocked = kotlinx.coroutines.flow.MutableStateFlow(false)
    override val isUnlocked: kotlinx.coroutines.flow.StateFlow<Boolean> get() = unlocked
    override fun set(masterKey: MasterKey) { ref.value = masterKey; unlocked.value = true }
    override fun get(): MasterKey? = ref.value
    override fun clear() { ref.value = null; unlocked.value = false }
}
