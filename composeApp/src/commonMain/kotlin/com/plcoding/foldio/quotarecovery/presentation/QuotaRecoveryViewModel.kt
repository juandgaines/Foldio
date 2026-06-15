package com.plcoding.foldio.quotarecovery.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.plcoding.foldio.core.designsystem.components.FoldioSnackbarKind
import com.plcoding.foldio.core.designsystem.components.VersionDeviceKind
import com.plcoding.foldio.core.domain.util.Result
import com.plcoding.foldio.core.presentation.util.UiText
import com.plcoding.foldio.upload.domain.ActiveUpload
import com.plcoding.foldio.upload.domain.QuotaDetails
import com.plcoding.foldio.upload.domain.UploadRepository
import foldio.composeapp.generated.resources.Res
import foldio.composeapp.generated.resources.quota_cancel_error
import foldio.composeapp.generated.resources.quota_cancel_success
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * #299 — drives the quota-exceeded recovery flow. Created with the
 * [QuotaDetails] from the `409 STORAGE_QUOTA_EXCEEDED` that triggered it
 * (via Koin `parametersOf`); loads in-flight sessions on demand and reclaims
 * quota by looping `DELETE /uploads/{id}` ([UploadRepository.cancelRemote]).
 *
 * The server never auto-cancels — every cancellation is an explicit user
 * choice. After a successful cancel the list reloads; an empty list closes the
 * flow (there is nothing left to reclaim).
 */
class QuotaRecoveryViewModel(
    quota: QuotaDetails,
    private val uploadRepository: UploadRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(QuotaRecoveryState(quota = quota))
    val state = _state.asStateFlow()

    private val eventChannel = Channel<QuotaRecoveryEvent>()
    val events = eventChannel.receiveAsFlow()

    fun onAction(action: QuotaRecoveryAction) {
        when (action) {
            QuotaRecoveryAction.ReviewActiveUploads -> {
                _state.update { it.copy(step = QuotaRecoveryState.Step.Sheet) }
                loadSessions()
            }
            QuotaRecoveryAction.RetrySessions -> loadSessions()
            QuotaRecoveryAction.FreeUpSpace -> dispatch(QuotaRecoveryEvent.NavigateToFilesRoot)
            QuotaRecoveryAction.DismissDialog,
            QuotaRecoveryAction.DismissSheet,
            -> dispatch(QuotaRecoveryEvent.Close)
            is QuotaRecoveryAction.CancelDevice ->
                _state.update { it.copy(confirm = ConfirmTarget.One(action.group)) }
            QuotaRecoveryAction.CancelAll ->
                _state.update { it.copy(confirm = ConfirmTarget.All) }
            QuotaRecoveryAction.DismissConfirm ->
                _state.update { it.copy(confirm = null) }
            QuotaRecoveryAction.ConfirmCancel -> confirmCancel()
        }
    }

    private fun loadSessions() {
        viewModelScope.launch {
            _state.update { it.copy(isLoadingSessions = true, loadFailed = false) }
            when (val r = uploadRepository.listActiveUploads()) {
                is Result.Success -> _state.update {
                    it.copy(
                        isLoadingSessions = false,
                        loadFailed = false,
                        deviceGroups = groupByDevice(r.data),
                    )
                }
                is Result.Failure -> _state.update {
                    // Surface an error+retry row rather than a misleading empty
                    // sheet (REL-Q002 / OFF-Q001). Drop any stale rows.
                    it.copy(isLoadingSessions = false, loadFailed = true, deviceGroups = emptyList())
                }
            }
        }
    }

    private fun confirmCancel() {
        val target = _state.value.confirm ?: return
        val ids = when (target) {
            is ConfirmTarget.One -> target.group.uploadIds
            ConfirmTarget.All -> _state.value.deviceGroups.flatMap { it.uploadIds }
        }
        viewModelScope.launch {
            _state.update { it.copy(isCancelling = true) }
            var anyFailure = false
            for (id in ids) {
                if (uploadRepository.cancelRemote(id) is Result.Failure) anyFailure = true
            }
            // Reload so the quota bar / row list reflect the freed sessions.
            val remaining = when (val r = uploadRepository.listActiveUploads()) {
                is Result.Success -> groupByDevice(r.data)
                // Reload failed: optimistically drop the groups we just sent
                // DELETE for so the sheet doesn't show already-cancelled rows
                // (WARN-002). Best-effort — the cancels themselves may have
                // partially failed, but a stale full list is more misleading.
                is Result.Failure -> _state.value.deviceGroups.filter { g ->
                    g.uploadIds.none { it in ids }
                }
            }
            _state.update {
                it.copy(isCancelling = false, confirm = null, deviceGroups = remaining)
            }
            dispatch(
                QuotaRecoveryEvent.ShowSnackbar(
                    message = UiText.Resource(
                        if (anyFailure) Res.string.quota_cancel_error else Res.string.quota_cancel_success,
                    ),
                    kind = if (anyFailure) FoldioSnackbarKind.ERROR else FoldioSnackbarKind.SUCCESS,
                ),
            )
            // Nothing left to reclaim — close the flow.
            if (remaining.isEmpty()) dispatch(QuotaRecoveryEvent.Close)
        }
    }

    private fun dispatch(event: QuotaRecoveryEvent) {
        viewModelScope.launch { eventChannel.send(event) }
    }

    private fun groupByDevice(uploads: List<ActiveUpload>): List<DeviceUploadGroup> =
        uploads
            .groupBy { it.deviceName }
            .map { (device, rows) ->
                val accepted = rows.sumOf { (it.lastSuccessfulChunk + 1).coerceAtLeast(0) }
                val total = rows.sumOf { it.totalChunks }
                DeviceUploadGroup(
                    deviceName = device,
                    deviceKind = deviceKindOf(device),
                    uploadIds = rows.map { it.uploadId },
                    fileCount = rows.size,
                    totalBytes = rows.sumOf { it.plaintextSize },
                    progress = if (accepted == 0 || total == 0) null else accepted.toFloat() / total,
                )
            }

    /** Best-effort glyph hint from a free-text device label; `null` ⇒ OTHER. */
    private fun deviceKindOf(name: String?): VersionDeviceKind {
        val n = name?.lowercase() ?: return VersionDeviceKind.OTHER
        return when {
            LAPTOP_TOKENS.any { n.contains(it) } -> VersionDeviceKind.LAPTOP
            TABLET_TOKENS.any { n.contains(it) } -> VersionDeviceKind.TABLET
            PHONE_TOKENS.any { n.contains(it) } -> VersionDeviceKind.PHONE
            else -> VersionDeviceKind.OTHER
        }
    }

    private companion object {
        val LAPTOP_TOKENS = listOf("macbook", "imac", "laptop", "desktop", "windows", "linux")
        val TABLET_TOKENS = listOf("ipad", "tablet", "surface")
        val PHONE_TOKENS = listOf("iphone", "pixel", "galaxy", "phone", "android", "oneplus", "nexus")
    }
}
