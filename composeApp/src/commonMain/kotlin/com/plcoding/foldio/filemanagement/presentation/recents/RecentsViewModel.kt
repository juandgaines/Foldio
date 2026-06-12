package com.plcoding.foldio.filemanagement.presentation.recents

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.PagingData
import androidx.paging.cachedIn
import com.plcoding.foldio.core.data.network.NetworkObserver
import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.Result
import com.plcoding.foldio.core.domain.util.onFailure
import com.plcoding.foldio.core.domain.util.onSuccess
import com.plcoding.foldio.core.presentation.util.buildItemSyncStatusMap
import com.plcoding.foldio.core.presentation.util.toDownloadFacet
import com.plcoding.foldio.downloads.domain.DownloadRepository
import com.plcoding.foldio.filemanagement.domain.FileRepository
import com.plcoding.foldio.filemanagement.domain.FileType
import com.plcoding.foldio.filemanagement.domain.Item
import com.plcoding.foldio.filemanagement.domain.clipboard.CopyClipboard
import com.plcoding.foldio.filemanagement.presentation.browser.ClipboardItem
import com.plcoding.foldio.filemanagement.presentation.util.toDispatchedUiText
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import foldio.composeapp.generated.resources.Res
import foldio.composeapp.generated.resources.external_view_failed
import foldio.composeapp.generated.resources.external_view_no_app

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
    // Issue #182 — per-row context-menu actions dispatched from
    // FoldioItemActionsSheet. Mirrors HomeViewModel: Copy + Delete go via
    // FileRepository; Download via DownloadRepository (Sync feed handles
    // progress + failures per ADR-018, so a queue failure is best-effort
    // and does NOT raise a snackbar here).
    private val downloadRepository: DownloadRepository,
    /**
     * Issue #194 (scope correction) — Copy on the Recents action-sheet stages
     * the item into the app-global clipboard. Like Home, Recents does NOT
     * render a Paste here button (no `currentFolder` context for the
     * destination); the user navigates to Files to consume the clipboard.
     */
    private val copyClipboard: CopyClipboard,
    /**
     * W5' preview pivot (#179) — single-tap on a Recents row launches the
     * platform handler via [com.plcoding.foldio.externaledit.domain.ExternalEditor.view].
     * Folders are not surfaced in Recents in practice; if encountered the
     * tap falls through to the legacy `NavigateToItem` event.
     */
    private val externalEditor: com.plcoding.foldio.externaledit.domain.ExternalEditor,
    /**
 * #277-B item 4: live conflict feed. Mapped to [ItemSyncFacet.CONFLICT] for
     * the affected fileId so the recents row surfaces the amber conflict badge.
     */
    private val conflictRepository: com.plcoding.foldio.conflicts.domain.ConflictRepository,
    /**
     * Issue #275 — external View (single-tap open) and SAF Download both hand
     * off to another app / the SAF picker, backgrounding Foldio. Raising
     * [com.plcoding.foldio.auth.domain.ChooserActivityCoordinator] before the
     * launch makes [com.plcoding.foldio.auth.data.AutoLockController] suppress
     * the auto-lock re-lock for that round-trip (one-shot clear on return).
     */
    private val chooserActivityCoordinator: com.plcoding.foldio.auth.domain.ChooserActivityCoordinator,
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
        observeItemSyncStatuses()
    }

    /**
     * #197 — keeps [RecentsState.syncStatusByItemId] fresh from the download
     * lifecycle so each recents row renders its per-item badge. Combines the
     * pinned/COMPLETED items ([FileRepository.observeOfflineAvailableItems]) with
     * the in-flight/queued/failed downloads ([DownloadRepository.observeDownloads])
     * and resolves one [com.plcoding.foldio.core.designsystem.components.ItemSyncStatus]
     * per item via `resolveItemSyncStatus` (Activity → Freshness → Offline
     * readiness). Freshness (STALE) is forward-compat — no cloud-version-newer
     * signal exists yet (TODO(#197)).
     */
    private fun observeItemSyncStatuses() {
        combine(
            fileRepository.observeOfflineAvailableItems(),
            downloadRepository.observeDownloads(),
            conflictRepository.observeConflicts(),
            // #281: pinned files refreshing to a new version — their `downloads`
            // row stays COMPLETED, so this is the only source that sees the refresh.
            downloadRepository.observeRefreshingFileIds(),
        ) { offlineItems, downloads, conflicts, refreshingIds ->
            // #274 review — the badge-priority projection lives in ONE place
            // ([buildItemSyncStatusMap]); this VM keeps only the thin repo wiring.
            buildItemSyncStatusMap(
                offlineAvailableIds = offlineItems.map { it.id }.toSet(),
                downloadFacetById = downloads.associate { it.fileId to it.state.toDownloadFacet() },
                conflictFileIds = conflicts.map { it.fileId }.toSet(),
                refreshingFileIds = refreshingIds,
            )
        }
            .onEach { map -> _state.update { it.copy(syncStatusByItemId = map) } }
            .launchIn(viewModelScope)
    }

    fun onAction(action: RecentsAction) {
        when (action) {
            is RecentsAction.OnItemClick -> launchExternalView(action.item)
            RecentsAction.Refresh -> {
                // Emit a refresh tick; the screen's LaunchedEffect calls
                // `items.refresh()` on receipt. Calling `items.refresh()`
                // anywhere else would double-fire the load.
                viewModelScope.launch { _refreshSignal.emit(Unit) }
            }
            // Issue #182 — per-row action-sheet wiring.
            is RecentsAction.OnItemLongPress ->
                _state.update { it.copy(selectedItemForActions = action.item) }
            is RecentsAction.OnItemOverflowClick ->
                _state.update { it.copy(selectedItemForActions = action.item) }
            RecentsAction.DismissItemActionsSheet ->
                _state.update { it.copy(selectedItemForActions = null) }
            is RecentsAction.OnItemCopyClick -> onItemCopyClick(action.item)
            is RecentsAction.OnItemDownloadClick -> onItemDownloadClick(action.item)
            is RecentsAction.OnItemAvailableOfflineClick -> onItemAvailableOfflineClick(action.item)
            is RecentsAction.OnItemRemoveOfflineClick -> onItemRemoveOfflineClick(action.item)
            is RecentsAction.OnItemDeleteClick -> onItemDeleteClick(action.item)
            is RecentsAction.OnItemShowVersionsClick -> onItemShowVersionsClick(action.item)
            is RecentsAction.OnItemRenameClick -> openInFilesFor(
                action.item,
                RecentsEvent::OpenInFilesForRename,
            )
            is RecentsAction.OnItemMoveClick -> openInFilesFor(
                action.item,
                RecentsEvent::OpenInFilesForMove,
            )
            is RecentsAction.OnItemEditClick -> openInFilesFor(
                action.item,
                RecentsEvent::OpenInFilesForEdit,
            )
        }
    }

    // ---- Issue #182 — per-row action handlers -----------------------------

    /**
     * Issue #194 (scope correction) — Copy on Recents stages the item into
     * the app-global [CopyClipboard]; no API call. The user navigates to
     * Files and taps **Paste here** (Files-only, owns the destination
     * folder). Pre-#194 this immediately fired `fileRepository.copyFile` with
     * `parentId = null` (same-folder server-default), which surfaced the
     * broken backend copy on Recents where the user couldn't choose a
     * destination.
     *
     * Issue #194 polish-1: also emits a stage-time Info snackbar so the user
     * gets immediate confirmation that the clipboard armed — same event
     * across Files / Home / Recents.
     */
    /**
     * W5' single-tap pivot (#179) — tapping a Recents row routes a FILE to the
     * platform handler via [com.plcoding.foldio.externaledit.domain.ExternalEditor.view].
     * A FOLDER (rare in Recents) falls through to the legacy
     * [RecentsEvent.NavigateToItem] event so the user still has a path forward.
     *
     * Per AC-W5p-A-008: `LAUNCHED` shows no UI; `NO_APP` / `FAILED` surface
     * snackbar messages via [RecentsEvent.ShowError].
     */
    private fun launchExternalView(item: Item) {
        if (item.type == FileType.FOLDER) {
            viewModelScope.launch {
                eventChannel.send(
                    RecentsEvent.NavigateToItem(itemId = item.id, parentId = item.parentId),
                )
            }
            return
        }
        // EXT-002: a file with no `currentVersionId` has nothing viewable —
        // there is no version on disk OR on the server to open. Previously the
        // call site coerced this to `""` and dispatched anyway; the SAF docId
        // then carried an empty version suffix that misrouted as a past-version
        // open and 404'd silently. Surface the same FAILED snackbar the editor
        // would have raised, without ever entering the launch path.
        val currentVersionId = item.currentVersionId
        if (currentVersionId == null) {
            viewModelScope.launch {
                eventChannel.send(
                    RecentsEvent.ShowError(
                        com.plcoding.foldio.core.presentation.util.UiText.Resource(
                            Res.string.external_view_failed,
                            arrayOf(item.name),
                        ),
                    ),
                )
            }
            return
        }
        viewModelScope.launch {
            try {
                // Issue #275: external View hands off to another app and
                // backgrounds Foldio. Suppress the auto-lock re-lock for this
                // app-initiated round-trip (one-shot clear on return).
                chooserActivityCoordinator.onChooserLaunched()
                val result = externalEditor.view(
                    fileId = item.id,
                    versionId = currentVersionId,
                    displayName = item.name,
                    mimeType = item.mimeType ?: RECENTS_DEFAULT_VIEW_MIME_TYPE,
                    plaintextSize = item.sizeBytes ?: 0L,
                )
                if (result != com.plcoding.foldio.externaledit.domain.ViewLaunchResult.LAUNCHED) {
                    // No hand-off happened (NO_APP/FAILED) — the app never
                    // backgrounded, so the one-shot onForeground clear will never
                    // fire. Lower the flag now so a later real background still
                    // re-locks the vault (#279 review).
                    chooserActivityCoordinator.onChooserResultConsumed()
                }
                when (result) {
                    com.plcoding.foldio.externaledit.domain.ViewLaunchResult.LAUNCHED -> Unit
                    com.plcoding.foldio.externaledit.domain.ViewLaunchResult.NO_APP ->
                        eventChannel.send(
                            RecentsEvent.ShowError(
                                com.plcoding.foldio.core.presentation.util.UiText.Resource(
                                    Res.string.external_view_no_app,
                                ),
                            ),
                        )
                    com.plcoding.foldio.externaledit.domain.ViewLaunchResult.FAILED ->
                        eventChannel.send(
                            RecentsEvent.ShowError(
                                com.plcoding.foldio.core.presentation.util.UiText.Resource(
                                    Res.string.external_view_failed,
                                    arrayOf(item.name),
                                ),
                            ),
                        )
                }
            } catch (e: Throwable) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                eventChannel.send(
                    RecentsEvent.ShowError(
                        com.plcoding.foldio.core.presentation.util.UiText.Resource(
                            Res.string.external_view_failed,
                            arrayOf(item.name),
                        ),
                    ),
                )
            }
        }
    }

    private fun onItemCopyClick(item: Item) {
        _state.update { it.copy(selectedItemForActions = null) }
        copyClipboard.stage(
            ClipboardItem(
                fileId = item.id,
                displayName = item.name,
                kind = item.type,
            ),
        )
        viewModelScope.launch {
            eventChannel.send(
                RecentsEvent.ShowClipboardStagedSnackbar(displayName = item.name),
            )
        }
    }

    /**
     * W5' preview pivot — kebab Download is now an SAF export via
     * [com.plcoding.foldio.externaledit.domain.ExternalEditor.download], NOT a
     * pin to the internal cache. Mirrors `launchExternalDownload` in
     * `FileVersionsViewModel:359` — LAUNCHED / CANCELLED silent, FAILED
     * surfaces the `external_download_failed` snackbar. The internal-cache pin
     * is now [onItemAvailableOfflineClick].
     */
    private fun onItemDownloadClick(item: Item) {
        _state.update { it.copy(selectedItemForActions = null) }
        if (item.type == FileType.FOLDER) return
        val versionId = item.currentVersionId ?: return
        val mimeType = item.mimeType ?: RECENTS_DEFAULT_VIEW_MIME_TYPE
        val plaintextSize = item.sizeBytes ?: 0L
        viewModelScope.launch {
            try {
                // Issue #275: SAF save-as export backgrounds the app. Suppress
                // the auto-lock re-lock for this app-initiated round-trip.
                chooserActivityCoordinator.onChooserLaunched()
                val result = externalEditor.download(
                    fileId = item.id,
                    versionId = versionId,
                    displayName = item.name,
                    mimeType = mimeType,
                    plaintextSize = plaintextSize,
                )
                if (result != com.plcoding.foldio.externaledit.domain.DownloadLaunchResult.LAUNCHED) {
                    // No hand-off happened (CANCELLED/FAILED) — the app never
                    // backgrounded, so the one-shot onForeground clear will never
                    // fire. Lower the flag now so a later real background still
                    // re-locks the vault (#279 review).
                    chooserActivityCoordinator.onChooserResultConsumed()
                }
                when (result) {
                    com.plcoding.foldio.externaledit.domain.DownloadLaunchResult.LAUNCHED -> Unit
                    com.plcoding.foldio.externaledit.domain.DownloadLaunchResult.CANCELLED -> Unit
                    com.plcoding.foldio.externaledit.domain.DownloadLaunchResult.FAILED ->
                        eventChannel.send(RecentsEvent.ShowDownloadFailedSnackbar(item.name))
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Throwable) {
                eventChannel.send(RecentsEvent.ShowDownloadFailedSnackbar(item.name))
            }
        }
    }

    /**
     * W5' preview pivot — "Available offline" pins the file to
     * `files/download_cipher_cache/` via [DownloadRepository.queueDownload].
     * The Sync feed (ADR-018) is the progress + failure surface; only the
     * up-front "Downloading for offline access" snackbar fires here.
     */
    private fun onItemAvailableOfflineClick(item: Item) {
        _state.update { it.copy(selectedItemForActions = null) }
        if (item.type == FileType.FOLDER) return
        val versionId = item.currentVersionId ?: return
        viewModelScope.launch {
            try {
                downloadRepository.queueDownload(item.id, versionId, item.name)
                eventChannel.send(RecentsEvent.ShowAvailableOfflineStartedSnackbar(item.name))
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Throwable) {
                // Best-effort — the Sync feed surfaces a failed download row.
            }
        }
    }

    /**
     * #288 — "Remove from offline": evict the cached ciphertext. Best-effort +
     * idempotent; the offline badge drops on the next download-feed emission,
     * flipping the kebab row back to "Available offline".
     */
    private fun onItemRemoveOfflineClick(item: Item) {
        _state.update { it.copy(selectedItemForActions = null) }
        viewModelScope.launch {
            try {
                downloadRepository.evictDownload(item.id)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Throwable) {
                // Best-effort — the feed reconciles on the next emission.
            }
        }
    }

    private fun onItemDeleteClick(item: Item) {
        _state.update { it.copy(selectedItemForActions = null) }
        viewModelScope.launch {
            fileRepository.deleteItem(item.id)
                .onSuccess {
                    eventChannel.send(RecentsEvent.ShowDeleteSuccessSnackbar)
                    _refreshSignal.emit(Unit)
                }
                .onFailure { error ->
                    if (error == DataError.Remote.NOT_FOUND) {
                        eventChannel.send(RecentsEvent.ShowDeleteSuccessSnackbar)
                        _refreshSignal.emit(Unit)
                    } else {
                        eventChannel.send(RecentsEvent.ShowError(error.toDispatchedUiText()))
                    }
                }
        }
    }

    private fun onItemShowVersionsClick(item: Item) {
        if (item.type == FileType.FOLDER) {
            _state.update { it.copy(selectedItemForActions = null) }
            return
        }
        _state.update { it.copy(selectedItemForActions = null) }
        viewModelScope.launch {
            eventChannel.send(
                RecentsEvent.NavigateToVersions(itemId = item.id, itemName = item.name),
            )
        }
    }

    private fun openInFilesFor(
        item: Item,
        eventFactory: (String, String?) -> RecentsEvent,
    ) {
        _state.update { it.copy(selectedItemForActions = null) }
        viewModelScope.launch { eventChannel.send(eventFactory(item.id, item.parentId)) }
    }

    private companion object {
        /**
         * Fallback MIME type when an [Item.mimeType] is null — mirrors the
         * FileBrowser external-edit fallback. `application/octet-stream` lets
         * the Android picker fall back to a chooser of any installed app
         * rather than NO_APP-ing immediately.
         */
        const val RECENTS_DEFAULT_VIEW_MIME_TYPE = "application/octet-stream"
    }
}
