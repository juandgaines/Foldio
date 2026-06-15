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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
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
            is QuotaRecoveryAction.CancelUpload ->
                _state.update { it.copy(confirm = ConfirmTarget.One(action.upload)) }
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
                        uploads = r.data.map { upload -> upload.toRow() },
                    )
                }
                is Result.Failure -> _state.update {
                    // Surface an error+retry row rather than a misleading empty
                    // sheet (REL-Q002 / OFF-Q001). Drop any stale rows.
                    it.copy(isLoadingSessions = false, loadFailed = true, uploads = emptyList())
                }
            }
        }
    }

    private fun confirmCancel() {
        val target = _state.value.confirm ?: return
        val ids = when (target) {
            is ConfirmTarget.One -> listOf(target.upload.uploadId)
            ConfirmTarget.All -> _state.value.uploads.map { it.uploadId }
        }
        viewModelScope.launch {
            _state.update { it.copy(isCancelling = true) }
            // Use the full cancel() (not a remote-only DELETE): the sheet lists
            // THIS device's own in-flight uploads too, so we must stop the
            // local UploadWorker — otherwise it keeps chunking and the server
            // DELETE races the S3 multipart (500 S3_ERROR "upload does not
            // exist"). cancel() tears down the Worker + temp blob + row and is
            // best-effort on the server leg, so a dead-S3 session still stops
            // locally. Run in parallel so the wait is bounded by one timeout,
            // not N×30s over a throttled tunnel; only a genuine parent-scope
            // CancellationException aborts the batch.
            val anyFailure = ids.map { id ->
                async {
                    try {
                        uploadRepository.cancel(id) is Result.Failure
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        true
                    }
                }
            }.awaitAll().any { it }
            // Refresh the list by OPTIMISTICALLY dropping the cancelled rows —
            // cancel() stopped them locally regardless of the server leg, so a
            // dead-S3 session (DELETE 500) no longer sticks in the sheet. We do
            // NOT re-fetch: GET /uploads can still echo a server-orphaned
            // session, which is exactly the "stuck download" we're removing.
            val cancelled = ids.toSet()
            val remaining = _state.value.uploads.filterNot { it.uploadId in cancelled }
            _state.update {
                it.copy(isCancelling = false, confirm = null, uploads = remaining)
            }
            when {
                // Surface failures so the user knows the server leg had trouble.
                anyFailure -> dispatch(
                    QuotaRecoveryEvent.ShowSnackbar(
                        message = UiText.Resource(Res.string.quota_cancel_error),
                        kind = FoldioSnackbarKind.ERROR,
                    ),
                )
                // Only announce success once the whole list is cleared (the
                // overlay closes, so the snackbar is unobstructed). For a
                // single cancel with rows remaining, the row vanishing from the
                // refreshed list IS the feedback and the sheet stays open.
                remaining.isEmpty() -> dispatch(
                    QuotaRecoveryEvent.ShowSnackbar(
                        message = UiText.Resource(Res.string.quota_cancel_success),
                        kind = FoldioSnackbarKind.SUCCESS,
                    ),
                )
            }
            // Close only when nothing is left to reclaim; otherwise stay on the
            // refreshed sheet so the user can cancel more.
            if (remaining.isEmpty()) dispatch(QuotaRecoveryEvent.Close)
        }
    }

    private fun dispatch(event: QuotaRecoveryEvent) {
        viewModelScope.launch { eventChannel.send(event) }
    }

    /**
     * Map one `GET /uploads` session to a display row verbatim — no grouping.
     * Progress = `(lastSuccessfulChunk + 1) / totalChunks`; `null` (queued)
     * when no chunk has been accepted yet or the chunk count is unknown.
     */
    private fun ActiveUpload.toRow(): ActiveUploadRow {
        val accepted = (lastSuccessfulChunk + 1).coerceAtLeast(0)
        return ActiveUploadRow(
            uploadId = uploadId,
            fileName = fileName,
            deviceName = deviceName,
            deviceKind = deviceKindOf(deviceName),
            sizeBytes = plaintextSize,
            progress = if (accepted == 0 || totalChunks == 0) null else accepted.toFloat() / totalChunks,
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
