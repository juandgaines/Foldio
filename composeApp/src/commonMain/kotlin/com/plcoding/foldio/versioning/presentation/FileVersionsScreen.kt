package com.plcoding.foldio.versioning.presentation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.plcoding.foldio.core.designsystem.components.FoldioScaffold

/**
 * [FUTURE-PHASE] STUB — not for end-user use.
 *
 * Placeholder Versions screen — renders the file name in the header and a
 * single line of body copy. The real list / actions sheet / restore +
 * pin + cleanup flows ship in the Versioning feature pipeline run, against
 * the three Figma atoms (`version-row` 1819:11221,
 * `version-actions-sheet` 1819:11261, `version-cell` 1535:8723).
 */
@Composable
internal fun FileVersionsScreenRoot(viewModel: FileVersionsViewModel) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    FileVersionsScreen(state = state)
}

@Composable
private fun FileVersionsScreen(state: FileVersionsState) {
    FoldioScaffold { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(24.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = "Versions for ${state.fileName}",
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    text = "Scaffold only — the real list ships with the Versioning feature pipeline.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
