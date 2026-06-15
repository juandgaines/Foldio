package com.plcoding.foldio.quotarecovery.presentation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.plcoding.foldio.core.designsystem.components.FoldioActiveUploadSessionRow
import com.plcoding.foldio.core.designsystem.components.FoldioActiveUploadsSheet
import com.plcoding.foldio.core.designsystem.components.FoldioDialog
import com.plcoding.foldio.core.designsystem.components.FoldioDialogCancelVariant
import com.plcoding.foldio.core.designsystem.components.FoldioDialogKind
import com.plcoding.foldio.core.designsystem.components.FoldioGhostButton
import com.plcoding.foldio.core.designsystem.components.FoldioSnackbarVisuals
import com.plcoding.foldio.core.designsystem.components.FoldioStorageFullDialog
import com.plcoding.foldio.core.presentation.util.ObserveAsEvents
import com.plcoding.foldio.core.presentation.util.formatFileSize
import com.plcoding.foldio.filemanagement.presentation.browser.FileBrowserAction
import com.plcoding.foldio.filemanagement.presentation.browser.QuotaRecoveryRequest
import foldio.composeapp.generated.resources.Res
import foldio.composeapp.generated.resources.action_retry
import foldio.composeapp.generated.resources.quota_active_uploads_empty
import foldio.composeapp.generated.resources.quota_active_uploads_error
import foldio.composeapp.generated.resources.quota_cancel_all_body
import foldio.composeapp.generated.resources.quota_cancel_all_confirm
import foldio.composeapp.generated.resources.quota_cancel_all_title
import foldio.composeapp.generated.resources.quota_cancel_keep
import foldio.composeapp.generated.resources.quota_cancel_one_body
import foldio.composeapp.generated.resources.quota_cancel_one_confirm
import foldio.composeapp.generated.resources.quota_cancel_one_descriptor
import foldio.composeapp.generated.resources.quota_cancel_one_title
import foldio.composeapp.generated.resources.quota_session_subtitle_progress
import foldio.composeapp.generated.resources.quota_session_subtitle_queued
import foldio.composeapp.generated.resources.quota_storage_full_body
import foldio.composeapp.generated.resources.quota_storage_full_body_full
import foldio.composeapp.generated.resources.quota_storage_full_primary
import foldio.composeapp.generated.resources.quota_storage_full_secondary
import foldio.composeapp.generated.resources.quota_storage_full_title
import foldio.composeapp.generated.resources.quota_storage_full_usage
import foldio.composeapp.generated.resources.quota_unknown_device
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

/**
 * #299 — host for the quota-exceeded recovery flow. Mounted from
 * `HomeNavGraph` while [FileBrowserState.quotaRecovery] is non-null; bridges
 * the [QuotaRecoveryViewModel] to the storage-full dialog / active-uploads
 * sheet / cancel-confirm DS atoms and routes the VM's one-time events back to
 * the surrounding [FileBrowserAction] handler + the shared snackbar host.
 *
 * Like `MovePickerDialogHost`, the VM is wrapped in [key] so each open gets a
 * **fresh** instance — here keyed on [QuotaRecoveryRequest.token] (a monotonic
 * id) so two consecutive `409`s with byte-identical `details` still re-create
 * the flow at its initial [QuotaRecoveryState.Step.Dialog] step rather than
 * re-showing a stale sheet.
 *
 * @param request The pending overlay request (quota details + open token).
 * @param snackbarHostState Shared host for the cancel success/error snackbars.
 * @param snackbarScope A scope that OUTLIVES this overlay (the route's scope) —
 *   the cancel snackbar is launched on it so showing it does NOT block the
 *   event collector, letting the `Close` event dismiss the sheet/dialog first
 *   before the snackbar appears (#299 device-test fix).
 * @param onAction Surrounding FileBrowser dispatcher — receives
 *   [FileBrowserAction.NavigateToRoot] / [FileBrowserAction.DismissQuotaRecovery].
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuotaRecoveryOverlay(
    request: QuotaRecoveryRequest,
    snackbarHostState: SnackbarHostState,
    snackbarScope: CoroutineScope,
    onAction: (FileBrowserAction) -> Unit,
) {
    key(request.token) {
        val viewModel = koinViewModel<QuotaRecoveryViewModel>(
            parameters = { parametersOf(request.details) },
        )
        val state by viewModel.state.collectAsStateWithLifecycle()

        ObserveAsEvents(viewModel.events) { event ->
            when (event) {
                is QuotaRecoveryEvent.ShowSnackbar -> {
                    // Launch on the route scope (NOT the collector): showSnackbar
                    // suspends until dismissed, so running it inline would block
                    // the next event (Close) and keep the sheet open over the
                    // snackbar. Off-collector, Close is processed immediately and
                    // the snackbar surfaces on top of the dismissed sheet.
                    snackbarScope.launch {
                        snackbarHostState.currentSnackbarData?.dismiss()
                        snackbarHostState.showSnackbar(
                            FoldioSnackbarVisuals(
                                message = event.message.asStringAsync(),
                                kind = event.kind,
                            ),
                        )
                    }
                }
                QuotaRecoveryEvent.NavigateToFilesRoot -> {
                    onAction(FileBrowserAction.NavigateToRoot)
                    onAction(FileBrowserAction.DismissQuotaRecovery)
                }
                QuotaRecoveryEvent.Close -> onAction(FileBrowserAction.DismissQuotaRecovery)
            }
        }

        when (state.step) {
            QuotaRecoveryState.Step.Dialog -> {
                val quota = state.quota
                val used = quota.storedBytes + quota.reservedBytes
                // Branch on the 409 details: genuinely full (nothing to
                // reclaim) leads with "Free up space"; otherwise other devices'
                // uploads hold the space, so lead with "Review active uploads".
                val genuinelyFull = quota.isGenuinelyFull
                val reviewLabel = stringResource(Res.string.quota_storage_full_primary)
                val freeLabel = stringResource(Res.string.quota_storage_full_secondary)
                FoldioStorageFullDialog(
                    usedBytes = used,
                    totalBytes = quota.quotaBytes,
                    title = stringResource(Res.string.quota_storage_full_title),
                    body = stringResource(
                        if (genuinelyFull) {
                            Res.string.quota_storage_full_body_full
                        } else {
                            Res.string.quota_storage_full_body
                        },
                    ),
                    usageCaption = stringResource(
                        Res.string.quota_storage_full_usage,
                        formatFileSize(used),
                        formatFileSize(quota.quotaBytes),
                    ),
                    primaryLabel = if (genuinelyFull) freeLabel else reviewLabel,
                    secondaryLabel = if (genuinelyFull) reviewLabel else freeLabel,
                    onPrimary = {
                        viewModel.onAction(
                            if (genuinelyFull) {
                                QuotaRecoveryAction.FreeUpSpace
                            } else {
                                QuotaRecoveryAction.ReviewActiveUploads
                            },
                        )
                    },
                    onSecondary = {
                        viewModel.onAction(
                            if (genuinelyFull) {
                                QuotaRecoveryAction.ReviewActiveUploads
                            } else {
                                QuotaRecoveryAction.FreeUpSpace
                            },
                        )
                    },
                    onDismiss = { viewModel.onAction(QuotaRecoveryAction.DismissDialog) },
                )
            }

            QuotaRecoveryState.Step.Sheet -> {
                FoldioActiveUploadsSheet(
                    deviceCount = state.deviceGroups.size,
                    onDismiss = { viewModel.onAction(QuotaRecoveryAction.DismissSheet) },
                    onCancelAll = { viewModel.onAction(QuotaRecoveryAction.CancelAll) },
                    sessionRows = {
                        sessionRows(
                            state = state,
                            onCancelDevice = { group ->
                                viewModel.onAction(QuotaRecoveryAction.CancelDevice(group))
                            },
                            onRetry = { viewModel.onAction(QuotaRecoveryAction.RetrySessions) },
                        )
                    },
                )
                ConfirmDialog(
                    state = state,
                    onConfirm = { viewModel.onAction(QuotaRecoveryAction.ConfirmCancel) },
                    onDismiss = { viewModel.onAction(QuotaRecoveryAction.DismissConfirm) },
                )
            }
        }
    }
}

/** Emits the loading / error / empty state or the per-device rows into the sheet. */
private fun LazyListScope.sessionRows(
    state: QuotaRecoveryState,
    onCancelDevice: (DeviceUploadGroup) -> Unit,
    onRetry: () -> Unit,
) {
    when {
        state.isLoadingSessions -> item(key = "quota-sessions-loading") {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 24.dp),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator(modifier = Modifier.size(28.dp))
            }
        }

        state.loadFailed -> item(key = "quota-sessions-error") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 24.dp, horizontal = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = stringResource(Res.string.quota_active_uploads_error),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                FoldioGhostButton(
                    text = stringResource(Res.string.action_retry),
                    onClick = onRetry,
                )
            }
        }

        state.deviceGroups.isEmpty() -> item(key = "quota-sessions-empty") {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 24.dp, horizontal = 16.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(Res.string.quota_active_uploads_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        }

        else -> items(
            items = state.deviceGroups,
            key = { group -> group.uploadIds.firstOrNull() ?: group.deviceName.orEmpty() },
        ) { group ->
            FoldioActiveUploadSessionRow(
                deviceName = group.deviceName ?: stringResource(Res.string.quota_unknown_device),
                subtitle = deviceSubtitle(group),
                deviceKind = group.deviceKind,
                progress = group.progress,
                onCancel = { onCancelDevice(group) },
                cancelEnabled = !state.isCancelling,
            )
        }
    }
}

/** Cancel-confirm dialog overlaid on the sheet; no-op when nothing is pending. */
@Composable
private fun ConfirmDialog(
    state: QuotaRecoveryState,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    when (val confirm = state.confirm) {
        is ConfirmTarget.One -> {
            val deviceName = confirm.group.deviceName
                ?: stringResource(Res.string.quota_unknown_device)
            val descriptor = stringResource(
                Res.string.quota_cancel_one_descriptor,
                confirm.group.fileCount,
                formatFileSize(confirm.group.totalBytes),
            )
            FoldioDialog(
                title = stringResource(Res.string.quota_cancel_one_title, deviceName),
                body = stringResource(Res.string.quota_cancel_one_body, descriptor),
                confirmText = stringResource(Res.string.quota_cancel_one_confirm),
                cancelText = stringResource(Res.string.quota_cancel_keep),
                onConfirm = onConfirm,
                onCancel = onDismiss,
                kind = FoldioDialogKind.DESTRUCTIVE,
                cancelButtonVariant = FoldioDialogCancelVariant.GHOST,
                isConfirmLoading = state.isCancelling,
                isConfirmEnabled = !state.isCancelling,
            )
        }
        ConfirmTarget.All -> {
            val total = state.deviceGroups.sumOf { it.uploadIds.size }
            FoldioDialog(
                title = stringResource(Res.string.quota_cancel_all_title),
                body = stringResource(Res.string.quota_cancel_all_body, total),
                confirmText = stringResource(Res.string.quota_cancel_all_confirm),
                cancelText = stringResource(Res.string.quota_cancel_keep),
                onConfirm = onConfirm,
                onCancel = onDismiss,
                kind = FoldioDialogKind.DESTRUCTIVE,
                cancelButtonVariant = FoldioDialogCancelVariant.GHOST,
                isConfirmLoading = state.isCancelling,
                isConfirmEnabled = !state.isCancelling,
            )
        }
        null -> Unit
    }
}

/** "12 files · 340 MB · 60%" / "… · Queued" — pre-formatted for the row atom. */
@Composable
private fun deviceSubtitle(group: DeviceUploadGroup): String {
    val size = formatFileSize(group.totalBytes)
    return if (group.progress != null) {
        // Build "60%" in code — the literal '%' must not be in the format
        // string (composeResources renders "%%" verbatim, not as one '%').
        val percent = "${(group.progress * 100).roundToInt()}%"
        stringResource(Res.string.quota_session_subtitle_progress, group.fileCount, size, percent)
    } else {
        stringResource(Res.string.quota_session_subtitle_queued, group.fileCount, size)
    }
}
