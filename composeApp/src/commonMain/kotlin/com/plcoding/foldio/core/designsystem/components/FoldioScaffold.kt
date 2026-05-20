package com.plcoding.foldio.core.designsystem.components

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarData
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

// Screen-level scaffold. Owns the full inset chain via WindowInsets.safeDrawing
// (status bar + nav bar + IME) so individual screens don't have to sprinkle
// imePadding()/statusBarsPadding() around. Callers: if this is ever nested
// under another Scaffold that also applies window insets, only one level
// should consume them — otherwise padding doubles.
//
// [snackbarContent] hoists the per-snackbar render so callers can replace
// the M3 default `Snackbar` with `FoldioSnackbar` (driven by a custom
// [androidx.compose.material3.SnackbarVisuals] subclass that carries the
// `FoldioSnackbarKind`). Default = the M3 `Snackbar` rendered by
// `SnackbarHost`; pass `snackbarContent = null` to suppress rendering, or
// `snackbarContent = { data -> FoldioSnackbar(data.visuals.message, ...) }`
// to plug in the DS snackbar.
@Composable
fun FoldioScaffold(
    topBar: @Composable () -> Unit = {},
    bottomBar: @Composable () -> Unit = {},
    floatingActionButton: @Composable () -> Unit = {},
    snackbarHostState: SnackbarHostState? = null,
    snackbarContent: (@Composable (SnackbarData) -> Unit)? = null,
    modifier: Modifier = Modifier,
    content: @Composable (PaddingValues) -> Unit
) {
    Scaffold(
        modifier = modifier,
        topBar = topBar,
        bottomBar = bottomBar,
        floatingActionButton = floatingActionButton,
        snackbarHost = {
            if (snackbarHostState != null) {
                if (snackbarContent != null) {
                    SnackbarHost(
                        hostState = snackbarHostState,
                        snackbar = { data -> snackbarContent(data) },
                    )
                } else {
                    SnackbarHost(hostState = snackbarHostState)
                }
            }
        },
        contentWindowInsets = WindowInsets.safeDrawing,
    ) { padding ->
        content(padding)
    }
}
