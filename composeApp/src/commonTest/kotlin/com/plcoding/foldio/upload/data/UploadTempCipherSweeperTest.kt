package com.plcoding.foldio.upload.data

import com.plcoding.foldio.conflicts.domain.ConflictRecord
import com.plcoding.foldio.conflicts.domain.ConflictRepository
import com.plcoding.foldio.conflicts.domain.ConflictResolutionError
import com.plcoding.foldio.conflicts.domain.ConflictStatus
import com.plcoding.foldio.core.domain.util.Result
import com.plcoding.foldio.core.test.TestDispatcherProvider
import com.plcoding.foldio.upload.data.database.PendingUploadEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

/**
 * Tests for [UploadTempCipherSweeper] (Gap C). Covers orphan-blob reaping with
 * the safety-floor (old orphan reaped / fresh orphan preserved / live blob
 * preserved) and the 30-day AWAITING TTL (expired cleaned incl. the conflict
 * row via ConflictRepository / not-yet-expired preserved).
 */
class UploadTempCipherSweeperTest {

    private val dispatchers = TestDispatcherProvider()
    private val applicationScope = CoroutineScope(SupervisorJob() + dispatchers.io)
    private val fixedNow = Instant.parse("2026-06-08T12:00:00Z")
    private val clock = object : Clock {
        override fun now(): Instant = fixedNow
    }

    private val dao = FakePendingUploadDao()
    private val conflictRepo = FakeConflictRepository()
    private val store = InMemoryTempCipherStore()

    @AfterTest
    fun teardown() {
        applicationScope.cancel()
    }

    private fun newSweeper() = UploadTempCipherSweeper(
        pendingUploadDao = dao,
        conflictRepository = conflictRepo,
        tempCipherStore = store,
        applicationScope = applicationScope,
        dispatchers = dispatchers,
        logger = com.plcoding.foldio.sync.data.fakes.NoOpLogger,
        clock = clock,
    )

    private suspend fun seedBlob(uploadId: String, ageMillisAgo: Long): String {
        val handle = store.allocate(uploadId)
        store.lastModifiedByHandle[handle] = fixedNow.toEpochMilliseconds() - ageMillisAgo
        return handle
    }

    private suspend fun seedRow(
        uploadId: String,
        fileId: String,
        handle: String,
        status: String = PendingUploadEntity.STATUS_IN_FLIGHT,
        expiresAt: String = "2027-01-01T00:00:00Z",
    ) {
        dao.upsert(
            PendingUploadEntity(
                uploadId = uploadId,
                fileId = fileId,
                versionId = "v-$fileId",
                plaintextSize = 10L,
                chunkSize = 16,
                chunkCount = 1,
                lastSuccessfulChunk = -1,
                temporaryCipherFilePath = handle,
                displayName = "doc.txt",
                mimeType = "text/plain",
                parentId = null,
                baseVersionId = null,
                keepBothToken = null,
                expectedCiphertextSha256 = "sha",
                expiresAt = expiresAt,
                createdAt = 1_000L,
                wrappedDek = "wrap",
                status = status,
            ),
        )
    }

    @Test
    fun `old orphan blob is reaped`() = runTest {
        val orphan = seedBlob("tmp-orphan", ageMillisAgo = 2.hours.inWholeMilliseconds)

        newSweeper().sweep()

        assertFalse(store.present(orphan), "orphan older than the safety floor should be deleted")
    }

    @Test
    fun `fresh orphan blob within the safety floor is preserved`() = runTest {
        val fresh = seedBlob("tmp-fresh", ageMillisAgo = 5.minutes.inWholeMilliseconds)

        newSweeper().sweep()

        assertTrue(store.present(fresh), "orphan younger than the safety floor must be preserved")
    }

    @Test
    fun `live blob with a pending row is preserved regardless of age`() = runTest {
        val handle = seedBlob("tmp-live", ageMillisAgo = 5.hours.inWholeMilliseconds)
        seedRow(uploadId = "srv-live", fileId = "fLive", handle = handle)

        newSweeper().sweep()

        assertTrue(store.present(handle), "a blob referenced by a pending_uploads row is not an orphan")
    }

    @Test
    fun `expired AWAITING row is fully cleaned including the conflict row`() = runTest {
        val handle = seedBlob("tmp-await", ageMillisAgo = 1.minutes.inWholeMilliseconds)
        seedRow(
            uploadId = "srv-await",
            fileId = "fAwait",
            handle = handle,
            status = PendingUploadEntity.STATUS_AWAITING_CONFLICT_RESOLUTION,
            expiresAt = "2026-01-01T00:00:00Z", // before fixedNow
        )

        newSweeper().sweep()

        assertFalse(store.present(handle), "expired AWAITING blob should be wiped")
        assertNull(dao.findById("srv-await"), "expired AWAITING row should be deleted")
        assertTrue(
            conflictRepo.deletedFileIds.contains("fAwait"),
            "matching conflict row should be deleted via ConflictRepository.deleteConflict",
        )
    }

    @Test
    fun `not-yet-expired AWAITING row is preserved`() = runTest {
        val handle = seedBlob("tmp-await2", ageMillisAgo = 1.minutes.inWholeMilliseconds)
        seedRow(
            uploadId = "srv-await2",
            fileId = "fAwait2",
            handle = handle,
            status = PendingUploadEntity.STATUS_AWAITING_CONFLICT_RESOLUTION,
            expiresAt = "2027-01-01T00:00:00Z", // after fixedNow
        )

        newSweeper().sweep()

        assertTrue(store.present(handle), "AWAITING blob before its TTL must survive")
        assertTrue(dao.findById("srv-await2") != null, "AWAITING row before its TTL must survive")
        assertEquals(
            emptyList(),
            conflictRepo.deletedFileIds,
            "no conflict deletion before the TTL",
        )
    }
}

/**
 * Minimal [ConflictRepository] fake recording [deleteConflict] calls — the only
 * method the sweeper exercises. The resolution paths are never invoked here.
 */
private class FakeConflictRepository : ConflictRepository {
    val deletedFileIds = mutableListOf<String>()

    override suspend fun deleteConflict(fileId: String) {
        deletedFileIds += fileId
    }

    override suspend fun upsertConflict(conflict: ConflictRecord) = Unit
    override fun observeConflicts(): Flow<List<ConflictRecord>> = flowOf(emptyList())
    override suspend fun keepMine(fileId: String): Result<Unit, ConflictResolutionError> =
        error("not used by the sweeper test")
    override suspend fun saveAsNew(fileId: String): Result<Unit, ConflictResolutionError> =
        error("not used by the sweeper test")
    override suspend fun discardLocal(fileId: String): Result<Unit, ConflictResolutionError> =
        error("not used by the sweeper test")
    override suspend fun synthesizeDeletedElsewhere(
        fileId: String,
    ): Result<ConflictStatus, ConflictResolutionError> = error("not used by the sweeper test")
    override suspend fun recordEditEditConflict(
        fileId: String,
        theirsVersionId: String,
        mineVersionId: String?,
        mineDeviceName: String?,
        theirsDeviceName: String?,
        mineSizeBytes: Long?,
        theirsSizeBytes: Long?,
    ): Result<Unit, ConflictResolutionError> = error("not used by the sweeper test")
}
