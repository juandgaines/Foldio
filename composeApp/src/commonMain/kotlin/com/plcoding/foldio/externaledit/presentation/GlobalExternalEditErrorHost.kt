package com.plcoding.foldio.externaledit.presentation

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.plcoding.foldio.core.designsystem.components.FoldioSnackbarKind
import com.plcoding.foldio.core.designsystem.components.FoldioSnackbarVisuals
import foldio.composeapp.generated.resources.Res
import foldio.composeapp.generated.resources.external_edit_open_failed
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject

/**
 * App-level mount that surfaces external edit/view open failures (#323 review).
 * The decrypt-on-open runs on the SAF binder thread while Foldio is backgrounded,
 * so the failure can't be caught in the launching ViewModel; instead
 * `ExternalEditCoordinator` raises [ExternalEditErrorSignal] and this host shows
 * one snackbar when the user is back in Foldio, then consumes the signal.
 * Mounted once in `App.kt` (logged-in scope) on the app's root snackbar host.
 */
@Composable
fun GlobalExternalEditErrorHost(snackbarHostState: SnackbarHostState) {
    val signal = koinInject<ExternalEditErrorSignal>()
    val token by signal.token.collectAsStateWithLifecycle()
    val message = stringResource(Res.string.external_edit_open_failed)

    token?.let {
        androidx.compose.runtime.LaunchedEffect(it) {
            snackbarHostState.showSnackbar(
                FoldioSnackbarVisuals(message = message, kind = FoldioSnackbarKind.ERROR),
            )
            signal.consume()
        }
    }
}
