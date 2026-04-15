package com.plcoding.foldio.core.designsystem.components

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

// Screen-level scaffold. Owns the full inset chain via WindowInsets.safeDrawing
// (status bar + nav bar + IME) so individual screens don't have to sprinkle
// imePadding()/statusBarsPadding() around. Callers: if this is ever nested
// under another Scaffold that also applies window insets, only one level
// should consume them — otherwise padding doubles.
@Composable
fun FoldioScaffold(
    topBar: @Composable () -> Unit = {},
    bottomBar: @Composable () -> Unit = {},
    floatingActionButton: @Composable () -> Unit = {},
    snackbarHostState: SnackbarHostState? = null,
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
                SnackbarHost(hostState = snackbarHostState)
            }
        },
        contentWindowInsets = WindowInsets.safeDrawing,
    ) { padding ->
        content(padding)
    }
}
