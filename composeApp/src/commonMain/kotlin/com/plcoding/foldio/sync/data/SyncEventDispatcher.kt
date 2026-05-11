package com.plcoding.foldio.sync.data

import com.plcoding.foldio.auth.domain.SessionManager
import com.plcoding.foldio.core.domain.coroutines.DispatcherProvider
import com.plcoding.foldio.core.domain.util.onFailure
import com.plcoding.foldio.core.domain.util.onSuccess
import com.plcoding.foldio.core.logging.FoldioLogger
import com.plcoding.foldio.filemanagement.domain.FileRepository
import com.plcoding.foldio.sync.domain.SyncDispatcher
import com.plcoding.foldio.sync.domain.SyncDispatcherEvent
import com.plcoding.foldio.sync.domain.SyncEvent
import com.plcoding.foldio.sync.domain.SyncPreferences
import com.plcoding.foldio.sync.domain.SyncRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Long-lived consumer of [SyncRepository.events]. Translates SSE events into local
 * cache invalidations and auth teardowns, and surfaces one-shot UI signals via
 * [dispatcherEvents] for presentation-layer consumption.
 *
 * Implements [SyncDispatcher] (domain interface) so the presentation layer never
 * imports this data-layer class directly (ARCH-002).
 *
 * **Lifetime:** the collector launches in [init] on the shared
 * `ApplicationScopeQualifier` scope so it outlives every ViewModel and only stops
 * when the app process dies. The Koin binding is `createdAtStart = true` so the
 * dispatcher is constructed (and the collector starts) before any UI appears —
 * preserving the previous "explicit start() from initKoin" behavior without an
 * imperative call.
 *
 * Because the dispatcher is the only always-on subscriber to
 * [SyncRepository.events], its subscription is also what keeps the SSE socket
 * open via the repository's `WhileSubscribed` policy.
 *
 * **Wave 3 scope:**
 * - `ItemCreated` / `ItemUpdated` / `ItemDeleted` → `fileRepository.invalidateItem(id)`.
 * - `FullSyncRequired` → `invalidateAll()` then `GET /sync/status`; emits [SyncDispatcherEvent.FullSync].
 * - `SessionRevoked` → clear auth + emit [SyncDispatcherEvent.SessionRevoked]. The
 *   SSE connection is torn down by the repository itself when this event arrives
 *   (the repository sets its internal `sessionRevoked` flag, which flips the
 *   gate combine and cancels the socket).
 * - Upload/Operation events → log only (Wave 4 consumers).
 * - `Unknown` → log only (ERR-001).
 */
internal class SyncEventDispatcher(
    private val syncRepository: SyncRepository,
    private val syncApiService: SyncApiService,
    private val syncPreferences: SyncPreferences,
    private val fileRepository: FileRepository,
    private val sessionManager: SessionManager,
    private val applicationScope: CoroutineScope,
    private val dispatchers: DispatcherProvider,
    private val logger: FoldioLogger,
) : SyncDispatcher {

    /**
     * One-shot UI signals. `DROP_OLDEST` because both event types are idempotent if
     * replayed, and conflation keeps a slow consumer from blocking collection.
     */
    private val _dispatcherEvents = Channel<SyncDispatcherEvent>(
        capacity = Channel.BUFFERED,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    override val dispatcherEvents: Flow<SyncDispatcherEvent> = _dispatcherEvents.receiveAsFlow()

    init {
        applicationScope.launch {
            syncRepository.events.collect { event ->
                try {
                    handle(event)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // One bad event must not kill the whole dispatcher — log and continue.
                    logger.debug(TAG, "Dispatcher handler failed for ${event::class.simpleName}", e)
                }
            }
        }
    }

    private suspend fun handle(event: SyncEvent) {
        when (event) {
            is SyncEvent.ItemCreated -> invalidate(event.itemId)
            is SyncEvent.ItemUpdated -> invalidate(event.itemId)
            is SyncEvent.ItemDeleted -> invalidate(event.itemId)

            is SyncEvent.FullSyncRequired -> handleFullSync()

            is SyncEvent.SessionRevoked -> handleSessionRevoked()

            is SyncEvent.UploadProgress,
            is SyncEvent.OperationProgress,
            is SyncEvent.OperationCompleted,
            is SyncEvent.OperationFailed -> {
                // Wave 4 consumers — log only (AC-006-062, AC-006-073).
                logger.debug(TAG, "Deferred event ignored: ${event::class.simpleName}")
            }

            is SyncEvent.Unknown -> {
                // ERR-001: silently discard unknown event types.
                logger.debug(TAG, "Unknown SSE event type=${event.raw} id=${event.eventId}")
            }
        }
    }

    private suspend fun invalidate(itemId: String) {
        withContext(dispatchers.io) {
            fileRepository.invalidateItem(itemId)
        }
    }

    private suspend fun handleFullSync() {
        // AC-006-080..084: clear cache, fetch fresh cursor, then let the mediator
        // re-populate on next access. All DB + network on io per PERF-001.
        //
        // NOTE: if getStatus() fails, the file browser is temporarily empty until
        // the user pulls to refresh. This is intentional — we do NOT issue a plain
        // items fetch without an event-id anchor (approved decision: AC-006-ERR-006).
        withContext(dispatchers.io) {
            fileRepository.invalidateAll()

            syncApiService.getStatus()
                .onSuccess { status ->
                    // Anchor our resume cursor so the next reconnect skips pre-fullsync events.
                    syncPreferences.setLastEventId(status.latestEventId.toString())
                    _dispatcherEvents.trySend(SyncDispatcherEvent.FullSync(success = true))
                }
                .onFailure { error ->
                    logger.debug(TAG, "Full-sync status fetch failed: $error")
                    _dispatcherEvents.trySend(SyncDispatcherEvent.FullSync(success = false))
                }
        }
    }

    private suspend fun handleSessionRevoked() {
        // The SSE socket is torn down by the repository when this event arrives —
        // it sets its internal `sessionRevoked` flag inside the SSE consumer, which
        // flips the upstream gate and cancels the callbackFlow. Here we just clean
        // up local session state and surface the UI signal.
        withContext(dispatchers.io) {
            sessionManager.clearSession()
            // Drop the resume cursor so a future login starts fresh.
            syncPreferences.clearLastEventId()
        }
        _dispatcherEvents.trySend(SyncDispatcherEvent.SessionRevoked)
    }

    private companion object {
        const val TAG = "SyncDispatcher"
    }
}
