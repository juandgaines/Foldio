package com.plcoding.foldio.filemanagement.presentation.recents

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.PagingData
import androidx.paging.cachedIn
import com.plcoding.foldio.core.data.network.NetworkObserver
import com.plcoding.foldio.filemanagement.domain.FileRepository
import com.plcoding.foldio.filemanagement.domain.Item
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * W7 standalone Recents tab ViewModel.
 *
 * The screen consumes [pagedItems] directly via `collectAsLazyPagingItems()`;
 * loading / error / empty state are derived from Paging 3's `LoadState`
 * rather than mirrored into [RecentsState]. The state class only carries
 * the offline flag, which is connectivity-driven and orthogonal to paging.
 *
 * Refresh routing — the VM is the single owner of refresh ONLY for
 * non-error transitions (pull-to-refresh, manual refresh actions). Those
 * dispatch [RecentsAction.Refresh], emit on [refreshSignal], and the
 * screen's `LaunchedEffect` calls `items.refresh()` on receipt. This
 * mirrors the `FileBrowserViewModel` shape and keeps pull-to-refresh
 * testable from the VM-only test surface.
 *
 * Initial-error recovery (the "Retry" CTA on the full-screen error state)
 * intentionally bypasses this VM signal and calls
 * [androidx.paging.compose.LazyPagingItems.retry] directly from the
 * screen — matching the precedent set by `FileBrowserScreen.kt`. Paging 3
 * exposes `retry()` specifically for the error-recovery path; routing it
 * through the VM would (a) duplicate state that Paging already owns,
 * (b) require the VM to subscribe to LoadState to know when to fire, and
 * (c) drift from the existing browser convention. The cost of this split
 * is a small inconsistency between "user pulled to refresh" (VM-routed)
 * and "user tapped Retry on the error screen" (direct); the benefit is
 * that each path uses the canonical Paging 3 API for its purpose.
 */
class RecentsViewModel(
    private val fileRepository: FileRepository,
    private val networkObserver: NetworkObserver,
) : ViewModel() {

    private val _state = MutableStateFlow(RecentsState())
    val state = _state.asStateFlow()

    private val eventChannel = Channel<RecentsEvent>()
    val events = eventChannel.receiveAsFlow()

    private val _refreshSignal = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val refreshSignal = _refreshSignal.asSharedFlow()

    /**
     * AC-W7-017a / AC-W7-017b: paged recents stream backed by
     * [FileRepository.pagedRecents]. `.cachedIn(viewModelScope)` keeps
     * Paging state across configuration changes (AND-002).
     */
    val pagedItems: Flow<PagingData<Item>> =
        fileRepository.pagedRecents().cachedIn(viewModelScope)

    private var started = false

    /**
     * AC-W7-002: invoked once per screen entry from a `LaunchedEffect(Unit)`
     * in the navigation graph. Idempotent — repeated calls are a no-op so
     * Paging is the single source of page-1 fetches. The first page fetch
     * fires automatically when the screen subscribes to [pagedItems] via
     * `collectAsLazyPagingItems()`; this guard exists to match the
     * existing screen contract.
     *
     * Owns connectivity-observer subscription (AC-W7-024 / AC-W7-027) so
     * the offline `inline-card` banner above the section headers reflects
     * live network state. Matches the SearchViewModel pattern from W6 fix-
     * loop `26c71ef`: state observation is lazy on screen-start, not eager
     * on VM construction, so a VM created but never observed never starts
     * background work.
     */
    fun onStart() {
        if (started) return
        started = true
        networkObserver.isConnected
            .onEach { connected ->
                _state.update { it.copy(isOffline = !connected) }
            }
            .launchIn(viewModelScope)
    }

    fun onAction(action: RecentsAction) {
        when (action) {
            is RecentsAction.OnItemClick -> {
                viewModelScope.launch {
                    eventChannel.send(
                        RecentsEvent.NavigateToItem(
                            itemId = action.item.id,
                            parentId = action.item.parentId,
                        )
                    )
                }
            }
            RecentsAction.Refresh -> {
                // Emit a refresh tick; the screen's LaunchedEffect calls
                // `items.refresh()` on receipt. Calling `items.refresh()`
                // anywhere else would double-fire the load.
                viewModelScope.launch { _refreshSignal.emit(Unit) }
            }
        }
    }
}
