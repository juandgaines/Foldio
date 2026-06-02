package com.plcoding.foldio.conflicts.presentation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.plcoding.foldio.core.presentation.util.ObserveAsEvents
import com.plcoding.foldio.core.presentation.util.UiText

/**
 * Host composable for the W5' conflict-resolution modal route.
 *
 * Owns the ViewModel subscription and translates one-shot
 * [ConflictResolutionEvent] emissions into [onDismiss] / [onShowSnackbar]
 * callbacks. The dialog itself is rendered by [ConflictResolutionDialog] and
 * stays purely stateless.
 *
 * Pattern matches existing nav-dialog hosts (e.g. `MovePickerDialogHost`):
 * the host VM is injected at the `composable<ConflictResolutionRoute>` layer,
 * not inside this composable.
 *
 * @param viewModel scoped to the modal route — re-created when the dialog
 *   re-opens for a different `fileId`.
 * @param onDismiss called when the user closes the dialog (× icon, scrim tap,
 *   back press, or a successful resolution event). The caller pops the modal
 *   off the nav stack.
 * @param onShowSnackbar called with the resolution outcome (success: the
 *   chosen flow's confirmation; failure: the typed error). The caller pipes
 *   into the host screen's `SnackbarHostState`.
 */
@Composable
internal fun ConflictResolutionScreen(
    viewModel: ConflictResolutionViewModel,
    onDismiss: () -> Unit,
    onShowSnackbar: (UiText, com.plcoding.foldio.core.designsystem.components.FoldioSnackbarKind) -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    ObserveAsEvents(viewModel.events) { event ->
        when (event) {
            is ConflictResolutionEvent.DismissWithSuccess -> {
                onShowSnackbar(event.message, com.plcoding.foldio.core.designsystem.components.FoldioSnackbarKind.SUCCESS)
                onDismiss()
            }
            is ConflictResolutionEvent.ShowError -> {
                onShowSnackbar(event.message, event.kind)
                // Dialog stays open per AC-W5p-B-043.
            }
            ConflictResolutionEvent.Dismiss -> onDismiss()
        }
    }

    ConflictResolutionDialog(
        state = state,
        onAction = viewModel::onAction,
    )
}
