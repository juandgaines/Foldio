package com.plcoding.foldio.sync.presentation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.plcoding.foldio.core.designsystem.components.FoldioBrandTopBar
import com.plcoding.foldio.core.designsystem.components.FoldioScaffold
import foldio.composeapp.generated.resources.Res
import foldio.composeapp.generated.resources.sync_placeholder_subtitle
import foldio.composeapp.generated.resources.sync_placeholder_title
import org.jetbrains.compose.resources.stringResource

/**
 * Placeholder Sync tab introduced by PR #63 fix-loop-2.
 *
 * The 5-tab nav (Home / Files / Recents / Sync / Settings) reserves this
 * surface as the entry point for the future Sync activity feature (conflict
 * queue, retry controls, peer-device list — Figma `Sync` section 1444:8111).
 * For this fix-loop we render a minimal scaffold with a "coming soon"
 * message so the tab is navigable end-to-end while the real surface ships
 * in a follow-up wave.
 *
 * Owns its own [FoldioScaffold] per `feedback_root_column_not_scaffold` — no
 * bottom bar slot, the root shell in App.kt owns chrome.
 */
@Composable
fun SyncPlaceholderScreen(
    modifier: Modifier = Modifier,
    avatarInitial: String = "?",
    onAvatarClick: (() -> Unit)? = null,
) {
    FoldioScaffold(
        modifier = modifier,
        topBar = {
            FoldioBrandTopBar(
                avatarInitial = avatarInitial,
                onAvatarClick = onAvatarClick,
            )
        },
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 32.dp),
            contentAlignment = Alignment.Center,
        ) {
            androidx.compose.foundation.layout.Column(
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = stringResource(Res.string.sync_placeholder_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                )
                Text(
                    text = stringResource(Res.string.sync_placeholder_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        }
    }
}
