package com.plcoding.foldio.filemanagement.presentation.browser

import com.plcoding.foldio.core.logging.FoldioLogger
import com.plcoding.foldio.core.logging.NoOpFoldioLogger

import com.plcoding.foldio.upload.domain.UploadProgressSource

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.PagingData
import androidx.paging.cachedIn
import com.plcoding.foldio.core.data.network.NetworkObserver
import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.Result
import com.plcoding.foldio.core.domain.util.onFailure
import com.plcoding.foldio.core.domain.util.onSuccess
import com.plcoding.foldio.core.presentation.filepicker.PickResult
import com.plcoding.foldio.core.presentation.filepicker.PickedFile
import com.plcoding.foldio.core.presentation.util.formatFileSize
import com.plcoding.foldio.conflicts.domain.ConflictRepository
import com.plcoding.foldio.downloads.domain.DownloadRepository
import com.plcoding.foldio.filemanagement.domain.EditPolicy
import com.plcoding.foldio.versioning.domain.VersionRepository
import com.plcoding.foldio.auth.domain.ChooserActivityCoordinator
import com.plcoding.foldio.downloads.domain.DownloadState
import com.plcoding.foldio.externaledit.domain.EditLaunchResult
import com.plcoding.foldio.externaledit.domain.ViewLaunchResult
import com.plcoding.foldio.externaledit.domain.ExternalEditor
import com.plcoding.foldio.filemanagement.domain.CopyOutcome
import com.plcoding.foldio.filemanagement.domain.FileKind
import com.plcoding.foldio.conflicts.data.ByteArraySourceFile
import com.plcoding.foldio.core.domain.crypto.MasterKeyVault
import com.plcoding.foldio.downloads.domain.FileContentResolver
import com.plcoding.foldio.filemanagement.domain.FileManagementError
import com.plcoding.foldio.filemanagement.domain.FileRepository
import com.plcoding.foldio.filemanagement.domain.clipboard.CopyClipboard
import com.plcoding.foldio.filemanagement.domain.Item
import com.plcoding.foldio.filemanagement.domain.FileType
import com.plcoding.foldio.filemanagement.domain.FolderCrumb
import com.plcoding.foldio.filemanagement.domain.SortBy
import com.plcoding.foldio.filemanagement.domain.SortOrder
import com.plcoding.foldio.core.presentation.util.UiText
import com.plcoding.foldio.core.presentation.util.buildItemSyncStatusMap
import com.plcoding.foldio.core.presentation.util.toDownloadFacet
import com.plcoding.foldio.filemanagement.presentation.util.toDispatchedUiText
import com.plcoding.foldio.quotarecovery.presentation.QuotaRecoverySignal
import com.plcoding.foldio.upload.domain.UploadActivityStatus
import com.plcoding.foldio.settings.domain.SettingsPreferences
import com.plcoding.foldio.sync.domain.SyncEvent
import com.plcoding.foldio.sync.domain.SyncRepository
import com.plcoding.foldio.sync.domain.SyncStatus
import com.plcoding.foldio.upload.domain.UploadProgressObserver
import com.plcoding.foldio.upload.domain.UploadTerminalEvent
import com.plcoding.foldio.upload.domain.SourceFile
import com.plcoding.foldio.upload.domain.SourceFileFactory
import com.plcoding.foldio.upload.domain.RenamedSourceFile
import com.plcoding.foldio.upload.domain.UploadError
import com.plcoding.foldio.upload.domain.UploadProgress
import com.plcoding.foldio.upload.domain.UploadRepository
import com.plcoding.foldio.upload.presentation.toUploadUiText
import foldio.composeapp.generated.resources.Res
import foldio.composeapp.generated.resources.batch_upload_too_large_template
import foldio.composeapp.generated.resources.external_download_failed
import foldio.composeapp.generated.resources.external_edit_failed
import foldio.composeapp.generated.resources.external_edit_no_app
import foldio.composeapp.generated.resources.external_view_failed
import foldio.composeapp.generated.resources.external_view_no_app
import foldio.composeapp.generated.resources.external_view_offline_unavailable
import foldio.composeapp.generated.resources.external_edit_offline_unavailable
import foldio.composeapp.generated.resources.files_batch_failed
import foldio.composeapp.generated.resources.files_batch_move_target_fallback
import foldio.composeapp.generated.resources.files_batch_move_target_root
import foldio.composeapp.generated.resources.snackbar_upload_failed_unknown
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class FileBrowserViewModel(
    private val fileRepository: FileRepository,
    private val networkObserver: NetworkObserver,
    private val syncRepository: SyncRepository,
    private val uploadRepository: UploadRepository,
    private val sourceFileFactory: SourceFileFactory,
    private val uploadProgressObserver: UploadProgressObserver,
    /**
     * R5.2d: aggregates per-Worker terminal events into a single
     * [BatchUploadState] for `BatchUploadProgressSheet`. Constructor-
     * injectable so commonTest can construct one directly without going
     * through Koin; production DI binds a singleton per VM via Koin's
     * default factory resolution.
     */
    private val batchUploadAggregator: BatchUploadAggregator,
    /**
     * W5b / ADR-018/019: queues a file for offline download from the file-actions
     * sheet. Progress then surfaces in the unified Sync feed (this VM does not
     * track download progress itself). Domain interface only — the impl + its
     * Koin binding belong to the Downloads feature.
     */
    private val downloadRepository: DownloadRepository,
    /**
     * Unit 4 — the VM coordinates the version-number lookup so the downloads
     * data layer stays decoupled from the versioning feature. Resolves the
     * pinned version's display number (`v{N}`) to pass into `queueDownload`.
     */
    private val versionRepository: VersionRepository,
    /**
     * Track D / ADR-020: hands a vault file to an external Android editor; the
     * edited result returns as a new encrypted version on CLOSE. The VM only
     * download-gates (ensure the ciphertext is cached, then call [edit]) — the
     * SAF round-trip + version capture live in the editor's Android impl.
     * Domain interface only; the impl + its Koin binding belong to the
     * External-Edit feature (androidMain real impl / iosMain no-op).
     */
    private val externalEditor: ExternalEditor,
    /**
     * Issue #194 (scope correction) — app-global Copy clipboard. Mirrored into
     * [FileBrowserState.clipboardItem] by [observeClipboard] so the existing
     * screen wire-up doesn't need to know whether the clipboard is local or
     * shared. The Paste here action reads `copyClipboard.clipboard.value`
     * directly; on success it calls [CopyClipboard.clear] which drains the
     * mirror back to null.
     */
    private val copyClipboard: CopyClipboard,
    /**
     * Issue #260: when the user opens the OS file picker for an upload the app
     * backgrounds while the system chooser is shown. This flag tells
     * [com.plcoding.foldio.auth.data.AutoLockController] to skip the re-lock for
     * that app-initiated round-trip so the pick result / upload isn't dropped on
     * return. Raised on [FileBrowserAction.OnFabClick] (before the picker opens)
     * and lowered in [onPickerResult] once the result is consumed.
     */
    private val chooserActivityCoordinator: ChooserActivityCoordinator,
    /**
     * #277-B item 4: the durable conflict store (ADR-025). Its
     * [ConflictRepository.observeConflicts] feed lists every `fileId` currently
     * in conflict; the badge resolver maps those to [ItemSyncFacet.CONFLICT] so
     * the affected row surfaces the amber conflict badge. Domain interface only.
     */
    private val conflictRepository: ConflictRepository,
    /**
     * #289: durable Files layout preference (grid vs list). Observed on screen
     * entry so a returning user sees their last choice; the view-mode toggle
     * persists through it. Domain interface only (DataStore impl in Settings).
     */
    private val settingsPreferences: SettingsPreferences,
    /**
     * #299: process-wide signal that raises the quota-recovery overlay when a
     * foreground upload hits `409 STORAGE_QUOTA_EXCEEDED`. Global (Koin single)
     * so the overlay shows app-wide via `GlobalQuotaRecoveryHost`, not only
     * while the user is on the Files screen.
     */
    private val quotaRecoverySignal: QuotaRecoverySignal,
    /**
     * Rename-collision "Replace" migrates the renamed file's content as a NEW
     * VERSION of the colliding file (preserving its history) instead of deleting
     * it: [fileContentResolver] decrypts the renamed file's plaintext and
     * [masterKeyVault] supplies the key for the new-version upload
     * ([UploadRepository.uploadExternalEdit]).
     */
    private val fileContentResolver: FileContentResolver,
    // Bug C — tap-path visibility: log swallowed download-queue failures so a
    // stuck 'Available offline' pin is traceable. Defaults to no-op for tests;
    // production DI supplies the real logger (viewModelOf resolves the bound one).
    private val logger: FoldioLogger = NoOpFoldioLogger,
    private val masterKeyVault: MasterKeyVault,
) : ViewModel() {

    private val _state = MutableStateFlow(FileBrowserState())

    /**
     * State exposed to the screen. Observation work (network gate, sync status,
     * storage usage) is wired in `.onStart {}` so it kicks in the first time the
     * screen subscribes — and tears down when the last subscriber leaves the
     * configured grace window — instead of via an imperative `onStart()` call
     * from the route composable. Pattern per `kmp-screen` skill.
     */
    /**
     * Idempotency guard for the `onStart` block below. `onStart` fires every
     * time the StateFlow becomes subscribed (e.g. user navigates away from
     * Files and comes back), but the observers inside use
     * `.launchIn(viewModelScope)` which ties them to VM lifetime, NOT to
     * the StateFlow subscription. Without this guard, every re-subscription
     * stacks ANOTHER set of observers — after a few navigations there are
     * N collectors on `uploadProgressObserver.observe()` /
     * `syncRepository.events`, and every event triggers N snackbars + N
     * refresh signals (user-reported: "I still see the file uploaded
     * snackbar multiple times" / "infinite pagination" / "22 items …
     * accumulated").
     */
    private var observersStarted = false

    init {
        // Issue #194 (scope correction): start the clipboard mirror at VM
        // construction so `state.value.clipboardItem` reflects the singleton
        // even when no UI has subscribed yet. Other observers (network /
        // sync / etc.) are subscription-gated via .onStart{} above — they
        // only matter while the screen is rendered.
        observeClipboard()
    }

    val state: StateFlow<FileBrowserState> = _state
        .onStart {
            if (observersStarted) return@onStart
            observersStarted = true
            observeNetworkStatus()
            observeSyncStatus()
            observeBatchSyncEvents()
            loadStorageUsage()
            // UPG-011 (rail/content same-source): the rail's folder list is
            // a reactive collection of Room's FOLDER children keyed on the
            // same parentIdFlow that drives content paging. Both views
            // update at the same Room-tick. The flow is auto-cancelled by
            // `flatMapLatest` when parentIdFlow changes (no need to
            // explicitly clear stale entries). Network freshness is
            // delegated to the content pane's paging RemoteMediator — the
            // rail is a Room observer, not a network client.
            observeRailFolders()
            // R5.2c — terminal-state observer for Worker-driven uploads.
            // The chunk PUT loop runs out-of-process; the VM's `startUpload`
            // returns the moment the Worker is enqueued. This observer
            // surfaces the matching terminal snackbars (UploadCompleted /
            // UploadFailed) once the Worker finishes — AC-R5-2c-037.
            observeUploadTerminalEvents()
            // R5.2d fix-loop — ITEM_CREATED SSE → list refresh. The Worker
            // terminal event already triggers a refresh, but a Worker that
            // SUCCEEDED while the app was killed gets suppressed by the
            // first-emission-flush, so the user wouldn't see the just-
            // uploaded file. ITEM_CREATED is the authoritative server-side
            // signal that doesn't depend on Worker liveness.
            observeItemCreatedSyncEvents()
            // #289: restore the persisted grid/list layout on screen entry so
            // it survives app return. The toggle writes through DataStore; this
            // collector reflects the stored value back into state.
            observeViewModePreference()
            // #106: keep the authoritative server breadcrumb in sync with the
            // current folder so the trail is correct on any arrival path.
            observeBreadcrumb()
            // Issue #190 follow-up: track which files are downloaded so the
            // offline-Edit gate in FileContextMenu can let the user edit a
            // downloaded file while offline. Save-back goes through the
            // existing BackgroundUploadScheduler; the Worker retries on
            // network failure (WorkManager backoff / BGTask), so the upload
            // completes when the device returns online.
            observeDownloadedFiles()
            // Note: clipboard mirroring (observeClipboard) lives in init {}
            // rather than this .onStart{} block — the StateFlow upstream is
            // .stateIn(WhileSubscribed), so .onStart only fires while a
            // subscriber is attached. The Paste here button must light up
            // the moment the user navigates into Files after staging from
            // Home / Recents, even if they haven't yet rendered the screen.
            // Tying the mirror to VM lifetime makes that work.
            // Note: aggregator feed (onTerminal + onProgress) is owned by
            // GlobalBatchUploadSheetHost in App.kt — a VM-scoped feed would
            // die when the user navigates away from Files, leaving sheet
            // rows stuck mid-upload (user-reported device-test bug).
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(SUBSCRIPTION_TIMEOUT_MS),
            initialValue = FileBrowserState(),
        )

    private val eventChannel = Channel<FileBrowserEvent>()
    val events = eventChannel.receiveAsFlow()

    /**
     * R5.2a: upload-flow one-time events (open picker, upload started /
     * completed / failed). Kept in a separate channel from [events] so the
     * upload pipeline can emit a `UploadCompleted` while a CRUD `ShowError`
     * is still queued without one starving the other. Consumed in the
     * Screen via the canonical `ObserveAsEvents` pattern.
     */
    private val uploadEventChannel = Channel<FileBrowserUploadEvent>()
    val uploadEvents = uploadEventChannel.receiveAsFlow()

    /**
     * Held while the name-collision dialog is up: the picked source + the
     * server `409 FILE_DUPLICATE_NAME` payload needed to re-run the upload on
     * Replace / Keep both. VM-private (not UI state) because [PickedFile] is an
     * opaque platform handle, not display data. Cleared on every dialog exit.
     */
    private var pendingCollision: PendingCollision? = null

    /**
     * Held while the RENAME name-collision dialog is up: the item being renamed
     * + the desired name + the colliding item's id (for Replace). VM-private.
     */
    private var pendingRenameCollision: PendingRenameCollision? = null

    /**
     * uploadId → renamed-file id, for the rename "Replace" migrate flow: the
     * renamed file is deleted only once its content has landed as a new version
     * of the existing file (terminal Completed). Failed migrations leave it.
     */
    private val pendingMigrationDeletes = mutableMapOf<String, String>()

    private val parentIdFlow = MutableStateFlow<String?>(null)
    private val sortByFlow = MutableStateFlow(SortBy.NAME)
    private val sortOrderFlow = MutableStateFlow(SortOrder.ASC)
    private val kindFilterFlow = MutableStateFlow<FileKind?>(null)

    /**
     * UPG-016 Pattern A — set by the adaptive container via the
     * `OnTwoPaneChange` action whenever the window class changes
     * (rotation / multi-window split). When `true`, the content pane's
     * paged stream filters out folders so the rail (folders-only) and
     * the content pane (files-only) don't render the same entries twice.
     * Phone single-pane stays `false` so the mixed list with folders
     * pinned first is preserved.
     */
    private val _isTwoPane = MutableStateFlow(false)

    private val _refreshSignal = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val refreshSignal = _refreshSignal.asSharedFlow()

    /**
     * UPG-002-016: combine parent + sort + order + kind into a single
     * `PagedQuery` flow, then `flatMapLatest` so the Paging stream is rebuilt
     * (cursors reset, mediator re-fetched) whenever any of the four inputs
     * change. `distinctUntilChanged` avoids re-emitting on no-op state
     * updates from `_state.update {}` for unrelated fields.
     */
    val pagedItems: Flow<PagingData<Item>> = combine(
        parentIdFlow,
        sortByFlow,
        sortOrderFlow,
        kindFilterFlow,
        _isTwoPane,
    ) { parentId, sortBy, sortOrder, kindFilter, _ ->
        // #148: single-pane everywhere — folders are always shown in the mixed
        // list, never filtered out (the tablet folders-only content pane is gone).
        PagedQuery(parentId, sortBy, sortOrder, kindFilter, filesOnly = false)
    }
        .distinctUntilChanged()
        .flatMapLatest { query ->
            fileRepository.pagedItems(
                parentId = query.parentId,
                sortBy = query.sortBy,
                sortOrder = query.sortOrder,
                kindFilter = query.kindFilter,
                filesOnly = query.filesOnly,
            )
        }
        .cachedIn(viewModelScope)

    private data class PagedQuery(
        val parentId: String?,
        val sortBy: SortBy,
        val sortOrder: SortOrder,
        val kindFilter: FileKind?,
        // UPG-016 Pattern A — sourced from `_isTwoPane`. When `true`, the
        // content paging stream filters out folders so the tablet two-pane
        // rail + content don't duplicate the same entries.
        val filesOnly: Boolean,
    )

    /**
     * UPG-002-029: subscribe to SSE batch-operation events. Only emissions
     * matching [_state]'s active operationId are applied; everything else
     * is ignored so two batches (own + remote) can't trample each other.
     */
    private fun observeBatchSyncEvents() {
        // The BatchProgressCard UX is gone; we no longer mirror per-event
        // progress into state.activeBatchOperation. We still react to
        // OperationCompleted / OperationFailed to refresh the list and
        // surface errors — the optimistic snackbar fired on enqueue is
        // the only in-flight UI feedback today.
        syncRepository.events
            .onEach { event ->
                when (event) {
                    is SyncEvent.OperationCompleted -> {
                        _refreshSignal.emit(Unit)
                    }
                    is SyncEvent.OperationFailed -> {
                        eventChannel.send(
                            FileBrowserEvent.ShowError(
                                UiText.Resource(Res.string.files_batch_failed),
                            ),
                        )
                    }
                    else -> Unit
                }
            }
            .launchIn(viewModelScope)
    }

    private fun observeNetworkStatus() {
        networkObserver.isConnected
            .onEach { connected ->
                _state.update { it.copy(isOffline = !connected) }
            }
            .launchIn(viewModelScope)
    }

    /**
     * AC-006-100..107: mirror SyncRepository.status into state and run the
     * happy-path 3s SYNCED auto-hide. The `delay` lives here (not the DS
     * component) per `feedback_no_remember_in_ds_components` — the pill stays
     * a pure function of state.
     */
    private fun observeSyncStatus() {
        syncRepository.status
            .onEach { status ->
                _state.update { it.copy(syncStatus = status, showSyncPill = true) }
                if (status == SyncStatus.SYNCED) {
                    delay(SYNC_PILL_AUTO_HIDE_DELAY)
                    // Only hide if the state is still SYNCED — a transition
                    // out of SYNCED during the delay should keep the pill
                    // visible so the new state is announced.
                    _state.update { current ->
                        if (current.syncStatus == SyncStatus.SYNCED) {
                            current.copy(showSyncPill = false)
                        } else {
                            current
                        }
                    }
                }
            }
            .launchIn(viewModelScope)
    }

    fun onAction(action: FileBrowserAction) {
        when (action) {
            is FileBrowserAction.NavigateToFolder -> navigateToFolder(action.folder)
            is FileBrowserAction.OpenFolder -> openFolder(action.folderId)
            FileBrowserAction.NavigateUp -> navigateUp()
            FileBrowserAction.NavigateToRoot -> navigateToRoot()
            FileBrowserAction.ToggleViewMode -> toggleViewMode()
            FileBrowserAction.Refresh -> refresh()
            is FileBrowserAction.OnItemClick -> onItemClick(action.item)
            is FileBrowserAction.OnItemLongPress -> onItemLongPress(action.item)
            is FileBrowserAction.OnItemOverflowClick -> {
                // UPG-010 UX FIX: overflow tap opens the single-item context
                // menu without entering selection mode. Suppressed while
                // selection mode is active (the bar's actions cover the
                // multi-select equivalents).
                if (!_state.value.isSelectionMode) {
                    _state.update { it.copy(selectedItem = action.item) }
                }
            }
            FileBrowserAction.OnFabClick -> viewModelScope.launch {
                // R5.2a: FAB now triggers the OS file picker for upload. The
                // "New folder" affordance moved to a dedicated TopAppBar
                // IconButton (FileBrowserAction.ShowCreateFolderDialog), so
                // the FAB has a single responsibility.
                // Issue #260: raise the chooser-in-flight flag before the OS
                // picker opens (and backgrounds the app) so AutoLockController
                // suppresses the re-lock for this app-initiated round-trip. The
                // flag is lowered in onPickerResult when the result returns.
                chooserActivityCoordinator.onChooserLaunched()
                uploadEventChannel.send(FileBrowserUploadEvent.OpenUploadPicker)
            }
            is FileBrowserAction.PickerResult -> onPickerResult(action.result)
            FileBrowserAction.RetryUpload -> retryLastUpload()
            FileBrowserAction.OnReplaceCollision -> onReplaceCollision()
            FileBrowserAction.OnKeepBothCollision -> onKeepBothCollision()
            FileBrowserAction.OnSkipCollision -> clearNameCollision()
            FileBrowserAction.OnDismissCollision -> clearNameCollision()
            FileBrowserAction.OnReplaceRenameCollision -> onReplaceRenameCollision()
            FileBrowserAction.OnKeepBothRenameCollision -> onKeepBothRenameCollision()
            FileBrowserAction.OnSkipRenameCollision -> clearRenameCollision()
            FileBrowserAction.OnDismissRenameCollision -> clearRenameCollision()
            // W5b / ADR-018/019: queue the file for offline download. Progress
            // surfaces in the unified Sync feed (this VM does not track it).
            is FileBrowserAction.OnDownloadClick -> onDownloadClick(action.item)
            is FileBrowserAction.OnAvailableOfflineClick -> onAvailableOfflineClick(action.item)
            is FileBrowserAction.OnRemoveOfflineClick -> onRemoveOfflineClick(action.item)
            // Track D (ADR-020): download-gated SAF external-edit round-trip.
            is FileBrowserAction.OnEditClick -> onEditClick(action.item)
            FileBrowserAction.OnConfirmLargeEditDownload -> onConfirmLargeEditDownload()
            FileBrowserAction.OnDismissLargeEditDialog -> onDismissLargeEditDialog()
            // AC-005-003: open the per-file Version History screen.
            is FileBrowserAction.OnShowVersionsClick -> onShowVersionsClick(action.item)
            // Issue #194: stage the clipboard for the Copy → Paste here flow.
            // The actual POST /files/{id}/copy fires later from OnPasteHereClick.
            // ClipboardItem is staged into the app-global CopyClipboard singleton
            // so a Copy initiated from Home / Recents shows the Paste here button
            // here on the Files screen.
            is FileBrowserAction.OnCopyClick -> onCopyClick(action.item)
            FileBrowserAction.OnPasteHereClick -> onPasteHereClick()
            FileBrowserAction.ClearClipboard -> copyClipboard.clear()
            FileBrowserAction.CancelAllBatchUploads -> cancelAllBatchUploads()
            is FileBrowserAction.CancelBatchUploadRow -> cancelBatchUploadRow(action.uploadId)
            is FileBrowserAction.RetryBatchUploadRow -> retryBatchUploadRow(action.uploadId)
            FileBrowserAction.DismissBatchUploadSheet -> batchUploadAggregator.dismiss()
            is FileBrowserAction.CreateFolder -> createFolder(action.name)
            is FileBrowserAction.RenameItem -> renameItem(action.newName)
            is FileBrowserAction.ConfirmDelete -> deleteItem(action.item)
            FileBrowserAction.DismissDialog -> dismissDialogs()
            FileBrowserAction.ShowCreateFolderDialog -> {
                _state.update { it.copy(showCreateFolderDialog = true) }
            }
            is FileBrowserAction.ShowRenameDialog -> {
                _state.update { it.copy(selectedItem = action.item, showRenameDialog = true) }
            }
            is FileBrowserAction.ShowDeleteDialog -> showDeleteDialog(action.item)
            is FileBrowserAction.ShowMovePicker -> {
                // UPG-014: the Move picker is now a dialog hosted from
                // FileBrowserScreen; setting this state field renders the
                // dialog. No navigate-event emit.
                _state.update { it.copy(showMovePickerFor = action.item) }
            }
            FileBrowserAction.DismissMovePicker -> {
                _state.update { it.copy(showMovePickerFor = null) }
            }
            FileBrowserAction.DismissBatchMovePicker -> {
                // Selection state intentionally preserved (R-013-003).
                _state.update { it.copy(showBatchMovePickerForIds = null) }
            }
            is FileBrowserAction.OnMovePickerSucceeded -> {
                // UPG-014: single-item picker performed the PATCH itself.
                // Dismiss + trigger Refresh for storage usage / cursor sync.
                // The unified "Moved to X" snackbar is the one kept success —
                // the destination folder isn't on screen.
                _state.update { it.copy(showMovePickerFor = null) }
                viewModelScope.launch {
                    eventChannel.send(
                        FileBrowserEvent.ShowMoveSuccessSnackbar(folderName = action.folderName),
                    )
                }
                refresh()
            }
            FileBrowserAction.OnSearchClick -> {
                viewModelScope.launch {
                    val folder = _state.value.currentFolder
                    eventChannel.send(
                        FileBrowserEvent.NavigateToSearch(
                            currentFolderId = folder?.id,
                            currentFolderName = folder?.name,
                        )
                    )
                }
            }
            FileBrowserAction.RetrySyncConnection -> retrySyncConnection()
            FileBrowserAction.HideSyncPill -> _state.update { it.copy(showSyncPill = false) }
            is FileBrowserAction.SetSortFilterSheetOpen -> {
                // UPG-002-022: don't open the sheet while offline — a sort or
                // kind change requires a network re-fetch (CLAUDE.md §Offline).
                if (action.open && _state.value.isOffline) return
                _state.update { it.copy(showSortFilterSheet = action.open) }
            }
            is FileBrowserAction.SetSort -> {
                _state.update {
                    it.copy(
                        sortBy = action.sortBy,
                        sortOrder = action.sortOrder,
                    )
                }
                sortByFlow.value = action.sortBy
                sortOrderFlow.value = action.sortOrder
            }
            is FileBrowserAction.SetKindFilter -> {
                _state.update { it.copy(kindFilter = action.kind) }
                kindFilterFlow.value = action.kind
                // The local DAO predicate already makes the filter react
                // instantly against the canonical cache (offline too). When a
                // specific kind is picked, also fire a server-side freshness
                // top-up that MERGES newer items of that kind into the cache —
                // best-effort: failures (e.g. offline) just leave the cache as
                // is. "All" (null) needs no top-up (cache is already canonical).
                action.kind?.let { kind ->
                    viewModelScope.launch { fileRepository.refreshKind(parentIdFlow.value, kind) }
                }
            }
            is FileBrowserAction.EnterSelectionMode -> {
                _state.update {
                    it.copy(
                        isSelectionMode = true,
                        selectedIds = setOf(action.item.id),
                    )
                }
            }
            FileBrowserAction.ExitSelectionMode -> {
                _state.update { it.copy(isSelectionMode = false, selectedIds = emptySet()) }
            }
            is FileBrowserAction.ToggleItemSelected -> {
                _state.update { current ->
                    val nextIds = if (action.item.id in current.selectedIds) {
                        current.selectedIds - action.item.id
                    } else {
                        current.selectedIds + action.item.id
                    }
                    // Auto-leave selection mode when the last item is removed.
                    current.copy(
                        selectedIds = nextIds,
                        isSelectionMode = nextIds.isNotEmpty(),
                    )
                }
            }
            FileBrowserAction.ShowBatchDeleteDialog -> {
                if (_state.value.selectedIds.isNotEmpty()) {
                    _state.update { it.copy(showBatchDeleteDialog = true) }
                }
            }
            FileBrowserAction.ConfirmBatchDelete -> {
                _state.update { it.copy(showBatchDeleteDialog = false) }
                batchDelete()
            }
            is FileBrowserAction.ConfirmBatchMove -> {
                // UPG-014: clear picker-dialog state up-front so the dialog
                // dismisses immediately when the user confirms; the actual
                // batchMove RPC runs through the existing path (UPG-010-031),
                // surfacing success/error via snackbar without keeping the
                // dialog in the way.
                _state.update { it.copy(showBatchMovePickerForIds = null) }
                batchMove(action.targetParentId)
            }
            FileBrowserAction.ShowBatchMovePicker -> {
                // UPG-014: snapshot selectedIds into a state field that
                // drives the dialog render in FileBrowserScreen. Selection
                // state (isSelectionMode + selectedIds) is intentionally
                // PRESERVED — DismissBatchMovePicker clears only the
                // picker-payload field, leaving selection so the user can
                // retry without re-selecting (R-013-003).
                val ids = _state.value.selectedIds.toList()
                if (ids.isEmpty() || _state.value.isOffline) return
                _state.update { it.copy(showBatchMovePickerForIds = ids) }
            }
            FileBrowserAction.DismissBatchProgress -> {
                _state.update { it.copy(activeBatchOperation = null) }
            }
            // UPG-010 E-flow-1: drag + retry handlers
            is FileBrowserAction.DragStarted -> onDragStarted(action.item)
            is FileBrowserAction.DragUpdated -> onDragUpdated(action.hoveredItemId)
            FileBrowserAction.DragCancelled -> onDragCancelled()
            is FileBrowserAction.DragDropped -> onDragDropped(
                targetFolderId = action.targetFolderId,
                targetFolderName = action.targetFolderName,
            )
            FileBrowserAction.ConfirmPendingMove -> onConfirmPendingMove()
            FileBrowserAction.CancelPendingMove -> {
                _state.update { it.copy(pendingMoveTarget = null) }
            }
            FileBrowserAction.DismissErrorSnackbar -> {
                _state.update {
                    it.copy(
                        batchDeleteRetryIds = emptyList(),
                        batchMoveRetryItemIds = emptyList(),
                        batchMoveRetryTarget = null,
                    )
                }
            }
            is FileBrowserAction.RetryBatchDelete -> retryBatchDelete(action.itemIds)
            is FileBrowserAction.RetryBatchMove -> retryBatchMove(
                itemIds = action.itemIds,
                targetParentId = action.targetParentId,
            )
            // UPG-011 E-flow-3 — tablet folder-tree rail
            is FileBrowserAction.RailNavigateInto -> railNavigateInto(action.folder)
            is FileBrowserAction.RailNavigateUp -> railNavigateUp(action.crumbIndex)
            FileBrowserAction.RailCreateFolder -> {
                // GAP-011-004: same dialog as the FAB / context-menu path; the
                // only difference is the parent id stashed in
                // `pendingCreateFolderParentId` so `createFolder()` picks up
                // the rail's current folder instead of the content pane's.
                _state.update {
                    it.copy(
                        showCreateFolderDialog = true,
                        pendingCreateFolderParentId = it.railCurrentFolder?.id,
                    )
                }
            }
            FileBrowserAction.LoadRailRoot -> Unit // No-op — observeRailFolders auto-loads.
            is FileBrowserAction.OnTwoPaneChange -> {
                // UPG-016 Pattern A — adaptive container reports the current
                // window class's two-pane mode. The MutableStateFlow update
                // is participating in the `pagedItems` combine, so a flip
                // tears down and rebuilds the paging stream with the new
                // `filesOnly` value. distinctUntilChanged on the upstream
                // dedupes no-op replays.
                _isTwoPane.value = action.isTwoPane
            }
        }
    }

    /**
     * UPG-011 MAJOR-001 fix: prime the rail's root-level folders. Idempotent —
     * skips the reload if the rail is already populated (e.g. configuration
     * change replays the `LaunchedEffect(Unit)` dispatch from the adaptive
     * container's two-pane branch). Only dispatched when the rail actually
     * renders, so phone sessions never pay the network cost.
     */
    // -----------------------------------------------------------------
    // UPG-011 E-flow-3 — tablet folder-tree rail handlers
    // -----------------------------------------------------------------

    /**
     * UPG-011-010/011/025: drill the rail (and content pane) into [folder].
     * Pushes onto the rail stack and also routes the content pane to the same
     * folder. Per UPG-011-025 (which mirrors UPG-010-005 for `NavigateUp`),
     * rail-folder taps clear selection mode in the content pane.
     */
    private fun railNavigateInto(folder: Item) {
        val snapshot = _state.value
        // Push current rail folder onto stack if it exists; otherwise we're
        // drilling from root and the stack stays empty until next drill.
        val newRailStack = snapshot.railFolderStack + listOfNotNull(snapshot.railCurrentFolder)
        val newContentStack = snapshot.folderStack + listOfNotNull(snapshot.currentFolder)
        _state.update {
            it.copy(
                // Rail side
                railCurrentFolder = folder,
                railFolderStack = newRailStack,
                // Content pane mirrors the rail tap so the user sees the
                // tapped folder's children alongside the rail's drill state.
                currentFolder = folder,
                folderStack = newContentStack,
                // UPG-011-025: clear selection mode like NavigateUp does.
                isSelectionMode = false,
                selectedIds = emptySet(),
            )
        }
        parentIdFlow.value = folder.id
        // Rail entries auto-refresh via observeRailFolders flatMapLatest on parentIdFlow.
    }

    /**
     * UPG-011-013: jump the rail to a breadcrumb ancestor at [crumbIndex].
     * Crumb index 0 = root (rail back to top-level). Higher indices step
     * into ancestors of `railCurrentFolder`. The content pane mirrors the new
     * rail scope (consistent with UPG-011-010 navigation contract).
     */
    private fun railNavigateUp(crumbIndex: Int) {
        val snapshot = _state.value
        // Build the full breadcrumb the same way the rail header does:
        // Root (idx 0) → stack entries → railCurrentFolder.
        // crumbIndex 0 = Root; we drop the rail to its empty state.
        // crumbIndex i ∈ [1..stack.size] = railFolderStack[i-1] becomes the
        // new railCurrentFolder; entries before it stay on the stack.
        if (crumbIndex == 0) {
            _state.update {
                it.copy(
                    railCurrentFolder = null,
                    railFolderStack = emptyList(),
                    // Content pane follows rail to root.
                    currentFolder = null,
                    folderStack = emptyList(),
                    isSelectionMode = false,
                    selectedIds = emptySet(),
                )
            }
            parentIdFlow.value = null
            // Rail auto-refreshes via observeRailFolders.
            return
        }
        val targetIndex = crumbIndex - 1 // crumb 1 = stack[0]
        if (targetIndex !in snapshot.railFolderStack.indices) return
        val target = snapshot.railFolderStack[targetIndex]
        val newStack = snapshot.railFolderStack.subList(0, targetIndex)
        _state.update {
            it.copy(
                railCurrentFolder = target,
                railFolderStack = newStack,
                // Content pane mirrors the rail.
                currentFolder = target,
                folderStack = newStack,
                isSelectionMode = false,
                selectedIds = emptySet(),
            )
        }
        parentIdFlow.value = target.id
        // Rail auto-refreshes via observeRailFolders.
    }

    /**
     * Fetch the rail's entry list (folder children of [parentId]) via the
     * existing `FileRepository.getItems` endpoint. The rail is folders-only;
     * file entries are filtered out before commit. Errors are swallowed
     * silently — the rail falls back to empty rather than blocking the screen.
     */
    /**
     * UPG-011 BUG FIX (rail/content same-source): observe FOLDER children of
     * the current parent from Room. Subscribes to the same Room table that
     * backs the content pane's paging — both views update at the same
     * Room-tick. `flatMapLatest` on `parentIdFlow` auto-cancels the
     * previous emission when the user navigates, so there's no stale-list
     * window where rail and content disagree.
     *
     * Always-on for the lifetime of the ViewModel: collecting a Room Flow
     * is essentially free (no network), and keeping it warm means
     * navigation transitions don't have to set up a fresh collector. The
     * collector lives in viewModelScope and is cancelled on VM clear.
     */
    private fun observeRailFolders() {
        // Rail shows the CURRENT folder's children (folders only). The user
        // drills into a child by tapping it — that child becomes the new
        // current folder and the rail re-anchors. The rail-header breadcrumb
        // (built in `FileBrowserRailPane`) shows the full ancestor chain
        // *including* current so the user always sees where they are.
        //  - Root view (currentFolder == null) → rail shows root's children.
        //  - One level in (currentFolder = /Work) → rail shows /Work's children.
        //  - Deep (currentFolder = /Work/Web) → rail shows /Web's children.
        //
        // Supersedes the UPG-015 "sibling view with highlighted current" choice,
        // which made drilling impossible once Pattern A removed folder rows
        // from the content pane (issue: rail-tap drill broken on tablet,
        // 2026-05-19).
        _state
            .map { it.currentFolder?.id }
            .distinctUntilChanged()
            .flatMapLatest { railParentId -> fileRepository.observeFolderChildren(railParentId) }
            .onEach { folders ->
                _state.update {
                    it.copy(
                        railEntries = folders.sortedBy { f -> f.name.lowercase() },
                        railIsLoading = false,
                    )
                }
            }
            .launchIn(viewModelScope)
    }

    // -----------------------------------------------------------------
    // UPG-010 E-flow-1 — drag handlers
    // -----------------------------------------------------------------

    /**
     * UPG-010-018/019/028: start a drag. Blocked when offline. Routes by
     * current selection mode:
     *  - `isSelectionMode == false` → [DragState.SingleItemDrag] (the dragged
     *    item only). Does NOT enter selection mode per GAP-010-001 Option A.
     *  - `isSelectionMode == true` → [DragState.MultiSelectDrag] with the
     *    full selected set + the dragged row auto-added if missing.
     */
    private fun onDragStarted(item: Item) {
        val snapshot = _state.value
        if (snapshot.isOffline) return // UPG-010-028
        if (snapshot.dragState !is DragState.Idle) return
        val next = if (snapshot.isSelectionMode) {
            DragState.MultiSelectDrag(
                selectedIds = snapshot.selectedIds + item.id,
            )
        } else {
            DragState.SingleItemDrag(itemId = item.id)
        }
        _state.update { it.copy(dragState = next) }
    }

    /**
     * UPG-010-021/022/023: update the hovered target on the active drag
     * variant. No-op when [DragState.Idle] (drag gesture ended before this
     * pointer event landed).
     */
    private fun onDragUpdated(hoveredItemId: String?) {
        _state.update { current ->
            current.copy(
                dragState = when (val active = current.dragState) {
                    DragState.Idle -> active
                    is DragState.SingleItemDrag -> active.copy(hoveredTargetId = hoveredItemId)
                    is DragState.MultiSelectDrag -> active.copy(hoveredTargetId = hoveredItemId)
                },
            )
        }
    }

    /**
     * UPG-010-025: drag released on an invalid target. Reset to Idle.
     * Preserves selection state for `MultiSelectDrag` (UPG-010-035) — the
     * user might still want to move via the action sheet.
     */
    private fun onDragCancelled() {
        _state.update { it.copy(dragState = DragState.Idle) }
    }

    /**
     * UPG-010-024 + UX FIX: drag released on a valid folder target. Stages
     * the move in [FileBrowserState.pendingMoveTarget] and surfaces a
     * confirmation dialog instead of firing batchMove directly. Drag state
     * is reset so the row's drop highlight clears; selection state is
     * preserved until the user confirms (cancel keeps selection so they
     * can re-drag).
     */
    private fun onDragDropped(targetFolderId: String, targetFolderName: String) {
        val snapshot = _state.value
        val ids: List<String> = when (val active = snapshot.dragState) {
            is DragState.SingleItemDrag -> listOf(active.itemId)
            is DragState.MultiSelectDrag -> active.selectedIds.toList()
            DragState.Idle -> return
        }
        val wasMulti = snapshot.dragState is DragState.MultiSelectDrag
        _state.update {
            it.copy(
                dragState = DragState.Idle,
                pendingMoveTarget = PendingMoveTarget(
                    targetFolderId = targetFolderId,
                    targetFolderName = targetFolderName,
                    itemIds = ids,
                    wasMultiSelect = wasMulti,
                ),
            )
        }
    }

    /**
     * UX FIX: user tapped Move in the drag-drop confirmation dialog. Fires
     * the staged batchMove against the destination and clears
     * [FileBrowserState.pendingMoveTarget]. Selection mode is cleared
     * for the multi-select case (matches the pre-confirmation behaviour
     * once the move is committed).
     */
    private fun onConfirmPendingMove() {
        val target = _state.value.pendingMoveTarget ?: return
        _state.update {
            it.copy(
                pendingMoveTarget = null,
                isSelectionMode = if (target.wasMultiSelect) false else it.isSelectionMode,
                selectedIds = if (target.wasMultiSelect) emptySet() else it.selectedIds,
            )
        }
        viewModelScope.launch {
            executeDragMove(target.itemIds, target.targetFolderId, target.targetFolderName)
        }
    }

    /**
     * UPG-010-024/026: drag-initiated move uses the **async** batch endpoint —
     * same rationale as selection-mode `batchMove` / `batchDelete`: the sync
     * `/files/batch-move` blocks the server request thread for the whole batch
     * (serial S3 work) and through ngrok / mobile routinely exceeds the Ktor
     * request timeout. The async path returns immediately and the SSE handler
     * drives progress + the final list refresh (OPERATION_* / ITEM_MOVED).
     * On enqueue success emits an in-flight `Kind=Move` snackbar; on enqueue
     * failure (network / auth) emits a `Kind=Error` + Retry snackbar.
     */
    private suspend fun executeDragMove(
        ids: List<String>,
        targetFolderId: String,
        targetFolderName: String,
    ) {
        if (ids.isEmpty()) return
        val targetName = resolveMoveTargetName(targetFolderId)
        fileRepository.batchMoveAsync(ids, targetFolderId)
            .onSuccess { _ ->
                _state.update {
                    it.copy(
                        batchMoveRetryItemIds = emptyList(),
                        batchMoveRetryTarget = null,
                    )
                }
                // Optimistic in-flight snackbar — the list catches up via SSE
                // ITEM_MOVED events as the server processes the batch. No manual
                // _refreshSignal: SSE OPERATION_COMPLETED drives the refresh.
                eventChannel.send(
                    FileBrowserEvent.ShowMoveInflightSnackbar(
                        count = ids.size,
                        targetFolderName = targetName,
                    ),
                )
            }
            .onFailure {
                _state.update {
                    it.copy(
                        batchMoveRetryItemIds = ids,
                        batchMoveRetryTarget = targetFolderId,
                    )
                }
                eventChannel.send(
                    FileBrowserEvent.ShowMoveErrorSnackbar(
                        failedCount = ids.size,
                        retryIds = ids,
                        targetParentId = targetFolderId,
                    ),
                )
            }
    }

    /**
     * UPG-010-030: Retry from the delete-error snackbar. Re-runs the **async**
     * batch delete with the same IDs (the sync `/files/batch-delete` endpoint
     * does not exist server-side — only the async variant). Bypasses the
     * confirmation dialog — the user already confirmed once before the failure.
     * SSE drives progress + the final refresh.
     */
    private fun retryBatchDelete(itemIds: List<String>) {
        if (itemIds.isEmpty()) return
        viewModelScope.launch {
            fileRepository.batchDeleteAsync(itemIds)
                .onSuccess { _ ->
                    _state.update {
                        it.copy(
                            isSelectionMode = false,
                            selectedIds = emptySet(),
                            batchDeleteRetryIds = emptyList(),
                        )
                    }
                    eventChannel.send(
                        FileBrowserEvent.ShowDeleteInflightSnackbar(count = itemIds.size),
                    )
                }
                .onFailure {
                    _state.update { it.copy(batchDeleteRetryIds = itemIds) }
                    eventChannel.send(
                        FileBrowserEvent.ShowDeleteErrorSnackbar(
                            failedCount = itemIds.size,
                            retryIds = itemIds,
                        ),
                    )
                }
        }
    }

    /**
     * UPG-010-031: Retry from the move-error snackbar. Re-runs the **async**
     * batch move with the same IDs + target (the sync `/files/batch-move`
     * endpoint does not exist server-side — only the async variant). SSE drives
     * progress + the final refresh; we emit an in-flight snackbar on re-enqueue.
     */
    private fun retryBatchMove(itemIds: List<String>, targetParentId: String?) {
        if (itemIds.isEmpty()) return
        viewModelScope.launch {
            val targetName = resolveMoveTargetName(targetParentId)
            fileRepository.batchMoveAsync(itemIds, targetParentId)
                .onSuccess { _ ->
                    _state.update {
                        it.copy(
                            batchMoveRetryItemIds = emptyList(),
                            batchMoveRetryTarget = null,
                        )
                    }
                    eventChannel.send(
                        FileBrowserEvent.ShowMoveInflightSnackbar(
                            count = itemIds.size,
                            targetFolderName = targetName,
                        ),
                    )
                }
                .onFailure {
                    // UPG-014 ARCH-001 fix: coerce null root-target to "" so
                    // the retry-snackbar gate fires (null = no-pending sentinel).
                    _state.update {
                        it.copy(
                            batchMoveRetryItemIds = itemIds,
                            batchMoveRetryTarget = targetParentId ?: "",
                        )
                    }
                    eventChannel.send(
                        FileBrowserEvent.ShowMoveErrorSnackbar(
                            failedCount = itemIds.size,
                            retryIds = itemIds,
                            targetParentId = targetParentId,
                        ),
                    )
                }
        }
    }

    /**
     * AC-006-105: Tap Retry on the sync-error banner. Delegates to
     * [SyncRepository.retry] which resets the backoff counter and forces the
     * upstream gate to re-evaluate, reopening the SSE flow. The subsequent
     * `status` emissions drive the pill back through CONNECTING → SYNCED.
     */
    private fun retrySyncConnection() {
        syncRepository.retry()
    }

    private fun navigateToFolder(folder: Item) {
        val currentState = _state.value
        val newStack = currentState.folderStack + listOfNotNull(currentState.currentFolder)

        _state.update {
            it.copy(currentFolder = folder, folderStack = newStack)
        }
        parentIdFlow.value = folder.id
    }

    private fun navigateUp() {
        val currentState = _state.value
        if (currentState.folderStack.isEmpty() && currentState.currentFolder == null) return

        val newStack = currentState.folderStack.dropLast(1)
        val parentFolder = currentState.folderStack.lastOrNull()

        // UPG-011 BUG FIX: rail and content navigate together. Pop the rail
        // one level alongside content so the tablet panel doesn't stall on
        // back-nav. Rail invariant: railFolderStack mirrors folderStack and
        // railCurrentFolder mirrors currentFolder (kept in sync by every
        // navigation handler — railNavigateInto, NavigateToFolder, and now
        // navigateUp + navigateToRoot).
        val newRailStack = currentState.railFolderStack.dropLast(1)
        val newRailCurrent = currentState.railFolderStack.lastOrNull()

        // UPG-010-005: navigating up while in selection mode clears the selection.
        _state.update {
            it.copy(
                currentFolder = parentFolder,
                folderStack = newStack,
                railCurrentFolder = newRailCurrent,
                railFolderStack = newRailStack,
                isSelectionMode = false,
                selectedIds = emptySet(),
            )
        }
        parentIdFlow.value = parentFolder?.id
        // Rail auto-refreshes via observeRailFolders flatMapLatest on parentIdFlow.
    }

    /**
     * Jumps directly to root, clearing the entire folder stack atomically.
     * Replaces the synchronous while-NavigateUp loop in the breadcrumb lambda
     * which spun forever on a stale state snapshot (PR #13 review).
     */
    private fun navigateToRoot() {
        if (_state.value.folderStack.isEmpty() && _state.value.currentFolder == null) return
        // UPG-010-005: navigating to root while in selection mode clears the selection.
        // UPG-011 BUG FIX: rail also resets to root so the tablet panel
        // doesn't stall pointing at a deeper folder.
        _state.update {
            it.copy(
                currentFolder = null,
                folderStack = emptyList(),
                railCurrentFolder = null,
                railFolderStack = emptyList(),
                isSelectionMode = false,
                selectedIds = emptySet(),
            )
        }
        parentIdFlow.value = null
        // Rail auto-refreshes via observeRailFolders.
    }

    /**
     * Deep-link entry point (AC-002-057, AC-002-063): resolve a parent folder
     * by id and jump into it. No-ops silently if already showing that folder
     * (repeat deep-links on the same parent during a single app session).
     * On lookup failure (e.g. folder deleted by another device), falls back
     * to root and surfaces a snackbar error.
     */
    private fun openFolder(folderId: String) {
        if (_state.value.currentFolder?.id == folderId) return
        // Reset + prime parentIdFlow eagerly so paging/breadcrumb run parallel
        // to the folder lookup (else a deep-link costs 2 sequential round-trips).
        val prevFolder = _state.value.currentFolder
        val prevStack = _state.value.folderStack
        _state.update { it.copy(currentFolder = null, folderStack = emptyList()) }
        parentIdFlow.value = folderId
        viewModelScope.launch {
            fileRepository.getItem(folderId)
                .onSuccess { item -> navigateToFolder(item) }
                .onFailure { error ->
                    // Restore the prior location so a failed open never blanks the view.
                    _state.update { it.copy(currentFolder = prevFolder, folderStack = prevStack) }
                    parentIdFlow.value = prevFolder?.id
                    eventChannel.send(FileBrowserEvent.ShowError(error.toDispatchedUiText()))
                }
        }
    }

    private fun toggleViewMode() {
        val next = when (_state.value.viewMode) {
            ViewMode.LIST -> ViewMode.GRID
            ViewMode.GRID -> ViewMode.LIST
        }
        // Optimistic flip for an instant response; persist so it survives app
        // return. The observeViewModePreference collector re-emits the same
        // value (no-op). (#289)
        _state.update { it.copy(viewMode = next) }
        viewModelScope.launch { settingsPreferences.setFilesGridView(next == ViewMode.GRID) }
    }

    /**
     * #106: fetch the authoritative root→current folder trail whenever the
     * current folder changes and mirror it into [FileBrowserState.serverBreadcrumb].
     * A lightweight `limit=1` listing carries the same envelope `breadcrumb`, so
     * the trail is correct regardless of how the user reached the folder (drill,
     * deep-link, Recents-tap). Root (null) + any failure → empty trail, and the
     * renderer falls back to the locally-walked [FileBrowserState.folderStack].
     */
    private fun observeBreadcrumb() {
        // Key on folder AND connectivity (distinct) so the offline→online edge
        // re-fetches the trail for the current folder, not just on navigation
        // (review #301).
        combine(
            parentIdFlow,
            _state.map { it.isOffline }.distinctUntilChanged(),
        ) { parentId, offline -> parentId to offline }
            .flatMapLatest { (parentId, offline) -> breadcrumbTrail(parentId, offline) }
            .onEach { crumbs -> _state.update { it.copy(serverBreadcrumb = crumbs) } }
            .launchIn(viewModelScope)
    }

    /**
     * Emits the breadcrumb for [parentId]: first the local trail walked from
     * Room's cached parent chain (instant), then the authoritative server trail
     * when online. An empty/failed server response keeps the local trail.
     */
    private fun breadcrumbTrail(parentId: String?, offline: Boolean): Flow<List<FolderCrumb>> = flow {
        emit(buildLocalBreadcrumb(parentId))
        if (parentId != null && !offline) {
            when (val r = fileRepository.getItems(parentId = parentId, cursor = null, limit = 1)) {
                is Result.Success -> if (r.data.breadcrumb.isNotEmpty()) emit(r.data.breadcrumb)
                is Result.Failure -> Unit
            }
        }
    }

    /**
     * Walk Room's cached parent chain (folder → … → root) to render the
     * breadcrumb instantly. Returns the full trail only if EVERY ancestor up to
     * a root-level folder is cached; a gap returns empty (no misleading partial).
     */
    private suspend fun buildLocalBreadcrumb(folderId: String?): List<FolderCrumb> {
        if (folderId == null) return emptyList()
        val crumbs = ArrayDeque<FolderCrumb>()
        var current: String? = folderId
        var guard = 0
        while (current != null) {
            if (guard++ >= MAX_BREADCRUMB_DEPTH) return emptyList()
            val item = fileRepository.getCachedItem(current) ?: return emptyList()
            crumbs.addFirst(FolderCrumb(item.id, item.name))
            current = item.parentId
        }
        return crumbs.toList()
    }

    /** #289: reflect the persisted grid/list layout into state on screen entry. */
    private fun observeViewModePreference() {
        settingsPreferences.filesGridView
            .onEach { grid ->
                _state.update { it.copy(viewMode = if (grid) ViewMode.GRID else ViewMode.LIST) }
            }
            .launchIn(viewModelScope)
    }

    private fun refresh() {
        viewModelScope.launch { _refreshSignal.emit(Unit) }
        loadStorageUsage()
    }

    private fun loadStorageUsage() {
        viewModelScope.launch {
            fileRepository.getStorageUsage()
                .onSuccess { usage ->
                    _state.update { it.copy(storageUsage = usage) }
                }
        }
    }

    private fun onItemClick(item: Item) {
        // In selection mode, taps toggle selection instead of navigating /
        // opening file detail (UPG-002-027 UX).
        if (_state.value.isSelectionMode) {
            onAction(FileBrowserAction.ToggleItemSelected(item))
            return
        }
        when (item.type) {
            FileType.FOLDER -> navigateToFolder(item)
            // Issue 4: a single tap opens the file in the mode matching its kind
            // (FileKind.editsByDefaultOnTap) — documents/text open WRITABLE in an
            // editor (the #179/#200 reason tap==edit: QuickEdit needs an R/W SAF
            // grant to save), while images/video/audio/archives open read-only in
            // a viewer. Firing ACTION_EDIT at an image only yielded "Editing is
            // not supported" from the gallery. The kebab "Edit" action still
            // forces the editor for any kind (onEditClick).
            FileType.REGULAR ->
                if (FileKind.editsByDefaultOnTap(item.mimeType)) onEditClick(item)
                else onViewClick(item)
        }
    }

    private fun onItemLongPress(item: Item) {
        // First long-press flips the screen into selection mode + selects the
        // pressed item. Subsequent long-presses are no-ops (taps drive the
        // toggle from then on per `onItemClick`).
        if (_state.value.isSelectionMode) return
        _state.update {
            it.copy(
                isSelectionMode = true,
                selectedIds = setOf(item.id),
                // Clear the legacy single-item context menu state — the
                // selection-mode UX supersedes it.
                selectedItem = null,
            )
        }
    }

    private fun createFolder(name: String) {
        if (name.isBlank()) return
        viewModelScope.launch {
            _state.update { it.copy(isDialogLoading = true, dialogError = null) }

            // UPG-011-014: rail-driven create-folder targets the rail's
            // current folder (set via `pendingCreateFolderParentId`); legacy
            // FAB / context-menu paths fall back to the content pane folder.
            val snapshot = _state.value
            val parentId = snapshot.pendingCreateFolderParentId
                ?: snapshot.currentFolder?.id
            fileRepository.createFolder(name = name.trim(), parentId = parentId)
                .onSuccess {
                    _state.update {
                        it.copy(
                            showCreateFolderDialog = false,
                            isDialogLoading = false,
                            dialogError = null,
                            pendingCreateFolderParentId = null,
                        )
                    }
                    _refreshSignal.emit(Unit)
                    // UPG-011-014: rail auto-refreshes via observeRailFolders
                    // — the new folder lands in Room and the rail's Flow
                    // re-emits with the updated list. No manual reload here.
                }
                .onFailure { error ->
                    _state.update {
                        it.copy(
                            isDialogLoading = false,
                            dialogError = error.toDispatchedUiText(),
                        )
                    }
                }
        }
    }

    private fun renameItem(newName: String) {
        val item = _state.value.selectedItem ?: return
        if (newName.isBlank()) return
        viewModelScope.launch {
            performRename(
                itemId = item.id,
                currentVersionId = item.currentVersionId,
                parentId = item.parentId,
                newName = newName.trim(),
            )
        }
    }

    /**
     * Shared rename path for the text dialog, Keep both, and Replace. On
     * `409 FILE_DUPLICATE_NAME` it surfaces the Replace / Keep both / Skip
     * dialog instead of an inline error.
     */
    private suspend fun performRename(
        itemId: String,
        currentVersionId: String?,
        parentId: String?,
        newName: String,
    ) {
        _state.update { it.copy(isDialogLoading = true, dialogError = null) }
        fileRepository.renameItem(id = itemId, name = newName, baseVersionId = currentVersionId)
            .onSuccess {
                pendingRenameCollision = null
                _state.update {
                    it.copy(
                        showRenameDialog = false,
                        selectedItem = null,
                        isDialogLoading = false,
                        dialogError = null,
                        renameCollision = null,
                    )
                }
                _refreshSignal.emit(Unit)
            }
            .onFailure { error ->
                if (error is FileManagementError.DuplicateName) {
                    showRenameCollisionDialog(itemId, currentVersionId, parentId, newName, error)
                } else {
                    _state.update {
                        it.copy(isDialogLoading = false, dialogError = error.toDispatchedUiText())
                    }
                }
            }
    }

    private fun showRenameCollisionDialog(
        itemId: String,
        currentVersionId: String?,
        parentId: String?,
        desiredName: String,
        error: FileManagementError.DuplicateName,
    ) {
        pendingRenameCollision = PendingRenameCollision(
            itemId = itemId,
            parentId = parentId,
            currentVersionId = currentVersionId,
            desiredName = desiredName,
            existingFileId = error.existingFileId,
            existingCurrentVersionId = error.currentVersionId,
        )
        val name = error.existingName ?: desiredName
        _state.update {
            it.copy(
                isDialogLoading = false,
                // Hide the text dialog while the Replace / Keep both / Skip dialog is up.
                showRenameDialog = false,
                renameCollision = NameCollisionUi(
                    existingName = name,
                    existingExtension = name.substringAfterLast('.', "").ifBlank { null },
                    sizeLabel = error.sizeBytes?.let { bytes -> formatFileSize(bytes) },
                ),
            )
        }
    }

    private fun clearRenameCollision() {
        pendingRenameCollision = null
        _state.update {
            it.copy(renameCollision = null, showRenameDialog = false, selectedItem = null)
        }
    }

    /**
     * Replace on a rename collision — same outcome as upload Replace: MIGRATE the
     * renamed file's content as a NEW VERSION of the colliding file (preserving
     * its version history), then remove the now-redundant renamed file. Decrypt
     * the renamed file's plaintext → upload it as a new version of the existing
     * file (`uploadExternalEdit`, sealed under the existing fileId) → delete the
     * renamed file ONLY after that upload reports terminal success (so a failed
     * migration never loses data; worst case is an orphan renamed file).
     *
     * In-memory plaintext (ByteArraySourceFile) — large files (well beyond the
     * edit threshold) could pressure memory; matches the existing Keep Mine /
     * Keep Both v1 constraint.
     */
    private fun onReplaceRenameCollision() {
        val pending = pendingRenameCollision ?: return
        pendingRenameCollision = null
        _state.update {
            it.copy(renameCollision = null, showRenameDialog = false, selectedItem = null, isDialogLoading = false)
        }
        viewModelScope.launch {
            val existingId = pending.existingFileId
            val existingBaseVersionId = pending.existingCurrentVersionId
            val sourceVersionId = pending.currentVersionId
            if (existingId == null || existingBaseVersionId == null || sourceVersionId == null) {
                eventChannel.send(
                    FileBrowserEvent.ShowError(FileManagementError.DuplicateName().toDispatchedUiText()),
                )
                return@launch
            }
            val masterKey = masterKeyVault.get()
            if (masterKey == null) {
                UploadError.VaultLocked.toUploadUiText()?.let {
                    eventChannel.send(FileBrowserEvent.ShowError(it))
                }
                return@launch
            }
            // Decrypt the renamed file's current content.
            val plaintext = when (val r = fileContentResolver.loadPlaintext(pending.itemId, sourceVersionId)) {
                is Result.Success -> r.data
                is Result.Failure -> {
                    eventChannel.send(FileBrowserEvent.ShowError(r.error.toDispatchedUiText()))
                    return@launch
                }
            }
            val mimeType = fileRepository.getCachedItem(pending.itemId)?.mimeType
                ?: DEFAULT_EDIT_MIME_TYPE
            val source = ByteArraySourceFile(
                bytes = plaintext,
                displayName = pending.desiredName,
                mimeType = mimeType,
            )
            // Upload as a NEW VERSION of the existing colliding file.
            uploadEventChannel.send(FileBrowserUploadEvent.UploadStarted(pending.desiredName))
            uploadRepository.uploadExternalEdit(
                source = source,
                parentId = pending.parentId,
                baseVersionId = existingBaseVersionId,
                existingFileId = existingId,
                masterKey = masterKey,
            ).onSuccess { uploadId ->
                // Delete the renamed file only when this migration upload completes
                // (handled in observeUploadTerminalEvents).
                pendingMigrationDeletes[uploadId] = pending.itemId
            }.onFailure { error ->
                if (!maybeShowQuotaRecovery(error)) {
                    error.toUploadUiText()?.let { reason ->
                        uploadEventChannel.send(
                            FileBrowserUploadEvent.UploadFailed(pending.desiredName, reason),
                        )
                    }
                }
            }
        }
    }

    /**
     * Keep both on a rename collision: rename ours to the next free `name (n)`
     * (seeded with the desired name, so it always differs; the server stays the
     * authoritative guard).
     */
    private fun onKeepBothRenameCollision() {
        val pending = pendingRenameCollision ?: return
        _state.update { it.copy(renameCollision = null) }
        viewModelScope.launch {
            val existingNames = fileRepository.getCachedChildren(pending.parentId)
                .map { it.name }
                .toSet() + pending.desiredName
            val newName = nextAvailableName(pending.desiredName, existingNames)
            performRename(pending.itemId, pending.currentVersionId, pending.parentId, newName)
        }
    }

    /**
     * Opens the delete dialog and, for folders, fetches the locally-cached
     * child count so the dialog can render the empty-folder variant when
     * applicable (AC-002-041). Uses Room-only lookup — no network call — so
     * the dialog opens immediately and the count races in.
     */
    private fun showDeleteDialog(item: Item) {
        _state.update {
            it.copy(
                selectedItem = item,
                showDeleteDialog = true,
                deleteTargetChildCount = null,
            )
        }
        if (item.type == FileType.FOLDER) {
            viewModelScope.launch {
                val count = fileRepository.countChildren(item.id)
                _state.update { current ->
                    // Guard against the user cancelling + picking a different item
                    // before the count returns; only apply when the same folder
                    // is still the dialog target.
                    if (current.selectedItem?.id == item.id) {
                        current.copy(deleteTargetChildCount = count)
                    } else current
                }
            }
        }
    }

    private fun deleteItem(item: Item) {
        viewModelScope.launch {
            _state.update {
                it.copy(showDeleteDialog = false, selectedItem = null, deleteTargetChildCount = null)
            }

            fileRepository.deleteItem(item.id)
                .onSuccess {
                    _refreshSignal.emit(Unit)
                }
                .onFailure { error ->
                    if (error == DataError.Remote.NOT_FOUND) {
                        // Item already gone server-side — treat as success (AC-002-044).
                        _refreshSignal.emit(Unit)
                    } else {
                        eventChannel.send(FileBrowserEvent.ShowError(error.toDispatchedUiText()))
                    }
                }
        }
    }

    // The move PATCH now runs inside `MovePickerViewModel` (AC-002-094) so the
    // picker can stay open on CIRCULAR_MOVE / VERSION_CONFLICT. FileBrowser
    // just listens for the `moveDidSucceed` signal from the MovePicker route
    // and fires `Refresh` on return — handled in the route composable.

    private fun dismissDialogs() {
        _state.update {
            it.copy(
                selectedItem = null,
                showCreateFolderDialog = false,
                showRenameDialog = false,
                showDeleteDialog = false,
                showBatchDeleteDialog = false,
                showMovePickerFor = null,
                deleteTargetChildCount = null,
                dialogError = null,
                isDialogLoading = false,
                pendingCreateFolderParentId = null,
            )
        }
    }

    /**
     * #298 — kebab Download exports the decrypted plaintext DIRECTLY into the
     * device's `Download/Foldio/` folder via [ExternalEditor.download], NOT a
     * pin to the internal cache. Drive-style: no "Save as" picker, so the app
     * never backgrounds and there is no chooser round-trip to suppress
     * auto-lock for (the [chooserActivityCoordinator] dance is gone). On
     * LAUNCHED a success snackbar confirms where the file landed; FAILED
     * surfaces `external_download_failed`. CANCELLED is no longer produced by
     * this path (no picker to dismiss). `CancellationException` propagates so
     * VM teardown cancels cleanly. The internal-cache pin (the OLD body of this
     * method) is triggered by [FileBrowserAction.OnAvailableOfflineClick] →
     * [onAvailableOfflineClick].
     */
    private fun onDownloadClick(item: Item) {
        dismissDialogs()
        if (item.type == FileType.FOLDER) return
        val versionId = item.currentVersionId ?: return
        val mimeType = item.mimeType ?: DEFAULT_EDIT_MIME_TYPE
        val plaintextSize = item.sizeBytes ?: 0L
        viewModelScope.launch {
            try {
                val result = externalEditor.download(
                    fileId = item.id,
                    versionId = versionId,
                    displayName = item.name,
                    mimeType = mimeType,
                    plaintextSize = plaintextSize,
                )
                when (result) {
                    com.plcoding.foldio.externaledit.domain.DownloadLaunchResult.LAUNCHED ->
                        eventChannel.send(
                            FileBrowserEvent.ShowDownloadSavedSnackbar(item.name),
                        )
                    com.plcoding.foldio.externaledit.domain.DownloadLaunchResult.CANCELLED -> Unit
                    com.plcoding.foldio.externaledit.domain.DownloadLaunchResult.FAILED ->
                        eventChannel.send(
                            FileBrowserEvent.ShowError(
                                UiText.Resource(
                                    Res.string.external_download_failed,
                                    arrayOf(item.name),
                                ),
                            ),
                        )
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Throwable) {
                eventChannel.send(
                    FileBrowserEvent.ShowError(
                        UiText.Resource(
                            Res.string.external_download_failed,
                            arrayOf(item.name),
                        ),
                    ),
                )
            }
        }
    }

    /**
     * W5' preview pivot — "Available offline" pins the file's ciphertext to
     * `files/download_cipher_cache/` via [DownloadRepository.queueDownload].
     * Same behavior as the pre-pivot Download: progress + failure surface in
     * the unified Sync feed (ADR-018), so a `Result.Failure` is swallowed
     * rather than raised as a browser snackbar (the Sync feed shows the failed
     * row with a Retry). A folder or item with no `currentVersionId` is not
     * pinnable, so the call is skipped (the sheet still closes).
     * `CancellationException` propagates so VM teardown cancels cleanly.
     */
    private fun onAvailableOfflineClick(item: Item) {
        dismissDialogs()
        if (item.type == FileType.FOLDER) return
        val versionId = item.currentVersionId ?: return
        viewModelScope.launch {
            try {
                // ARCH-001: the caller supplies the display name (we already have
                // the Item) so the downloads layer never reaches into the
                // file-management data layer to resolve it. Same for the version
                // number — the VM coordinates the versioning lookup (Unit 4).
                val versionNumber = resolveVersionNumber(item.id, versionId)
                downloadRepository.queueDownload(item.id, versionId, item.name, versionNumber)
                // Parity with Home / Recents: immediate "Downloading … for
                // offline" acknowledgement (Sync feed owns progress + failures).
                eventChannel.send(
                    FileBrowserEvent.ShowAvailableOfflineStartedSnackbar(item.name),
                )
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Throwable) {
                // Bug C — was swallowed silently; the Sync feed still surfaces the
                // failed row, but log so a stuck tap-path download is traceable.
                logger.warn(tag = "Downloads", message = "queueDownload threw for offline pin (fileId=${item.id})", throwable = e)
            }
        }
    }

    /**
     * Resolves the pinned version's display number (`v{N}`) for the Offline list,
     * coordinating with the versioning feature HERE (presentation) so the
     * downloads data layer stays decoupled from it. Cache-first; on a miss (the
     * file's version history was never opened, e.g. a directly-pinned image) it
     * refreshes the list once and retries. Null when still unresolved — the row
     * just renders without the version segment.
     */
    private suspend fun resolveVersionNumber(fileId: String, versionId: String): Int? {
        versionRepository.getCachedVersions(fileId)
            .firstOrNull { it.id == versionId }?.versionNumber?.let { return it }
        versionRepository.refreshVersions(fileId)
        return versionRepository.getCachedVersions(fileId)
            .firstOrNull { it.id == versionId }?.versionNumber
    }

    /**
     * #288 — "Remove from offline" counter-action: evict the cached ciphertext
     * (frees space; the offline badge drops on the next download-feed emission,
     * which flips the kebab row back to "Available offline"). Best-effort +
     * idempotent, mirroring `OfflineFilesViewModel.evict`.
     */
    private fun onRemoveOfflineClick(item: Item) {
        dismissDialogs()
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

    /**
     * Track D (ADR-020): download-gated external edit. Invoked from the
     * file-actions sheet's Edit row.
     *
     * Flow:
     *  1. Folders / items with no current version aren't editable — bail (the
     *     sheet already disables the row, this is belt-and-braces).
     *  2. Offline → surface a snackbar and bail: editing needs a fresh
     *     ciphertext if it isn't already cached, and the new version can't be
     *     uploaded offline (CLAUDE.md §Offline blocks all writes).
     *  3. If the file is already offline-available (a COMPLETED row in the
     *     downloads feed), go straight to [ExternalEditor.edit].
     *  4. Otherwise `queueDownload` and AWAIT completion (the progress already
     *     shows in the Sync feed per ADR-018) before editing. A FAILED row
     *     surfaces a download-failed snackbar and ends the gating.
     *
     * The whole flow runs in a single launched coroutine; `_state.update {}`
     * stays pure (only flips `editGatingItemId`). `CancellationException`
     * propagates so VM teardown cancels cleanly.
     */
    /**
     * AC-005-003: open the per-file Version History screen. Folder rows are
     * a no-op — the actions sheet hides the "Versions" entry for
     * `Kind=Folder`; the guard here defends against an unexpected dispatch.
     */
    private fun onShowVersionsClick(item: Item) {
        if (item.type == FileType.FOLDER) return
        dismissDialogs()
        viewModelScope.launch {
            eventChannel.send(
                FileBrowserEvent.NavigateToVersions(
                    itemId = item.id,
                    itemName = item.name,
                ),
            )
        }
    }

    /**
     * Issue #194 — **stages** [item] into [FileBrowserState.clipboardItem] per
     * the Figma `1173:5025` Copy → Paste here flow. Does NOT call the network.
     *
     * Compare PR #190 / Issue #149 behaviour (which is the regression site):
     * that implementation called `fileRepository.copyFile(..., parentId = null)`
     * synchronously here, landing every copy in the source folder with the
     * server-default "Copy of <name>". The user had no way to pick a
     * destination. The new contract is "stage now, paste later" — the paste is
     * what hits the network, with `parentId = state.currentFolder?.id` so the
     * user picks where the copy lands.
     *
     * Side effects:
     *  - Dismiss the actions sheet so the user immediately sees the floating
     *    **Paste here** button take its place (rendered by the screen when
     *    `state.clipboardItem != null`).
     *  - Issue #194 polish-1: stage-time Info snackbar so the user gets the
     *    same confirmation no matter which surface (Home / Recents / Files)
     *    the Copy was tapped from.
     */
    private fun onCopyClick(item: Item) {
        dismissDialogs()
        copyClipboard.stage(
            ClipboardItem(
                fileId = item.id,
                displayName = item.name,
                kind = item.type,
            ),
        )
        // The observeClipboard collector mirrors the singleton into
        // _state.clipboardItem on the next tick so the Paste here button
        // appears on this screen. Other screens (Home / Recents) ignore the
        // mirror — they don't render Paste here.
        viewModelScope.launch {
            eventChannel.send(
                FileBrowserEvent.ShowClipboardStagedSnackbar(displayName = item.name),
            )
        }
    }

    /**
     * Issue #194 — fire `POST /files/{clipboard.fileId}/copy` with
     * `parentId = state.currentFolder?.id`. Bound to the floating **Paste here**
     * button surfaced by [FileBrowserScreen] while [FileBrowserState.clipboardItem]
     * is armed. No-op when the clipboard is empty (defensive guard — the
     * button is hidden in that case).
     *
     * Auto-clears clipboard on success (both file and folder paths). On
     * failure the clipboard stays armed so the user can navigate elsewhere
     * and retry — DUPLICATE_NAME on paste-to-source-folder is the canonical
     * "wrong destination, try again" case (per Q5 in the issue body: let the
     * server reject; no client-side pre-validation).
     *
     * Outcome paths mirror PR #186's [CopyOutcome] fork — the only diff vs the
     * old immediate-fire `onCopyClick` is the source of `parentId` (now the
     * user-chosen current folder) and the clipboard side effects.
     */
    private fun onPasteHereClick() {
        // Read directly from the app-global singleton so a Copy fired from
        // Home / Recents that hasn't propagated through the mirror yet still
        // pastes correctly.
        val clipboard = copyClipboard.clipboard.value ?: return
        // Idempotent guard — if the user somehow re-triggers OnPasteHereClick
        // (e.g. via testTag-driven UI test) while a paste is already running,
        // do nothing rather than fire a second copyFile.
        if (_state.value.pasteInFlight) return
        val destinationParentId = _state.value.currentFolder?.id
        // Issue #194 polish-5: flip the flag synchronously so the screen
        // hides the Paste here pill BEFORE the API call begins — prevents
        // double-tap, matches the Figma frame 42 → 43 transition.
        _state.update { it.copy(pasteInFlight = true) }
        viewModelScope.launch {
            // Fire the generic "Copying…" inflight snackbar first. The
            // terminal success / error snackbar replaces it once copyFile
            // returns. For folder (202 async) sources, this remains the
            // last in-app snackbar — the Sync feed surfaces progress +
            // completion separately via the SSE OPERATION_* events.
            eventChannel.send(FileBrowserEvent.ShowCopyInflightSnackbar)
            fileRepository.copyFile(
                sourceFileId = clipboard.fileId,
                sourceVersionId = null,
                parentId = destinationParentId,
                name = null,
            )
                .onSuccess { outcome ->
                    // Clear clipboard + drop the inflight flag on either
                    // success branch — paste fired, user can re-Copy if they
                    // want to paste again elsewhere. Clearing the singleton
                    // also drains the local mirror via observeClipboard.
                    copyClipboard.clear()
                    _state.update { it.copy(pasteInFlight = false) }
                    when (outcome) {
                        is CopyOutcome.SyncFileCopy -> {
                            // No success snackbar (policy): the copied row
                            // appears in the list on its own
                            // (FileRepositoryImpl upserts to Room). The upfront
                            // "Copying…" inflight snackbar was the only cue
                            // needed.
                            _refreshSignal.emit(Unit)
                        }
                        is CopyOutcome.AsyncFolderCopy -> {
                            // No second snackbar here — the upfront inflight
                            // "Copying…" already informed the user. The Sync
                            // feed (ADR-018) is the canonical progress
                            // surface for the async 202 path.
                        }
                    }
                }
                .onFailure { error ->
                    // Drop the inflight flag so the Paste here pill re-appears
                    // and the user can retry (or × to clear). Clipboard is
                    // intentionally NOT cleared — the canonical
                    // DUPLICATE_NAME case is "user pasted into the source
                    // folder, try a different destination."
                    _state.update { it.copy(pasteInFlight = false) }
                    eventChannel.send(
                        FileBrowserEvent.ShowError(error.toDispatchedUiText()),
                    )
                }
        }
    }

    private fun onEditClick(item: Item) {
        if (item.type == FileType.FOLDER) return
        val versionId = item.currentVersionId ?: return
        // Issue #190 follow-up: offline edit is allowed on a downloaded file
        // (the cached envelope decrypts locally via PR #191; the save-back is
        // queued through BackgroundUploadScheduler which retries on network
        // failure). Bounce ONLY when offline AND not-downloaded — the
        // download-gating path below needs network to fetch the envelope.
        val isDownloadedNow = item.id in _state.value.downloadedFileIds
        if (_state.value.isOffline && !isDownloadedNow) {
            dismissDialogs()
            viewModelScope.launch {
                eventChannel.send(
                    FileBrowserEvent.ShowError(
                        UiText.Resource(Res.string.external_edit_offline_unavailable),
                    ),
                )
            }
            return
        }
        // Not-yet-downloaded files above the threshold pull bytes into the warm cache — confirm first.
        if (item.sizeBytes != null &&
            item.sizeBytes > EditPolicy.LARGE_EDIT_THRESHOLD_BYTES &&
            !isDownloadedNow
        ) {
            _state.update { it.copy(pendingLargeEditItem = item, selectedItem = null) }
            return
        }
        launchEdit(item, versionId)
    }

    /**
     * Confirm "Download to edit" — START the download (persistent pin), do NOT
     * open the editor. A large file is fetched explicitly via the same path as
     * "Available offline" (progress + failure surface in the Sync feed); once
     * it's local the user can edit it directly. We do not auto-launch the editor
     * here — the dialog is purely a download trigger.
     */
    private fun onConfirmLargeEditDownload() {
        val item = _state.value.pendingLargeEditItem ?: return
        val versionId = item.currentVersionId ?: run {
            _state.update { it.copy(pendingLargeEditItem = null) }
            return
        }
        _state.update { it.copy(pendingLargeEditItem = null) }
        viewModelScope.launch {
            try {
                val versionNumber = resolveVersionNumber(item.id, versionId)
                downloadRepository.queueDownload(item.id, versionId, item.name, versionNumber)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Throwable) {
                // Bug C — was swallowed silently; the Sync feed still surfaces the
                // failed row, but log so a stuck tap-path download is traceable.
                logger.warn(tag = "Downloads", message = "queueDownload threw for offline pin (fileId=${item.id})", throwable = e)
            }
        }
    }

    /** Cancel the large-file edit dialog without launching. */
    private fun onDismissLargeEditDialog() {
        _state.update { it.copy(pendingLargeEditItem = null, selectedItem = null) }
    }

    /** Shared launch path for the direct and large-file-confirm edit flows. */
    private fun launchEdit(item: Item, versionId: String) {
        // Guard against a double-tap firing two concurrent gating coroutines.
        if (_state.value.editGatingItemId == item.id) return
        _state.update { it.copy(editGatingItemId = item.id) }
        viewModelScope.launch {
            try {
                // Unit 5 / Defect 2: edit-open of a non-pinned file no longer
                // PERSISTENTLY pins it. The old download-gate (queueDownload +
                // awaitDownloadTerminal) minted a COMPLETED `downloads` row, so
                // merely editing put the file in the Offline list. We removed it:
                // ExternalEditCoordinator.resolvePlaintext already fetches to the
                // OS-evictable WARM cache (ADR-026 §2) when the SAF provider reads,
                // so edit-open works online without a downloads row. The explicit
                // "Available offline" action (onAvailableOfflineClick) stays the
                // only persistent-pin entry point; the offline guard above still
                // bounces an uncached file while offline.
                // mimeType / sizeBytes can be null on the Item; the editor needs
                // concrete values to resolve an app + split the ciphertext.
                // Fall back to an opaque binary type + 0 (the provider reads the
                // real plaintext size off the cached envelope when it opens).
                // Review S2: react to the launch result — a missing editor app
                // (NO_APP) or any other launch failure (FAILED) gets a snackbar
                // instead of silently clearing the gating.
                // Issue #275: external Edit (ACTION_EDIT) hands off to another
                // app and backgrounds Foldio. Raise the chooser-in-flight flag
                // immediately before the launch so AutoLockController skips the
                // re-lock on return; the one-shot clear in onForeground lowers
                // it (this is a fire-and-forget Intent with no result callback).
                chooserActivityCoordinator.onChooserLaunched()
                val result = externalEditor.edit(
                    fileId = item.id,
                    versionId = versionId,
                    displayName = item.name,
                    mimeType = item.mimeType ?: DEFAULT_EDIT_MIME_TYPE,
                    plaintextSize = item.sizeBytes ?: 0L,
                )
                if (result != EditLaunchResult.LAUNCHED) {
                    // No hand-off happened (NO_APP/FAILED) — the app never
                    // backgrounded, so the one-shot onForeground clear will never
                    // fire. Lower the flag now so a later real background still
                    // re-locks the vault (#279 review).
                    chooserActivityCoordinator.onChooserResultConsumed()
                }
                when (result) {
                    EditLaunchResult.LAUNCHED -> Unit // editor opened; nothing to show.
                    EditLaunchResult.NO_APP -> eventChannel.send(
                        FileBrowserEvent.ShowError(
                            UiText.Resource(Res.string.external_edit_no_app),
                        ),
                    )
                    EditLaunchResult.FAILED -> eventChannel.send(
                        FileBrowserEvent.ShowError(
                            UiText.Resource(Res.string.external_edit_failed, arrayOf(item.name)),
                        ),
                    )
                }
            } catch (e: Throwable) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                // The launch threw before any hand-off, so the app never
                // backgrounded — lower the chooser flag so a later real
                // background still re-locks the vault (review NOTE-001).
                chooserActivityCoordinator.onChooserResultConsumed()
                eventChannel.send(
                    FileBrowserEvent.ShowError(
                        UiText.Resource(Res.string.external_edit_failed, arrayOf(item.name)),
                    ),
                )
            } finally {
                // Close the gating affordance and the file-actions sheet: on
                // success the editor is now foreground; on failure the snackbar
                // carries the outcome. Guard on identity so a different item
                // selected during the await isn't clobbered.
                _state.update {
                    if (it.editGatingItemId == item.id) {
                        it.copy(editGatingItemId = null, selectedItem = null)
                    } else {
                        it
                    }
                }
            }
        }
    }

    /**
     * Issue 4 — tap-open of a non-editable kind (image / video / audio /
     * archive / unknown) opens a read-only external VIEWer. Mirrors
     * [onEditClick]'s offline guard (the viewer also needs the cached/warm
     * envelope; bounce only when offline AND not-downloaded) but routes to
     * [externalEditor.view] (ACTION_VIEW, no save-back). Large-file download
     * confirm is intentionally skipped: viewing only warms the OS-evictable
     * cache and never pins, and tap-to-preview should feel immediate.
     */
    private fun onViewClick(item: Item) {
        if (item.type == FileType.FOLDER) return
        val versionId = item.currentVersionId ?: return
        val isDownloadedNow = item.id in _state.value.downloadedFileIds
        if (_state.value.isOffline && !isDownloadedNow) {
            dismissDialogs()
            viewModelScope.launch {
                eventChannel.send(
                    FileBrowserEvent.ShowError(
                        UiText.Resource(Res.string.external_view_offline_unavailable),
                    ),
                )
            }
            return
        }
        launchView(item, versionId)
    }

    /** Read-only external-view launch path (Issue 4). Sibling to [launchEdit]. */
    private fun launchView(item: Item, versionId: String) {
        if (_state.value.editGatingItemId == item.id) return
        _state.update { it.copy(editGatingItemId = item.id) }
        viewModelScope.launch {
            try {
                // #275: ACTION_VIEW hands off + backgrounds Foldio; suppress the
                // auto-lock re-lock for this round-trip (one-shot clear on return).
                chooserActivityCoordinator.onChooserLaunched()
                val result = externalEditor.view(
                    fileId = item.id,
                    versionId = versionId,
                    displayName = item.name,
                    mimeType = item.mimeType ?: DEFAULT_EDIT_MIME_TYPE,
                    plaintextSize = item.sizeBytes ?: 0L,
                )
                if (result != ViewLaunchResult.LAUNCHED) {
                    chooserActivityCoordinator.onChooserResultConsumed()
                }
                when (result) {
                    ViewLaunchResult.LAUNCHED -> Unit // viewer opened; nothing to show.
                    ViewLaunchResult.NO_APP -> eventChannel.send(
                        FileBrowserEvent.ShowError(
                            UiText.Resource(Res.string.external_view_no_app),
                        ),
                    )
                    ViewLaunchResult.FAILED -> eventChannel.send(
                        FileBrowserEvent.ShowError(
                            UiText.Resource(Res.string.external_view_failed, arrayOf(item.name)),
                        ),
                    )
                }
            } catch (e: Throwable) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                // The launch threw before any hand-off, so the app never
                // backgrounded — lower the chooser flag so a later real
                // background still re-locks the vault (review NOTE-001).
                chooserActivityCoordinator.onChooserResultConsumed()
                eventChannel.send(
                    FileBrowserEvent.ShowError(
                        UiText.Resource(Res.string.external_view_failed, arrayOf(item.name)),
                    ),
                )
            } finally {
                _state.update {
                    if (it.editGatingItemId == item.id) {
                        it.copy(editGatingItemId = null, selectedItem = null)
                    } else {
                        it
                    }
                }
            }
        }
    }

    /**
     * Issue #190 follow-up: continuously mirror the set of COMPLETED-state
     * download rows into `state.downloadedFileIds` so the offline-Edit gate
     * in `FileContextMenu` can permit Edit on downloaded files while offline.
     *
     * Idempotent on the `observersStarted` guard; cancelled with the VM
     * scope. Re-keys the set whenever a download enters or leaves
     * COMPLETED.
     */
    private fun observeDownloadedFiles() {
        combine(
            downloadRepository.observeDownloads(),
            conflictRepository.observeConflicts(),
            // #281: pinned files refreshing to a new version — their `downloads`
            // row stays COMPLETED, so this is the only source that sees the refresh.
            downloadRepository.observeRefreshingFileIds(),
            // #280: new-version uploads of existing files → Uploading / Failed badge.
            uploadRepository.observeUploadsByFileId(),
            // Align with Home/Recents: the pinned (offline-available) set drives
            // the offline dot directly, not only inferred from COMPLETED download
            // rows — so Files shows the same per-item badge those screens do.
            fileRepository.observeOfflineAvailableItems(OFFLINE_AVAILABLE_BADGE_LIMIT),
        ) { statuses, conflicts, refreshingIds, uploadActivity, offlineItems ->
            val completedIds = statuses.asSequence()
                .filter { it.state == DownloadState.COMPLETED }
                .map { it.fileId }
                .toSet()

            // #274 review: the badge-priority projection lives in ONE place
            // ([buildItemSyncStatusMap]); this VM keeps only the thin repo wiring.
            val syncStatusByItemId = buildItemSyncStatusMap(
                offlineAvailableIds = offlineItems.map { it.id }.toSet(),
                downloadFacetById = statuses.associate { it.fileId to it.state.toDownloadFacet() },
                conflictFileIds = conflicts.map { it.fileId }.toSet(),
                refreshingFileIds = refreshingIds,
                uploadingFileIds = uploadActivity.filterValues { it == UploadActivityStatus.Uploading }.keys,
                failedUploadFileIds = uploadActivity.filterValues { it == UploadActivityStatus.Failed }.keys,
            )
            completedIds to syncStatusByItemId
        }
            .distinctUntilChanged()
            .onEach { (ids, syncStatusByItemId) ->
                _state.update {
                    it.copy(
                        downloadedFileIds = ids,
                        syncStatusByItemId = syncStatusByItemId,
                    )
                }
            }
            .launchIn(viewModelScope)
    }

    /**
     * Issue #194 (scope correction): mirror the app-global [CopyClipboard]
     * into [FileBrowserState.clipboardItem] so the screen's existing wire-up
     * (which reads `state.clipboardItem != null` to swap the FAB → Paste here
     * button) continues to work whether the Copy was fired here, from Home,
     * or from Recents. Coalesced via StateFlow contract — no extra
     * `distinctUntilChanged` needed.
     */
    private fun observeClipboard() {
        copyClipboard.clipboard
            .onEach { entry ->
                _state.update { it.copy(clipboardItem = entry) }
            }
            .launchIn(viewModelScope)
    }

    /**
     * UPG-002-027 + external-review (fix-loop-1b): route by selection size.
     * At-or-below [FileRepository.BATCH_SYNC_THRESHOLD] (= 100) we block-and-refresh
     * via the sync endpoint, which the server hard-caps at 100 via `@Valid`.
     * Above the threshold we route to the async endpoint, which the backend
     * intentionally does NOT cap (the async path is the cap-bypass route by design);
     * the operation runs server-side and we drive UI via SSE
     * `OPERATION_PROGRESS` / `OPERATION_COMPLETED` / `OPERATION_FAILED`.
     *
     * No client-side >100 rejection — async is the path for large batches.
     */
    private fun batchDelete() {
        val ids = _state.value.selectedIds.toList()
        if (ids.isEmpty()) return
        // Always use the async server endpoint regardless of size — the sync
        // variant blocks the request thread on the server for the entire
        // batch (S3 deletes serially) which through ngrok / mobile data
        // routinely exceeds the Ktor request timeout. The async path
        // returns an operationId immediately and the SSE handler picks up
        // OPERATION_PROGRESS / OPERATION_COMPLETED / OPERATION_FAILED to
        // drive the progress UI + final refresh.
        viewModelScope.launch {
            fileRepository.batchDeleteAsync(ids)
                .onSuccess { _ ->
                    _state.update {
                        it.copy(
                            isSelectionMode = false,
                            selectedIds = emptySet(),
                            batchDeleteRetryIds = emptyList(),
                        )
                    }
                    // Optimistic in-flight snackbar — list catches up via
                    // SSE ITEM_DELETED events as the server processes each
                    // item. No second snackbar on completion (would be
                    // redundant with the list visibly emptying).
                    eventChannel.send(
                        FileBrowserEvent.ShowDeleteInflightSnackbar(count = ids.size),
                    )
                }
                .onFailure { error ->
                    // Enqueue failed (network / auth) — preserve selection
                    // so the user can retry. SSE OPERATION_FAILED handles
                    // server-side failures separately.
                    _state.update { it.copy(batchDeleteRetryIds = ids) }
                    eventChannel.send(FileBrowserEvent.ShowError(error.toDispatchedUiText()))
                }
        }
    }

    private fun batchMove(targetParentId: String?) {
        val ids = _state.value.selectedIds.toList()
        if (ids.isEmpty()) return
        // Always use the async server endpoint — same rationale as
        // batchDelete: sync server-blocking moves through ngrok / mobile
        // exceed the Ktor request timeout for batches of any non-trivial
        // size. The SSE handler drives the progress + completion UI.
        viewModelScope.launch {
            // Resolve the destination folder name for the optimistic
            // snackbar. `null` target = root (use the localised label);
            // non-null = best-effort DAO lookup, fall back to a generic
            // "destination" string if the folder isn't cached locally.
            val targetName = resolveMoveTargetName(targetParentId)
            fileRepository.batchMoveAsync(ids, targetParentId)
                .onSuccess { _ ->
                    _state.update {
                        it.copy(
                            isSelectionMode = false,
                            selectedIds = emptySet(),
                            batchMoveRetryItemIds = emptyList(),
                            batchMoveRetryTarget = null,
                        )
                    }
                    eventChannel.send(
                        FileBrowserEvent.ShowMoveInflightSnackbar(
                            count = ids.size,
                            targetFolderName = targetName,
                        ),
                    )
                }
                .onFailure { error ->
                    // Enqueue failed (network / auth) — preserve selection
                    // + target so retry works. UPG-014 ARCH-001 fix: empty
                    // string = root-move target, null = no pending retry.
                    _state.update {
                        it.copy(
                            batchMoveRetryItemIds = ids,
                            batchMoveRetryTarget = targetParentId ?: "",
                        )
                    }
                    eventChannel.send(FileBrowserEvent.ShowError(error.toDispatchedUiText()))
                }
        }
    }

    /**
     * Resolves a destination folder name for the move in-flight snackbar
     * copy as a [UiText] — the actual `stringResource` resolution happens in
     * the UI layer (HomeNavGraph), not here. Order of preference:
     *  1. `null` target → [UiText.Resource] for the localised "root" label.
     *  2. Current state's `currentFolder` if it matches (cheapest hit) →
     *     [UiText.DynamicString].
     *  3. `fileRepository.getItem(id)` DAO/HTTP fall-through →
     *     [UiText.DynamicString].
     *  4. [UiText.Resource] generic-destination fallback (defensive; should
     *     never trigger because the picker can only return ids of folders it
     *     just showed the user).
     */
    private suspend fun resolveMoveTargetName(targetParentId: String?): UiText {
        if (targetParentId == null) {
            return UiText.Resource(Res.string.files_batch_move_target_root)
        }
        _state.value.currentFolder
            ?.takeIf { it.id == targetParentId }
            ?.let { return UiText.DynamicString(it.name) }
        return when (val r = fileRepository.getItem(targetParentId)) {
            is Result.Success -> UiText.DynamicString(r.data.name)
            is Result.Failure -> UiText.Resource(Res.string.files_batch_move_target_fallback)
        }
    }

    // -----------------------------------------------------------------
    // R5.2a — upload flow (FAB → OS picker → UploadRepository.upload)
    // -----------------------------------------------------------------

    /**
     * R5.2a: result of the OS file picker delivered by
     * [FileBrowserAction.PickerResult]. Routes by [PickResult] variant:
     *  - [PickResult.Cancelled] is a neutral user action — no event emitted
     *    (AC-R5-2a-007 / AC-R5-2a-020).
     *  - [PickResult.Unreadable] emits an `UploadFailed` snackbar event with
     *    the mapped `SourceUnreadable` UiText (AC-R5-2a-021).
     *  - [PickResult.Picked] kicks off [startUpload] with the current
     *    folder id as parent (AC-R5-2a-013).
     */
    private fun onPickerResult(result: PickResult) {
        // Issue #260: the app-initiated chooser round-trip is over — clear the
        // flag so subsequent real backgrounds re-lock normally. Runs for every
        // terminal PickResult variant, including Cancelled.
        chooserActivityCoordinator.onChooserResultConsumed()
        when (result) {
            PickResult.Cancelled -> Unit
            is PickResult.Unreadable -> {
                val reason = UploadError.SourceUnreadable(detail = result.message)
                    .toUploadUiText()
                if (reason != null) {
                    viewModelScope.launch {
                        uploadEventChannel.send(
                            FileBrowserUploadEvent.UploadFailed(
                                displayName = "",
                                reason = reason,
                            ),
                        )
                    }
                }
            }
            is PickResult.Picked -> {
                val parentId = _state.value.currentFolder?.id
                startUpload(picked = result.file, parentId = parentId)
            }
            is PickResult.PickedBatch -> onPickedBatch(result.files)
            is PickResult.BatchTooLarge -> {
                // AC-R5-2d-044: precise snackbar copy carrying both the
                // picked count and the configured cap so the user knows
                // exactly how many to remove. Reuses the upload-event
                // channel so the snackbar surface (FoldioSnackbar) is
                // identical to other upload failures — saves wiring a
                // second host.
                viewModelScope.launch {
                    uploadEventChannel.send(
                        FileBrowserUploadEvent.UploadFailed(
                            displayName = "",
                            reason = UiText.Resource(
                                id = Res.string.batch_upload_too_large_template,
                                args = arrayOf(result.picked, result.max),
                            ),
                        ),
                    )
                }
            }
        }
    }

    /**
     * R5.2a: invoked when the user taps "Retry" on the upload-error snackbar.
     * Re-runs the upload pipeline with the previously-picked file. No-op when
     * there is no prior attempt to retry (snackbar should not be visible in
     * that case).
     */
    private fun retryLastUpload() {
        val attempt = _state.value.lastUploadAttempt ?: return
        startUpload(picked = attempt.picked, parentId = attempt.parentId)
    }

    /**
     * R5.2c — enqueue-and-return upload kickoff. The pipeline is now:
     *
     *  1. Build a [com.plcoding.foldio.upload.domain.SourceFile] from the
     *     picked reference.
     *  2. Call [UploadRepository.upload] — which encrypts to a temp cipher
     *     blob, opens the session via `/uploads/initiate`, persists a
     *     `PendingUploadEntity`, enqueues the platform Worker / BGTask, and
     *     returns the server-issued `uploadId` IMMEDIATELY (per the
     *     enqueue-and-return contract documented on
     *     [UploadRepository.upload]).
     *  3. Fire `UploadStarted` for the in-foreground snackbar IMMEDIATELY
     *     after the source opens — before [UploadRepository.upload]'s
     *     inline encryption pass + `/uploads/initiate` round-trip, which
     *     together take 1-3s for a 10-50MB file. Synchronous failures
     *     (VaultLocked, initiate 4xx) fire UploadFailed which dismisses
     *     and replaces the Started snackbar in HomeNavGraph.
     *  4. Close the source — the Worker re-opens ciphertext from
     *     `PendingUploadEntity.temporaryCipherFilePath`; the SourceFile
     *     handle is not needed across the Worker run.
     *  5. The matching terminal snackbar (`UploadCompleted` /
     *     `UploadFailed`) fires from [observeUploadTerminalEvents] when the
     *     Worker reaches a terminal state (Android only — iOS is a stub
     *     until the BGTask progress bridge ships).
     *
     * Snapshots the attempt into [FileBrowserState.lastUploadAttempt] so
     * the error-snackbar Retry can re-fire without re-prompting the OS
     * picker. The snapshot is cleared on terminal `Completed` (see
     * [observeUploadTerminalEvents]) so a successful upload doesn't leave
     * stale retry state behind.
     */
    /**
     * #299 — if [error] is a `409 STORAGE_QUOTA_EXCEEDED` carrying `details`,
     * raise the GLOBAL recovery overlay via [QuotaRecoverySignal] (so it shows
     * even if the user navigated away from Files after kicking off the upload)
     * and return `true` so the caller suppresses its generic `UploadFailed`
     * snackbar. Returns `false` for any other error — and for a quota error
     * WITHOUT `details` (nothing to drive the dialog with), so the caller falls
     * back to the existing snackbar copy.
     */
    private fun maybeShowQuotaRecovery(error: UploadError): Boolean {
        val details = (error as? UploadError.StorageQuotaExceeded)?.details ?: return false
        quotaRecoverySignal.show(details)
        return true
    }

    private fun startUpload(picked: PickedFile, parentId: String?) {
        _state.update {
            it.copy(lastUploadAttempt = UploadAttempt(picked = picked, parentId = parentId))
        }
        viewModelScope.launch {
            performUpload(
                picked = picked,
                parentId = parentId,
                baseVersionId = null,
                existingFileId = null,
            )
        }
    }

    /**
     * Single upload entry point shared by the new-file path ([startUpload]) and
     * the name-collision resolutions ([onReplaceCollision] / [onKeepBothCollision]).
     * Centralising it means EVERY path gets the same failure handling — the
     * `409 FILE_DUPLICATE_NAME` → dialog branch, the #299 quota-recovery overlay,
     * and the generic `UploadFailed` snackbar — and the `source.close()` cleanup.
     *
     * - [baseVersionId] + [existingFileId] are set for **Replace** (upload a new
     *   version of the existing file). Replace MUST pass a non-null [baseVersionId]
     *   (the server rejects an existing-file `/complete` that omits it with
     *   `400 INVALID_COMPLETE_REQUEST`); the caller guarantees this.
     * - [displayNameOverride] is set for **Keep both** — the picked source is
     *   wrapped in [RenamedSourceFile] so it uploads under `name (1).ext`.
     */
    private suspend fun performUpload(
        picked: PickedFile,
        parentId: String?,
        baseVersionId: String?,
        existingFileId: String?,
        displayNameOverride: String? = null,
    ) {
        sourceFileFactory.create(picked)
            .onFailure { error ->
                error.toUploadUiText()?.let { reason ->
                    uploadEventChannel.send(
                        FileBrowserUploadEvent.UploadFailed(
                            displayName = displayNameOverride ?: picked.displayName,
                            reason = reason,
                        ),
                    )
                }
            }
            .onSuccess { source ->
                val effectiveSource =
                    if (displayNameOverride != null) {
                        RenamedSourceFile(source, displayNameOverride)
                    } else {
                        source
                    }
                val effectiveName = displayNameOverride ?: picked.displayName
                // Fire `UploadStarted` BEFORE upload() so the "Uploading…"
                // snackbar appears immediately, not 1-3s later after the inline
                // encryption pass + /uploads/initiate round-trip. On a
                // DuplicateName 409 the dialog replaces it; on other failures
                // the UploadFailed snackbar dismisses + replaces it.
                uploadEventChannel.send(
                    FileBrowserUploadEvent.UploadStarted(effectiveName),
                )
                try {
                    uploadRepository.upload(
                        source = effectiveSource,
                        parentId = parentId,
                        baseVersionId = baseVersionId,
                        keepBothToken = null,
                        existingFileId = existingFileId,
                    )
                        .onFailure { error ->
                            when {
                                // Server-authoritative name collision — surface
                                // the Replace / Keep both / Skip dialog instead
                                // of a snackbar. May recur (a keep-both guess
                                // that still collides) → dialog simply re-opens.
                                error is UploadError.DuplicateName ->
                                    showCollisionDialog(picked, parentId, error)
                                // #299 — a quota 409 with `details` opens the
                                // recovery overlay instead of a snackbar.
                                maybeShowQuotaRecovery(error) -> Unit
                                else -> error.toUploadUiText()?.let { reason ->
                                    uploadEventChannel.send(
                                        FileBrowserUploadEvent.UploadFailed(
                                            displayName = effectiveName,
                                            reason = reason,
                                        ),
                                    )
                                }
                            }
                        }
                } finally {
                    effectiveSource.close()
                }
            }
    }

    private fun showCollisionDialog(
        picked: PickedFile,
        parentId: String?,
        error: UploadError.DuplicateName,
    ) {
        pendingCollision = PendingCollision(picked = picked, parentId = parentId, error = error)
        val name = error.existingName ?: picked.displayName
        _state.update {
            it.copy(
                nameCollision = NameCollisionUi(
                    existingName = name,
                    existingExtension = name.substringAfterLast('.', "").ifBlank { null },
                    sizeLabel = error.sizeBytes?.let { bytes -> formatFileSize(bytes) },
                ),
            )
        }
    }

    private fun clearNameCollision() {
        pendingCollision = null
        _state.update { it.copy(nameCollision = null) }
    }

    /**
     * Replace = upload the picked file as a NEW VERSION of the existing file.
     * Resolves a non-null `baseVersionId` (server payload, else local cache) and
     * NEVER starts an existing-file upload without one — that combination hits
     * `400 INVALID_COMPLETE_REQUEST` at `/complete`.
     */
    private fun onReplaceCollision() {
        val pending = pendingCollision ?: return
        clearNameCollision()
        viewModelScope.launch {
            val baseVersionId = pending.error.currentVersionId
                ?: fileRepository.getCachedItem(pending.error.existingFileId)?.currentVersionId
            if (baseVersionId == null) {
                // Cannot do an existing-file upload without a head version id.
                UploadError.FatalUploadProtocol.toUploadUiText()?.let { reason ->
                    uploadEventChannel.send(
                        FileBrowserUploadEvent.UploadFailed(
                            displayName = pending.error.existingName ?: pending.picked.displayName,
                            reason = reason,
                        ),
                    )
                }
                return@launch
            }
            performUpload(
                picked = pending.picked,
                parentId = pending.parentId,
                baseVersionId = baseVersionId,
                existingFileId = pending.error.existingFileId,
            )
        }
    }

    /**
     * Keep both = upload as a brand-new file under the next free `name (n).ext`.
     * The candidate is computed from the local folder listing (best-effort); the
     * server `409 FILE_DUPLICATE_NAME` remains the authoritative guard, so a
     * stale-cache collision just re-opens the dialog.
     */
    private fun onKeepBothCollision() {
        val pending = pendingCollision ?: return
        clearNameCollision()
        viewModelScope.launch {
            val desired = pending.error.existingName ?: pending.picked.displayName
            // ALL cached children (files + folders), not folders-only. Seed the
            // taken set with `desired` itself: the server already told us it
            // collides, so the candidate MUST differ — otherwise keep-both would
            // re-upload the same name and the dialog loops forever.
            val existingNames = fileRepository.getCachedChildren(pending.parentId)
                .map { it.name }
                .toSet() + desired
            val newName = nextAvailableName(desired, existingNames)
            performUpload(
                picked = pending.picked,
                parentId = pending.parentId,
                baseVersionId = null,
                existingFileId = null,
                displayNameOverride = newName,
            )
        }
    }

    /**
     * R5.2c — collect Worker / BGTask terminal events and dispatch the
     * matching snackbar.
     *
     * [UploadProgressObserver] is backed by
     * `WorkManager.getWorkInfosByTagFlow` on Android and is an inert stub
     * on iOS (`emptyFlow()`) — see `UploadProgressObserver.ios.kt`. On a
     * successful Worker completion we also clear [UploadAttempt] so a
     * follow-up failure on a NEW upload doesn't replay a stale Retry
     * against the previously-completed file, and poke [_refreshSignal] so
     * any storage-usage / list-cache refresh tied to upload completion
     * runs.
     *
     * On failure, the observer's [UploadTerminalEvent.Failed.error] may be
     * `null` if the Worker died abnormally (CANCELLED state, or pre-R5.2d
     * Worker that didn't publish an errorKey on `Result.failure`
     * outputData). In that case we fall back to a generic snackbar copy
     * — the R5.2d / W8 progress sheet will wire structured failure
     * reasons.
     */
    /**
     * R5.2d — multi-file pick handler.
     *
     * Routes by batch cardinality per AC-R5-2d-045:
     *  - **size == 0** — should not happen (the picker contracts `Cancelled`
     *    for empty selections per AC-R5-2d-012 / -017). Defensively no-op.
     *  - **size == 1** — degenerate batch. Delegates to the R5.2a single-file
     *    [startUpload] path so the user sees the existing
     *    `UploadStarted` → `UploadCompleted` / `UploadFailed` snackbar
     *    sequence; the `BatchUploadProgressSheet` stays hidden.
     *  - **size > 1** — true batch. Opens all `SourceFile`s sequentially,
     *    calls [UploadRepository.uploadBatch], then seeds the aggregator
     *    with the returned uploadIds paired with the picked displayNames.
     *    Any source that fails to open is recorded as a synthetic failed
     *    seed so the user can see "we tried but couldn't read this one"
     *    instead of a silently-shorter row list.
     *
     * The `parentId` is snapshotted at handler-entry time per AC-R5-2d-043 —
     * a user navigating between pick and the result delivery still uploads
     * into the folder they were in when they tapped the FAB. (The handler
     * is invoked synchronously from the picker's Compose callback so the
     * race window is sub-frame; this is belt-and-braces.)
     */
    private fun onPickedBatch(files: List<PickedFile>) {
        when (files.size) {
            0 -> Unit
            1 -> {
                val picked = files.single()
                val parentId = _state.value.currentFolder?.id
                startUpload(picked = picked, parentId = parentId)
            }
            else -> {
                val parentId = _state.value.currentFolder?.id
                val pickedList = files.toList()
                viewModelScope.launch {
                    enqueueBatchUpload(pickedList, parentId)
                }
            }
        }
    }

    /**
     * R5.2d — open each picked file via [sourceFileFactory], call
     * [UploadRepository.uploadBatch], then seed the aggregator. Per
     * AC-R5-2d-026/-027 a successful enqueue of 2+ rows flips
     * `BatchUploadState.isVisible` to true; the sheet renders immediately
     * with all rows in `Queued`.
     *
     * Sources that fail to open at the factory layer are NOT sent to the
     * repository — they would never get a Worker terminal event. Instead we
     * surface a synthetic seed in `Failed` status (via
     * [BatchUploadAggregator.markRowFailed]) so the user sees a row they
     * can dismiss or remove.
     *
     * If the repository's batch call returns `Result.Failure` (every source
     * failed — typically `VaultLocked`), we surface a single
     * [FileBrowserUploadEvent.UploadFailed] so the user has at least one
     * actionable signal; the sheet does not render because no rows seeded.
     */
    private suspend fun enqueueBatchUpload(
        files: List<PickedFile>,
        parentId: String?,
    ) {
        // Open all sources up-front so the order of (uploadId ↔ displayName)
        // mapping is stable. If a source fails to open, record it as a
        // failed seed but keep iterating — siblings are not affected.
        val openedSources = mutableListOf<OpenedSource>()
        val openFailures = mutableListOf<PickedFile>()
        for (picked in files) {
            when (val r = sourceFileFactory.create(picked)) {
                is Result.Success -> openedSources += OpenedSource(picked, r.data)
                is Result.Failure -> openFailures += picked
            }
        }
        if (openedSources.isEmpty()) {
            // Every source failed to open — fall back to a single error
            // snackbar; the sheet doesn't render.
            uploadEventChannel.send(
                FileBrowserUploadEvent.UploadFailed(
                    displayName = files.first().displayName,
                    reason = UiText.Resource(Res.string.snackbar_upload_failed_unknown),
                ),
            )
            return
        }
        // Open the sheet immediately so the user gets visual feedback the
        // moment they confirm the multi-pick — without this the sheet only
        // appears AFTER uploadBatch finishes serially encrypting +
        // initiating all sources, which can take several seconds for 9
        // files (user-reported lag). Rows stream in via the
        // onEachEnqueued callback below as each source completes
        // /uploads/initiate.
        batchUploadAggregator.beginBatch(expectedTotal = openedSources.size)
        val result = try {
            uploadRepository.uploadBatch(
                sources = openedSources.map { it.source },
                parentId = parentId,
                onEachEnqueued = { entry ->
                    batchUploadAggregator.addRow(
                        BatchUploadSeed(entry.uploadId, entry.displayName),
                    )
                },
            )
        } finally {
            // Sources are consumed by the encryption pass inside
            // uploadBatch; close immediately after to release file handles.
            openedSources.forEach { runCatching { it.source.close() } }
        }
        when (result) {
            is Result.Success -> {
                // Rows were already added incrementally via the
                // onEachEnqueued callback above; no startBatch needed
                // here. Source-open failures are surfaced as a snackbar
                // (the sheet renders only the successfully-enqueued rows).
                if (openFailures.isNotEmpty()) {
                    uploadEventChannel.send(
                        FileBrowserUploadEvent.UploadFailed(
                            displayName = openFailures.first().displayName,
                            reason = UiText.Resource(Res.string.snackbar_upload_failed_unknown),
                        ),
                    )
                }
            }
            is Result.Failure -> {
                // Every source failed — close the sheet we opened
                // eagerly via beginBatch above; the snackbar carries the
                // user-facing error instead.
                batchUploadAggregator.dismiss()
                // #299 — a quota 409 with `details` opens the recovery
                // overlay instead of the generic snackbar.
                if (!maybeShowQuotaRecovery(result.error)) {
                    val reason = result.error.toUploadUiText()
                        ?: UiText.Resource(Res.string.snackbar_upload_failed_unknown)
                    uploadEventChannel.send(
                        FileBrowserUploadEvent.UploadFailed(
                            displayName = openedSources.first().picked.displayName,
                            reason = reason,
                        ),
                    )
                }
            }
        }
    }

    /**
     * R5.2d — Cancel-All action handler. AC-R5-2d-048: cancels every active
     * uploadId in the current batch via [UploadRepository.cancelAllUploads],
     * then hides the sheet. The cancel call is best-effort; failures are
     * intentionally swallowed (matches the logout cancel-all contract).
     */
    private fun cancelAllBatchUploads() {
        viewModelScope.launch {
            try {
                uploadRepository.cancelAllUploads()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Throwable) {
                // best-effort, matches UploadRepository.cancelAllUploads KDoc
            }
            batchUploadAggregator.dismiss()
        }
    }

    /**
     * R5.2d — per-row Cancel action handler. AC-R5-2d-047: cancels ONLY
     * the targeted Worker; sibling Workers continue. The aggregator marks
     * the row as `Failed` after the cancel completes — there is no separate
     * "user-cancelled" status today (a future Cancelled status can be
     * added without breaking the contract; design cache §2 notes Done /
     * Failed are the only terminal kinds).
     */
    private fun cancelBatchUploadRow(uploadId: String) {
        viewModelScope.launch {
            try {
                uploadRepository.cancel(uploadId)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Throwable) {
                // best-effort
            }
            // Drive the row to a terminal Failed state in the sheet so the
            // user sees the cancel landed even before any platform Worker
            // terminal event arrives.
            batchUploadAggregator.markRowFailed(uploadId, UploadError.PickerCancelled)
        }
    }

    /**
     * R5.2d — per-row Retry action handler. AC-R5-2d-046: re-enqueue ONLY
     * the failed uploadId by calling [UploadRepository.resume] (which
     * re-uses the existing `PendingUploadEntity` row + temp cipher blob — no
     * re-encryption). The aggregator immediately moves the row back to
     * `Queued` so the user gets visual feedback; subsequent Worker progress
     * / terminal events drive it forward.
     */
    private fun retryBatchUploadRow(uploadId: String) {
        // AC-R5-2d-046: Retry re-runs the existing `PendingUploadEntity` row
        // — its temp cipher blob is the canonical encrypted payload, so no
        // re-encryption happens. We use [UploadRepository.resume] which
        // reads the master key from the foreground [MasterKeyVault] and
        // streams the remaining chunks. The Worker-driven [resumeUpload]
        // is the wrong fit here because it requires the master key as a
        // parameter (sourced from [WorkerMasterKeyProvider]) and lives in
        // the Worker process — neither is available from a foreground
        // user-tap handler.
        //
        // If the underlying row was already deleted (e.g. earlier explicit
        // Cancel cleared `pending_uploads`), [resume] returns
        // [UploadError.SessionExpired] and the row stays Failed on the
        // next terminal event tick.
        //
        // No optimistic UI: the aggregator's `onProgress` is sticky on
        // Failed (it cannot move backward into Uploading). The next
        // terminal event from `UploadProgressObserver` updates the row;
        // if no event arrives quickly, the Failed row continues to render
        // until the user dismisses. A future iteration can extend the
        // aggregator with a `markRowRetrying` helper if the UX feedback
        // gap becomes noticeable in practice.
        viewModelScope.launch {
            // The result is consumed solely via the terminal-event observer
            // — there is nothing meaningful to do with an inline failure
            // here that the observer won't surface as `UploadFailed`.
            uploadRepository.resume(uploadId)
        }
    }

    private fun observeUploadTerminalEvents() {
        uploadProgressObserver.observe()
            .onEach { event ->
                // Snackbar dispatch is single-file ONLY. Files that belong to a
                // batch are already owned by the global ops pill
                // (GlobalBatchUploadSheetHost, App.kt) + per-Worker notification.
                // Emitting a per-file terminal snackbar for them stacked N deep
                // and serialized over the FAB (the upload "storm"); gate on
                // aggregator membership so batch ids are suppressed here.
                val isBatchMember =
                    batchUploadAggregator.state.value.rows.containsKey(event.uploadId)
                when (event) {
                    is UploadTerminalEvent.Completed -> {
                        // No success snackbar (policy): the uploaded row appears
                        // in the list on its own. Just clear retry state +
                        // refresh.
                        _state.update { it.copy(lastUploadAttempt = null) }
                        // rename "Replace" migrate: the renamed file's content is
                        // now a new version of the existing file — remove the
                        // now-redundant renamed file once the migration completes.
                        pendingMigrationDeletes.remove(event.uploadId)?.let { migratedItemId ->
                            fileRepository.deleteItem(migratedItemId)
                        }
                        _refreshSignal.emit(Unit)
                    }
                    is UploadTerminalEvent.Failed -> {
                        // Migration upload failed — keep the renamed file (no data loss).
                        pendingMigrationDeletes.remove(event.uploadId)
                        if (!isBatchMember) {
                            val reason = event.error?.toUploadUiText()
                                ?: UiText.Resource(Res.string.snackbar_upload_failed_unknown)
                            uploadEventChannel.send(
                                FileBrowserUploadEvent.UploadFailed(
                                    displayName = event.displayName,
                                    reason = reason,
                                ),
                            )
                        }
                    }
                }
            }
            .launchIn(viewModelScope)
    }

    /**
     * R5.2d fix-loop — server-emitted ITEM_CREATED SSE → list refresh.
     * The Worker terminal event already triggers a refresh, but a Worker
     * that SUCCEEDED while the app was killed (or quickly across a
     * configuration change) gets silently suppressed by the
     * first-emission-flush in `WorkManagerUploadProgressSource` — the user
     * would otherwise have to pull-to-refresh to see the just-uploaded
     * file. Listening to ITEM_CREATED is the authoritative server-side
     * signal independent of Worker liveness.
     *
     * Scoped to the current folder: only refresh when the created item's
     * `parentId` matches the folder the user is currently viewing. Items
     * created in other folders update Room via the existing
     * [SyncEventDispatcher.invalidate] path; we only need to poke the
     * Paging source for the visible folder.
     */
    private fun observeItemCreatedSyncEvents() {
        syncRepository.events
            .onEach { event ->
                if (event !is SyncEvent.ItemCreated) return@onEach
                if (event.parentId != _state.value.currentFolder?.id) return@onEach
                _refreshSignal.emit(Unit)
            }
            .launchIn(viewModelScope)
    }

    private companion object {
        // AC-006-101 happy-path auto-hide: once we hit SYNCED, the pill stays
        // visible long enough to be readable, then fades so the UI goes quiet.
        val SYNC_PILL_AUTO_HIDE_DELAY = 3.seconds

        // Bridge brief screen-leave/return cycles (e.g. dialogs, configuration
        // changes) without re-running `onStart` and re-issuing the storage-usage
        // fetch. Matches the canonical kmp-screen pattern.
        const val SUBSCRIPTION_TIMEOUT_MS = 5_000L

        // Track D (ADR-020): editor MIME fallback when the Item carries no type
        // (e.g. an item synced before metadata was populated). The OS resolves
        // an ACTION_EDIT chooser against this opaque binary type.
        const val DEFAULT_EDIT_MIME_TYPE = "application/octet-stream"

        // Cycle/runaway guard for the local breadcrumb parent-chain walk.
        const val MAX_BREADCRUMB_DEPTH = 64

        // Upper bound for the offline-available (pinned) set that feeds the
        // per-item dot. Pinned files are an explicitly-chosen, small set; this
        // ceiling just bounds the query (mirrors Home/Recents' limited observe).
        const val OFFLINE_AVAILABLE_BADGE_LIMIT = 1_000
    }
}

/**
 * Pairs a [PickedFile] with its successfully-opened [SourceFile] so the
 * batch-upload loop in [FileBrowserViewModel.enqueueBatchUpload] keeps the
 * `(uploadId ↔ displayName)` mapping stable even when some siblings fail to
 * open. Top-level (not function-local) so the type is nameable and reusable.
 */
private data class OpenedSource(val picked: PickedFile, val source: SourceFile)

/**
 * VM-private snapshot backing the upload name-collision dialog: the picked
 * source to re-upload plus the server `409 FILE_DUPLICATE_NAME` payload (which
 * carries the existing file's id + head version for the Replace path).
 */
private data class PendingCollision(
    val picked: PickedFile,
    val parentId: String?,
    val error: UploadError.DuplicateName,
)

/**
 * VM-private context backing the RENAME name-collision dialog: the item being
 * renamed, the desired (colliding) name, and the colliding item's id (for the
 * Replace = delete-then-rename path).
 */
private data class PendingRenameCollision(
    val itemId: String,
    val parentId: String?,
    val currentVersionId: String?,
    val desiredName: String,
    val existingFileId: String?,
    // The existing colliding file's head version — the OCC base for the
    // migrate-Replace new-version upload.
    val existingCurrentVersionId: String?,
)
