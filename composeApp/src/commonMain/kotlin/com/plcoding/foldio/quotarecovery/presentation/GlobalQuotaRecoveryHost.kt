package com.plcoding.foldio.quotarecovery.presentation

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.compose.koinInject

/**
 * #299 — app-level mount for the quota-recovery overlay. Observes the global
 * [QuotaRecoverySignal] and renders [QuotaRecoveryOverlay] regardless of which
 * screen the user is on, mirroring `GlobalBatchUploadSheetHost`. Mounted once
 * in `App.kt` (logged-in scope, above the bottom-nav `NavHost`) so a quota 409
 * raised by an upload the user kicked off then navigated away from still
 * surfaces its recovery flow.
 *
 * @param snackbarHostState The app's root snackbar host (cancel result snackbars).
 * @param onNavigateToFilesRoot "Free up space" — call site navigates to the
 *   Files root via the root NavController (the overlay/VM stay Route-free).
 */
@Composable
fun GlobalQuotaRecoveryHost(
    snackbarHostState: SnackbarHostState,
    onNavigateToFilesRoot: () -> Unit,
) {
    val signal = koinInject<QuotaRecoverySignal>()
    val request by signal.request.collectAsStateWithLifecycle()
    // App-scoped scope (outlives the overlay) so the cancel snackbar isn't tied
    // to the overlay's composition — lets the sheet/dialog dismiss first.
    val snackbarScope = rememberCoroutineScope()

    request?.let { req ->
        QuotaRecoveryOverlay(
            request = req,
            snackbarHostState = snackbarHostState,
            snackbarScope = snackbarScope,
            onNavigateToFilesRoot = {
                onNavigateToFilesRoot()
                signal.dismiss()
            },
            onDismiss = { signal.dismiss() },
        )
    }
}
