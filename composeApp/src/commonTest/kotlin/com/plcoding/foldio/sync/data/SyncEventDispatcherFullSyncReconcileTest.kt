package com.plcoding.foldio.sync.data

import com.plcoding.foldio.auth.data.token.testForcedSessionTeardown
import com.plcoding.foldio.conflicts.domain.ConflictRecord
import com.plcoding.foldio.conflicts.domain.ConflictRepository
import com.plcoding.foldio.conflicts.domain.ConflictResolutionError
import com.plcoding.foldio.conflicts.domain.ConflictStatus
import com.plcoding.foldio.core.domain.util.Result
import com.plcoding.foldio.core.test.TestDispatcherProvider
import com.plcoding.foldio.filemanagement.domain.FileItemChecker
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
    fun `FULL_SYNC_REQUIRED with empty pending list does NOT probe FileItemChecker`() = runTest {
        val checker = RecordingFileItemChecker(defaultGone = false)
        val conflictRepo = ReconcileRecordingConflictRepository()
        val events = MutableSharedFlow<SyncEvent>(extraBufferCapacity = 4)
        buildDispatcher(
            events = events,
            fileItemChecker = checker,
            conflictRepository = conflictRepo,
            pendingUploads = StubReconcilePendingUploadQuery(emptyList()),
            scope = CoroutineScope(UnconfinedTestDispatcher(testScheduler)),
        )

        events.emit(SyncEvent.FullSyncRequired(eventId = "1"))

        assertEquals(0, checker.existsCalls.size, "no pending updates → no probes")
        assertEquals(0, conflictRepo.synthesizeCalls.size)
    }

    @Test
    fun `FULL_SYNC_REQUIRED probes each pending update fileId once`() = runTest {
        val checker = RecordingFileItemChecker(defaultGone = true)
        val conflictRepo = ReconcileRecordingConflictRepository()
        val events = MutableSharedFlow<SyncEvent>(extraBufferCapacity = 4)
        buildDispatcher(
            events = events,
            fileItemChecker = checker,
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
            checker.existsCalls.toSet(),
            "every pending update fileId must be probed",
        )
        assertEquals(
            setOf("file-1", "file-2", "file-3"),
            conflictRepo.synthesizeCalls.toSet(),
            "every gone-probe must funnel into synthesizeDeletedElsewhere",
        )
    }

    @Test
    fun `FULL_SYNC_REQUIRED still-present probe does NOT synthesize`() = runTest {
        // Server says the file still exists — D2 condition is absent, skip.
        val checker = RecordingFileItemChecker(defaultGone = false)
        val conflictRepo = ReconcileRecordingConflictRepository()
        val events = MutableSharedFlow<SyncEvent>(extraBufferCapacity = 4)
        buildDispatcher(
            events = events,
            fileItemChecker = checker,
            conflictRepository = conflictRepo,
            pendingUploads = StubReconcilePendingUploadQuery(listOf(pendingUpdate("file-1"))),
            scope = CoroutineScope(UnconfinedTestDispatcher(testScheduler)),
        )

        events.emit(SyncEvent.FullSyncRequired(eventId = "1"))

        assertEquals(listOf("file-1"), checker.existsCalls)
        assertEquals(0, conflictRepo.synthesizeCalls.size, "still-present → no synthesis")
    }

    @Test
    fun `FULL_SYNC_REQUIRED skips per-fileId transient failure without crashing siblings`() = runTest {
        // file-A returns a transient SERVER_ERROR, file-B is gone. The
        // transient failure must be logged + skipped; the gone sibling must
        // still trigger synthesis.
        val checker = RecordingFileItemChecker(defaultGone = false).apply {
            resultByFileId["file-A"] = Result.Failure(
                com.plcoding.foldio.core.domain.util.DataError.Remote.SERVER_ERROR,
            )
            resultByFileId["file-B"] = Result.Success(false)
        }
        val conflictRepo = ReconcileRecordingConflictRepository()
        val events = MutableSharedFlow<SyncEvent>(extraBufferCapacity = 4)
        buildDispatcher(
            events = events,
            fileItemChecker = checker,
            conflictRepository = conflictRepo,
            pendingUploads = StubReconcilePendingUploadQuery(
                listOf(pendingUpdate("file-A"), pendingUpdate("file-B")),
            ),
            scope = CoroutineScope(UnconfinedTestDispatcher(testScheduler)),
        )

        events.emit(SyncEvent.FullSyncRequired(eventId = "1"))

        assertTrue(
            checker.existsCalls.toSet() == setOf("file-A", "file-B"),
            "both fileIds must be probed regardless of one returning a transient error",
        )
        assertEquals(
            listOf("file-B"),
            conflictRepo.synthesizeCalls,
            "only the gone sibling triggers synthesis",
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
        wrappedDek = "wrapped-dek-test",
        temporaryCipherFilePath = "/tmp/$fileId.bin",
        chunkSize = 5_242_880,
        chunkCount = 1,
    )

    private fun buildDispatcher(
        events: Flow<SyncEvent>,
        fileItemChecker: FileItemChecker,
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
        fileItemChecker = fileItemChecker,
        syncPreferences = FakeSyncPreferences(),
        fileRepository = D2NoOpFileRepository,
        forcedSessionTeardown = testForcedSessionTeardown(FakeSessionManager(loggedIn = true)),
        conflictRepository = conflictRepository,
        downloadsAligner = com.plcoding.foldio.downloads.data.DownloadsAligner(
            downloadDao = NoOpDownloadDao,
            downloadRepository = NoOpDownloadRepository,
            refreshBudgetDao = NoOpRefreshBudgetDao,
            openEditGuard = NoOpOpenEditGuard,
            pendingUploads = NoOpPendingUploadQuery,
            syncPreferences = FakeSyncPreferences(),
            scheduler = NoOpBackgroundRefreshScheduler,
            bandwidthStore = noOpRefreshBandwidthStore(),
            fileRepository = RecordingFileRepository(),
            logger = NoOpLogger,
        ),
        editEnvelopeAligner = com.plcoding.foldio.externaledit.data.noopEditEnvelopeAligner(NoOpLogger),
        versionRepository = NoOpVersionRepository,
        pendingUploads = pendingUploads,
        backgroundUploadScheduler = RecordingBackgroundUploadScheduler(),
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
    override suspend fun findByUploadId(uploadId: String): PendingUpload? = null
}

/** Recording ConflictRepository that captures `synthesizeDeletedElsewhere`
 *  calls and answers Success(CONFLICT) by default. The reconcile path checks
 *  the Result only for logging, so a CONFLICT default is fine. */
private class ReconcileRecordingConflictRepository : ConflictRepository {
    val synthesizeCalls = mutableListOf<String>()
    override suspend fun upsertConflict(conflict: ConflictRecord) = Unit
    override suspend fun deleteConflict(fileId: String) = Unit
    override fun observeConflicts(): Flow<List<ConflictRecord>> = flowOf(emptyList())
    override suspend fun keepMine(fileId: String) = Result.Success(Unit)
    override suspend fun discardLocal(fileId: String) = Result.Success(Unit)
    override suspend fun saveAsNew(fileId: String) = Result.Success(Unit)
    override suspend fun synthesizeDeletedElsewhere(fileId: String): Result<ConflictStatus, ConflictResolutionError> {
        synthesizeCalls += fileId
        return Result.Success(ConflictStatus.CONFLICT)
    }
    override suspend fun recordEditEditConflict(
        fileId: String,
        theirsVersionId: String,
        mineVersionId: String?,
        mineDeviceName: String?,
        theirsDeviceName: String?,
        mineSizeBytes: Long?,
        theirsSizeBytes: Long?,
    ): Result<Unit, ConflictResolutionError> = Result.Success(Unit)
}

/**
 * [FileItemChecker] that records every `exists` probe and answers from a
 * per-fileId override map ([resultByFileId]) or a default. `defaultGone =
 * true` means every fileId without an explicit override returns
 * `Success(false)` — exercising the proactive D2 path on a fresh suite.
 *
 * Mirrors the recording-fake shape used elsewhere (e.g. `RecordingPendingUploadQuery`)
 * after the EXT-012 narrowing dropped the MockEngine-backed FilesApiService stub.
 */
private class RecordingFileItemChecker(
    val defaultGone: Boolean,
) : FileItemChecker {
    val existsCalls = mutableListOf<String>()
    val resultByFileId: MutableMap<String, Result<Boolean, com.plcoding.foldio.core.domain.util.DataError.Remote>> =
        mutableMapOf()

    override suspend fun exists(fileId: String):
        Result<Boolean, com.plcoding.foldio.core.domain.util.DataError.Remote> {
        existsCalls += fileId
        // `defaultGone = true` ⇒ `Success(false)` (item gone), else `Success(true)`.
        return resultByFileId[fileId] ?: Result.Success(!defaultGone)
    }
}

private class ReconcileFakeSyncRepository(
    private val source: Flow<SyncEvent>,
) : SyncRepository {
    override val events: Flow<SyncEvent> = source
    override val status = MutableStateFlow(SyncStatus.SYNCED).asStateFlow()
    override val lastEventId: Flow<String?> = flowOf(null)
    override fun retry() = Unit
}

