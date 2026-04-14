package com.plcoding.foldio.core.designsystem.components

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

// Screen-level scaffold. Owns the full inset chain — TopAppBar consumes the
// status-bar inset, FAB consumes the navigation-bar inset, IME pushes content
// up. The root in App.kt is a plain Column (not a Scaffold), so there is no
// outer scaffold competing for the same insets — see the comment in App.kt
// explaining the Option B architecture chosen after the Wave 2 inset audit.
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
    ) { padding ->
        content(padding)
    }
}
