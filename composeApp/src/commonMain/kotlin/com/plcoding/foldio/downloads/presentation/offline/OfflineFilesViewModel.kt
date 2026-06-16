package com.plcoding.foldio.downloads.presentation.offline

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.plcoding.foldio.auth.domain.ChooserActivityCoordinator
import com.plcoding.foldio.core.presentation.util.UiText
import com.plcoding.foldio.downloads.domain.DownloadRepository
import com.plcoding.foldio.downloads.domain.DownloadState
import com.plcoding.foldio.downloads.domain.DownloadStatus
import com.plcoding.foldio.externaledit.domain.EditLaunchResult
import com.plcoding.foldio.externaledit.domain.ExternalEditor
import com.plcoding.foldio.filemanagement.domain.FileRepository
import foldio.composeapp.generated.resources.Res
import foldio.composeapp.generated.resources.external_edit_failed
import foldio.composeapp.generated.resources.external_edit_no_app
import foldio.composeapp.generated.resources.offline_files_feed_error
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.coroutines.coroutineContext

/**
 * ViewModel for the Offline Files screen (W5b / ADR-018). Projects the COMPLETED
 * subset of `DownloadRepository.observeDownloads()` into [OfflineFilesState] — the
 * files whose ciphertext is cached at rest and openable offline. In-flight
 * downloads (QUEUED / DOWNLOADING / PAUSED / FAILED) are filtered out; they live
 * on the Sync feed.
 *
 * Observation bootstraps on the FIRST collection of [state] via the `.onStart {}`
 * operator (guarded by [hasLoaded] so a screen re-entry past the
 * `WhileSubscribed` grace window does not stack a second collector — the
 * collector is rooted in `viewModelScope`, not the `stateIn` upstream). Pattern
 * per the `SyncViewModel` reference.
 *
 * Depends only on the [DownloadRepository] and [FileRepository] domain interfaces
 * — no navigation Route type, no data-layer class.
 */
class OfflineFilesViewModel(
    private val downloadRepository: DownloadRepository,
    // #163: cached-Item lookup to detect a stale (non-current) pinned version.
    private val fileRepository: FileRepository,
    // #290: "Edit" on an offline row hands the cached copy to an external
    // editor; a save mints a new version (same path as the Files screen).
    private val externalEditor: ExternalEditor,
    // #275/#290: suppress the auto-lock re-lock for this app-initiated handoff.
    private val chooserActivityCoordinator: ChooserActivityCoordinator,
) : ViewModel() {

    private val _state = MutableStateFlow(OfflineFilesState())

    /** One-shot guard: see [SyncViewModel]'s `hasLoadedInitialData` rationale. */
    private var hasLoaded = false

    val state: StateFlow<OfflineFilesState> = _state
        .onStart {
            if (!hasLoaded) {
                observeDownloads()
                hasLoaded = true
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(SUBSCRIPTION_TIMEOUT_MS),
            initialValue = _state.value,
        )

    private val eventChannel = Channel<OfflineFilesEvent>()
    val events = eventChannel.receiveAsFlow()

    fun onAction(action: OfflineFilesAction) {
        when (action) {
            OfflineFilesAction.OnBackClick -> viewModelScope.launch {
                eventChannel.send(OfflineFilesEvent.NavigateBack)
            }
            is OfflineFilesAction.OnRemoveClick -> {
                _state.update { it.copy(selectedRowForActions = null) }
                evict(action.fileId)
            }
            is OfflineFilesAction.OnOverflowClick ->
                _state.update { s ->
                    s.copy(selectedRowForActions = s.files.firstOrNull { it.fileId == action.fileId })
                }
            is OfflineFilesAction.OnEditClick -> {
                val row = _state.value.files.firstOrNull { it.fileId == action.fileId }
                _state.update { it.copy(selectedRowForActions = null) }
                if (row != null) launchEdit(row)
            }
            OfflineFilesAction.DismissActionsSheet ->
                _state.update { it.copy(selectedRowForActions = null) }
        }
    }

    /**
     * #290: open [row]'s cached offline copy in an external editor. Edits the
     * *downloaded* version on disk ([OfflineFileRow.versionId]) so it works
     * offline; a save mints a new version via the upload pipeline (async).
     * Mirrors the Files-screen edit path: raise the chooser-in-flight flag
     * (#275), lower it again if no hand-off happened, snackbar on NO_APP/FAILED.
     * `mimeType` is left generic — the Android editor derives the real type from
     * the file extension.
     */
    private fun launchEdit(row: OfflineFileRow) {
        viewModelScope.launch {
            try {
                chooserActivityCoordinator.onChooserLaunched()
                val result = externalEditor.edit(
                    fileId = row.fileId,
                    versionId = row.versionId,
                    displayName = row.displayName,
                    mimeType = DEFAULT_EDIT_MIME_TYPE,
                    plaintextSize = row.sizeBytes ?: 0L,
                )
                if (result != EditLaunchResult.LAUNCHED) {
                    chooserActivityCoordinator.onChooserResultConsumed()
                }
                when (result) {
                    EditLaunchResult.LAUNCHED -> Unit
                    EditLaunchResult.NO_APP -> eventChannel.send(
                        OfflineFilesEvent.ShowError(UiText.Resource(Res.string.external_edit_no_app)),
                    )
                    EditLaunchResult.FAILED -> eventChannel.send(
                        OfflineFilesEvent.ShowError(
                            UiText.Resource(Res.string.external_edit_failed, arrayOf(row.displayName)),
                        ),
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                chooserActivityCoordinator.onChooserResultConsumed()
                eventChannel.send(
                    OfflineFilesEvent.ShowError(
                        UiText.Resource(Res.string.external_edit_failed, arrayOf(row.displayName)),
                    ),
                )
            }
        }
    }

    /**
     * Project the COMPLETED downloads into [OfflineFilesState.files] and clear
     * [OfflineFilesState.isLoading] on the first emission. On a feed-level
     * throwable (Room exception, vault unavailable, ...) we MUST:
     *
     *  - clear the spinner so the screen does not sit on the loading skeleton
     *    forever, and
     *  - emit [OfflineFilesEvent.ShowError] so the user sees an actionable
     *    snackbar (CLAUDE.md "Surface failures with actionable recovery" /
     *    Phase 6c review finding on PR #126).
     *
     * `CancellationException` is rethrown so VM teardown cancels cleanly. The
     * full list re-emits on every upstream change, so a single projection
     * fully describes the screen.
     */
    private fun observeDownloads(): Job =
        downloadRepository.observeDownloads()
            .catch { e ->
                if (e is CancellationException) throw e
                _state.update { it.copy(isLoading = false) }
                eventChannel.send(
                    OfflineFilesEvent.ShowError(UiText.Resource(Res.string.offline_files_feed_error)),
                )
            }
            .onEach { statuses ->
                // #163: flag a pinned copy as stale when its versionId is behind
                // the file's current version (cached Item lookup, offline-safe).
                val rows = statuses
                    .filter { it.state == DownloadState.COMPLETED }
                    .map { status ->
                        val currentVersionId = fileRepository.getCachedItem(status.fileId)?.currentVersionId
                        val isStale = currentVersionId != null && currentVersionId != status.versionId
                        status.toOfflineFileRow(isStale = isStale)
                    }
                _state.update { it.copy(files = rows, isLoading = false) }
            }
            .launchIn(viewModelScope)

    /**
     * Evict [fileId]'s cached ciphertext (free space). Best-effort + idempotent;
     * the row vanishes from the next `observeDownloads()` emission (no optimistic
     * removal — the feed is the single source of truth). `CancellationException`
     * propagates so VM teardown cancels cleanly.
     */
    private fun evict(fileId: String) {
        viewModelScope.launch {
            try {
                downloadRepository.evictDownload(fileId)
            } catch (e: Throwable) {
                coroutineContext.ensureActive()
                // Best-effort — the feed reconciles on the next emission.
            }
        }
    }

    companion object {
        const val SUBSCRIPTION_TIMEOUT_MS = 5_000L

        /** Generic type — the editor derives the real MIME from the extension. */
        const val DEFAULT_EDIT_MIME_TYPE = "application/octet-stream"
    }
}

private fun DownloadStatus.toOfflineFileRow(isStale: Boolean): OfflineFileRow = OfflineFileRow(
    fileId = fileId,
    versionId = versionId,
    displayName = displayName,
    sizeBytes = sizeBytes,
    versionNumber = versionNumber,
    isStale = isStale,
)
