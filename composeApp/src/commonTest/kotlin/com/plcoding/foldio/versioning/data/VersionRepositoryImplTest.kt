package com.plcoding.foldio.versioning.data

import androidx.paging.PagingData
import com.plcoding.foldio.core.domain.storage.StorageUsage
import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.EmptyResult
import com.plcoding.foldio.core.domain.util.Result
import com.plcoding.foldio.filemanagement.domain.BatchOperationHandle
import com.plcoding.foldio.filemanagement.domain.BatchOperationStatus
import com.plcoding.foldio.filemanagement.domain.FileKind
import com.plcoding.foldio.filemanagement.domain.FileRepository
import com.plcoding.foldio.filemanagement.domain.Item
import com.plcoding.foldio.filemanagement.domain.PaginatedItems
import com.plcoding.foldio.filemanagement.domain.SortBy
import com.plcoding.foldio.filemanagement.domain.SortOrder
import com.plcoding.foldio.sync.data.fakes.NoOpLogger
import com.plcoding.foldio.core.database.VersionDao
import com.plcoding.foldio.core.database.VersionEntity
import com.plcoding.foldio.versioning.domain.VersionError
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import io.ktor.utils.io.ByteReadChannel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs

/**
 * Repository-level tests for [VersionRepositoryImpl].
 *
 * Test infra:
 *  - [FakeVersionDao] — in-memory DAO backed by a [MutableStateFlow] so
 *    `observeForFile` reflects every upsert / replace / delete as a new
 *    emission, matching the Room contract the repo relies on.
 *  - Ktor [MockEngine] — routes calls by `(method, path)` to a per-route queue
 *    of responses; the test asserts call counts directly off the request log.
 *  - [RecordingFileRepository] — same shape as the one in
 *    `SyncEventDispatcherTest`, but only the `refreshItem` slice matters here
 *    (used by `restoreVersion` per AC-005-016 / Track-1 contract).
 *
 * AC pin reference comments use the same identifiers as the production code's
 * KDoc so a future spec walk-through can grep both sides.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class VersionRepositoryImplTest {

    private val fileId = "file-1"

    // region observeVersions ----------------------------------------------------

    @Test
    fun `observeVersions emits the cached rows on the first frame`() = runTest {
        // REL-001 / AC-005-008: the Room flow is the cache, so the first frame
        // must contain whatever was pre-seeded before the refresh completes.
        val dao = FakeVersionDao()
        val seeded = entity(versionId = "v-1", versionNumber = 1)
        dao.upsert(seeded)
        val mock = MockApiHarness()
        // Stall the API forever so the first frame can ONLY be the cache.
        mock.queueIndefinite(HttpMethod.Get, "/api/v1/content-items/$fileId/versions")
        val repo = repository(dao = dao, mock = mock, scope = backgroundScope)

        val first = repo.observeVersions(fileId).first()

        assertEquals(1, first.size)
        assertEquals("v-1", first.single().id)
    }

    @Test
    fun `observeVersions does NOT trigger a network refresh on subscribe`() = runTest {
        // Issue 1 / AC-versions-history-polish Fix 1: subscribing must NOT fire
        // an initial GET /versions on its own. The sole consumer
        // (FileVersionsViewModel) now owns the initial fetch so it can drive
        // the loading skeleton and surface a first-load error. This pins the
        // "no double-fetch" fix and guards against the onStart auto-refresh
        // regressing. Later refreshes flow through the SSE onItemUpdated path.
        val dao = FakeVersionDao().apply { upsert(entity(versionId = "v-1", versionNumber = 1)) }
        val mock = MockApiHarness()
        // Deliberately queue NOTHING: if a subscribe-time GET slipped through,
        // MockEngine would error on an unhandled request.

        val repo = repository(dao = dao, mock = mock, scope = backgroundScope)
        val collector = backgroundScope.launch { repo.observeVersions(fileId).collect {} }
        advanceUntilIdle()

        assertEquals(
            0,
            mock.callCount(HttpMethod.Get, "/api/v1/content-items/$fileId/versions"),
            "subscribing alone must not issue a listVersions network call",
        )
        collector.cancelAndJoin()
    }

    @Test
    fun `refreshVersions issues exactly one listVersions GET`() = runTest {
        // The flip side of the new contract: the VM-owned initial fetch is an
        // explicit refreshVersions(fileId) call, which DOES issue exactly one
        // GET /versions. Subscribing is not a prerequisite.
        val dao = FakeVersionDao().apply { upsert(entity(versionId = "v-1", versionNumber = 1)) }
        val mock = MockApiHarness()
        mock.queueListVersionsSuccess(fileId, listOf(dtoLine(versionId = "v-2", versionNumber = 2)))

        val repo = repository(dao = dao, mock = mock, scope = backgroundScope)
        val result = repo.refreshVersions(fileId)

        assertIs<Result.Success<Unit>>(result)
        assertEquals(
            1,
            mock.callCount(HttpMethod.Get, "/api/v1/content-items/$fileId/versions"),
            "exactly one listVersions network call per explicit refresh",
        )
    }

    @Test
    fun `a refresh while observing fans the canonical rows back out to the subscriber`() = runTest {
        // The refresh's atomic replaceFor lands in the DAO and the same flow
        // re-emits with the server-fetched list. The refresh is now triggered
        // explicitly (VM-owned per issue 1) rather than implicitly on subscribe,
        // but the cache-fan-out behaviour through the Room flow is unchanged.
        val dao = FakeVersionDao().apply { upsert(entity(versionId = "v-old", versionNumber = 1)) }
        val mock = MockApiHarness()
        mock.queueListVersionsSuccess(
            fileId,
            listOf(
                dtoLine(versionId = "v-2", versionNumber = 2, isCurrent = true),
                dtoLine(versionId = "v-1", versionNumber = 1, isCurrent = false),
            ),
        )

        val emissions = mutableListOf<List<String>>()
        val repo = repository(dao = dao, mock = mock, scope = backgroundScope)
        // Collect on backgroundScope + an UnconfinedTestDispatcher: unconfined
        // so the subscriber's onStart and every StateFlow emission are
        // delivered eagerly/inline (the repo no longer fires the unconfined
        // revalidate that used to pump this flow on subscribe — issue 1), and
        // on backgroundScope so runTest tears the collector down even if an
        // assertion fails (no leaked coroutine corrupting sibling tests).
        val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            repo.observeVersions(fileId).collect { list -> emissions += list.map { it.id } }
        }

        // First frame is the cached row (no refresh fired on subscribe).
        assertEquals(listOf("v-old"), emissions.first(), "cache emits first")

        // Now the VM-owned refresh runs; its replaceFor fans back out.
        repo.refreshVersions(fileId)

        assertEquals(
            listOf("v-2", "v-1"),
            emissions.last(),
            "post-refresh upsert fans back out to the subscriber",
        )
        job.cancelAndJoin()
    }

    @Test
    fun `observeVersions does NOT call the network when no subscriber is active`() = runTest {
        // AC-005-017 / ERR-008: even though VersionRepositoryImpl wires up the
        // observe-revalidate machinery in its constructor, no fetch should
        // fire until somebody actually collects the flow.
        val dao = FakeVersionDao()
        val mock = MockApiHarness()
        // Don't queue anything — if a call slips through MockEngine will
        // assert (unhandled request).
        repository(dao = dao, mock = mock, scope = backgroundScope)
        advanceUntilIdle()

        assertEquals(
            0,
            mock.totalCalls(),
            "no SSE / observe traffic should hit the network in the constructor",
        )
    }

    @Test
    fun `onItemUpdated refreshes ONLY when an observeVersions subscriber is active`() = runTest {
        // ERR-008 / AC-005-017: SSE ITEM_UPDATED arriving for a file whose
        // version-history screen is closed must return silently.
        val dao = FakeVersionDao()
        val mock = MockApiHarness()
        val repo = repository(dao = dao, mock = mock, scope = backgroundScope)

        // 1) No active subscriber → onItemUpdated must NOT touch the network.
        repo.onItemUpdated(fileId)
        advanceUntilIdle()
        assertEquals(0, mock.callCount(HttpMethod.Get, "/api/v1/content-items/$fileId/versions"))

        // 2) Now subscribe — subscribing no longer fires its own refresh
        // (issue 1: the VM owns the initial fetch), so onItemUpdated is the
        // ONLY thing that burns a network call here. The refcount established
        // on subscribe is what lets that gate pass (REG-007). Collect on an
        // UnconfinedTestDispatcher so the subscriber's onStart refcount
        // increment is applied eagerly before onItemUpdated runs — the repo
        // no longer fires the unconfined revalidate that previously forced
        // that scheduling.
        mock.queueListVersionsSuccess(fileId, emptyList())
        val collector = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            repo.observeVersions(fileId).collect {}
        }
        // Subscribe alone fired nothing.
        assertEquals(0, mock.callCount(HttpMethod.Get, "/api/v1/content-items/$fileId/versions"))
        repo.onItemUpdated(fileId)
        advanceUntilIdle()

        assertEquals(
            1,
            mock.callCount(HttpMethod.Get, "/api/v1/content-items/$fileId/versions"),
            "with a subscriber active, onItemUpdated burns exactly one call",
        )
        collector.cancelAndJoin()
    }

    @Test
    fun `cancelling one subscriber must not clobber the refcount for a sibling`() = runTest {
        // Ext-review r3324760900: an `onStart` cancellation BEFORE the
        // refcount increment runs would still fire `onCompletion` (which
        // always runs on collection-end including cancel). With the previous
        // shape — unconditional decrement, no NonCancellable — that
        // decrement would clobber a sibling subscriber's counter and
        // silently disable onItemUpdated SSE refreshes for the still-open
        // screen.
        //
        // We exercise the canonical configuration-change scenario: Sibling B
        // is established (count = 1, onStart finished), then Sibling A is
        // launched and cancelled before its first emission. The
        // post-cancellation state MUST keep onItemUpdated firing for the
        // sibling that's still observing.
        val dao = FakeVersionDao()
        val mock = MockApiHarness()
        val repo = repository(dao = dao, mock = mock, scope = backgroundScope)

        // Sibling B subscribes — establishes the refcount (count = 1).
        // Subscribing no longer fires a refresh (issue 1), so no GET yet.
        // Unconfined so the onStart increment is applied eagerly.
        val siblingB = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            repo.observeVersions(fileId).collect {}
        }

        // Sibling A subscribes then cancels. In the original code the
        // onStart withLock could be interrupted, but the onCompletion
        // decrement always runs — even if onStart never reached the
        // increment. The fix's `didIncrement` gate + NonCancellable cleanup
        // protects against that.
        val siblingA = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            repo.observeVersions(fileId).collect {}
        }
        siblingA.cancelAndJoin()
        advanceUntilIdle()

        // No network traffic should have occurred from the subscribe/cancel
        // dance alone.
        assertEquals(0, mock.callCount(HttpMethod.Get, "/api/v1/content-items/$fileId/versions"))

        // Sibling B is still observing — onItemUpdated MUST burn a network
        // call for it. If the refcount got clobbered by sibling A's
        // onCompletion, the gate inside onItemUpdated short-circuits and the
        // call count stays at 0. With the fix the counter is intact (still 1),
        // the gate passes, and we see exactly one call.
        mock.queueListVersionsSuccess(fileId, emptyList())
        repo.onItemUpdated(fileId)
        advanceUntilIdle()

        assertEquals(
            1,
            mock.callCount(HttpMethod.Get, "/api/v1/content-items/$fileId/versions"),
            "onItemUpdated must still fire for the surviving sibling — a cancelled-A " +
                "onCompletion must NOT have decremented B's refcount",
        )
        siblingB.cancelAndJoin()
    }

    @Test
    fun `concurrent setPinned and refreshVersions complete without exception under the per-fileId write mutex`() = runTest {
        // Ext-review item N (discussion r3324899608): every Room write the
        // repository performs is guarded by a per-fileId `Mutex`, so a
        // refresh's `replaceFor` and a pin's `upsert` cannot interleave
        // mid-transaction and leave the table in an inconsistent state.
        //
        // This test covers the structural invariant — concurrent writes to
        // the same fileId compose correctly and the final cache state is
        // self-consistent (matches the server's last word for the rows it
        // returned). The stronger user-facing property "the user's pin
        // must survive even if a stale GET response arrives AFTER the
        // PATCH" requires generation tracking or cancellation (Options 2
        // and 3 in the brief), which the team-lead opted not to ship
        // here; that's the residual race their brief acknowledges.
        val dao = FakeVersionDao()
        val mock = MockApiHarness()
        dao.upsert(entity(versionId = "v-1", versionNumber = 1, isPinned = false))

        // The refresh returns the row as already-pinned so the "stale
        // overwrite" doesn't show up here — we're testing the mutex's
        // structural correctness, not the residual race.
        mock.queueListVersionsSuccess(
            fileId,
            listOf(dtoLine("v-1", 1, isPinned = true)),
        )
        mock.queueSetPinnedSuccess(
            fileId = fileId,
            versionId = "v-1",
            response = dtoLine("v-1", 1, isPinned = true),
        )

        val repo = repository(dao = dao, mock = mock, scope = backgroundScope)

        // Fire both in parallel — `launch + launch` order is deterministic
        // under `runTest`'s scheduler, but the mutex contract has to hold
        // regardless of which Room write happens first.
        val refreshJob = backgroundScope.launch { repo.refreshVersions(fileId) }
        val pinJob = backgroundScope.launch { repo.setPinned(fileId, "v-1", pinned = true) }
        advanceUntilIdle()
        refreshJob.join()
        pinJob.join()

        // Final state: exactly one row, pinned. Both writes ran to
        // completion under the mutex (no IllegalStateException, no
        // inconsistent table).
        val rows = dao.getForFile(fileId)
        assertEquals(1, rows.size, "post-write row count matches")
        assertEquals(true, rows.single().isPinned, "pinned state holds in final cache")
    }

    @Test
    fun `refreshVersions maps a malformed timestamp to SERIALIZATION instead of throwing past the Result boundary`() = runTest {
        // Ext-review item K (discussion r3324894957): FileVersionDto.toEntity
        // calls Instant.parse(createdAt), which throws IllegalArgumentException
        // on a malformed ISO-8601 timestamp. Without the catch in
        // refreshVersions the exception would throw out of the suspend
        // function (the VM now calls refreshVersions directly — issue 1)
        // instead of returning a Result.Failure, leaving the VM stuck on its
        // loading skeleton because no Result.Failure ever arrives.
        //
        // The fix catches IllegalArgumentException at the mapping boundary
        // and maps onto DataError.Remote.SERIALIZATION so the failure flows
        // through the same Result<_, DataError> channel every other
        // repository uses.
        val dao = FakeVersionDao()
        val mock = MockApiHarness()
        // Server sends a bad-timestamp row alongside two perfectly valid
        // rows. We assert the entire refresh fails atomically rather than
        // partially-applying — the old shape would crash the launch and
        // leave the cache empty + UI stuck regardless.
        mock.queueListVersionsSuccess(
            fileId,
            listOf(
                dtoLine(versionId = "v-1", versionNumber = 1),
                dtoLine(versionId = "v-bad", versionNumber = 2, createdAt = "not-an-iso-timestamp"),
                dtoLine(versionId = "v-3", versionNumber = 3),
            ),
        )
        val repo = repository(dao = dao, mock = mock, scope = backgroundScope)

        val result = repo.refreshVersions(fileId)

        assertIs<Result.Failure<DataError>>(result)
        assertEquals(DataError.Remote.SERIALIZATION, result.error)
        // Atomicity: the malformed row aborted the replaceFor, so the cache
        // is untouched (still empty). The VM falls back to the cached state
        // — the previous shape would also leave it empty but only because
        // the launch crashed silently.
        assertEquals(emptyList(), dao.getForFile(fileId))
    }

    // endregion

    // region restoreVersion -----------------------------------------------------

    @Test
    fun `restoreVersion on Success calls fileRepository refreshItem`() = runTest {
        // AC-005-016 / Track-1 contract: the file row in the browser cache
        // must be refreshed in-place so it picks up the new currentVersionId
        // without waiting for SSE.
        val dao = FakeVersionDao()
        val mock = MockApiHarness()
        mock.queueRestoreSuccess(fileId, "v-7", newVersionId = "v-8")
        // The post-restore re-fetch of the version list also fires.
        mock.queueListVersionsSuccess(fileId, emptyList())
        val fileRepo = RecordingFileRepository().apply {
            refreshItemResult = stubItem(fileId, name = "report.pdf")
        }
        val repo = repository(dao = dao, mock = mock, fileRepository = fileRepo, scope = backgroundScope)

        val result = repo.restoreVersion(fileId, "v-7")

        assertIs<Result.Success<Unit>>(result)
        assertEquals(listOf(fileId), fileRepo.refreshItemCalls)
    }

    @Test
    fun `restoreVersion failure short-circuits without touching the cache`() = runTest {
        val dao = FakeVersionDao().apply { upsert(entity(versionId = "v-1", versionNumber = 1)) }
        val mock = MockApiHarness()
        mock.queueRestoreFailure(fileId, "v-7", HttpStatusCode.InternalServerError)
        val fileRepo = RecordingFileRepository()
        val repo = repository(dao = dao, mock = mock, fileRepository = fileRepo, scope = backgroundScope)

        val result = repo.restoreVersion(fileId, "v-7")

        assertIs<Result.Failure<DataError>>(result)
        assertEquals(DataError.Remote.SERVER_ERROR, result.error)
        assertEquals(0, fileRepo.refreshItemCalls.size, "no refresh on failure")
        // No new list fetch should have fired either.
        assertEquals(0, mock.callCount(HttpMethod.Get, "/api/v1/content-items/$fileId/versions"))
        // Cache is untouched.
        assertEquals(1, dao.snapshot(fileId).size)
    }

    // endregion

    // region setPinned ----------------------------------------------------------

    @Test
    fun `setPinned true upserts the server canonical row`() = runTest {
        // AC-005-018 / PERF-002: take the server's view rather than patching
        // locally; that way the row's other fields (e.g. updatedAt) stay in
        // sync.
        val dao = FakeVersionDao().apply {
            upsert(entity(versionId = "v-7", versionNumber = 7, isPinned = false))
        }
        val mock = MockApiHarness()
        mock.queueSetPinnedSuccess(
            fileId,
            versionId = "v-7",
            response = dtoLine(versionId = "v-7", versionNumber = 7, isPinned = true),
        )
        val repo = repository(dao = dao, mock = mock, scope = backgroundScope)

        val result = repo.setPinned(fileId, "v-7", pinned = true)

        assertIs<Result.Success<Unit>>(result)
        val row = dao.snapshot(fileId).single { it.versionId == "v-7" }
        assertEquals(true, row.isPinned, "server's canonical row landed in Room")
    }

    @Test
    fun `setPinned false also upserts the unpinned row`() = runTest {
        val dao = FakeVersionDao().apply {
            upsert(entity(versionId = "v-7", versionNumber = 7, isPinned = true))
        }
        val mock = MockApiHarness()
        mock.queueSetPinnedSuccess(
            fileId,
            versionId = "v-7",
            response = dtoLine(versionId = "v-7", versionNumber = 7, isPinned = false),
        )
        val repo = repository(dao = dao, mock = mock, scope = backgroundScope)

        val result = repo.setPinned(fileId, "v-7", pinned = false)

        assertIs<Result.Success<Unit>>(result)
        assertEquals(false, dao.snapshot(fileId).single { it.versionId == "v-7" }.isPinned)
    }

    // endregion

    // region deleteVersion ------------------------------------------------------

    @Test
    fun `deleteVersion pre-flight blocks delete of the current version without firing the API`() = runTest {
        // AC-005-023 / ERR-009: when both flags are true, isCurrent takes
        // precedence; either way the repo MUST NOT issue a network call.
        val dao = FakeVersionDao().apply {
            upsert(entity(versionId = "v-7", versionNumber = 7, isCurrent = true))
        }
        val mock = MockApiHarness()
        val repo = repository(dao = dao, mock = mock, scope = backgroundScope)

        val result = repo.deleteVersion(fileId, "v-7")

        assertIs<Result.Failure<DataError>>(result)
        assertEquals(VersionError.VersionIsCurrent, result.error)
        assertEquals(
            0,
            mock.callCount(HttpMethod.Delete, "/api/v1/content-items/$fileId/versions/v-7"),
            "pre-flight short-circuits before the network",
        )
        // Cache untouched.
        assertEquals(1, dao.snapshot(fileId).size)
    }

    @Test
    fun `deleteVersion pre-flight blocks delete of a pinned non-current version`() = runTest {
        // AC-005-024 / ERR-009: pinned takes priority over the generic remote
        // call.
        val dao = FakeVersionDao().apply {
            upsert(entity(versionId = "v-7", versionNumber = 7, isPinned = true, isCurrent = false))
        }
        val mock = MockApiHarness()
        val repo = repository(dao = dao, mock = mock, scope = backgroundScope)

        val result = repo.deleteVersion(fileId, "v-7")

        assertIs<Result.Failure<DataError>>(result)
        assertEquals(VersionError.VersionIsPinned, result.error)
        assertEquals(0, mock.callCount(HttpMethod.Delete, "/api/v1/content-items/$fileId/versions/v-7"))
    }

    @Test
    fun `deleteVersion precedence -- current outranks pinned`() = runTest {
        // ERR-009 wording: current-version constraint takes precedence when
        // both flags are true.
        val dao = FakeVersionDao().apply {
            upsert(entity(versionId = "v-7", versionNumber = 7, isPinned = true, isCurrent = true))
        }
        val mock = MockApiHarness()
        val repo = repository(dao = dao, mock = mock, scope = backgroundScope)

        val result = repo.deleteVersion(fileId, "v-7")

        assertEquals(
            Result.Failure(VersionError.VersionIsCurrent),
            result,
        )
    }

    @Test
    fun `deleteVersion on Success removes the row from Room`() = runTest {
        val dao = FakeVersionDao().apply {
            upsert(entity(versionId = "v-7", versionNumber = 7))
            upsert(entity(versionId = "v-6", versionNumber = 6))
        }
        val mock = MockApiHarness()
        mock.queueDeleteSuccess(fileId, "v-6")
        val repo = repository(dao = dao, mock = mock, scope = backgroundScope)

        val result = repo.deleteVersion(fileId, "v-6")

        assertIs<Result.Success<Unit>>(result)
        val ids = dao.snapshot(fileId).map { it.versionId }
        assertEquals(listOf("v-7"), ids, "deleted row no longer in the cache")
    }

    @Test
    fun `deleteVersion with no cached row passes through to the network and surfaces the raw error`() = runTest {
        // The cached lookup returns null (e.g. on a fresh install where the
        // user navigates straight to versions): the pre-flight is skipped and
        // any failure surfaces unchanged.
        val dao = FakeVersionDao() // empty
        val mock = MockApiHarness()
        mock.queueDeleteConflict(fileId, "v-7")
        val repo = repository(dao = dao, mock = mock, scope = backgroundScope)

        val result = repo.deleteVersion(fileId, "v-7")

        assertEquals(Result.Failure(DataError.Remote.CONFLICT), result)
        assertEquals(1, mock.callCount(HttpMethod.Delete, "/api/v1/content-items/$fileId/versions/v-7"))
    }

    @Test
    fun `deleteVersion with non-current non-pinned cached row + server 409 falls through to generic CONFLICT`() = runTest {
        // The repository captures `cached` ONCE before the API call (the
        // `val cached = versionDao.getById(versionId)`); the 409-remap branch
        // re-reads the SAME local variable. So if pre-flight let the call
        // through, the remap sees isCurrent=false and isPinned=false too — it
        // MUST fall through to the generic remote CONFLICT. AC-005-025 only
        // surfaces a sealed variant when an external stale-row condition
        // exists (a scenario the cached lookup short-circuits via the
        // pre-flight today; this test pins that the remap doesn't lie about
        // the cause).
        val dao = FakeVersionDao().apply {
            upsert(entity(versionId = "v-7", versionNumber = 7, isCurrent = false, isPinned = false))
        }
        val mock = MockApiHarness()
        mock.queueDeleteConflict(fileId, "v-7")
        val repo = repository(dao = dao, mock = mock, scope = backgroundScope)

        val result = repo.deleteVersion(fileId, "v-7")

        assertEquals(Result.Failure(DataError.Remote.CONFLICT), result)
    }

    @Test
    fun `deleteVersion rethrows CancellationException`() = runTest {
        // kmp-architecture rule: general catches must rethrow CancellationException.
        // The repo's only suspending call (apiService.deleteVersion) is the
        // sole point where a CE can escape; we drive a CE through MockEngine
        // and verify it propagates.
        val dao = FakeVersionDao()
        val mock = MockApiHarness()
        mock.queueRequestThrow(HttpMethod.Delete, "/api/v1/content-items/$fileId/versions/v-7") {
            CancellationException("test cancel")
        }
        val repo = repository(dao = dao, mock = mock, scope = backgroundScope)

        assertFailsWith<CancellationException> {
            repo.deleteVersion(fileId, "v-7")
        }
    }

    // endregion

    // region cleanupNonPinnedVersions ------------------------------------------

    @Test
    fun `cleanupNonPinnedVersions returns the server's deletedCount on Success`() = runTest {
        // AC-005-028: the deletedCount drives the success snackbar.
        val dao = FakeVersionDao()
        val mock = MockApiHarness()
        mock.queueCleanupSuccess(fileId, deletedCount = 4)
        // The Success branch also fires a refresh which we satisfy with an
        // empty list.
        mock.queueListVersionsSuccess(fileId, emptyList())
        val repo = repository(dao = dao, mock = mock, scope = backgroundScope)

        val result = repo.cleanupNonPinnedVersions(fileId)

        assertEquals(Result.Success(4), result)
    }

    @Test
    fun `cleanupNonPinnedVersions Success triggers a refetch of the version list`() = runTest {
        val dao = FakeVersionDao()
        val mock = MockApiHarness()
        mock.queueCleanupSuccess(fileId, deletedCount = 2)
        mock.queueListVersionsSuccess(
            fileId,
            listOf(dtoLine(versionId = "v-current", versionNumber = 9, isCurrent = true)),
        )
        val repo = repository(dao = dao, mock = mock, scope = backgroundScope)

        repo.cleanupNonPinnedVersions(fileId)

        // The list was refetched and the result mirrored into Room.
        assertEquals(
            1,
            mock.callCount(HttpMethod.Get, "/api/v1/content-items/$fileId/versions"),
            "cleanup-success refetches the list once",
        )
        assertEquals(listOf("v-current"), dao.snapshot(fileId).map { it.versionId })
    }

    @Test
    fun `cleanupNonPinnedVersions failure surfaces the error without touching the cache`() = runTest {
        val dao = FakeVersionDao().apply {
            upsert(entity(versionId = "v-7", versionNumber = 7))
        }
        val mock = MockApiHarness()
        mock.queueCleanupFailure(fileId, HttpStatusCode.InternalServerError)
        val repo = repository(dao = dao, mock = mock, scope = backgroundScope)

        val result = repo.cleanupNonPinnedVersions(fileId)

        assertIs<Result.Failure<DataError>>(result)
        assertEquals(DataError.Remote.SERVER_ERROR, result.error)
        // No refetch was issued.
        assertEquals(0, mock.callCount(HttpMethod.Get, "/api/v1/content-items/$fileId/versions"))
        assertEquals(1, dao.snapshot(fileId).size)
    }

    // endregion

    // region getCachedVersions + getDownloadUrl --------------------------------

    @Test
    fun `getCachedVersions returns the DAO snapshot mapped to domain`() = runTest {
        val dao = FakeVersionDao().apply {
            upsert(entity(versionId = "v-1", versionNumber = 1))
            upsert(entity(versionId = "v-2", versionNumber = 2))
        }
        val mock = MockApiHarness()
        val repo = repository(dao = dao, mock = mock, scope = backgroundScope)

        val cached = repo.getCachedVersions(fileId)

        // FakeVersionDao stores in upsert-order; the repository takes it as
        // returned (production DAO orders DESC). Test just pins
        // map-to-domain.
        assertEquals(setOf("v-1", "v-2"), cached.map { it.id }.toSet())
    }

    @Test
    fun `getDownloadUrl maps the DTO to DownloadUrlInfo`() = runTest {
        val dao = FakeVersionDao()
        val mock = MockApiHarness()
        mock.queueDownloadUrlSuccess(
            fileId,
            versionId = "v-7",
            signedUrl = "https://s3.test/blob",
            expiresAt = "2026-05-12T10:16:00Z",
        )
        val repo = repository(dao = dao, mock = mock, scope = backgroundScope)

        val result = repo.getDownloadUrl(fileId, "v-7")

        assertIs<Result.Success<*>>(result)
        val info = (result as Result.Success).data
        assertEquals("https://s3.test/blob", info.url)
    }

    // endregion

    // region helpers ------------------------------------------------------------

    private fun TestScope.repository(
        dao: VersionDao,
        mock: MockApiHarness,
        fileRepository: FileRepository = RecordingFileRepository(),
        scope: CoroutineScope = backgroundScope,
    ): VersionRepositoryImpl {
        val client = HttpClient(mock.engine) {
            install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true }) }
        }
        return VersionRepositoryImpl(
            apiService = VersionsApiService(client),
            versionDao = dao,
            fileRepository = fileRepository,
            // applicationScope + dispatchers are retained as constructor deps
            // for DI/test-construction stability; the initial revalidate that
            // used to launch on them now lives in the ViewModel (issue 1), so
            // no fire-and-forget runs inside observeVersions anymore.
            applicationScope = scope,
            dispatchers = com.plcoding.foldio.core.test.TestDispatcherProvider(),
            logger = NoOpLogger,
        )
    }

    private fun entity(
        versionId: String,
        versionNumber: Int,
        fileId: String = this.fileId,
        sizeBytes: Long = 100L,
        plaintextSize: Long = 90L,
        chunkSize: Int = 64 * 1024,
        chunkCount: Int = 1,
        createdAt: Long = 0L,
        deviceName: String? = null,
        isPinned: Boolean = false,
        isCurrent: Boolean = false,
    ) = VersionEntity(
        versionId = versionId,
        fileId = fileId,
        versionNumber = versionNumber,
        sizeBytes = sizeBytes,
        plaintextSize = plaintextSize,
        chunkSize = chunkSize,
        chunkCount = chunkCount,
        createdAt = createdAt,
        deviceName = deviceName,
        isPinned = isPinned,
        isCurrent = isCurrent,
        wrappedDek = "QUJDRA==",
    )

    private fun dtoLine(
        versionId: String,
        versionNumber: Int,
        sizeBytes: Long = 100L,
        deviceName: String? = null,
        isPinned: Boolean = false,
        isCurrent: Boolean = false,
        createdAt: String = "2026-05-12T10:00:00Z",
        plaintextSize: Long = 90L,
        chunkSize: Int = 64 * 1024,
        chunkCount: Int = 1,
        wrappedDek: String = "QUJDRA==",
    ): String = """
        {"versionId":"$versionId","versionNumber":$versionNumber,"sizeBytes":$sizeBytes,
        ${if (deviceName != null) "\"deviceName\":\"$deviceName\"," else ""}
        "isPinned":$isPinned,"isCurrent":$isCurrent,"createdAt":"$createdAt",
        "plaintextSize":$plaintextSize,"chunkSize":$chunkSize,"chunkCount":$chunkCount,
        "wrappedDek":"$wrappedDek"}
    """.trimIndent().replace("\n", "")

    // endregion
}

// region MockApiHarness ---------------------------------------------------------

/**
 * Tiny wrapper around Ktor [MockEngine] that:
 *  - records every request so call counts can be asserted by `(method, path)`,
 *  - lets the test queue per-route responses (FIFO),
 *  - supports a "stall forever" sentinel for ordering tests,
 *  - supports a "throw" sentinel for CancellationException tests.
 */
private class MockApiHarness {

    private data class Key(val method: HttpMethod, val path: String)
    private val handlers: MutableMap<Key, ArrayDeque<HandlerEntry>> = mutableMapOf()
    private val callLog: MutableList<Key> = mutableListOf()

    private sealed interface HandlerEntry {
        data class Respond(val status: HttpStatusCode, val body: String) : HandlerEntry
        data class Throw(val factory: () -> Throwable) : HandlerEntry
        data object Stall : HandlerEntry
    }

    val engine: MockEngine = MockEngine { request ->
        val key = Key(request.method, request.url.encodedPath)
        callLog += key
        val queue = handlers[key]
            ?: error("No handler queued for ${key.method.value} ${key.path}")
        val entry = if (queue.size == 1) queue.first() else queue.removeFirst()
        when (entry) {
            is HandlerEntry.Respond -> respondJson(entry.status, entry.body)
            is HandlerEntry.Throw -> throw entry.factory()
            HandlerEntry.Stall -> {
                kotlinx.coroutines.awaitCancellation()
            }
        }
    }

    private fun MockRequestHandleScope.respondJson(
        status: HttpStatusCode,
        body: String,
    ): HttpResponseData = respond(
        content = ByteReadChannel(body),
        status = status,
        headers = headersOf("Content-Type" to listOf("application/json")),
    )

    fun callCount(method: HttpMethod, path: String): Int =
        callLog.count { it.method == method && it.path == path }

    fun totalCalls(): Int = callLog.size

    private fun enqueue(method: HttpMethod, path: String, entry: HandlerEntry) {
        handlers.getOrPut(Key(method, path)) { ArrayDeque() }.addLast(entry)
    }

    fun queueListVersionsSuccess(fileId: String, items: List<String>) {
        val body = """{"items":[${items.joinToString(",")}],"page":0,"hasMore":false}"""
        enqueue(HttpMethod.Get, "/api/v1/content-items/$fileId/versions", HandlerEntry.Respond(HttpStatusCode.OK, body))
    }

    fun queueRestoreSuccess(fileId: String, versionId: String, newVersionId: String) {
        enqueue(
            HttpMethod.Post,
            "/api/v1/content-items/$fileId/versions/$versionId/restore",
            HandlerEntry.Respond(
                HttpStatusCode.OK,
                """{"newVersionId":"$newVersionId","restoredAt":"2026-05-12T10:02:00Z"}""",
            ),
        )
    }

    fun queueRestoreFailure(fileId: String, versionId: String, status: HttpStatusCode) {
        enqueue(
            HttpMethod.Post,
            "/api/v1/content-items/$fileId/versions/$versionId/restore",
            HandlerEntry.Respond(status, ""),
        )
    }

    fun queueSetPinnedSuccess(fileId: String, versionId: String, response: String) {
        enqueue(
            HttpMethod.Patch,
            "/api/v1/content-items/$fileId/versions/$versionId",
            HandlerEntry.Respond(HttpStatusCode.OK, response),
        )
    }

    fun queueDeleteSuccess(fileId: String, versionId: String) {
        enqueue(
            HttpMethod.Delete,
            "/api/v1/content-items/$fileId/versions/$versionId",
            HandlerEntry.Respond(HttpStatusCode.NoContent, ""),
        )
    }

    fun queueDeleteConflict(fileId: String, versionId: String) {
        enqueue(
            HttpMethod.Delete,
            "/api/v1/content-items/$fileId/versions/$versionId",
            HandlerEntry.Respond(HttpStatusCode.Conflict, ""),
        )
    }

    fun queueCleanupSuccess(fileId: String, deletedCount: Int) {
        enqueue(
            HttpMethod.Post,
            "/api/v1/content-items/$fileId/versions/cleanup",
            HandlerEntry.Respond(HttpStatusCode.OK, """{"deletedCount":$deletedCount}"""),
        )
    }

    fun queueCleanupFailure(fileId: String, status: HttpStatusCode) {
        enqueue(
            HttpMethod.Post,
            "/api/v1/content-items/$fileId/versions/cleanup",
            HandlerEntry.Respond(status, ""),
        )
    }

    fun queueDownloadUrlSuccess(
        fileId: String,
        versionId: String,
        signedUrl: String,
        expiresAt: String,
    ) {
        enqueue(
            HttpMethod.Get,
            "/api/v1/content-items/$fileId/versions/$versionId/download-url",
            HandlerEntry.Respond(
                HttpStatusCode.OK,
                """{"signedUrl":"$signedUrl","expiresAt":"$expiresAt"}""",
            ),
        )
    }

    fun queueRequestThrow(method: HttpMethod, path: String, factory: () -> Throwable) {
        enqueue(method, path, HandlerEntry.Throw(factory))
    }

    fun queueIndefinite(method: HttpMethod, path: String) {
        enqueue(method, path, HandlerEntry.Stall)
    }
}

// endregion

// region FakeVersionDao ---------------------------------------------------------

/**
 * In-memory [VersionDao] backed by a [MutableStateFlow] so `observeForFile`
 * emits on every write. Production DAO orders DESC by versionNumber; the fake
 * keeps insertion order — tests that assert on the cache-fan-out ordering
 * pin explicit sequences rather than relying on the SQL ORDER BY.
 */
private open class FakeVersionDao : VersionDao {
    private val rows = MutableStateFlow<List<VersionEntity>>(emptyList())

    fun snapshot(fileId: String): List<VersionEntity> =
        rows.value.filter { it.fileId == fileId }

    override fun observeForFile(fileId: String): Flow<List<VersionEntity>> =
        kotlinx.coroutines.flow.flow {
            rows.collect { all -> emit(all.filter { e -> e.fileId == fileId }) }
        }

    override suspend fun getForFile(fileId: String): List<VersionEntity> = snapshot(fileId)

    override suspend fun getById(versionId: String): VersionEntity? =
        rows.value.firstOrNull { it.versionId == versionId }

    override suspend fun upsert(entity: VersionEntity) {
        rows.update { current -> current.filterNot { it.versionId == entity.versionId } + entity }
    }

    override suspend fun upsertAll(entities: List<VersionEntity>) {
        entities.forEach { upsert(it) }
    }

    override suspend fun deleteByFileId(fileId: String) {
        rows.update { current -> current.filterNot { it.fileId == fileId } }
    }

    override suspend fun deleteByVersionId(versionId: String) {
        rows.update { current -> current.filterNot { it.versionId == versionId } }
    }
}

// endregion

// region Test doubles -----------------------------------------------------------

private fun stubItem(
    id: String,
    name: String,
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

private class RecordingFileRepository : FileRepository {
    val invalidateItemCalls = mutableListOf<String>()
    val refreshItemCalls = mutableListOf<String>()
    var refreshItemResult: Item? = null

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

    override suspend fun getItems(parentId: String?, cursor: String?, limit: Int): Result<PaginatedItems, DataError> =
        Result.Success(PaginatedItems(emptyList(), null, hasMore = false))

    override suspend fun getItem(id: String): Result<Item, DataError> = Result.Failure(DataError.Remote.NOT_FOUND)
    override suspend fun getCachedItem(id: String): Item? = null
    override suspend fun getRecents(limit: Int): Result<List<Item>, DataError> = Result.Success(emptyList())
    override suspend fun getStorageUsage(): Result<StorageUsage, DataError> =
        Result.Success(StorageUsage(totalBytes = 0L, usedBytes = 0L, versionHistoryBytes = 0L))

    override suspend fun createFolder(name: String, parentId: String?): Result<Item, DataError> =
        Result.Failure(DataError.Remote.UNKNOWN)

    override suspend fun renameItem(id: String, name: String, baseVersionId: String?): Result<Item, DataError> =
        Result.Failure(DataError.Remote.UNKNOWN)

    override suspend fun moveItem(id: String, targetParentId: String, baseVersionId: String?): Result<Item, DataError> =
        Result.Failure(DataError.Remote.UNKNOWN)

    override suspend fun deleteItem(id: String): EmptyResult<DataError> = Result.Success(Unit)

    override suspend fun batchDeleteAsync(itemIds: List<String>): Result<BatchOperationHandle, DataError> =
        Result.Success(BatchOperationHandle("op-0", 0))

    override suspend fun batchMoveAsync(itemIds: List<String>, targetParentId: String?): Result<BatchOperationHandle, DataError> =
        Result.Success(BatchOperationHandle("op-0", 0))

    override suspend fun pollBatchDeleteStatus(operationId: String): Result<BatchOperationStatus, DataError> =
        Result.Failure(DataError.Remote.UNKNOWN)

    override suspend fun pollBatchMoveStatus(operationId: String): Result<BatchOperationStatus, DataError> =
        Result.Failure(DataError.Remote.UNKNOWN)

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

    override suspend fun invalidateItem(itemId: String) { invalidateItemCalls += itemId }
    override suspend fun refreshItem(itemId: String): Result<Item, DataError> {
        refreshItemCalls += itemId
        return refreshItemResult?.let { Result.Success(it) } ?: Result.Failure(DataError.Remote.NOT_FOUND)
    }
    override suspend fun invalidateAll() = Unit
}

// endregion
