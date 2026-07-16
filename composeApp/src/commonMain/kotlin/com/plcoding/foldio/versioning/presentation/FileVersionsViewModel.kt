package com.plcoding.foldio.versioning.presentation

import com.plcoding.foldio.core.logging.FoldioLogger
import com.plcoding.foldio.core.logging.NoOpFoldioLogger

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.plcoding.foldio.core.data.network.NetworkObserver
import com.plcoding.foldio.core.designsystem.components.FoldioSnackbarKind
import com.plcoding.foldio.core.designsystem.components.FoldioVersionState
import com.plcoding.foldio.core.designsystem.components.VersionDeviceKind
import com.plcoding.foldio.core.domain.policy.LargeFilePolicy
import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.Result
import com.plcoding.foldio.core.presentation.util.UiText
import com.plcoding.foldio.core.presentation.util.formatFileSize
import com.plcoding.foldio.core.presentation.util.formatRelativeTime
import com.plcoding.foldio.core.presentation.util.toUiText
import com.plcoding.foldio.downloads.domain.DownloadRepository
import com.plcoding.foldio.downloads.domain.DownloadState
import com.plcoding.foldio.externaledit.domain.DownloadLaunchResult
import com.plcoding.foldio.externaledit.domain.ExternalEditor
import com.plcoding.foldio.externaledit.domain.ViewLaunchResult
import com.plcoding.foldio.filemanagement.domain.FileRepository
import com.plcoding.foldio.versioning.domain.Version
import com.plcoding.foldio.versioning.domain.VersionError
import com.plcoding.foldio.versioning.domain.VersionRepository
import foldio.composeapp.generated.resources.Res
import foldio.composeapp.generated.resources.external_download_failed
import foldio.composeapp.generated.resources.external_download_queued
import foldio.composeapp.generated.resources.external_view_failed
import foldio.composeapp.generated.resources.external_view_no_app
import foldio.composeapp.generated.resources.external_view_offline_unavailable
import foldio.composeapp.generated.resources.versions_label
import foldio.composeapp.generated.resources.versions_snackbar_cleanup_done
import foldio.composeapp.generated.resources.versions_snackbar_cleanup_done_one
import foldio.composeapp.generated.resources.versions_snackbar_cleanup_none
import foldio.composeapp.generated.resources.versions_snackbar_delete_current_blocked
import foldio.composeapp.generated.resources.versions_snackbar_delete_pinned_blocked
import foldio.composeapp.generated.resources.versions_snackbar_deleted
import foldio.composeapp.generated.resources.versions_snackbar_pinned
import foldio.composeapp.generated.resources.versions_snackbar_restored
import foldio.composeapp.generated.resources.versions_snackbar_unpinned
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

/**
 * ViewModel for the per-file Version History screen (AC-005 — see
 * `docs/acceptance-criteria/AC-005-file-versioning.md`).
 *
 * Observes the cache-first [VersionRepository.observeVersions] flow, maps
 * each [Version] to a pre-formatted [VersionRowState] for the row atom, and
 * dispatches pin/restore/delete/cleanup actions with optimistic UI (pin) and
 * pre-flight guards (delete blocked when isCurrent/isPinned per AC-005-023
 * / 024).
 *
 * State pattern matches the corrected `feedback_vm_onstart_pattern`
 * (`HomeViewModel` reference): observation is wired inside the
 * `_state.onStart {}` flow operator and the StateFlow is `stateIn` with
 * `WhileSubscribed(5s)` so observers don't pile up on re-entry.
 */
internal class FileVersionsViewModel(
    private val fileId: String,
    private val fileName: String,
    private val versionRepository: VersionRepository,
    private val networkObserver: NetworkObserver,
    private val externalEditor: ExternalEditor,
    private val fileRepository: FileRepository,
    // Large-version "download first" guard + cached-version fast path: mirrors
    // the Files large-edit guard so a huge version isn't silently pulled into
    // the warm cache during the SAF open.
    private val downloadRepository: DownloadRepository,
    /**
     * Issue #275 — past-version View hands off to another app, backgrounding
     * Foldio. Raising [com.plcoding.foldio.auth.domain.ChooserActivityCoordinator]
     * before the launch makes [com.plcoding.foldio.auth.data.AutoLockController]
     * suppress the auto-lock re-lock for that round-trip (one-shot clear on
     * return). (#298: Download no longer backgrounds the app — it writes
     * directly into Downloads — so only View uses this now.)
     */
    // Bug C — tap-path visibility: log swallowed download-queue failures so a
    // stuck 'Available offline' pin is traceable. Defaults to no-op for tests;
    // production DI supplies the real logger (viewModelOf resolves the bound one).
    private val logger: FoldioLogger = NoOpFoldioLogger,
    private val chooserActivityCoordinator: com.plcoding.foldio.auth.domain.ChooserActivityCoordinator,
) : ViewModel() {

    private val _state = MutableStateFlow(
        FileVersionsState(fileId = fileId, fileName = fileName),
    )

    /**
     * Idempotency guard mirroring [com.plcoding.foldio.home.presentation.HomeViewModel] —
     * keeps the onStart observers single-instance across `WhileSubscribed`
     * grace re-subscriptions.
     */
    private var observersStarted = false

    val state: StateFlow<FileVersionsState> = _state
        .onStart {
            if (observersStarted) return@onStart
            observersStarted = true
            observeVersions()
            observeNetwork()
            observeDownloadedVersions()
            // Issue 1: the VM now owns the single initial GET (shared-dev-code
            // removed the repository's onStart fire-and-forget refresh). This is
            // how the skeleton knows when the first network fetch settles — on
            // success/failure refresh() clears isLoading; on failure-with-no-rows
            // it sets errorFullScreen.
            refresh()
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(SUBSCRIPTION_TIMEOUT_MS),
            initialValue = _state.value,
        )

    private val eventChannel = Channel<FileVersionsEvent>(capacity = Channel.BUFFERED)
    val events = eventChannel.receiveAsFlow()

    fun onAction(action: FileVersionsAction) {
        when (action) {
            FileVersionsAction.OnBackClick -> dispatch(FileVersionsEvent.NavigateBack)
            FileVersionsAction.Refresh -> refresh()
            FileVersionsAction.DismissErrorBanner ->
                _state.update { it.copy(errorBanner = null) }
            is FileVersionsAction.OnRowClick -> onRowClick(action.version)
            is FileVersionsAction.OnTogglePin -> togglePin(action.version)
            is FileVersionsAction.OnOpenActions ->
                _state.update { it.copy(selectedVersion = action.version) }
            FileVersionsAction.DismissSheet ->
                _state.update { it.copy(selectedVersion = null) }
            is FileVersionsAction.OnViewVersion -> onViewVersion(action.version)
            is FileVersionsAction.OnDownloadVersion -> onDownloadVersion(action.version)
            FileVersionsAction.OnConfirmLargeViewDownload -> onConfirmLargeViewDownload()
            FileVersionsAction.OnDismissLargeViewDialog ->
                _state.update { it.copy(pendingLargeViewVersion = null) }
            is FileVersionsAction.OnRestoreVersion -> onRestoreVersion(action.version)
            FileVersionsAction.ConfirmRestore -> confirmRestore()
            FileVersionsAction.DismissRestoreConfirm -> dismissRestoreConfirm()
            is FileVersionsAction.OnDeleteVersion -> onDeleteVersion(action.version)
            FileVersionsAction.ConfirmDelete -> confirmDelete()
            FileVersionsAction.DismissDeleteConfirm -> dismissDeleteConfirm()
            FileVersionsAction.OnBulkCleanupClick ->
                _state.update { it.copy(showCleanupConfirm = true) }
            FileVersionsAction.ConfirmBulkCleanup -> confirmBulkCleanup()
            FileVersionsAction.DismissCleanupConfirm ->
                _state.update { it.copy(showCleanupConfirm = false) }
        }
    }

    // ------------------------------------------------------------------------
    // Observers
    // ------------------------------------------------------------------------

    private fun observeVersions() {
        versionRepository.observeVersions(fileId)
            .onEach { versions ->
                _state.update { current ->
                    current.copy(
                        rows = versions.map { it.toRowState() },
                        // Issue 1: clear the first-load skeleton ONLY on a
                        // non-empty emission. The DAO flow emits `[]` immediately
                        // on a cold cache — history is never legitimately empty,
                        // so an empty emission means "not fetched yet" and the
                        // skeleton must stay up until refresh() (initial GET)
                        // settles. Keeping isLoading on an empty emission avoids
                        // the blank-list flash while the first fetch is in flight.
                        isLoading = if (versions.isNotEmpty()) false else current.isLoading,
                        // First emission with rows clears any prior full-screen
                        // error (REL-003 → REL-001 path).
                        errorFullScreen = if (versions.isNotEmpty()) null else current.errorFullScreen,
                    )
                }
            }
            .launchIn(viewModelScope)
        // The initial network fetch is owned by refresh() (dispatched from the
        // state onStart block) — the single source-of-truth GET now that
        // shared-dev-code removed `VersionRepositoryImpl.observeVersions`'s own
        // `onStart { applicationScope.launch { refreshVersions } }`. This closes
        // the double-GET race on `versionDao.replaceFor` AND the swallowed-error
        // gap (DEV-versioning-EXT-3): refresh()'s failure branch now surfaces a
        // banner (cache present) or full-screen error (no cache). The SSE-driven
        // refresh (`onItemUpdated` / SyncEventDispatcher) is a separate trigger
        // and is untouched.
    }

    private fun observeNetwork() {
        networkObserver.isConnected
            .onEach { connected ->
                _state.update { it.copy(isOffline = !connected) }
            }
            .launchIn(viewModelScope)
    }

    private fun refresh(showSnackbarOnFailure: Boolean = false) {
        viewModelScope.launch {
            when (val result = versionRepository.refreshVersions(fileId)) {
                is Result.Success -> {
                    // Issue 1: clear the skeleton when the initial fetch settles
                    // successfully. The DAO emission also flips isLoading once
                    // rows arrive, but clearing here guards the degenerate
                    // "fetch succeeded, server returned no versions" case from
                    // hanging on the skeleton forever.
                    _state.update {
                        it.copy(errorBanner = null, errorFullScreen = null, isLoading = false)
                    }
                }
                is Result.Failure -> {
                    val message = result.error.toUiText()
                    _state.update { current ->
                        if (current.rows.isNotEmpty()) {
                            current.copy(errorBanner = message, isLoading = false)
                        } else {
                            current.copy(errorFullScreen = message, isLoading = false)
                        }
                    }
                    if (showSnackbarOnFailure) {
                        dispatch(FileVersionsEvent.ShowSnackbar(message, FoldioSnackbarKind.ERROR))
                    }
                }
            }
        }
    }

    // ------------------------------------------------------------------------
    // Row interactions
    // ------------------------------------------------------------------------

    private fun onRowClick(version: Version) {
        // Issue 3: a row-body tap now opens the per-version actions sheet (same
        // as the kebab) for BOTH current and past versions — the old behaviour
        // launched a read-only viewer on body tap and no-op'd on the current
        // row. Opening the sheet lets a body tap and the kebab behave the same.
        _state.update { it.copy(selectedVersion = version) }
    }

    private fun togglePin(version: Version) {
        // #177 — dismiss the action sheet immediately, matching every other
        // sheet action (View / Download / Restore / Delete / Cleanup). The
        // network call continues in the background; the user keeps the rest
        // of the screen interactive while pin/unpin settles.
        _state.update { it.copy(selectedVersion = null) }
        // ERR-007: debounce rapid pin taps by gating on an in-flight set keyed
        // on versionId. A second tap while the first PATCH is in flight is a
        // no-op.
        if (version.id in _state.value.pendingPinSwitchIds) return
        if (_state.value.isOffline) return
        _state.update { it.copy(pendingPinSwitchIds = it.pendingPinSwitchIds + version.id) }
        viewModelScope.launch {
            val targetPinned = !version.isPinned
            val result = versionRepository.setPinned(
                fileId = fileId,
                versionId = version.id,
                pinned = targetPinned,
            )
            _state.update { it.copy(pendingPinSwitchIds = it.pendingPinSwitchIds - version.id) }
            when (result) {
                is Result.Success -> {
                    // EXT-2: resolve the vN label to a String via the
                    // non-Composable suspend resolver, then substitute it into
                    // the snackbar's format string. UiText.Resource.args is
                    // spread into stringResource(...) which expects format
                    // args (Int/String) — a nested UiText is not a valid arg.
                    val versionLabel = versionLabelFor(version).asStringAsync()
                    val message = if (targetPinned) {
                        UiText.Resource(
                            Res.string.versions_snackbar_pinned,
                            arrayOf(versionLabel),
                        )
                    } else {
                        UiText.Resource(
                            Res.string.versions_snackbar_unpinned,
                            arrayOf(versionLabel),
                        )
                    }
                    dispatch(FileVersionsEvent.ShowSnackbar(message, FoldioSnackbarKind.SUCCESS))
                }
                is Result.Failure -> dispatch(
                    FileVersionsEvent.ShowSnackbar(result.error.toUiText(), FoldioSnackbarKind.ERROR),
                )
            }
        }
    }

    // ------------------------------------------------------------------------
    // Sheet actions
    // ------------------------------------------------------------------------

    private fun onViewVersion(version: Version) {
        // view() encodes versionId in the SAF doc URI; edit() was fileId-only and
        // always opened the current version regardless of which row was tapped.
        _state.update { it.copy(selectedVersion = null) }
        // A downloaded version is already in the persistent cache: it opens
        // instantly, works offline, and skips the large-file guard.
        val cached = version.id in _state.value.downloadedVersionIds
        if (_state.value.isOffline && !cached) {
            // OFF-003: an uncached version needs the bytes, i.e. a network
            // round-trip, which is unavailable offline.
            dispatch(
                FileVersionsEvent.ShowSnackbar(
                    UiText.Resource(Res.string.external_view_offline_unavailable),
                    FoldioSnackbarKind.INFO,
                ),
            )
            return
        }
        // Large, not-yet-downloaded version: viewing would pull the whole
        // (potentially 200 MB) version into the warm cache during the SAF open,
        // with no progress and no guard. Mirror the Files large-edit gate —
        // prompt to download first; the user re-taps View once it's cached.
        if (version.plaintextSize > LargeFilePolicy.LARGE_THRESHOLD_BYTES && !cached) {
            _state.update { it.copy(pendingLargeViewVersion = version) }
            return
        }
        viewModelScope.launch {
            launchExternalView(version)
        }
    }

    /**
     * Confirm "Download to view" on the large-version guard. Starts a persistent
     * download of the SELECTED version (same path as the Files large-edit
     * confirm — progress + failure surface in the Sync feed); does NOT auto-open.
     * Once the download completes the version is cached and a subsequent View
     * opens instantly.
     */
    private fun onConfirmLargeViewDownload() {
        val version = _state.value.pendingLargeViewVersion ?: return
        _state.update { it.copy(pendingLargeViewVersion = null) }
        viewModelScope.launch {
            try {
                val displayName = fileRepository.getCachedItem(fileId)?.name ?: fileName
                downloadRepository.queueDownload(
                    fileId = fileId,
                    versionId = version.id,
                    displayName = displayName,
                    versionNumber = version.versionNumber,
                )
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Throwable) {
                // Bug C — was swallowed silently; the Sync feed still surfaces the
                // failed row, but log so a stuck tap-path download is traceable.
                logger.warn(tag = "Downloads", message = "queueDownload threw for offline pin (fileId=$fileId)", throwable = e)
            }
        }
    }

    private fun observeDownloadedVersions() {
        downloadRepository.observeDownloads()
            .onEach { downloads ->
                val ids = downloads.asSequence()
                    .filter { it.fileId == fileId && it.state == DownloadState.COMPLETED }
                    .map { it.versionId }
                    .toSet()
                _state.update { it.copy(downloadedVersionIds = ids) }
            }
            .launchIn(viewModelScope)
    }

    private fun onDownloadVersion(version: Version) {
        // W5' preview pivot — Download routes through ExternalEditor.download
        // (ACTION_CREATE_DOCUMENT save-as) per AC-W5p-A-010; closes #172.
        _state.update { it.copy(selectedVersion = null) }
        if (_state.value.isOffline) {
            dispatch(
                FileVersionsEvent.ShowSnackbar(
                    UiText.Resource(Res.string.external_view_offline_unavailable),
                    FoldioSnackbarKind.INFO,
                ),
            )
            return
        }
        viewModelScope.launch {
            launchExternalDownload(version)
        }
    }

    /**
     * Launch the external VIEWER (read-only) for the SELECTED [version].
     * [ExternalEditor.view] encodes the explicit `versionId` in the SAF doc URI,
     * so the provider decrypts exactly that version — unlike [ExternalEditor.edit]
     * (fileId-only URI → always the current version). Resolves the mimeType from
     * the cached `Item`, defaulting to an opaque binary type when missing.
     *
     * `LAUNCHED` surfaces NO snackbar (the viewer takes foreground); `NO_APP`
     * surfaces `external_view_no_app`; `FAILED` surfaces `external_view_failed`
     * parameterised with the filename.
     */
    private suspend fun launchExternalView(version: Version) {
        val item = fileRepository.getCachedItem(fileId)
        val mimeType = item?.mimeType ?: DEFAULT_VIEW_MIME_TYPE
        val displayName = item?.name ?: fileName
        try {
            // Issue #275: viewing hands off to another app and backgrounds
            // Foldio. Suppress the auto-lock re-lock for this app-initiated
            // round-trip (one-shot clear on return).
            chooserActivityCoordinator.onChooserLaunched()
            val result = externalEditor.view(
                fileId = fileId,
                versionId = version.id,
                displayName = displayName,
                mimeType = mimeType,
                plaintextSize = version.plaintextSize,
            )
            if (result != ViewLaunchResult.LAUNCHED) {
                // No hand-off happened (NO_APP/FAILED) — the app never
                // backgrounded, so the one-shot onForeground clear will never
                // fire. Lower the flag now so a later real background still
                // re-locks the vault (#279 review).
                chooserActivityCoordinator.onChooserResultConsumed()
            }
            when (result) {
                ViewLaunchResult.LAUNCHED -> Unit
                ViewLaunchResult.NO_APP -> dispatch(
                    FileVersionsEvent.ShowSnackbar(
                        UiText.Resource(Res.string.external_view_no_app),
                        FoldioSnackbarKind.ERROR,
                    ),
                )
                ViewLaunchResult.FAILED -> dispatch(
                    FileVersionsEvent.ShowSnackbar(
                        UiText.Resource(
                            Res.string.external_view_failed,
                            arrayOf(displayName),
                        ),
                        FoldioSnackbarKind.ERROR,
                    ),
                )
            }
        } catch (e: Throwable) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            dispatch(
                FileVersionsEvent.ShowSnackbar(
                    UiText.Resource(
                        Res.string.external_view_failed,
                        arrayOf(displayName),
                    ),
                    FoldioSnackbarKind.ERROR,
                ),
            )
        }
    }

    /**
     * #298: download [version] DIRECTLY into the device's `Download/Foldio/`
     * folder (Drive-style, no SAF picker). LAUNCHED surfaces a SUCCESS snackbar
     * confirming the file landed in Downloads; FAILED surfaces
     * `external_download_failed`. CANCELLED is no longer produced (no picker to
     * dismiss). Since the export is fully in-process and never backgrounds the
     * app, the [chooserActivityCoordinator] auto-lock-suppression dance is gone.
     */
    private suspend fun launchExternalDownload(version: Version) {
        val item = fileRepository.getCachedItem(fileId)
        val mimeType = item?.mimeType ?: DEFAULT_VIEW_MIME_TYPE
        val originalName = item?.name ?: fileName
        // Suffix with the version number ("v1 = oldest, vN = current" per
        // Version.versionNumber, monotonic per the spec) so users can keep
        // multiple historical versions distinct in their Downloads folder.
        // Applies to every download from the file-versions screen, including
        // the current version, for naming consistency across the list.
        val displayName = versionedDisplayName(originalName, version.versionNumber)
        try {
            val result = externalEditor.download(
                fileId = fileId,
                versionId = version.id,
                displayName = displayName,
                mimeType = mimeType,
                plaintextSize = version.plaintextSize,
            )
            when (result) {
                // #298: the export now runs in a background Worker — ack the tap
                // with an immediate "queued" INFO snackbar; the completion
                // notification owns the "Saved to Downloads" message.
                DownloadLaunchResult.LAUNCHED -> dispatch(
                    FileVersionsEvent.ShowSnackbar(
                        UiText.Resource(
                            Res.string.external_download_queued,
                            arrayOf(displayName),
                        ),
                        FoldioSnackbarKind.INFO,
                    ),
                )
                DownloadLaunchResult.CANCELLED -> Unit
                DownloadLaunchResult.FAILED -> dispatch(
                    FileVersionsEvent.ShowSnackbar(
                        UiText.Resource(
                            Res.string.external_download_failed,
                            arrayOf(displayName),
                        ),
                        FoldioSnackbarKind.ERROR,
                    ),
                )
            }
        } catch (e: Throwable) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            dispatch(
                FileVersionsEvent.ShowSnackbar(
                    UiText.Resource(
                        Res.string.external_download_failed,
                        arrayOf(displayName),
                    ),
                    FoldioSnackbarKind.ERROR,
                ),
            )
        }
    }

    private fun onRestoreVersion(version: Version) {
        // Issue 2: dismiss the sheet + open the confirm dialog. No network call
        // here — the actual restore fires from [confirmRestore]. The offline
        // guard runs BEFORE showing the dialog (REG-002).
        _state.update { it.copy(selectedVersion = null) }
        if (_state.value.isOffline) return
        _state.update { it.copy(restoreConfirmVersion = version) }
    }

    private fun dismissRestoreConfirm() {
        _state.update { it.copy(restoreConfirmVersion = null) }
    }

    private fun confirmRestore() {
        val version = _state.value.restoreConfirmVersion ?: return
        // WARN-003: offline guard BEFORE dismissing the dialog. If connectivity
        // dropped while the dialog was open, a confirm tap must not silently
        // vanish the dialog — keep it open (the offline banner is the feedback).
        if (_state.value.isOffline) return
        _state.update { it.copy(restoreConfirmVersion = null) }
        // Idempotency guard: a rapid second confirm tap on the same row's Restore
        // is a no-op while the first network call is in flight (mirrors the
        // ERR-007 `pendingPinSwitchIds` pattern for device-test item #2).
        if (version.id in _state.value.pendingRestoreIds) return
        _state.update { it.copy(pendingRestoreIds = it.pendingRestoreIds + version.id) }
        viewModelScope.launch {
            try {
                when (val result = versionRepository.restoreVersion(fileId, version.id)) {
                    is Result.Success -> {
                        val versionLabel = versionLabelFor(version).asStringAsync()
                        dispatch(
                            FileVersionsEvent.ShowSnackbar(
                                UiText.Resource(
                                    Res.string.versions_snackbar_restored,
                                    arrayOf(versionLabel),
                                ),
                                FoldioSnackbarKind.SUCCESS,
                            ),
                        )
                    }
                    is Result.Failure -> dispatch(
                        FileVersionsEvent.ShowSnackbar(result.error.toUiText(), FoldioSnackbarKind.ERROR),
                    )
                }
            } finally {
                _state.update {
                    it.copy(pendingRestoreIds = it.pendingRestoreIds - version.id)
                }
            }
        }
    }

    private fun onDeleteVersion(version: Version) {
        _state.update { it.copy(selectedVersion = null) }
        // AC-005-023 / AC-005-024 — pre-flight before any network call.
        if (version.isCurrent) {
            dispatch(
                FileVersionsEvent.ShowSnackbar(
                    UiText.Resource(Res.string.versions_snackbar_delete_current_blocked),
                    // Pre-flight block on the user's intent — informational,
                    // not a destructive failure. Team-lead spec: pre-flight
                    // blocks default to INFO.
                    FoldioSnackbarKind.INFO,
                ),
            )
            return
        }
        if (version.isPinned) {
            dispatch(
                FileVersionsEvent.ShowSnackbar(
                    UiText.Resource(Res.string.versions_snackbar_delete_pinned_blocked),
                    FoldioSnackbarKind.INFO,
                ),
            )
            return
        }
        if (_state.value.isOffline) return
        // Issue 7: pre-flight guards passed → open the confirm dialog. No
        // network call here — the actual delete fires from [confirmDelete].
        _state.update { it.copy(deleteConfirmVersion = version) }
    }

    private fun dismissDeleteConfirm() {
        _state.update { it.copy(deleteConfirmVersion = null) }
    }

    private fun confirmDelete() {
        val version = _state.value.deleteConfirmVersion ?: return
        // WARN-003: offline guard BEFORE dismissing the dialog (see confirmRestore).
        if (_state.value.isOffline) return
        _state.update { it.copy(deleteConfirmVersion = null) }
        if (version.id in _state.value.pendingDeleteIds) return
        _state.update { it.copy(pendingDeleteIds = it.pendingDeleteIds + version.id) }
        viewModelScope.launch {
            try {
                when (val result = versionRepository.deleteVersion(fileId, version.id)) {
                    is Result.Success -> {
                        val versionLabel = versionLabelFor(version).asStringAsync()
                        dispatch(
                            FileVersionsEvent.ShowSnackbar(
                                UiText.Resource(
                                    Res.string.versions_snackbar_deleted,
                                    arrayOf(versionLabel),
                                ),
                                FoldioSnackbarKind.SUCCESS,
                            ),
                        )
                    }
                    is Result.Failure -> {
                        // Defensive 409 paths: VersionIsCurrent / VersionIsPinned
                        // mirror the pre-flight INFO classification; any other
                        // failure is a real network / server ERROR.
                        val (message, kind) = when (result.error) {
                            VersionError.VersionIsCurrent -> UiText.Resource(
                                Res.string.versions_snackbar_delete_current_blocked,
                            ) to FoldioSnackbarKind.INFO
                            VersionError.VersionIsPinned -> UiText.Resource(
                                Res.string.versions_snackbar_delete_pinned_blocked,
                            ) to FoldioSnackbarKind.INFO
                            else -> result.error.toUiText() to FoldioSnackbarKind.ERROR
                        }
                        dispatch(FileVersionsEvent.ShowSnackbar(message, kind))
                    }
                }
            } finally {
                _state.update {
                    it.copy(pendingDeleteIds = it.pendingDeleteIds - version.id)
                }
            }
        }
    }

    // ------------------------------------------------------------------------
    // Bulk cleanup
    // ------------------------------------------------------------------------

    private fun confirmBulkCleanup() {
        if (_state.value.isOffline) return
        _state.update { it.copy(isCleanupInflight = true) }
        viewModelScope.launch {
            val result = versionRepository.cleanupNonPinnedVersions(fileId)
            _state.update { it.copy(isCleanupInflight = false, showCleanupConfirm = false) }
            when (result) {
                is Result.Success -> {
                    val count = result.data
                    val message: UiText = when (count) {
                        0 -> UiText.Resource(Res.string.versions_snackbar_cleanup_none)
                        1 -> UiText.Resource(Res.string.versions_snackbar_cleanup_done_one)
                        else -> UiText.Resource(
                            Res.string.versions_snackbar_cleanup_done,
                            arrayOf(count),
                        )
                    }
                    // Cleanup success — zero / one / many — still SUCCESS. The
                    // "none to clean" string is celebratory, not a warning.
                    dispatch(FileVersionsEvent.ShowSnackbar(message, FoldioSnackbarKind.SUCCESS))
                }
                is Result.Failure -> dispatch(
                    FileVersionsEvent.ShowSnackbar(result.error.toUiText(), FoldioSnackbarKind.ERROR),
                )
            }
        }
    }

    // ------------------------------------------------------------------------
    // Mapping helpers
    // ------------------------------------------------------------------------

    private fun Version.toRowState(): VersionRowState {
        val state = when {
            isCurrent -> FoldioVersionState.CURRENT
            isPinned -> FoldioVersionState.PINNED
            else -> FoldioVersionState.DEFAULT
        }
        return VersionRowState(
            version = this,
            versionLabel = versionLabelFor(this),
            timestamp = formatRelativeTime(createdAt),
            // ERR-001: server-nullable deviceName → null forwarded; the
            // composable layer resolves the locale-aware fallback string via
            // `stringResource(Res.string.versions_unknown_device)`. The VM
            // stays locale-agnostic per F-2 fix.
            deviceName = deviceName?.takeIf { it.isNotBlank() },
            sizeLabel = formatFileSize(plaintextSize),
            deviceKind = deviceKindFor(deviceName),
            state = state,
            isPinned = isPinned,
        )
    }

    private companion object {
        private const val SUBSCRIPTION_TIMEOUT_MS = 5_000L

        /**
         * Fallback MIME type when the cached `Item.mimeType` is null — mirrors
         * the [com.plcoding.foldio.filemanagement.presentation.browser.FileBrowserViewModel]
         * fallback used for the Edit path. `application/octet-stream` lets the
         * Android picker fall back to a chooser of any installed app rather
         * than NO_APP-ing immediately.
         */
        private const val DEFAULT_VIEW_MIME_TYPE = "application/octet-stream"

        /**
         * Format [Version.versionNumber] into the localised `vN` [UiText].
         *
         * EXT-2 (Phase 6d fix-loop) — returns [UiText.Resource] rather than a
         * raw `String "v${n}"`. The Presentation rule forbids VMs returning
         * user-facing strings; the composable layer resolves via
         * `stringResource(versions_label, n)` when rendering, or via the
         * snackbar's `UiText.asStringAsync()` path when the label is composed
         * into a snackbar message.
         */
        private fun versionLabelFor(version: Version): UiText = UiText.Resource(
            id = Res.string.versions_label,
            args = arrayOf(version.versionNumber),
        )

        /**
         * Derive a [VersionDeviceKind] from the server-provided device name.
         * Pure heuristic — the backend doesn't yet expose a device-class
         * field, so we match common substrings. Falls back to OTHER for any
         * unrecognised name (also for `null`).
         */
        private fun deviceKindFor(deviceName: String?): VersionDeviceKind {
            val lower = deviceName?.lowercase() ?: return VersionDeviceKind.OTHER
            return when {
                "mac" in lower || "book" in lower || "laptop" in lower || "windows" in lower || "linux" in lower ->
                    VersionDeviceKind.LAPTOP
                "ipad" in lower || "tablet" in lower -> VersionDeviceKind.TABLET
                "iphone" in lower || "pixel" in lower || "phone" in lower ||
                    "android" in lower || "galaxy" in lower -> VersionDeviceKind.PHONE
                else -> VersionDeviceKind.OTHER
            }
        }
    }

    private fun dispatch(event: FileVersionsEvent) {
        viewModelScope.launch { eventChannel.send(event) }
    }
}

/**
 * Append `-v<N>` before the last `.` (or to the end when there's no extension)
 * so SAF save-as pre-fills with a version-tagged filename.
 *
 * Device-test 2.4 — without this suffix, every past-version Download pre-filled
 * the original `Markdown.md`, forcing users to rename in the picker to avoid
 * clobbering each other in the Downloads folder. Applies to current and past
 * versions alike for naming consistency across the file-versions screen (the
 * user explicitly chose "always suffix").
 *
 * Conventions:
 *  - `Markdown.md`     v1 → `Markdown-v1.md`
 *  - `Makefile`        v1 → `Makefile-v1`           (no extension)
 *  - `archive.tar.gz`  v1 → `archive.tar-v1.gz`     (last dot wins — Unix)
 *  - `.bashrc`         v1 → `.bashrc-v1`            (leading-dot dotfile; the
 *    `dot >= 1` guard treats it as a no-extension name, preserving the dot.)
 *
 * File-level `internal` so unit tests can target the pure function directly
 * without standing up the whole VM.
 */
internal fun versionedDisplayName(originalName: String, versionNumber: Int): String {
    val dot = originalName.lastIndexOf('.')
    val suffix = "-v$versionNumber"
    return if (dot in 1 until originalName.length - 1) {
        originalName.substring(0, dot) + suffix + originalName.substring(dot)
    } else {
        originalName + suffix
    }
}

