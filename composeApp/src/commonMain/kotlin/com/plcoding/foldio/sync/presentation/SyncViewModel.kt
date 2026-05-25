package com.plcoding.foldio.sync.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.plcoding.foldio.sync.domain.SyncPreferences
import com.plcoding.foldio.sync.domain.SyncRepository
import com.plcoding.foldio.sync.domain.SyncStatus
import kotlinx.coroutines.Job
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

/**
 * ViewModel for the Sync tab shell (W5a-1).
 *
 * Scope contract (AC-W5a-1-003): this VM does NOT own the SSE lifecycle. The
 * connection is opened by the long-lived `SyncEventDispatcher` (a Koin
 * `single` started at app launch), so subscribing to [SyncRepository.status]
 * here is a pure read — it never opens or closes the socket. The VM only:
 *  - mirrors `status` + `syncWifiOnly` into [SyncState] for the header/banners,
 *  - tracks whether at least one [SyncStatus.SYNCED] has been seen (to pick
 *    the empty-state copy — AC-W5a-1-011/012),
 *  - owns the selected scope chip (AC-W5a-1-009),
 *  - forwards the Retry action to [SyncRepository.retry] (AC-006-105).
 *
 * Observation bootstraps on the FIRST collection of [state] via the `.onStart{}`
 * operator (AC-W5a-1-004), guarded by [hasLoadedInitialData]. The
 * `SharingStarted.WhileSubscribed(SUBSCRIPTION_TIMEOUT_MS)` grace window keeps
 * the single collector pair alive across short configuration changes; the flag
 * prevents a SECOND pair from being launched on >5s re-entry (the collectors
 * are rooted in `viewModelScope`, not in the `stateIn` upstream, so they
 * outlive the upstream's cancellation — re-running `.onStart{}` unguarded would
 * accumulate duplicate collectors per re-entry, ERR-W5a-002). The `initialValue`
 * is seeded from the hot status StateFlow's current value so the header is
 * correct on the very first frame, even before the collectors emit (ERR-W5a-004).
 *
 * SEC-W5a-001: the VM reads only the [SyncStatus] enum and the Wi-Fi-only
 * boolean — never event payloads, file names, or auth tokens.
 */
class SyncViewModel(
    private val syncRepository: SyncRepository,
    private val syncPreferences: SyncPreferences,
) : ViewModel() {

    private val _state = MutableStateFlow(
        SyncState(status = syncRepository.status.value),
    )

    /**
     * Guards against launching a SECOND pair of collectors on screen re-entry.
     * The `observeStatus()`/`observeWifiOnly()` collectors are rooted in
     * `viewModelScope` (via `.launchIn`), NOT in the `stateIn` upstream — so
     * when `WhileSubscribed(5s)` cancels the upstream after the screen leaves
     * for >5s, the collectors survive. Without this flag the next subscription
     * would run `.onStart {}` again and launch a duplicate pair, accumulating
     * one extra pair per re-entry. The flag makes the bootstrap one-shot for
     * the VM's lifetime (a single collector pair, kept alive by viewModelScope).
     */
    private var hasLoadedInitialData = false

    val state: StateFlow<SyncState> = _state
        .onStart {
            if (!hasLoadedInitialData) {
                observeStatus()
                observeWifiOnly()
                hasLoadedInitialData = true
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(SUBSCRIPTION_TIMEOUT_MS),
            initialValue = _state.value,
        )

    private val eventChannel = Channel<SyncEvent>()
    val events = eventChannel.receiveAsFlow()

    fun onAction(action: SyncAction) {
        when (action) {
            SyncAction.OnRetryClick -> syncRepository.retry()
            is SyncAction.OnChipSelected -> {
                _state.update { it.copy(selectedChip = action.chip) }
            }
        }
    }

    /**
     * Mirrors `SyncRepository.status` into [SyncState] and latches
     * [SyncState.hasSyncedAtLeastOnce] on the first [SyncStatus.SYNCED] (so the
     * empty body switches from "No syncs yet" to "Everything is up to date").
     */
    private fun observeStatus(): Job =
        syncRepository.status
            .onEach { status ->
                _state.update {
                    it.copy(
                        status = status,
                        hasSyncedAtLeastOnce =
                            it.hasSyncedAtLeastOnce || status == SyncStatus.SYNCED,
                    )
                }
            }
            .launchIn(viewModelScope)

    /** Mirrors the Wi-Fi-only preference into [SyncState] (AC-006-103). */
    private fun observeWifiOnly(): Job =
        syncPreferences.syncWifiOnly
            .onEach { wifiOnly ->
                _state.update { it.copy(wifiOnly = wifiOnly) }
            }
            .launchIn(viewModelScope)

    companion object {
        const val SUBSCRIPTION_TIMEOUT_MS = 5_000L
    }
}
