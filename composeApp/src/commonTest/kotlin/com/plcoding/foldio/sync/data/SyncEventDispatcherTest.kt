package com.plcoding.foldio.sync.data

import com.plcoding.foldio.auth.data.token.ForcedSessionTeardown
import com.plcoding.foldio.auth.data.token.ThrowingClearMasterKeyStore
import com.plcoding.foldio.auth.data.token.testForcedSessionTeardown
import com.plcoding.foldio.core.data.crypto.LocalDekSessionCleanup
import com.plcoding.foldio.core.database.ExternalEditKeyEntity
import com.plcoding.foldio.core.domain.crypto.FakeLocalDekSealer
import com.plcoding.foldio.externaledit.data.FakeExternalEditKeyDao
import androidx.paging.PagingData
import com.plcoding.foldio.conflicts.domain.ConflictKind
import com.plcoding.foldio.conflicts.domain.ConflictRecord
import com.plcoding.foldio.conflicts.domain.ConflictRepository
import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.EmptyResult
import com.plcoding.foldio.core.domain.util.Result
import com.plcoding.foldio.core.test.TestDispatcherProvider
import com.plcoding.foldio.filemanagement.domain.BatchOperationHandle
import com.plcoding.foldio.filemanagement.domain.BatchOperationStatus
import com.plcoding.foldio.filemanagement.domain.FileKind
import com.plcoding.foldio.filemanagement.domain.FileRepository
import com.plcoding.foldio.filemanagement.domain.Item
import com.plcoding.foldio.filemanagement.domain.PaginatedItems
import com.plcoding.foldio.filemanagement.domain.SortBy
import com.plcoding.foldio.filemanagement.domain.SortOrder
import com.plcoding.foldio.core.domain.storage.StorageUsage
import com.plcoding.foldio.sync.data.fakes.FakeSessionManager
import com.plcoding.foldio.sync.data.fakes.FakeSyncPreferences
import com.plcoding.foldio.sync.data.fakes.NoOpLogger
import com.plcoding.foldio.sync.domain.SyncEvent
import com.plcoding.foldio.sync.domain.SyncRepository
import com.plcoding.foldio.sync.domain.SyncStatus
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
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Pins UPG-R4 dispatcher contract:
 *
 *  - `FileVersionConflictDetected` → `ConflictRepository.upsertConflict` with
 *    the correct field mapping and `status = "DETECTED"` (UPG-R4-010).
 *  - Two sequential detects for the same fileId result in two upsert calls
 *    (UPG-R4-011 — Room PK semantics make those idempotent at the row level).
 *  - `FileVersionConflictResolved` → `ConflictRepository.deleteConflict(fileId)`
 *    (UPG-R4-014). The delete fires even when no prior detect was processed
 *    (UPG-R4-015 — fake repo silently no-ops on empty state).
 *  - `ItemOperationFailed` does NOT touch the repository (UPG-R4-006).
 *  - A burst of identical `ItemOperationFailed` events does not crash
 *    (UPG-R4-007).
 *  - The existing `OperationFailed` path is NOT triggered by
 *    `ItemOperationFailed` (regression-risk AC-006-070..073 — distinct sealed
 *    subtypes must stay distinct).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SyncEventDispatcherTest {

    // --- Phase 6c device triage — issues #155 + #150 ------------------------
    //
    // REGRESSION: ITEM_UPDATED used to call invalidateItem() which deletes
    // the local row and forces Paging to dip to "row absent" until the next
    // RemoteMediator REFRESH brings it back — visible to the user as a brief
    // flicker every edit save-back. After the fix, UPDATED routes to
    // refreshItem() (refetch-then-upsert, atomic in-place) and the
    // DownloadsAligner mirrors the updated displayName onto the downloads row
    // so Offline Files stays in step on rename.

    @Test
    fun `ItemUpdated routes through refreshItem and never deletes the local row`() = runTest {
        val conflictRepo = FakeConflictRepository()
        val fileRepo = RecordingFileRepository().apply {
            // Provide a non-null Item so refresh succeeds (and the aligner runs).
            refreshItemResult = stubItem(id = "file-1", name = "notes.txt")
        }
        val events = MutableSharedFlow<SyncEvent>(extraBufferCapacity = 8)
        buildDispatcher(
            events = events,
            conflictRepository = conflictRepo,
            fileRepository = fileRepo,
            scope = CoroutineScope(UnconfinedTestDispatcher(testScheduler)),
        )

        events.emit(
            SyncEvent.ItemUpdated(
                itemId = "file-1",
                parentId = null,
                eventId = "1",
            ),
        )

        assertEquals(
            listOf("file-1"),
            fileRepo.refreshItemCalls,
            "ItemUpdated must route through refreshItem (issue #155)",
        )
        assertEquals(
            0,
            fileRepo.invalidateItemCalls.size,
            "ItemUpdated must NOT call invalidateItem — that's the pre-fix flicker path",
        )
    }

    // --- ADR-038: server-side revocation kills every localDek -----------------

    @Test
    fun `SessionRevoked invalidates localDeks and clears the session even if an earlier step throws`() =
        runTest {
            val sealer = FakeLocalDekSealer()
            val localDek = sealer.seal(ByteArray(32) { 3 })
            val keyDao = FakeExternalEditKeyDao().apply {
                upsert(ExternalEditKeyEntity("doc-1", "wrapped", localDek, createdAt = 0L))
            }
            val sessionManager = FakeSessionManager(loggedIn = true)
            val events = MutableSharedFlow<SyncEvent>(extraBufferCapacity = 8)
            buildDispatcher(
                events = events,
                conflictRepository = FakeConflictRepository(),
                // Biometric-blob clear and upload cancel both throw; neither may skip the rest.
                forcedSessionTeardown = testForcedSessionTeardown(
                    sessionManager = sessionManager,
                    masterKeyStore = ThrowingClearMasterKeyStore(),
                    localDekCleanup = LocalDekSessionCleanup(sealer, keyDao, NoOpLogger),
                ),
                scope = CoroutineScope(UnconfinedTestDispatcher(testScheduler)),
            )

            events.emit(SyncEvent.SessionRevoked(eventId = "1"))

            assertNull(sealer.open(localDek), "revocation must kill the device sealing key")
            assertTrue(keyDao.rows.isEmpty(), "revocation must drop the save-back key rows")
            assertEquals(1, sessionManager.clearSessionCallCount)
        }

    // --- #299 UPLOAD_CANCELLED (REL-Q001 / AC-Q047) -------------------------

    @Test
    fun `UploadCancelled for a LOCAL upload cancels the Worker`() = runTest {
        val scheduler = RecordingBackgroundUploadScheduler()
        val pending = SingleRowPendingUploadQuery(uploadId = "u-local")
        val events = MutableSharedFlow<SyncEvent>(extraBufferCapacity = 8)
        buildDispatcher(
            events = events,
            conflictRepository = FakeConflictRepository(),
            pendingUploads = pending,
            backgroundUploadScheduler = scheduler,
            scope = CoroutineScope(UnconfinedTestDispatcher(testScheduler)),
        )

        events.emit(
            SyncEvent.UploadCancelled(
                uploadId = "u-local",
                parentId = null,
                fileName = "report.pdf",
                reason = com.plcoding.foldio.sync.domain.UploadCancellationReason.USER_CANCELLED,
                eventId = "30",
            ),
        )

        assertEquals(
            listOf("u-local"),
            scheduler.cancelUploadIds,
            "UPLOAD_CANCELLED for a local upload must cancel its Worker",
        )
    }

    @Test
    fun `UploadCancelled for a REMOTE-only upload does not cancel any Worker`() = runTest {
        val scheduler = RecordingBackgroundUploadScheduler()
        val events = MutableSharedFlow<SyncEvent>(extraBufferCapacity = 8)
        buildDispatcher(
            events = events,
            conflictRepository = FakeConflictRepository(),
            // NoOpPendingUploadQuery (default) → findByUploadId returns null.
            backgroundUploadScheduler = scheduler,
            scope = CoroutineScope(UnconfinedTestDispatcher(testScheduler)),
        )

        events.emit(
            SyncEvent.UploadCancelled(
                uploadId = "u-remote",
                parentId = "p-1",
                fileName = "other.pdf",
                reason = com.plcoding.foldio.sync.domain.UploadCancellationReason.PARENT_DELETED,
                eventId = "31",
            ),
        )

        assertTrue(
            scheduler.cancelUploadIds.isEmpty(),
            "UPLOAD_CANCELLED for a remote-only upload must NOT cancel a local Worker",
        )
    }

    // --- AC-005-017 / AC-005-020 / REL-002 ----------------------------------
    //
    // ITEM_UPDATED on a file MUST also signal VersionRepository.onItemUpdated
    // so a remote restore / pin / unpin / cleanup on another device refreshes
    // the version list IF the version-history screen is open. The repository
    // itself enforces the open-screen gate (ERR-008) — here we only pin that
    // the dispatcher does the routing.

    @Test
    fun `ItemUpdated also signals VersionRepository onItemUpdated exactly once`() = runTest {
        val conflictRepo = FakeConflictRepository()
        val fileRepo = RecordingFileRepository().apply {
            refreshItemResult = stubItem(id = "file-1", name = "notes.txt")
        }
        val versionRepo = RecordingVersionRepository()
        val events = MutableSharedFlow<SyncEvent>(extraBufferCapacity = 8)
        buildDispatcher(
            events = events,
            conflictRepository = conflictRepo,
            fileRepository = fileRepo,
            versionRepository = versionRepo,
            scope = CoroutineScope(UnconfinedTestDispatcher(testScheduler)),
        )

        events.emit(
            SyncEvent.ItemUpdated(
                itemId = "file-1",
                parentId = null,
                eventId = "1",
            ),
        )

        assertEquals(
            listOf("file-1"),
            versionRepo.onItemUpdatedCalls,
            "ITEM_UPDATED must signal versionRepository.onItemUpdated (AC-005-017 / -020)",
        )
    }

    @Test
    fun `non-ItemUpdated events never reach VersionRepository onItemUpdated`() = runTest {
        // Pin the contract that the version-repo signal is gated by event
        // type — CREATED / DELETED / FullSync / Conflict events MUST NOT
        // burn a versions network call even when one of them touches a file
        // that also has version history.
        val conflictRepo = FakeConflictRepository()
        val fileRepo = RecordingFileRepository().apply {
            refreshItemResult = stubItem(id = "file-1")
        }
        val versionRepo = RecordingVersionRepository()
        val events = MutableSharedFlow<SyncEvent>(extraBufferCapacity = 8)
        buildDispatcher(
            events = events,
            conflictRepository = conflictRepo,
            fileRepository = fileRepo,
            versionRepository = versionRepo,
            scope = CoroutineScope(UnconfinedTestDispatcher(testScheduler)),
        )

        events.emit(SyncEvent.ItemCreated(itemId = "file-1", parentId = null, eventId = "1"))
        events.emit(SyncEvent.ItemDeleted(itemId = "file-1", eventId = "2"))
        events.emit(
            SyncEvent.FileVersionConflictResolved(
                fileId = "file-1",
                kind = ConflictKind.KeepMine,
                eventId = "3",
            ),
        )
        events.emit(
            SyncEvent.ItemOperationFailed(
                itemId = "file-1",
                operationId = "op-1",
                errorCode = "GENERIC",
                eventId = "4",
            ),
        )

        assertEquals(
            emptyList(),
            versionRepo.onItemUpdatedCalls,
            "only ITEM_UPDATED should route through VersionRepository.onItemUpdated",
        )
    }

    @Test
    fun `VersionRepository onItemUpdated throwing does not crash the dispatcher`() = runTest {
        // The dispatcher's `runCatching { ... }` wrap means a thrown
        // exception out of onItemUpdated MUST be absorbed — subsequent
        // events have to keep flowing.
        val conflictRepo = FakeConflictRepository()
        val fileRepo = RecordingFileRepository().apply { refreshItemResult = stubItem(id = "file-1") }
        val versionRepo = RecordingVersionRepository().apply {
            errorToThrow = IllegalStateException("boom")
        }
        val events = MutableSharedFlow<SyncEvent>(extraBufferCapacity = 8)
        buildDispatcher(
            events = events,
            conflictRepository = conflictRepo,
            fileRepository = fileRepo,
            versionRepository = versionRepo,
            scope = CoroutineScope(UnconfinedTestDispatcher(testScheduler)),
        )

        events.emit(SyncEvent.ItemUpdated(itemId = "file-1", parentId = null, eventId = "1"))
        // A second event after the throw must still be processed — proves the
        // collector loop wasn't terminated by the absorbed throwable.
        events.emit(SyncEvent.ItemUpdated(itemId = "file-2", parentId = null, eventId = "2"))

        assertEquals(
            listOf("file-1", "file-2"),
            versionRepo.onItemUpdatedCalls,
            "dispatcher loop must survive a throwing onItemUpdated",
        )
    }

    @Test
    fun `ItemCreated routes through refreshItem`() = runTest {
        val conflictRepo = FakeConflictRepository()
        val fileRepo = RecordingFileRepository().apply {
            refreshItemResult = stubItem(id = "file-2", name = "new.txt")
        }
        val events = MutableSharedFlow<SyncEvent>(extraBufferCapacity = 8)
        buildDispatcher(
            events = events,
            conflictRepository = conflictRepo,
            fileRepository = fileRepo,
            scope = CoroutineScope(UnconfinedTestDispatcher(testScheduler)),
        )

        events.emit(SyncEvent.ItemCreated(itemId = "file-2", parentId = null, eventId = "1"))

        assertEquals(listOf("file-2"), fileRepo.refreshItemCalls)
        assertEquals(0, fileRepo.invalidateItemCalls.size)
    }

    @Test
    fun `ItemDeleted still routes through invalidateItem`() = runTest {
        val conflictRepo = FakeConflictRepository()
        val fileRepo = RecordingFileRepository()
        val events = MutableSharedFlow<SyncEvent>(extraBufferCapacity = 8)
        buildDispatcher(
            events = events,
            conflictRepository = conflictRepo,
            fileRepository = fileRepo,
            scope = CoroutineScope(UnconfinedTestDispatcher(testScheduler)),
        )

        events.emit(SyncEvent.ItemDeleted(itemId = "file-3", eventId = "1"))

        assertEquals(
            listOf("file-3"),
            fileRepo.invalidateItemCalls,
            "ItemDeleted is the only event that should still delete outright",
        )
        assertEquals(0, fileRepo.refreshItemCalls.size, "ItemDeleted must NOT call refreshItem")
    }

    @Test
    fun `FileVersionConflictDetected upserts a DETECTED conflict row`() = runTest {
        val conflictRepo = FakeConflictRepository()
        val events = MutableSharedFlow<SyncEvent>(extraBufferCapacity = 8)
        buildDispatcher(
            events = events,
            conflictRepository = conflictRepo,
            scope = CoroutineScope(UnconfinedTestDispatcher(testScheduler)),
        )

        events.emit(
            SyncEvent.FileVersionConflictDetected(
                fileId = "file-1",
                mineVersionId = null,
                mineDeviceName = "iPhone 15",
                mineModifiedAt = "2026-05-12T10:00:00Z",
                mineSizeBytes = 100L,
                theirsVersionId = "v-7",
                theirsDeviceName = "MacBook",
                theirsModifiedAt = "2026-05-12T10:01:00Z",
                theirsSizeBytes = 200L,
                eventId = "1",
            ),
        )

        assertEquals(1, conflictRepo.upsertCalls.size, "expected exactly one upsert")
        val row = conflictRepo.upsertCalls.single()
        assertEquals("file-1", row.fileId)
        assertEquals(null, row.mineVersionId)
        assertEquals("v-7", row.theirsVersionId)
        assertEquals(ConflictRecord.STATUS_DETECTED, row.status)
        assertEquals("iPhone 15", row.mineDeviceName)
        assertEquals("MacBook", row.theirsDeviceName)
        assertEquals(100L, row.mineSizeBytes)
        assertEquals(200L, row.theirsSizeBytes)
        assertEquals(0, conflictRepo.deleteCalls.size, "no delete should fire on detect")
    }

    @Test
    fun `two FileVersionConflictDetected for same fileId both reach upsert - PK enforces idempotency`() = runTest {
        // UPG-R4-011: the second event must reach `upsertConflict` — Room's PK
        // constraint replaces the row at the SQL layer. The dispatcher itself
        // does not dedupe (it would race with the actual cache state otherwise).
        val conflictRepo = FakeConflictRepository()
        val events = MutableSharedFlow<SyncEvent>(extraBufferCapacity = 8)
        buildDispatcher(
            events = events,
            conflictRepository = conflictRepo,
            scope = CoroutineScope(UnconfinedTestDispatcher(testScheduler)),
        )

        repeat(2) { i ->
            events.emit(
                SyncEvent.FileVersionConflictDetected(
                    fileId = "file-1",
                    mineVersionId = "v-mine-$i",
                    mineDeviceName = null,
                    mineModifiedAt = null,
                    mineSizeBytes = null,
                    theirsVersionId = "v-theirs-$i",
                    theirsDeviceName = null,
                    theirsModifiedAt = null,
                    theirsSizeBytes = null,
                    eventId = "${i + 1}",
                ),
            )
        }

        assertEquals(2, conflictRepo.upsertCalls.size, "both detect events must reach upsert")
        assertTrue(conflictRepo.upsertCalls.all { it.fileId == "file-1" })
    }

    @Test
    fun `FileVersionConflictResolved deletes the matching conflict row`() = runTest {
        val conflictRepo = FakeConflictRepository()
        val events = MutableSharedFlow<SyncEvent>(extraBufferCapacity = 8)
        buildDispatcher(
            events = events,
            conflictRepository = conflictRepo,
            scope = CoroutineScope(UnconfinedTestDispatcher(testScheduler)),
        )

        events.emit(
            SyncEvent.FileVersionConflictResolved(
                fileId = "file-1",
                kind = ConflictKind.KeepMine,
                eventId = "1",
            ),
        )

        assertEquals(listOf("file-1"), conflictRepo.deleteCalls)
        assertEquals(0, conflictRepo.upsertCalls.size, "no upsert on resolve")
    }

    @Test
    fun `FileVersionConflictResolved on empty store is silently absorbed`() = runTest {
        // UPG-R4-015: receiving a resolved event without a prior detect must
        // not crash. The fake repository's delete is a no-op on missing rows.
        val conflictRepo = FakeConflictRepository()
        val events = MutableSharedFlow<SyncEvent>(extraBufferCapacity = 8)
        buildDispatcher(
            events = events,
            conflictRepository = conflictRepo,
            scope = CoroutineScope(UnconfinedTestDispatcher(testScheduler)),
        )

        events.emit(
            SyncEvent.FileVersionConflictResolved(
                fileId = "ghost-file",
                kind = ConflictKind.KeepTheirs,
                eventId = "1",
            ),
        )

        // Delete still issued — the no-op happens at the DAO layer, not here.
        assertEquals(listOf("ghost-file"), conflictRepo.deleteCalls)
    }

    @Test
    fun `KEEP_BOTH FINALIZED also clears the conflict row`() = runTest {
        // UPG-R4-016: the dispatcher deletes the row on FINALIZED; the newFileId
        // arrives via a separate ITEM_CREATED event, which is its own path.
        val conflictRepo = FakeConflictRepository()
        val events = MutableSharedFlow<SyncEvent>(extraBufferCapacity = 8)
        buildDispatcher(
            events = events,
            conflictRepository = conflictRepo,
            scope = CoroutineScope(UnconfinedTestDispatcher(testScheduler)),
        )

        events.emit(
            SyncEvent.FileVersionConflictResolved(
                fileId = "file-1",
                kind = ConflictKind.KeepBoth.Finalized(newFileId = "new-file-2"),
                eventId = "1",
            ),
        )

        assertEquals(listOf("file-1"), conflictRepo.deleteCalls)
    }

    @Test
    fun `ItemOperationFailed never touches the conflict store`() = runTest {
        // UPG-R4-006: per-item failures are logged only — they must NOT write
        // to the conflicts table (those are reserved for actual version
        // conflicts, a different domain concept).
        val conflictRepo = FakeConflictRepository()
        val fileRepo = RecordingFileRepository()
        val events = MutableSharedFlow<SyncEvent>(extraBufferCapacity = 8)
        buildDispatcher(
            events = events,
            conflictRepository = conflictRepo,
            fileRepository = fileRepo,
            scope = CoroutineScope(UnconfinedTestDispatcher(testScheduler)),
        )

        events.emit(
            SyncEvent.ItemOperationFailed(
                itemId = "file-1",
                operationId = "op-1",
                errorCode = "FILE_VERSION_CONFLICT",
                eventId = "1",
            ),
        )

        assertEquals(0, conflictRepo.upsertCalls.size, "no upsert on ItemOperationFailed")
        assertEquals(0, conflictRepo.deleteCalls.size, "no delete on ItemOperationFailed")
        assertEquals(0, fileRepo.invalidateItemCalls.size, "no file-cache invalidation either")
    }

    @Test
    fun `burst of ItemOperationFailed for same operationId is idempotently log-only`() = runTest {
        // UPG-R4-007: a burst of identical events must not crash and must not
        // accumulate state. The dispatcher's contract is debug-log-only.
        val conflictRepo = FakeConflictRepository()
        val events = MutableSharedFlow<SyncEvent>(extraBufferCapacity = 32)
        buildDispatcher(
            events = events,
            conflictRepository = conflictRepo,
            scope = CoroutineScope(UnconfinedTestDispatcher(testScheduler)),
        )

        repeat(10) { i ->
            events.emit(
                SyncEvent.ItemOperationFailed(
                    itemId = "file-$i",
                    operationId = "op-1",
                    errorCode = "GENERIC",
                    eventId = "${i + 1}",
                ),
            )
        }

        assertEquals(0, conflictRepo.upsertCalls.size)
        assertEquals(0, conflictRepo.deleteCalls.size)
    }

    // region helpers --------------------------------------------------------------

    private fun buildDispatcher(
        events: Flow<SyncEvent>,
        conflictRepository: ConflictRepository,
        fileRepository: FileRepository = RecordingFileRepository(),
        downloadsAligner: com.plcoding.foldio.downloads.data.DownloadsAligner =
            com.plcoding.foldio.downloads.data.DownloadsAligner(
                downloadDao = NoOpDownloadDao,
                downloadRepository = NoOpDownloadRepository,
                refreshBudgetDao = NoOpRefreshBudgetDao,
                openEditGuard = NoOpOpenEditGuard,
                pendingUploads = NoOpPendingUploadQuery,
                syncPreferences = com.plcoding.foldio.sync.data.fakes.FakeSyncPreferences(),
                scheduler = NoOpBackgroundRefreshScheduler,
                bandwidthStore = noOpRefreshBandwidthStore(),
                fileRepository = RecordingFileRepository(),
                logger = com.plcoding.foldio.sync.data.fakes.NoOpLogger,
            ),
        versionRepository: com.plcoding.foldio.versioning.domain.VersionRepository =
            NoOpVersionRepository,
        pendingUploads: com.plcoding.foldio.upload.domain.PendingUploadQuery =
            NoOpPendingUploadQuery,
        backgroundUploadScheduler: com.plcoding.foldio.upload.domain.BackgroundUploadScheduler =
            RecordingBackgroundUploadScheduler(),
        forcedSessionTeardown: ForcedSessionTeardown =
            testForcedSessionTeardown(FakeSessionManager(loggedIn = true)),
        scope: CoroutineScope,
    ): SyncEventDispatcher = SyncEventDispatcher(
        syncRepository = FakeSyncRepository(events),
        syncApiService = SyncApiService(
            httpClient = HttpClient(
                MockEngine { _ ->
                    respond("", HttpStatusCode.OK, headersOf())
                },
            ),
        ),
        // D2 Path III reconcile probes per pending upload via the narrow
        // FileItemChecker domain contract (EXT-012). The existing test
        // scenarios don't exercise FULL_SYNC_REQUIRED, so we hand in a stub
        // that always reports the item is gone — even if a reconcile
        // accidentally fired, the empty NoOpPendingUploadQuery short-circuits
        // before any probe runs.
        fileItemChecker = newAlwaysGoneFileItemChecker(),
        syncPreferences = FakeSyncPreferences(),
        fileRepository = fileRepository,
        forcedSessionTeardown = forcedSessionTeardown,
        conflictRepository = conflictRepository,
        downloadsAligner = downloadsAligner,
        editEnvelopeAligner = com.plcoding.foldio.externaledit.data.noopEditEnvelopeAligner(NoOpLogger),
        versionRepository = versionRepository,
        pendingUploads = pendingUploads,
        backgroundUploadScheduler = backgroundUploadScheduler,
        applicationScope = scope,
        dispatchers = TestDispatcherProvider(),
        logger = NoOpLogger,
    )

    // endregion
}

private fun stubItem(
    id: String = "id",
    name: String = "file.txt",
    parentId: String? = null,
    currentVersionId: String? = "v-1",
): Item = Item(
    id = id,
    name = name,
    type = com.plcoding.foldio.filemanagement.domain.FileType.REGULAR,
    parentId = parentId,
    mimeType = "text/plain",
    sizeBytes = 100L,
    currentVersionId = currentVersionId,
    createdAt = kotlin.time.Instant.fromEpochSeconds(1_700_000_000L),
    updatedAt = kotlin.time.Instant.fromEpochSeconds(1_700_001_000L),
)

internal object NoOpDownloadDao : com.plcoding.foldio.core.database.DownloadDao {
    override suspend fun upsert(entity: com.plcoding.foldio.core.database.DownloadEntity) = Unit
    override fun observeAll() = kotlinx.coroutines.flow.flowOf(emptyList<com.plcoding.foldio.core.database.DownloadEntity>())
    override suspend fun byFileId(fileId: String): com.plcoding.foldio.core.database.DownloadEntity? = null
    override suspend fun touchLastAccessed(fileId: String, timestamp: Long) = Unit
    override suspend fun completedSizeBytes(): Long = 0L
    override suspend fun updateDisplayNameIfPresent(fileId: String, displayName: String) = Unit
    override suspend fun delete(fileId: String) = Unit
}

internal object NoOpDownloadRepository : com.plcoding.foldio.downloads.domain.DownloadRepository {
    override suspend fun queueDownload(fileId: String, versionId: String, displayName: String, versionNumber: Int?) = Result.Success(Unit)
    override suspend fun refreshDownload(fileId: String, newVersionId: String) = Result.Success(Unit)
    override suspend fun resumeDownload(fileId: String) = Result.Success(Unit)
    override suspend fun pauseDownload(fileId: String) = Result.Success(Unit)
    override suspend fun cancelDownload(fileId: String) = Unit
    override suspend fun evictDownload(fileId: String) = Unit
    override fun observeDownloads() = kotlinx.coroutines.flow.flowOf(emptyList<com.plcoding.foldio.downloads.domain.DownloadStatus>())
    override fun observeRefreshingFileIds() = kotlinx.coroutines.flow.flowOf(emptySet<String>())
}

// Phase J (issue #199) — no-op collaborators for the DownloadsAligner refresh
// gate. These SyncEventDispatcher tests never pin a file (NoOpDownloadDao.byFileId
// returns null), so the gate returns at step 1 and these are never actually
// invoked — they only need to be resolvable.
internal object NoOpRefreshBudgetDao : com.plcoding.foldio.core.database.RefreshBudgetDao {
    override suspend fun upsert(entity: com.plcoding.foldio.core.database.RefreshBudgetEntity) = Unit
    override suspend fun pending(): List<com.plcoding.foldio.core.database.RefreshBudgetEntity> = emptyList()
    override fun observePending() = kotlinx.coroutines.flow.flowOf(emptyList<com.plcoding.foldio.core.database.RefreshBudgetEntity>())
    override suspend fun byFileId(fileId: String): com.plcoding.foldio.core.database.RefreshBudgetEntity? = null
    override suspend fun markDone(fileId: String, lastRefreshAt: Long) = Unit
    override suspend fun delete(fileId: String) = Unit
}

internal object NoOpOpenEditGuard : com.plcoding.foldio.downloads.domain.OpenEditGuard {
    override fun isOpenForEdit(fileId: String): Boolean = false
}

internal object NoOpBackgroundRefreshScheduler : com.plcoding.foldio.downloads.domain.BackgroundRefreshScheduler {
    override suspend fun enqueueRefresh(fileId: String) = Unit
    override suspend fun schedulePeriodic() = Unit
    override suspend fun cancelAll() = Unit
}

/** In-memory RefreshBandwidthStore for the aligner ctor (never exercised here). */
internal fun noOpRefreshBandwidthStore(): com.plcoding.foldio.downloads.data.RefreshBandwidthStore =
    com.plcoding.foldio.downloads.data.RefreshBandwidthStore(
        com.plcoding.foldio.settings.data.FakePreferencesDataStore(),
    )

/**
 * Default-noop VersionRepository for SyncEventDispatcher tests — only the
 * `onItemUpdated` hook fires on ITEM_UPDATED. The other surface area isn't
 * exercised here (those tests belong in versioning/data/).
 */
internal object NoOpVersionRepository : com.plcoding.foldio.versioning.domain.VersionRepository {
    override fun observeVersions(fileId: String) =
        kotlinx.coroutines.flow.flowOf(emptyList<com.plcoding.foldio.versioning.domain.Version>())
    override suspend fun getCachedVersions(fileId: String): List<com.plcoding.foldio.versioning.domain.Version> = emptyList()
    override suspend fun refreshVersions(fileId: String): com.plcoding.foldio.core.domain.util.Result<Unit, com.plcoding.foldio.core.domain.util.DataError> = Result.Success(Unit)
    override suspend fun onItemUpdated(fileId: String) = Unit
    override suspend fun getDownloadUrl(fileId: String, versionId: String): com.plcoding.foldio.core.domain.util.Result<com.plcoding.foldio.core.domain.download.DownloadUrlInfo, com.plcoding.foldio.core.domain.util.DataError> =
        Result.Failure(com.plcoding.foldio.core.domain.util.DataError.Remote.UNKNOWN)
    override suspend fun restoreVersion(fileId: String, versionId: String): com.plcoding.foldio.core.domain.util.Result<Unit, com.plcoding.foldio.core.domain.util.DataError> = Result.Success(Unit)
    override suspend fun setPinned(fileId: String, versionId: String, pinned: Boolean): com.plcoding.foldio.core.domain.util.Result<Unit, com.plcoding.foldio.core.domain.util.DataError> = Result.Success(Unit)
    override suspend fun deleteVersion(fileId: String, versionId: String): com.plcoding.foldio.core.domain.util.Result<Unit, com.plcoding.foldio.core.domain.util.DataError> = Result.Success(Unit)
    override suspend fun cleanupNonPinnedVersions(fileId: String): com.plcoding.foldio.core.domain.util.Result<Int, com.plcoding.foldio.core.domain.util.DataError> = Result.Success(0)
}

/**
 * Recording VersionRepository used by the three new ITEM_UPDATED → version
 * routing tests. Captures every `onItemUpdated` call and optionally throws on
 * demand to verify dispatcher-loop resilience. The other repository methods
 * stay at no-op stubs because the dispatcher only touches `onItemUpdated`.
 */
private class RecordingVersionRepository : com.plcoding.foldio.versioning.domain.VersionRepository {
    val onItemUpdatedCalls = mutableListOf<String>()
    /** When non-null, [onItemUpdated] throws this BEFORE recording the call's id. */
    var errorToThrow: Throwable? = null

    override fun observeVersions(fileId: String) =
        kotlinx.coroutines.flow.flowOf(emptyList<com.plcoding.foldio.versioning.domain.Version>())
    override suspend fun getCachedVersions(fileId: String): List<com.plcoding.foldio.versioning.domain.Version> = emptyList()
    override suspend fun refreshVersions(fileId: String): com.plcoding.foldio.core.domain.util.Result<Unit, com.plcoding.foldio.core.domain.util.DataError> = Result.Success(Unit)

    override suspend fun onItemUpdated(fileId: String) {
        errorToThrow?.let { e ->
            onItemUpdatedCalls += fileId
            // Reset the toggle so the NEXT call records normally — that's
            // how the resilience test proves the loop is still alive.
            errorToThrow = null
            throw e
        }
        onItemUpdatedCalls += fileId
    }

    override suspend fun getDownloadUrl(fileId: String, versionId: String) =
        Result.Failure(com.plcoding.foldio.core.domain.util.DataError.Remote.UNKNOWN)
    override suspend fun restoreVersion(fileId: String, versionId: String) = Result.Success(Unit)
    override suspend fun setPinned(fileId: String, versionId: String, pinned: Boolean) = Result.Success(Unit)
    override suspend fun deleteVersion(fileId: String, versionId: String) = Result.Success(Unit)
    override suspend fun cleanupNonPinnedVersions(fileId: String) = Result.Success(0)
}

// region Fakes ---------------------------------------------------------------------

private class FakeConflictRepository : ConflictRepository {
    val upsertCalls = mutableListOf<ConflictRecord>()
    val deleteCalls = mutableListOf<String>()

    override suspend fun upsertConflict(conflict: ConflictRecord) {
        upsertCalls += conflict
    }

    override suspend fun deleteConflict(fileId: String) {
        deleteCalls += fileId
    }

    override fun observeConflicts(): Flow<List<ConflictRecord>> = flowOf(emptyList())

    override suspend fun keepMine(fileId: String) = Result.Success(Unit)
    override suspend fun discardLocal(fileId: String) = Result.Success(Unit)
    override suspend fun saveAsNew(fileId: String) = Result.Success(Unit)
    override suspend fun synthesizeDeletedElsewhere(fileId: String) =
        Result.Success(com.plcoding.foldio.conflicts.domain.ConflictStatus.NO_CONFLICT)
    override suspend fun recordEditEditConflict(
        fileId: String,
        theirsVersionId: String,
        mineVersionId: String?,
        mineDeviceName: String?,
        theirsDeviceName: String?,
        mineSizeBytes: Long?,
        theirsSizeBytes: Long?,
    ) = Result.Success(Unit)
}

private class FakeSyncRepository(
    private val source: Flow<SyncEvent>,
) : SyncRepository {
    override val events: Flow<SyncEvent> = source
    override val status: kotlinx.coroutines.flow.StateFlow<SyncStatus> =
        MutableStateFlow(SyncStatus.SYNCED).asStateFlow()
    override val lastEventId: Flow<String?> = flowOf(null)
    override fun retry() = Unit
}

/**
 * Minimal FileRepository that records `invalidateItem` / `invalidateAll` calls.
 * Lets the ItemOperationFailed test assert the dispatcher does NOT route per-item
 * failures into file-cache invalidation (which would be wrong — it's a separate
 * concern from the cross-device file events).
 */
internal class RecordingFileRepository : FileRepository {
    val invalidateItemCalls = mutableListOf<String>()
    val refreshItemCalls = mutableListOf<String>()
    /** When non-null, used as the canonical Item returned by [refreshItem]. */
    var refreshItemResult: Item? = null
    var invalidateAllCallCount: Int = 0
        private set

    override fun pagedItems(
        parentId: String?,
        sortBy: SortBy,
        sortOrder: SortOrder,
        kindFilter: FileKind?,
        filesOnly: Boolean,
    ): Flow<PagingData<Item>> = flowOf(PagingData.empty())

    override fun searchPaged(query: String, parentId: String?): Flow<PagingData<Item>> = flowOf(PagingData.empty())
    override fun pagedRecents(): Flow<PagingData<Item>> = flowOf(PagingData.empty())
    override fun observeFolderChildren(parentId: String?): Flow<List<Item>> = flowOf(emptyList())

    override suspend fun getItems(
        parentId: String?,
        cursor: String?,
        limit: Int,
    ): Result<PaginatedItems, DataError> =
        Result.Success(PaginatedItems(emptyList(), null, hasMore = false))

    override suspend fun getItem(id: String): Result<Item, DataError> =
        Result.Failure(DataError.Remote.NOT_FOUND)

    override suspend fun getCachedItem(id: String): Item? = null

    override suspend fun getRecents(limit: Int): Result<List<Item>, DataError> =
        Result.Success(emptyList())

    override suspend fun getStorageUsage(): Result<StorageUsage, DataError> =
        Result.Success(StorageUsage(totalBytes = 0L, usedBytes = 0L, versionHistoryBytes = 0L))

    override suspend fun createFolder(name: String, parentId: String?): Result<Item, DataError> =
        Result.Failure(DataError.Remote.UNKNOWN)

    override suspend fun renameItem(
        id: String,
        name: String,
        baseVersionId: String?,
    ): Result<Item, DataError> = Result.Failure(DataError.Remote.UNKNOWN)

    override suspend fun moveItem(
        id: String,
        targetParentId: String,
        baseVersionId: String?,
    ): Result<Item, DataError> = Result.Failure(DataError.Remote.UNKNOWN)

    override suspend fun deleteItem(id: String): EmptyResult<DataError> = Result.Success(Unit)

    override suspend fun batchDeleteAsync(
        itemIds: List<String>,
    ): Result<BatchOperationHandle, DataError> = Result.Success(BatchOperationHandle("op-0", 0))

    override suspend fun batchMoveAsync(
        itemIds: List<String>,
        targetParentId: String?,
    ): Result<BatchOperationHandle, DataError> = Result.Success(BatchOperationHandle("op-0", 0))

    override suspend fun pollBatchDeleteStatus(
        operationId: String,
    ): Result<BatchOperationStatus, DataError> = Result.Failure(DataError.Remote.UNKNOWN)

    override suspend fun pollBatchMoveStatus(
        operationId: String,
    ): Result<BatchOperationStatus, DataError> = Result.Failure(DataError.Remote.UNKNOWN)

    override suspend fun copyFile(
        sourceFileId: String,
        sourceVersionId: String?,
        parentId: String?,
        name: String?,
    ): Result<com.plcoding.foldio.filemanagement.domain.CopyOutcome, DataError> =
        Result.Failure(DataError.Remote.UNKNOWN)

    override suspend fun pollCopyAsyncStatus(
        operationId: String,
    ): Result<com.plcoding.foldio.filemanagement.domain.FolderCopyStatus, DataError> =
        Result.Failure(DataError.Remote.UNKNOWN)

    override suspend fun countChildren(parentId: String): Int = 0

    override suspend fun invalidateItem(itemId: String) {
        invalidateItemCalls += itemId
    }

    override suspend fun refreshItem(itemId: String): Result<Item, DataError> {
        refreshItemCalls += itemId
        return refreshItemResult?.let { Result.Success(it) }
            ?: Result.Failure(DataError.Remote.NOT_FOUND)
    }

    override suspend fun invalidateAll() {
        invalidateAllCallCount++
    }
}

/** No-op [com.plcoding.foldio.upload.domain.PendingUploadQuery] for tests
 *  that don't care about the D2 synthesis path — every query returns null /
 *  empty. */
internal object NoOpPendingUploadQuery : com.plcoding.foldio.upload.domain.PendingUploadQuery {
    override suspend fun findByFileId(fileId: String): com.plcoding.foldio.upload.domain.PendingUpload? = null
    override suspend fun findAllWithBaseVersionId(): List<com.plcoding.foldio.upload.domain.PendingUpload> = emptyList()
    override suspend fun findByUploadId(uploadId: String): com.plcoding.foldio.upload.domain.PendingUpload? = null
}

/** #299 — records cancelUpload ids; no-op for the rest. Shared across the
 *  sync.data dispatcher tests (same package). */
internal class RecordingBackgroundUploadScheduler :
    com.plcoding.foldio.upload.domain.BackgroundUploadScheduler {
    val cancelUploadIds = mutableListOf<String>()
    override suspend fun enqueueUpload(uploadId: String) = Unit
    override suspend fun cancelUpload(uploadId: String) { cancelUploadIds += uploadId }
    override suspend fun cancelAllUploads() = Unit
    override suspend fun enqueueExternalEditUpload(
        existingFileId: String,
        tempFilePath: String,
        baseVersionId: String,
    ) = Unit
    override suspend fun rescheduleActiveWork() = Unit
}

/** #299 — returns a single pending row for [uploadId]; null otherwise. */
internal class SingleRowPendingUploadQuery(private val uploadId: String) :
    com.plcoding.foldio.upload.domain.PendingUploadQuery {
    private val row = com.plcoding.foldio.upload.domain.PendingUpload(
        uploadId = uploadId,
        fileId = "f-1",
        baseVersionId = null,
        parentId = null,
        displayName = "report.pdf",
        mimeType = "application/pdf",
        plaintextSize = 1024,
        wrappedDek = "d2VsbA==",
        temporaryCipherFilePath = "/tmp/x",
        chunkSize = 5_242_880,
        chunkCount = 1,
    )
    override suspend fun findByFileId(fileId: String): com.plcoding.foldio.upload.domain.PendingUpload? = null
    override suspend fun findAllWithBaseVersionId(): List<com.plcoding.foldio.upload.domain.PendingUpload> = emptyList()
    override suspend fun findByUploadId(uploadId: String): com.plcoding.foldio.upload.domain.PendingUpload? =
        row.takeIf { uploadId == this.uploadId }
}

/** Default test [com.plcoding.foldio.core.data.network.DeviceIdProvider] for
 *  the dispatcher tests that don't care about platform-specific labels. */
internal object FakeDeviceIdProvider : com.plcoding.foldio.core.data.network.DeviceIdProvider {
    override val platform: com.plcoding.foldio.core.domain.DevicePlatform =
        com.plcoding.foldio.core.domain.DevicePlatform.ANDROID
    override fun deviceId(): String = "test-device-id"
}

/**
 * Builds a [com.plcoding.foldio.filemanagement.domain.FileItemChecker] that
 * always reports the item is gone (`Success(false)`) — used by dispatcher
 * tests that don't drive the D2 Path III reconcile path. Even if a reconcile
 * fired accidentally, the empty [NoOpPendingUploadQuery] short-circuits
 * before this checker is touched.
 *
 * Post-EXT-012: the dispatcher consumes the narrow `FileItemChecker` domain
 * interface, not the concrete `FilesApiService`. The earlier MockEngine-based
 * helper is no longer needed because the checker is the only surface area
 * the dispatcher actually calls.
 */
internal fun newAlwaysGoneFileItemChecker(): com.plcoding.foldio.filemanagement.domain.FileItemChecker =
    object : com.plcoding.foldio.filemanagement.domain.FileItemChecker {
        override suspend fun exists(fileId: String):
            com.plcoding.foldio.core.domain.util.Result<Boolean, com.plcoding.foldio.core.domain.util.DataError.Remote> =
            com.plcoding.foldio.core.domain.util.Result.Success(false)
    }

// endregion
