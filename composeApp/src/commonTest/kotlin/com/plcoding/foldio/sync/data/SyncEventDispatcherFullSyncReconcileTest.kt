package com.plcoding.foldio.sync.data

import com.plcoding.foldio.conflicts.domain.ConflictRecord
import com.plcoding.foldio.conflicts.domain.ConflictRepository
import com.plcoding.foldio.conflicts.domain.ConflictResolutionError
import com.plcoding.foldio.conflicts.domain.ConflictStatus
import com.plcoding.foldio.core.domain.util.Result
import com.plcoding.foldio.core.test.TestDispatcherProvider
import com.plcoding.foldio.filemanagement.data.FilesApiService
import com.plcoding.foldio.sync.data.fakes.FakeSessionManager
import com.plcoding.foldio.sync.data.fakes.FakeSyncPreferences
import com.plcoding.foldio.sync.data.fakes.NoOpLogger
import com.plcoding.foldio.sync.domain.SyncEvent
import com.plcoding.foldio.sync.domain.SyncRepository
import com.plcoding.foldio.sync.domain.SyncStatus
import com.plcoding.foldio.upload.domain.PendingUpload
import com.plcoding.foldio.upload.domain.PendingUploadQuery
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Pins the W5' D2 Path III — `FULL_SYNC_REQUIRED` catch-up reconcile.
 *
 * After the SSE replay window expires (>5min offline) and the dispatcher
 * receives a `FullSyncRequired` event, [SyncEventDispatcher.handleFullSync]
 * runs a reconcile pass: list every pending UPDATE upload
 * (`baseVersionId != null`) and probe each fileId via `GET /files/{id}`. On
 * 404, synthesize a `DeletedElsewhere` conflict. On 200, no-op. On any other
 * error, log + skip — siblings still process.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SyncEventDispatcherFullSyncReconcileTest {

    @Test
    fun `FULL_SYNC_REQUIRED with empty pending list does NOT call FilesApiService`() = runTest {
        val files = RecordingFilesApiService(default404 = false)
        val conflictRepo = ReconcileRecordingConflictRepository()
        val events = MutableSharedFlow<SyncEvent>(extraBufferCapacity = 4)
        buildDispatcher(
            events = events,
            filesApiService = files,
            conflictRepository = conflictRepo,
            pendingUploads = StubReconcilePendingUploadQuery(emptyList()),
            scope = CoroutineScope(UnconfinedTestDispatcher(testScheduler)),
        )

        events.emit(SyncEvent.FullSyncRequired(eventId = "1"))

        assertEquals(0, files.getItemCalls.size, "no pending updates → no HTTP probes")
        assertEquals(0, conflictRepo.synthesizeCalls.size)
    }

    @Test
    fun `FULL_SYNC_REQUIRED probes each pending update fileId once`() = runTest {
        val files = RecordingFilesApiService(default404 = true)
        val conflictRepo = ReconcileRecordingConflictRepository()
        val events = MutableSharedFlow<SyncEvent>(extraBufferCapacity = 4)
        buildDispatcher(
            events = events,
            filesApiService = files,
            conflictRepository = conflictRepo,
            pendingUploads = StubReconcilePendingUploadQuery(
                listOf(
                    pendingUpdate("file-1"),
                    pendingUpdate("file-2"),
                    pendingUpdate("file-3"),
                ),
            ),
            scope = CoroutineScope(UnconfinedTestDispatcher(testScheduler)),
        )

        events.emit(SyncEvent.FullSyncRequired(eventId = "1"))

        assertEquals(
            setOf("file-1", "file-2", "file-3"),
            files.getItemCalls.toSet(),
            "every pending update fileId must be probed",
        )
        assertEquals(
            setOf("file-1", "file-2", "file-3"),
            conflictRepo.synthesizeCalls.toSet(),
            "every 404 must funnel into synthesizeDeletedElsewhere",
        )
    }

    @Test
    fun `FULL_SYNC_REQUIRED 200 GET does NOT synthesize`() = runTest {
        // Server says the file still exists — D2 condition is absent, skip.
        val files = RecordingFilesApiService(default404 = false)
        val conflictRepo = ReconcileRecordingConflictRepository()
        val events = MutableSharedFlow<SyncEvent>(extraBufferCapacity = 4)
        buildDispatcher(
            events = events,
            filesApiService = files,
            conflictRepository = conflictRepo,
            pendingUploads = StubReconcilePendingUploadQuery(listOf(pendingUpdate("file-1"))),
            scope = CoroutineScope(UnconfinedTestDispatcher(testScheduler)),
        )

        events.emit(SyncEvent.FullSyncRequired(eventId = "1"))

        assertEquals(listOf("file-1"), files.getItemCalls)
        assertEquals(0, conflictRepo.synthesizeCalls.size, "200 → no synthesis")
    }

    @Test
    fun `FULL_SYNC_REQUIRED skips per-fileId 500 without crashing siblings`() = runTest {
        // file-A returns 500 (transient), file-B returns 404. The 500 must be
        // logged + skipped; the 404 sibling must still trigger synthesis.
        val files = RecordingFilesApiService(default404 = false).apply {
            statusByFileId["file-A"] = HttpStatusCode.InternalServerError
            statusByFileId["file-B"] = HttpStatusCode.NotFound
        }
        val conflictRepo = ReconcileRecordingConflictRepository()
        val events = MutableSharedFlow<SyncEvent>(extraBufferCapacity = 4)
        buildDispatcher(
            events = events,
            filesApiService = files,
            conflictRepository = conflictRepo,
            pendingUploads = StubReconcilePendingUploadQuery(
                listOf(pendingUpdate("file-A"), pendingUpdate("file-B")),
            ),
            scope = CoroutineScope(UnconfinedTestDispatcher(testScheduler)),
        )

        events.emit(SyncEvent.FullSyncRequired(eventId = "1"))

        assertTrue(
            files.getItemCalls.toSet() == setOf("file-A", "file-B"),
            "both fileIds must be probed regardless of one returning 5xx",
        )
        assertEquals(
            listOf("file-B"),
            conflictRepo.synthesizeCalls,
            "only the 404 sibling triggers synthesis",
        )
    }

    // region helpers ---------------------------------------------------------

    private fun pendingUpdate(fileId: String): PendingUpload = PendingUpload(
        uploadId = "u-$fileId",
        fileId = fileId,
        baseVersionId = "v-base-$fileId",
        parentId = null,
        displayName = "$fileId.txt",
        mimeType = "text/plain",
        plaintextSize = 1L,
    )

    private fun buildDispatcher(
        events: Flow<SyncEvent>,
        filesApiService: FilesApiService,
        conflictRepository: ConflictRepository,
        pendingUploads: PendingUploadQuery,
        scope: CoroutineScope,
    ): SyncEventDispatcher = SyncEventDispatcher(
        syncRepository = ReconcileFakeSyncRepository(events),
        syncApiService = SyncApiService(
            httpClient = HttpClient(
                MockEngine { _ ->
                    // /sync/status returns OK with an empty-string body — the
                    // handler logs failure as debug and falls through to the
                    // reconcile pass either way. We don't assert on that
                    // path here.
                    respond("", HttpStatusCode.OK, headersOf())
                },
            ),
        ),
        filesApiService = filesApiService,
        syncPreferences = FakeSyncPreferences(),
        fileRepository = D2NoOpFileRepository,
        sessionManager = FakeSessionManager(loggedIn = true),
        conflictRepository = conflictRepository,
        downloadsAligner = com.plcoding.foldio.downloads.data.DownloadsAligner(
            downloadDao = NoOpDownloadDao,
            downloadRepository = NoOpDownloadRepository,
        ),
        versionRepository = NoOpVersionRepository,
        pendingUploads = pendingUploads,
        applicationScope = scope,
        dispatchers = TestDispatcherProvider(),
        logger = NoOpLogger,
    )

    // endregion
}

/** PendingUploadQuery returning a precomputed list from
 *  `findAllWithBaseVersionId`. `findByFileId` is unused on this path. */
private class StubReconcilePendingUploadQuery(
    private val updates: List<PendingUpload>,
) : PendingUploadQuery {
    override suspend fun findByFileId(fileId: String): PendingUpload? = null
    override suspend fun findAllWithBaseVersionId(): List<PendingUpload> = updates
}

/** Recording ConflictRepository that captures `synthesizeDeletedElsewhere`
 *  calls and answers Success(CONFLICT) by default. The reconcile path checks
 *  the Result only for logging, so a CONFLICT default is fine. */
private class ReconcileRecordingConflictRepository : ConflictRepository {
    val synthesizeCalls = mutableListOf<String>()
    override suspend fun upsertConflict(conflict: ConflictRecord) = Unit
    override suspend fun deleteConflict(fileId: String) = Unit
    override fun observeConflicts(): Flow<List<ConflictRecord>> = flowOf(emptyList())
    override suspend fun keepMine(fileId: String, baseVersionId: String, mineVersionId: String) =
        Result.Success(Unit)
    override suspend fun keepTheirs(fileId: String, baseVersionId: String) =
        Result.Success(Unit)
    override suspend fun keepBoth(fileId: String, baseVersionId: String, mineVersionId: String) =
        Result.Success(Unit)
    override suspend fun discardLocal(fileId: String) = Result.Success(Unit)
    override suspend fun saveAsNew(fileId: String) = Result.Success(Unit)
    override suspend fun synthesizeDeletedElsewhere(fileId: String): Result<ConflictStatus, ConflictResolutionError> {
        synthesizeCalls += fileId
        return Result.Success(ConflictStatus.CONFLICT)
    }
}

/**
 * FilesApiService backed by a MockEngine that returns 404 or 200 per fileId
 * (override via [statusByFileId]). Records every `/files/{id}` GET it sees.
 *
 * `default404 = true` means every fileId without an explicit override
 * returns NOT_FOUND — exercising the proactive D2 path on a fresh suite.
 */
private class RecordingFilesApiService(
    val default404: Boolean,
) : FilesApiService(
    httpClient = HttpClient(MockEngine { _ -> respond("", HttpStatusCode.OK, headersOf()) }),
) {
    val getItemCalls = mutableListOf<String>()
    val statusByFileId: MutableMap<String, HttpStatusCode> = mutableMapOf()

    override suspend fun getItem(id: String): Result<com.plcoding.foldio.filemanagement.data.dto.ContentItemDto, com.plcoding.foldio.core.domain.util.DataError.Remote> = run {
        getItemCalls += id
        val status = statusByFileId[id]
            ?: if (default404) HttpStatusCode.NotFound else HttpStatusCode.OK
        when (status) {
            HttpStatusCode.NotFound -> Result.Failure(com.plcoding.foldio.core.domain.util.DataError.Remote.NOT_FOUND)
            HttpStatusCode.InternalServerError -> Result.Failure(com.plcoding.foldio.core.domain.util.DataError.Remote.SERVER_ERROR)
            HttpStatusCode.OK -> Result.Success(stubContentItemDto(id))
            else -> Result.Failure(com.plcoding.foldio.core.domain.util.DataError.Remote.UNKNOWN)
        }
    }

    private fun stubContentItemDto(id: String): com.plcoding.foldio.filemanagement.data.dto.ContentItemDto =
        com.plcoding.foldio.filemanagement.data.dto.ContentItemDto(
            id = id,
            name = "$id.txt",
            type = "FILE",
            parentId = null,
            mimeType = "text/plain",
            sizeBytes = 1L,
            currentVersionId = "v-$id",
            createdAt = "2026-01-01T00:00:00Z",
            updatedAt = "2026-01-01T00:00:00Z",
        )
}

private class ReconcileFakeSyncRepository(
    private val source: Flow<SyncEvent>,
) : SyncRepository {
    override val events: Flow<SyncEvent> = source
    override val status = MutableStateFlow(SyncStatus.SYNCED).asStateFlow()
    override val lastEventId: Flow<String?> = flowOf(null)
    override fun retry() = Unit
}

