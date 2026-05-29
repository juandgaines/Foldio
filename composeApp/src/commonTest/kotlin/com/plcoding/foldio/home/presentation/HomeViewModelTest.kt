package com.plcoding.foldio.home.presentation

import com.plcoding.foldio.auth.domain.AuthInfo
import com.plcoding.foldio.auth.domain.SessionManager
import com.plcoding.foldio.core.data.network.NetworkObserver
import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.Result
import com.plcoding.foldio.filemanagement.domain.FileKind
import com.plcoding.foldio.filemanagement.domain.FileType
import com.plcoding.foldio.filemanagement.domain.Item
import com.plcoding.foldio.core.domain.storage.StorageUsage
import com.plcoding.foldio.home.domain.HomeRepository
import com.plcoding.foldio.sync.domain.SyncEvent
import com.plcoding.foldio.sync.domain.SyncRepository
import com.plcoding.foldio.sync.domain.SyncStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    /**
     * Subscribe to the VM's StateFlow inside [scope] so the
     * `_state.onStart {}.stateIn(...)` chain fires. Tests then
     * `advanceUntilIdle()` and read `vm.state.value`. PR #63 fix-loop-2
     * superseded the imperative `vm.onStart()` trigger.
     */
    private fun subscribe(vm: HomeViewModel, scope: CoroutineScope): Job =
        scope.launch { vm.state.collect {} }

    @Test
    fun `subscribe transitions loading to loaded with storage + recents`() = runTest {
        val storage = sampleStorage()
        val recents = listOf(sampleItem())
        val vm = HomeViewModel(
            homeRepository = FakeHomeRepository(
                storageResult = Result.Success(storage),
                recentsResult = Result.Success(recents),
            ),
            networkObserver = FakeNetworkObserver(connected = true),
            syncRepository = FakeSyncRepository(SyncStatus.SYNCED),
            sessionManager = FakeSessionManager(email = "jane@example.com"),
        )

        val job = subscribe(vm, this)
        advanceUntilIdle()

        val state = vm.state.value
        assertFalse(state.isLoading)
        assertEquals(storage, state.storageSummary)
        assertEquals(recents, state.recentFiles)
        assertNull(state.inlineError)
        assertFalse(state.isFullErrorNoCache)
        assertEquals("J", state.userInitial)
        job.cancel()
    }

    @Test
    fun `single load failure with the other succeeding populates inlineError + keeps body`() = runTest {
        val vm = HomeViewModel(
            homeRepository = FakeHomeRepository(
                storageResult = Result.Failure(DataError.Remote.SERVER_ERROR),
                recentsResult = Result.Success(emptyList()),
            ),
            networkObserver = FakeNetworkObserver(connected = true),
            syncRepository = FakeSyncRepository(SyncStatus.SYNCED),
            sessionManager = FakeSessionManager(email = "jane@example.com"),
        )

        val job = subscribe(vm, this)
        advanceUntilIdle()

        val state = vm.state.value
        assertFalse(state.isLoading)
        assertNotNull(state.inlineError)
        assertFalse(state.isFullErrorNoCache)
        job.cancel()
    }

    @Test
    fun `both loads failing with no cache flips to full-error state`() = runTest {
        val vm = HomeViewModel(
            homeRepository = FakeHomeRepository(
                storageResult = Result.Failure(DataError.Remote.SERVER_ERROR),
                recentsResult = Result.Failure(DataError.Remote.NO_INTERNET),
            ),
            networkObserver = FakeNetworkObserver(connected = true),
            syncRepository = FakeSyncRepository(SyncStatus.SYNCED),
            sessionManager = FakeSessionManager(email = "jane@example.com"),
        )

        val job = subscribe(vm, this)
        advanceUntilIdle()

        val state = vm.state.value
        assertFalse(state.isLoading)
        assertTrue(state.isFullErrorNoCache)
        // Full-error state owns the messaging; inline error is suppressed.
        assertNull(state.inlineError)
        job.cancel()
    }

    @Test
    fun `offline network state propagates to state isOffline`() = runTest {
        val networkObserver = FakeNetworkObserver(connected = false)
        val vm = HomeViewModel(
            homeRepository = FakeHomeRepository(
                storageResult = Result.Success(sampleStorage()),
                recentsResult = Result.Success(emptyList()),
            ),
            networkObserver = networkObserver,
            syncRepository = FakeSyncRepository(SyncStatus.OFFLINE),
            sessionManager = FakeSessionManager(email = "jane@example.com"),
        )

        val job = subscribe(vm, this)
        advanceUntilIdle()

        assertTrue(vm.state.value.isOffline)
        job.cancel()
    }

    @Test
    fun `OnSeeAllRecentsClick emits NavigateToRecents event`() = runTest {
        val vm = HomeViewModel(
            homeRepository = FakeHomeRepository(
                storageResult = Result.Success(sampleStorage()),
                recentsResult = Result.Success(emptyList()),
            ),
            networkObserver = FakeNetworkObserver(connected = true),
            syncRepository = FakeSyncRepository(SyncStatus.SYNCED),
            sessionManager = FakeSessionManager(email = "jane@example.com"),
        )

        val job = subscribe(vm, this)
        advanceUntilIdle()
        vm.onAction(HomeAction.OnSeeAllRecentsClick)
        advanceUntilIdle()

        val event = vm.events.first()
        assertEquals(HomeEvent.NavigateToRecents, event)
        job.cancel()
    }

    @Test
    fun `OnAccountClick emits NavigateToAccount event`() = runTest {
        val vm = HomeViewModel(
            homeRepository = FakeHomeRepository(
                storageResult = Result.Success(sampleStorage()),
                recentsResult = Result.Success(emptyList()),
            ),
            networkObserver = FakeNetworkObserver(connected = true),
            syncRepository = FakeSyncRepository(SyncStatus.SYNCED),
            sessionManager = FakeSessionManager(email = "jane@example.com"),
        )

        val job = subscribe(vm, this)
        advanceUntilIdle()
        vm.onAction(HomeAction.OnAccountClick)
        advanceUntilIdle()

        assertEquals(HomeEvent.NavigateToAccount, vm.events.first())
        job.cancel()
    }

    @Test
    fun `isStorageCritical flips when used over 95 percent`() = runTest {
        val vm = HomeViewModel(
            homeRepository = FakeHomeRepository(
                storageResult = Result.Success(
                    StorageUsage(
                        totalBytes = 10_000L,
                        usedBytes = 9_700L,
                        versionHistoryBytes = 0L,
                    )
                ),
                recentsResult = Result.Success(emptyList()),
            ),
            networkObserver = FakeNetworkObserver(connected = true),
            syncRepository = FakeSyncRepository(SyncStatus.SYNCED),
            sessionManager = FakeSessionManager(email = "jane@example.com"),
        )

        val job = subscribe(vm, this)
        advanceUntilIdle()

        assertTrue(vm.state.value.isStorageCritical)
        job.cancel()
    }

    // --- Issue #180 — pull-to-refresh ---------------------------------------

    @Test
    fun `OnPullToRefresh toggles isRefreshing and re-fetches storage plus recents`() = runTest {
        val repo = FakeHomeRepository(
            storageResult = Result.Success(sampleStorage()),
            recentsResult = Result.Success(listOf(sampleItem())),
        )
        val vm = HomeViewModel(
            homeRepository = repo,
            networkObserver = FakeNetworkObserver(connected = true),
            syncRepository = FakeSyncRepository(SyncStatus.SYNCED),
            sessionManager = FakeSessionManager(email = "jane@example.com"),
        )

        val job = subscribe(vm, this)
        advanceUntilIdle()

        // Baseline — initial load consumed one call per leg.
        val baselineStorage = repo.storageCallCount
        val baselineRecents = repo.recentsCallCount
        assertEquals(1, baselineStorage)
        assertEquals(1, baselineRecents)
        assertFalse(vm.state.value.isRefreshing)

        vm.onAction(HomeAction.OnPullToRefresh)
        advanceUntilIdle()

        // Both legs re-ran in parallel.
        assertEquals(
            baselineStorage + 1,
            repo.storageCallCount,
            "OnPullToRefresh must re-fetch storage usage",
        )
        assertEquals(
            baselineRecents + 1,
            repo.recentsCallCount,
            "OnPullToRefresh must re-fetch recents",
        )
        // isRefreshing flipped back to false after the refresh completed.
        assertFalse(
            vm.state.value.isRefreshing,
            "isRefreshing must clear after refresh completes",
        )
        assertNull(
            vm.state.value.inlineError,
            "successful refresh must not surface an inline error",
        )
        job.cancel()
    }

    @Test
    fun `OnPullToRefresh failure surfaces inlineError without clearing cached body`() = runTest {
        // Initial load succeeds, populating cached storage + recents.
        val repo = SwitchableFakeHomeRepository(
            storageResult = Result.Success(sampleStorage()),
            recentsResult = Result.Success(listOf(sampleItem())),
        )
        val vm = HomeViewModel(
            homeRepository = repo,
            networkObserver = FakeNetworkObserver(connected = true),
            syncRepository = FakeSyncRepository(SyncStatus.SYNCED),
            sessionManager = FakeSessionManager(email = "jane@example.com"),
        )

        val job = subscribe(vm, this)
        advanceUntilIdle()
        val cachedStorage = vm.state.value.storageSummary
        val cachedRecents = vm.state.value.recentFiles
        assertNotNull(cachedStorage)
        assertTrue(cachedRecents.isNotEmpty())

        // Flip the repo to fail on the next refresh.
        repo.storageResult = Result.Failure(DataError.Remote.SERVER_ERROR)
        repo.recentsResult = Result.Success(cachedRecents)

        vm.onAction(HomeAction.OnPullToRefresh)
        advanceUntilIdle()

        val state = vm.state.value
        assertFalse(state.isRefreshing, "isRefreshing must clear even on failure")
        assertNotNull(state.inlineError, "single-leg failure during refresh must surface inlineError")
        assertFalse(
            state.isFullErrorNoCache,
            "cached body is intact — must NOT escalate to the full-error state",
        )
        // Cached storage is retained because the recents leg still succeeded
        // and the failure-projection path keeps prior storage data.
        assertEquals(cachedStorage, state.storageSummary)
        job.cancel()
    }

    @Test
    fun `userInitial defaults to null when session has no email`() = runTest {
        val vm = HomeViewModel(
            homeRepository = FakeHomeRepository(
                storageResult = Result.Success(sampleStorage()),
                recentsResult = Result.Success(emptyList()),
            ),
            networkObserver = FakeNetworkObserver(connected = true),
            syncRepository = FakeSyncRepository(SyncStatus.SYNCED),
            sessionManager = FakeSessionManager(email = null),
        )

        val job = subscribe(vm, this)
        advanceUntilIdle()

        assertNull(vm.state.value.userInitial)
        job.cancel()
    }

    // --- Phase 6c device triage — issue #3 ----------------------------------
    //
    // REGRESSION: HomeViewModel's `_state.onStart {}` block was unguarded
    // (no `observersStarted` flag like FileBrowserViewModel uses), so every
    // re-subscription past the `WhileSubscribed(5s)` grace window re-launched
    // every observer with `.launchIn(viewModelScope)` and re-ran the one-shot
    // loads. After N navigations there were N collectors stacked on each
    // observed flow, N one-shot getStorageSummary/getRecentFiles calls, and
    // a single upstream emission would trigger N state updates. The fix adds
    // the canonical observersStarted guard (matches FileBrowserViewModel).

    @Test
    fun `re-subscribing to state does not re-run onStart observers or one-shot loads`() = runTest {
        val repo = FakeHomeRepository(
            storageResult = Result.Success(sampleStorage()),
            recentsResult = Result.Success(listOf(sampleItem())),
        )
        val vm = HomeViewModel(
            homeRepository = repo,
            networkObserver = FakeNetworkObserver(connected = true),
            syncRepository = FakeSyncRepository(SyncStatus.SYNCED),
            sessionManager = FakeSessionManager(email = "jane@example.com"),
        )

        // First subscription: onStart fires, observers launch, loads run.
        val first = subscribe(vm, this)
        advanceUntilIdle()
        val firstStorageCalls = repo.storageCallCount
        val firstRecentsCalls = repo.recentsCallCount
        assertEquals(1, firstStorageCalls, "getStorageSummary must be called exactly once after first subscribe")
        assertEquals(1, firstRecentsCalls, "getRecentFiles must be called exactly once after first subscribe")
        first.cancel()
        advanceUntilIdle()

        // Wait past the WhileSubscribed grace window (5_000ms in HomeViewModel)
        // so the stateIn pipeline tears down its upstream and the next subscribe
        // re-runs onStart.
        advanceTimeBy(6_000L)

        // Second subscription: onStart fires again — but the guard must prevent
        // re-launching observers and re-issuing the one-shot loads.
        val second = subscribe(vm, this)
        advanceUntilIdle()
        assertEquals(
            firstStorageCalls,
            repo.storageCallCount,
            "getStorageSummary must NOT be called a second time on re-subscribe (observersStarted guard)",
        )
        assertEquals(
            firstRecentsCalls,
            repo.recentsCallCount,
            "getRecentFiles must NOT be called a second time on re-subscribe (observersStarted guard)",
        )
        second.cancel()
    }
}

private fun sampleStorage(): StorageUsage = StorageUsage(
    totalBytes = 10_000_000_000L,
    usedBytes = 4_000_000_000L,
    versionHistoryBytes = 100_000_000L,
    breakdown = mapOf(
        // Wire-keyed (Phase 6c — StorageUsage moved to core/domain, so the
        // breakdown is now Map<String, Long> keyed by FileKind.wire).
        FileKind.IMAGE.wire to 2_000_000_000L,
        FileKind.VIDEO.wire to 1_500_000_000L,
        FileKind.DOCUMENT.wire to 500_000_000L,
    ),
)

private fun sampleItem(): Item = Item(
    id = "i1",
    name = "Report.pdf",
    type = FileType.REGULAR,
    parentId = "p1",
    mimeType = "application/pdf",
    sizeBytes = 1_024L,
    currentVersionId = "v1",
    createdAt = Instant.fromEpochSeconds(1_700_000_000L),
    updatedAt = Instant.fromEpochSeconds(1_700_000_000L),
)

private class FakeHomeRepository(
    private val storageResult: Result<StorageUsage, DataError>,
    private val recentsResult: Result<List<Item>, DataError>,
) : HomeRepository {
    var storageCallCount = 0
        private set
    var recentsCallCount = 0
        private set
    override suspend fun getStorageSummary(): Result<StorageUsage, DataError> {
        storageCallCount++
        return storageResult
    }
    override suspend fun getRecentFiles(limit: Int): Result<List<Item>, DataError> {
        recentsCallCount++
        return recentsResult
    }
}

/**
 * Variant of [FakeHomeRepository] whose results can be mutated between calls,
 * so a single test can model "initial load succeeds, refresh fails" without
 * standing up a stateful fake. Call counts are tracked separately for asserts.
 */
private class SwitchableFakeHomeRepository(
    var storageResult: Result<StorageUsage, DataError>,
    var recentsResult: Result<List<Item>, DataError>,
) : HomeRepository {
    var storageCallCount = 0
        private set
    var recentsCallCount = 0
        private set
    override suspend fun getStorageSummary(): Result<StorageUsage, DataError> {
        storageCallCount++
        return storageResult
    }
    override suspend fun getRecentFiles(limit: Int): Result<List<Item>, DataError> {
        recentsCallCount++
        return recentsResult
    }
}

private class FakeNetworkObserver(connected: Boolean) : NetworkObserver {
    override val isConnected: StateFlow<Boolean> = MutableStateFlow(connected)
}

private class FakeSyncRepository(status: SyncStatus) : SyncRepository {
    override val events: Flow<SyncEvent> = emptyFlow()
    override val status: StateFlow<SyncStatus> = MutableStateFlow(status)
    override val lastEventId: Flow<String?> = emptyFlow()
    override fun retry() {}
}

private class FakeSessionManager(
    private val email: String?,
) : SessionManager {
    override val currentToken: StateFlow<String?> = MutableStateFlow(null)
    override val isLoggedIn: StateFlow<Boolean> = MutableStateFlow(email != null)
    override val isHydrated: StateFlow<Boolean> = MutableStateFlow(true)
    override suspend fun setSession(authInfo: AuthInfo, email: String?) = Unit
    override suspend fun clearSession() = Unit
    override suspend fun getAccessToken(): String? = null
    override suspend fun getRefreshToken(): String? = null
    override suspend fun getUserId(): String? = null
    override suspend fun getEmail(): String? = email
}
