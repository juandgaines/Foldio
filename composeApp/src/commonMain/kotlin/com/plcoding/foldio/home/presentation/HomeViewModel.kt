package com.plcoding.foldio.home.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.plcoding.foldio.auth.domain.SessionManager
import com.plcoding.foldio.core.data.network.NetworkObserver
import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.Result
import com.plcoding.foldio.core.presentation.util.toUiText
import com.plcoding.foldio.filemanagement.domain.Item
import com.plcoding.foldio.core.domain.storage.StorageUsage
import com.plcoding.foldio.home.domain.HomeRepository
import com.plcoding.foldio.sync.domain.SyncRepository
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class HomeViewModel(
    private val homeRepository: HomeRepository,
    private val networkObserver: NetworkObserver,
    private val syncRepository: SyncRepository,
    private val sessionManager: SessionManager,
) : ViewModel() {

    private val _state = MutableStateFlow(HomeState())

    /**
     * Idempotency guard for the `.onStart {}` block below. Without it, every
     * `.stateIn(WhileSubscribed)` re-subscription (e.g. user navigates away
     * from Home and back inside the 5s grace window, or just past it on a
     * normal re-entry) re-runs `onStart {}` and re-launches every observer
     * with `.launchIn(viewModelScope)` — they're tied to VM lifetime, not the
     * StateFlow subscription, so they pile up. After N navigations there are
     * N collectors on each observed flow, and a single upstream emission
     * triggers N state updates / N one-shot loads. Matches the existing
     * `FileBrowserViewModel.observersStarted` pattern (see its KDoc).
     * (Phase 6c device triage, issue #3 — the user reported duplicate
     * snackbars from event paths that share this VM antipattern.)
     */
    private var observersStarted = false

    /**
     * State exposed to the UI. PR #63 fix-loop-2 — supersedes the imperative
     * `fun onStart()` pattern: subscription itself bootstraps the network
     * observer, sync observer, session-info hydration, and the initial
     * parallel load. The `WhileSubscribed(5s)` grace window keeps the
     * collectors alive across short configuration changes without leaking
     * after the user actually leaves Home. Pattern per `kmp-screen` skill +
     * `FileBrowserViewModel` precedent.
     */
    val state: StateFlow<HomeState> = _state
        .onStart {
            if (observersStarted) return@onStart
            observersStarted = true
            observeNetworkStatus()
            observeSyncStatus()
            hydrateUserInitial()
            loadAll()
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(SUBSCRIPTION_TIMEOUT_MS),
            initialValue = HomeState(),
        )

    private val eventChannel = Channel<HomeEvent>(capacity = Channel.BUFFERED)
    val events = eventChannel.receiveAsFlow()

    fun onAction(action: HomeAction) {
        when (action) {
            HomeAction.Refresh -> loadAll()
            HomeAction.OnPullToRefresh -> refreshAll()
            HomeAction.OnRetryAll -> loadAll()
            HomeAction.RetrySyncConnection -> retrySync()
            HomeAction.DismissError -> _state.update { it.copy(inlineError = null) }
            HomeAction.DismissStorageWarning -> _state.update { it.copy(inlineWarning = null) }
            HomeAction.OnSeeAllRecentsClick -> dispatch(HomeEvent.NavigateToRecents)
            HomeAction.OnOperationsPillClick -> dispatch(HomeEvent.NavigateToOperationsQueue)
            HomeAction.OnStorageWarningClick -> dispatch(HomeEvent.NavigateToStorageSettings)
            HomeAction.OnAccountClick -> dispatch(HomeEvent.NavigateToAccount)
            HomeAction.OnSearchClick -> dispatch(HomeEvent.NavigateToSearch)
            HomeAction.OnGoToOfflineFiles -> dispatch(HomeEvent.NavigateToOfflineFiles)
            is HomeAction.OnFileClick -> dispatch(
                HomeEvent.NavigateToFile(
                    itemId = action.item.id,
                    parentId = action.item.parentId,
                )
            )
        }
    }

    private fun dispatch(event: HomeEvent) {
        viewModelScope.launch { eventChannel.send(event) }
    }

    private fun observeNetworkStatus() {
        networkObserver.isConnected
            .onEach { connected ->
                _state.update { it.copy(isOffline = !connected) }
            }
            .launchIn(viewModelScope)
    }

    private fun observeSyncStatus() {
        syncRepository.status
            .onEach { status ->
                _state.update { it.copy(syncStatus = status) }
            }
            .launchIn(viewModelScope)
    }

    /**
     * Reads the authenticated user's email from [SessionManager] and uses the
     * first character (uppercased) as the avatar initial. The session source
     * is suspend-based (decrypts persisted ciphertext on first read), so this
     * runs on a coroutine, not in the pure `_state.update {}` lambda.
     *
     * Fallback chain when no email is available:
     * 1. First letter of email
     * 2. `null` → UI renders "?" placeholder
     */
    private fun hydrateUserInitial() {
        viewModelScope.launch {
            val email = sessionManager.getEmail()
            val initial = email?.firstOrNull()?.uppercaseChar()?.toString()
            _state.update { it.copy(userInitial = initial) }
        }
    }

    private fun retrySync() {
        _state.update { it.copy(inlineError = null) }
        syncRepository.retry()
    }

    /**
     * Per AC-W45-home-016: parallel loads. Pure `update {}` lambdas only
     * apply already-computed results — suspend work runs in `async`.
     *
     * PR #63 fix-loop-2 — failure-semantics rewrite:
     * - Both fail AND no prior cached data on either field → render the
     *   full-error state (`isFullErrorNoCache = true`). UI replaces the
     *   entire body with `FoldioErrorState`.
     * - One fails, the other succeeds → inline banner above the body, both
     *   render. Previously the second failure was silently swallowed when
     *   the first won the `inlineError` slot; now both errors are surfaced
     *   if they happen in tandem (whichever fires last wins — UI shows
     *   one banner at a time, but the user gets feedback on the latest
     *   problem instead of being told nothing happened).
     * - Either succeeds → previously-cached data on the other field is
     *   retained (reliability rule).
     */
    private fun loadAll() {
        viewModelScope.launch {
            _state.update {
                it.copy(
                    isLoading = true,
                    inlineError = null,
                    isFullErrorNoCache = false,
                )
            }

            val storageDeferred = async { homeRepository.getStorageSummary() }
            val recentsDeferred = async {
                homeRepository.getRecentFiles(HomeRepository.DEFAULT_RECENT_LIMIT)
            }
            val storageResult = storageDeferred.await()
            val recentsResult = recentsDeferred.await()

            applyResults(storageResult, recentsResult)
        }
    }

    /**
     * Issue #180 — pull-to-refresh entry point. Distinct from [loadAll]:
     * - Flips `isRefreshing` (drives the [FoldioPullToRefresh] indicator)
     *   while in flight, never `isLoading` (which gates the initial-load
     *   skeleton).
     * - Re-fetches storage usage + recents concurrently inside a
     *   `coroutineScope { launch{}; launch{} }` block so a failure on one
     *   leg propagates through structured concurrency to the other.
     * - Surfaces failures via `applyResults` (same projection [loadAll]
     *   uses, so the inline-error/full-error semantics stay consistent).
     * - Toggles `isRefreshing` off in `finally` so a cancelled scope still
     *   clears the indicator on the next emission.
     *
     * Cached data on the [HomeState] is retained while the refresh runs —
     * the UI keeps painting the previously loaded body under the indicator.
     */
    private fun refreshAll() {
        viewModelScope.launch {
            _state.update { it.copy(isRefreshing = true, inlineError = null) }
            try {
                var storageResult: Result<StorageUsage, DataError>? = null
                var recentsResult: Result<List<Item>, DataError>? = null
                coroutineScope {
                    launch { storageResult = homeRepository.getStorageSummary() }
                    launch {
                        recentsResult = homeRepository.getRecentFiles(
                            HomeRepository.DEFAULT_RECENT_LIMIT,
                        )
                    }
                }
                val storage = storageResult
                val recents = recentsResult
                if (storage != null && recents != null) {
                    applyResults(storage, recents)
                }
            } finally {
                _state.update { it.copy(isRefreshing = false) }
            }
        }
    }

    /**
     * Pure projection of the two Result outcomes into a new state. Extracted
     * so the `update {}` lambda stays free of branching logic.
     */
    private fun applyResults(
        storageResult: Result<StorageUsage, DataError>,
        recentsResult: Result<List<Item>, DataError>,
    ) {
        _state.update { current ->
            val storageSuccess = storageResult as? Result.Success
            val recentsSuccess = recentsResult as? Result.Success
            val storageFailure = storageResult as? Result.Failure
            val recentsFailure = recentsResult as? Result.Failure

            val nextStorage = storageSuccess?.data ?: current.storageSummary
            val nextRecents = recentsSuccess?.data ?: current.recentFiles

            val bothFailed = storageFailure != null && recentsFailure != null
            val noCache = current.storageSummary == null && current.recentFiles.isEmpty()
            val fullError = bothFailed && noCache

            // Per the rewrite — surface the LATEST failure (recents wins
            // when both fired) instead of silently swallowing it. UI shows
            // one banner at a time.
            val nextInlineError = when {
                fullError -> null // full-error state owns the messaging
                recentsFailure != null -> recentsFailure.error.toUiText()
                storageFailure != null -> storageFailure.error.toUiText()
                else -> null
            }

            current.copy(
                isLoading = false,
                storageSummary = nextStorage,
                recentFiles = nextRecents,
                inlineError = nextInlineError,
                isFullErrorNoCache = fullError,
            )
        }
    }

    private companion object {
        // Mirrors FileBrowserViewModel's grace window.
        const val SUBSCRIPTION_TIMEOUT_MS = 5_000L
    }
}
