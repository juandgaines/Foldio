package com.plcoding.foldio.conflicts.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.plcoding.foldio.conflicts.domain.ConflictRecord
import com.plcoding.foldio.conflicts.domain.ConflictRepository
import com.plcoding.foldio.conflicts.domain.ConflictResolutionError
import com.plcoding.foldio.core.data.network.NetworkObserver
import com.plcoding.foldio.core.designsystem.components.VersionDeviceKind
import com.plcoding.foldio.core.domain.DevicePlatform
import com.plcoding.foldio.core.domain.util.Result
import com.plcoding.foldio.core.presentation.util.UiText
import com.plcoding.foldio.core.presentation.util.formatFileSize
import com.plcoding.foldio.filemanagement.domain.FileRepository
import foldio.composeapp.generated.resources.Res
import foldio.composeapp.generated.resources.conflict_d2_discard_snackbar
import foldio.composeapp.generated.resources.conflict_d2_save_as_new_snackbar
import foldio.composeapp.generated.resources.conflict_resolved_keep_both_snackbar
import foldio.composeapp.generated.resources.conflict_resolved_keep_mine_snackbar
import foldio.composeapp.generated.resources.conflict_resolved_keep_theirs_snackbar
import foldio.composeapp.generated.resources.device_label_android
import foldio.composeapp.generated.resources.device_label_ios
import foldio.composeapp.generated.resources.device_label_unknown
import foldio.composeapp.generated.resources.error_no_internet
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * ViewModel for the W5' conflict-resolution modal dialog.
 *
 * Lifecycle:
 *  - Constructed with a primitive `fileId` (extracted at the nav `composable<>`
 *    layer per [[feedback_presentation_patterns]] — no `SavedStateHandle`, no
 *    Route imports).
 *  - On first [state] subscription, loads the `ConflictRecord` from
 *    [ConflictRepository.observeConflicts] (Room-backed; AC-W5p-PERF-001
 *    300ms target is met because we read locally, not over the wire) and
 *    pre-formats both [VersionCellData] rows.
 *  - The dialog's variant (D1 EditEdit / D2 DeletedElsewhere) is driven by
 *    `ConflictRecord.Detection` — the dialog does an exhaustive `when` on it,
 *    not on `theirsVersionId == null`.
 *
 * Resolution actions ([OnKeepMine] / [OnKeepBoth] / [OnKeepTheirs] / [OnDiscard]
 * / [OnSaveAsNew]) follow the same pattern:
 *  1. Set `isLoading = true` (disables CTAs + × per AC-W5p-B-011).
 *  2. Call the repository.
 *  3. On Success → emit [ConflictResolutionEvent.DismissWithSuccess] with the
 *     correct snackbar string for the chosen flow.
 *  4. On Failure → emit [ConflictResolutionEvent.ShowError] mapped via
 *     [toConflictResolutionUiText]; KEEP the dialog open (AC-W5p-B-043).
 *  5. Always clear `isLoading` in `finally`.
 *
 * The VM never imports nav Route classes; the host extracts the route at the
 * `composable<>` layer and passes `fileId` via Koin `parametersOf(...)`.
 *
 * StateFlow pattern matches [[feedback_vm_onstart_pattern]] — bootstrap inside
 * the `_state.onStart {}` flow operator, guarded by [observersStarted] to
 * survive `WhileSubscribed` grace re-subscriptions.
 */
internal class ConflictResolutionViewModel(
    private val fileId: String,
    private val conflictRepository: ConflictRepository,
    private val fileRepository: FileRepository,
    private val networkObserver: NetworkObserver,
) : ViewModel() {

    private val _state = MutableStateFlow(ConflictResolutionState(fileId = fileId))

    /**
     * Latest [ConflictRecord] snapshot for [fileId]. Held in addition to
     * [_state] so the resolution actions have access to opaque IDs
     * ([ConflictRecord.mineVersionId], [ConflictRecord.Detection.EditEdit.theirsVersionId])
     * that the UI [ConflictResolutionState] deliberately doesn't carry (state
     * holds rendering data, not wire ids).
     */
    private var latestRecord: ConflictRecord? = null

    private var observersStarted = false

    val state: StateFlow<ConflictResolutionState> = _state
        .onStart {
            if (observersStarted) return@onStart
            observersStarted = true
            loadConflict()
            observeNetwork()
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(SUBSCRIPTION_TIMEOUT_MS),
            initialValue = _state.value,
        )

    private val eventChannel = Channel<ConflictResolutionEvent>(capacity = Channel.BUFFERED)
    val events = eventChannel.receiveAsFlow()

    fun onAction(action: ConflictResolutionAction) {
        when (action) {
            ConflictResolutionAction.OnKeepMine -> keepMine()
            ConflictResolutionAction.OnKeepBoth -> keepBoth()
            ConflictResolutionAction.OnKeepTheirs -> keepTheirs()
            ConflictResolutionAction.OnDiscard -> discardLocal()
            ConflictResolutionAction.OnSaveAsNew -> saveAsNew()
            ConflictResolutionAction.OnDismiss -> dispatch(ConflictResolutionEvent.Dismiss)
        }
    }

    // ------------------------------------------------------------------------
    // Bootstrap
    // ------------------------------------------------------------------------

    /**
     * One-shot Room read of the `ConflictRecord` for [fileId]. Uses `.first {}`
     * because the dialog needs the data once at open; subsequent SSE-driven
     * mutations (e.g. a parallel device resolved this conflict) surface via the
     * Sync screen's collector, which dismisses the dialog through the nav stack
     * when the conflict disappears from the durable feed (host responsibility).
     *
     * A missing record (`null`) flags [ConflictResolutionState.isMissing] so the
     * dialog renders a small "no longer available" state instead of hanging.
     */
    private fun loadConflict() {
        viewModelScope.launch {
            val record = conflictRepository.observeConflicts()
                .first()
                .firstOrNull { it.fileId == fileId }
            if (record == null) {
                _state.update { it.copy(isMissing = true) }
                return@launch
            }
            latestRecord = record
            // Resolve the file display name from FileRepository (Room-only;
            // the conflicting file is already cached because the device synced
            // it). A miss falls back to empty — the dialog substitutes a
            // generic name.
            val fileName = fileRepository.getCachedItem(fileId)?.name ?: ""
            _state.update {
                it.copy(
                    fileName = fileName,
                    detection = record.detection,
                    mineCell = record.toMineCell(),
                    theirsCell = record.toTheirsCellOrNull(),
                    canResolveAsMine = record.mineVersionId.cleanVersionId() != null,
                )
            }
        }
    }

    /**
     * EXT-001 — bind [NetworkObserver.isConnected] into [ConflictResolutionState.isOffline]
     * so the dialog can disable its CTAs while offline and the VM can reject
     * resolution actions that would reach the network. Wired inside the
     * `_state.onStart {}` block (alongside [loadConflict]) per the corrected
     * [[feedback_vm_onstart_pattern]] — collected via `launchIn(viewModelScope)`
     * so the subscription lives for the VM's full lifetime (the
     * `WhileSubscribed` grace window means a brief detach/reattach cycle won't
     * re-fire this branch thanks to the [observersStarted] guard).
     *
     * Mirrors [com.plcoding.foldio.versioning.presentation.FileVersionsViewModel.observeNetwork]
     * + [com.plcoding.foldio.filemanagement.presentation.browser.FileBrowserViewModel.observeNetworkStatus].
     */
    private fun observeNetwork() {
        networkObserver.isConnected
            .onEach { connected ->
                _state.update { it.copy(isOffline = !connected) }
            }
            .launchIn(viewModelScope)
    }

    // ------------------------------------------------------------------------
    // Resolution actions
    // ------------------------------------------------------------------------

    private fun keepMine() {
        val record = currentRecordOrNull() ?: return
        val mineVersionId = record.mineVersionId.cleanVersionId() ?: return
        val detection = record.detection as? ConflictRecord.Detection.EditEdit ?: return
        // baseVersionId is the EditEdit theirs side per docs/backend-api/10-conflict-resolution.md
        // ("the version the user is competing against"). The repository implementation owns the
        // exact wire mapping; the VM only forwards the three opaque ids.
        launchResolution(
            successMessage = UiText.Resource(Res.string.conflict_resolved_keep_mine_snackbar),
        ) {
            conflictRepository.keepMine(
                fileId = fileId,
                mineVersionId = mineVersionId,
                baseVersionId = detection.theirsVersionId,
            )
        }
    }

    private fun keepTheirs() {
        val record = currentRecordOrNull() ?: return
        val detection = record.detection as? ConflictRecord.Detection.EditEdit ?: return
        launchResolution(
            successMessage = UiText.Resource(Res.string.conflict_resolved_keep_theirs_snackbar),
        ) {
            conflictRepository.keepTheirs(
                fileId = fileId,
                baseVersionId = detection.theirsVersionId,
            )
        }
    }

    private fun keepBoth() {
        val record = currentRecordOrNull() ?: return
        val mineVersionId = record.mineVersionId.cleanVersionId() ?: return
        val detection = record.detection as? ConflictRecord.Detection.EditEdit ?: return
        launchResolution(
            successMessage = UiText.Resource(Res.string.conflict_resolved_keep_both_snackbar),
        ) {
            conflictRepository.keepBoth(
                fileId = fileId,
                mineVersionId = mineVersionId,
                baseVersionId = detection.theirsVersionId,
            )
        }
    }

    private fun discardLocal() {
        // D2 — no server call (the file is already gone). Repository wipes the
        // pending upload row + cached plaintext + conflict row.
        launchResolution(
            successMessage = UiText.Resource(Res.string.conflict_d2_discard_snackbar),
        ) {
            conflictRepository.discardLocal(fileId)
        }
    }

    private fun saveAsNew() {
        // D2 — client-side enqueue of a brand-new upload under "{original} (recovered)".
        launchResolution(
            successMessage = UiText.Resource(Res.string.conflict_d2_save_as_new_snackbar),
        ) {
            conflictRepository.saveAsNew(fileId)
        }
    }

    /**
     * Common launch wrapper for the five resolution paths. Sets the loading
     * flag before the call, surfaces success / failure via one-shot events,
     * keeps the dialog open on failure (AC-W5p-B-043), and always clears the
     * flag — including on a `CancellationException`, which is rethrown so VM
     * teardown cancels in-flight resolutions cleanly.
     */
    private fun launchResolution(
        successMessage: UiText,
        operation: suspend () -> Result<Unit, ConflictResolutionError>,
    ) {
        if (_state.value.isLoading) return
        // EXT-001 — CLAUDE.md cross-cutting "All writes blocked when offline (no
        // offline write queue in v1)". The CTAs are also disabled in the dialog
        // via `enabled = !state.isOffline && !state.isLoading`, but we keep the
        // VM-side guard as a defense-in-depth check in case a future caller
        // dispatches the action programmatically. Guard is uniform across all
        // five paths (including the client-side `discardLocal` /
        // `saveAsNew`) — see [ConflictResolutionState.isOffline] KDoc for the
        // race-rationale.
        if (_state.value.isOffline) {
            dispatch(
                ConflictResolutionEvent.ShowError(
                    message = UiText.Resource(Res.string.error_no_internet),
                ),
            )
            return
        }
        _state.update { it.copy(isLoading = true) }
        viewModelScope.launch {
            try {
                when (val result = operation()) {
                    is Result.Success -> dispatch(
                        ConflictResolutionEvent.DismissWithSuccess(successMessage),
                    )
                    is Result.Failure -> dispatch(
                        ConflictResolutionEvent.ShowError(
                            message = result.error.toConflictResolutionUiText(),
                        ),
                    )
                }
            } catch (e: CancellationException) {
                // REV-002 — explicit rethrow per [[feedback_data_layer_patterns]];
                // structured concurrency would propagate it anyway through the
                // finally block below, but the explicit guard documents intent
                // and matches the convention used in ConflictRepositoryImpl /
                // SyncEventDispatcher.
                throw e
            } finally {
                _state.update { it.copy(isLoading = false) }
            }
        }
    }

    // ------------------------------------------------------------------------
    // Helpers
    // ------------------------------------------------------------------------

    private fun currentRecordOrNull(): ConflictRecord? = latestRecord

    private companion object {
        const val SUBSCRIPTION_TIMEOUT_MS = 5_000L
    }

    private fun dispatch(event: ConflictResolutionEvent) {
        viewModelScope.launch { eventChannel.send(event) }
    }

    // ------------------------------------------------------------------------
    // Mapping helpers
    // ------------------------------------------------------------------------

    private fun ConflictRecord.toMineCell(): VersionCellData {
        // EXT-014 — D2 (DeletedElsewhere) records carry a structured
        // [DevicePlatform] in [ConflictRecord.minePlatform] (synthesised at the
        // repository) so the VM routes the device label through
        // [UiText.Resource] for proper localization. D1 (EditEdit) records keep
        // [minePlatform] = null and the backend-supplied
        // [ConflictRecord.mineDeviceName] string stays the source of truth —
        // wrapped in [UiText.DynamicString] because the backend label is not a
        // resource id. See ADR / DM 2026-06-03 for the why.
        val safeMineDeviceName = mineDeviceName.cleanDeviceLabel()
        val deviceName: UiText = when {
            minePlatform != null -> UiText.Resource(
                when (minePlatform) {
                    DevicePlatform.ANDROID -> Res.string.device_label_android
                    DevicePlatform.IOS -> Res.string.device_label_ios
                    DevicePlatform.UNKNOWN -> Res.string.device_label_unknown
                },
            )
            // D1 path with a real backend-supplied label.
            safeMineDeviceName != null -> UiText.DynamicString(safeMineDeviceName)
            // D1 path with no backend label (initiate-stage 409 OR stale pre-fix-1j
            // row that stored the string "null"). The cell would otherwise render
            // empty — fall back to the localized "This device" resource since
            // "mine" IS the user's local device by definition.
            else -> UiText.Resource(Res.string.device_label_unknown)
        }
        return VersionCellData(
            deviceName = deviceName,
            // [deviceKindFor] inspects the name string. On the D2 platform path
            // [mineDeviceName] is null → returns OTHER. That's deliberate: D2
            // already renders the YOURS_LOCAL cell with its own glyph treatment
            // (see ConflictResolutionDialog DeletedElsewhereBody), so the
            // [VersionDeviceKind] doesn't carry visual weight on that path.
            deviceKind = deviceKindFor(safeMineDeviceName),
            timestamp = UiText.DynamicString(detectedAt),
            sizeLabel = UiText.DynamicString(formatFileSize(mineSizeBytes ?: 0L)),
        )
    }

    private fun ConflictRecord.toTheirsCellOrNull(): VersionCellData? {
        if (detection !is ConflictRecord.Detection.EditEdit) return null
        val safeTheirsDeviceName = theirsDeviceName.cleanDeviceLabel()
        return VersionCellData(
            deviceName = UiText.DynamicString(safeTheirsDeviceName.orEmpty()),
            deviceKind = deviceKindFor(safeTheirsDeviceName),
            timestamp = UiText.DynamicString(detectedAt),
            sizeLabel = UiText.DynamicString(formatFileSize(theirsSizeBytes ?: 0L)),
        )
    }

    /**
     * Defensive renderer-side filter against the literal string `"null"`
     * that can sneak into Room when a JSON null device-label was parsed via
     * `JsonPrimitive.content` (the kotlinx-serialization gotcha — JsonNull.content
     * returns the four-char string "null"). The data-layer parser was patched
     * in fix loop 1j (UploadApiService.nonNullString), but any row written
     * BEFORE that patch still has the bad string in Room. This filter is the
     * belt-and-braces protection so a stale row renders as an empty label
     * rather than literally "null".
     */
    private fun String?.cleanDeviceLabel(): String? = when {
        this == null -> null
        this.isBlank() -> null
        this == "null" -> null
        else -> this
    }

    /**
     * Same defensive filter as [cleanDeviceLabel] but applied to opaque
     * version-id strings before they're forwarded to the resolve endpoints.
     * The kotlinx-serialization JsonNull → "null" gotcha could leak the
     * four-char string into [ConflictRecord.mineVersionId] via the same
     * code path; without this filter the keep-mine / keep-both request body
     * carries `"mineVersionId":"null"` and the server returns
     * 400 VALIDATION_ERROR (caught by device-test 3.7).
     */
    private fun String?.cleanVersionId(): String? = when {
        this == null -> null
        this.isBlank() -> null
        this == "null" -> null
        else -> this
    }

    /**
     * Heuristic device-kind derivation — mirrors [com.plcoding.foldio.versioning.presentation.FileVersionsViewModel]
     * since the backend doesn't yet expose a structured device-class field.
     * `null` / unrecognised → OTHER (renders the generic Devices glyph).
     */
    private fun deviceKindFor(deviceName: String?): VersionDeviceKind {
        val lower = deviceName?.lowercase() ?: return VersionDeviceKind.OTHER
        return when {
            "mac" in lower || "book" in lower || "laptop" in lower ||
                "windows" in lower || "linux" in lower -> VersionDeviceKind.LAPTOP
            "ipad" in lower || "tablet" in lower -> VersionDeviceKind.TABLET
            "iphone" in lower || "pixel" in lower || "phone" in lower ||
                "android" in lower || "galaxy" in lower -> VersionDeviceKind.PHONE
            else -> VersionDeviceKind.OTHER
        }
    }
}
