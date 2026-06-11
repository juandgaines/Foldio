package com.plcoding.foldio.screenshots

import android.content.res.Configuration
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.android.tools.screenshot.PreviewTest
import com.plcoding.foldio.core.designsystem.components.FoldioAvatar
import com.plcoding.foldio.core.designsystem.components.FoldioBrandTopBar
import com.plcoding.foldio.core.designsystem.theme.FoldioTheme
import com.plcoding.foldio.navigation.FoldioBottomBar
import com.plcoding.foldio.navigation.FoldioNavigationRail
import com.plcoding.foldio.navigation.foldioNavItems

// ---------------------------------------------------------------------------
// DS preview goldens for PR #63 fix-loop-2:
//   - FoldioAvatar (initial + onClick)
//   - FoldioNavigationRail (5 tabs, current selection, conflict dot)
//   - FoldioBottomBar (5 tabs incl. Sync, conflict dot)
//   - FoldioBrandTopBar (default avatar + accent-tinted folder/wordmark)
//
// Uses the stateless overloads (items + selectedItem + onItemClick) so the
// screenshot source set doesn't have to pull in the nav-compose runtime.
//
// Issue #107-A: removed SyncDot / filesSyncDot from previews — the Files tab
// no longer renders a sync-status dot. Goldens for the conflict-dot previews
// now only exercise the Sync-tab red dot.
// ---------------------------------------------------------------------------

@Composable
private fun DarkSurface(content: @Composable () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.background) {
        Box(modifier = Modifier.padding(16.dp)) {
            content()
        }
    }
}

@PreviewTest
@Preview(
    name = "FoldioAvatar - default",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = 120,
)
@Composable
fun FoldioAvatarDefaultPreview() {
    FoldioTheme(darkTheme = true) {
        DarkSurface {
            FoldioAvatar(
                initial = "J",
                contentDescription = "Account",
            )
        }
    }
}

@PreviewTest
@Preview(
    name = "FoldioAvatar - placeholder",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = 120,
)
@Composable
fun FoldioAvatarPlaceholderPreview() {
    FoldioTheme(darkTheme = true) {
        DarkSurface {
            FoldioAvatar(initial = "?")
        }
    }
}

@PreviewTest
@Preview(
    name = "FoldioBrandTopBar - default",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = 390,
)
@Composable
fun FoldioBrandTopBarDefaultPreview() {
    FoldioTheme(darkTheme = true) {
        FoldioBrandTopBar(
            avatarInitial = "J",
            avatarContentDescription = "Account",
        )
    }
}

@PreviewTest
@Preview(
    name = "FoldioBottomBar - 5 tabs - default",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = 411,
)
@Composable
fun FoldioBottomBar5TabsDefaultPreview() {
    FoldioTheme(darkTheme = true) {
        FoldioBottomBar(
            items = foldioNavItems,
            selectedItem = foldioNavItems.first(),
            onItemClick = {},
        )
    }
}

@PreviewTest
@Preview(
    name = "FoldioBottomBar - sync conflict dot",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = 411,
)
@Composable
fun FoldioBottomBarSyncConflictPreview() {
    FoldioTheme(darkTheme = true) {
        FoldioBottomBar(
            items = foldioNavItems,
            selectedItem = foldioNavItems.first(),
            onItemClick = {},
            syncConflictCount = 3,
        )
    }
}

@PreviewTest
@Preview(
    name = "FoldioNavigationRail - 5 tabs - default",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = 80,
    heightDp = 600,
)
@Composable
fun FoldioNavigationRailDefaultPreview() {
    FoldioTheme(darkTheme = true) {
        FoldioNavigationRail(
            items = foldioNavItems,
            selectedItem = foldioNavItems.first(),
            onItemClick = {},
        )
    }
}

@PreviewTest
@Preview(
    name = "FoldioNavigationRail - sync conflict dot",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = 80,
    heightDp = 600,
)
@Composable
fun FoldioNavigationRailSyncConflictPreview() {
    FoldioTheme(darkTheme = true) {
        FoldioNavigationRail(
            items = foldioNavItems,
            selectedItem = foldioNavItems.first(),
            onItemClick = {},
            syncConflictCount = 2,
        )
    }
}
