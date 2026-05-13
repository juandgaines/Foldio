package com.plcoding.foldio.navigation

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.ui.graphics.vector.ImageVector

/**
 * One item in the bottom-bar / nav-rail shell. Extracted from the legacy
 * `BottomNavItem` so both [FoldioBottomBar] and [FoldioNavigationRail] consume
 * the same list and stay in lock-step on tab order + icons.
 *
 * PR #63 fix-loop-2 — 5 tabs (Home / Files / Recents / Sync / Settings) per
 * Figma home section (755:3). Sync is the new 4th tab and is the placeholder
 * landing surface; the full Sync feature is a follow-up.
 *
 * @param label user-visible label (currently hardcoded English; nav-strings
 *   migration is a separate follow-up that touches every tab).
 * @param icon Material filled glyph.
 * @param route typed route the tab navigates to.
 */
data class FoldioNavItem(
    val label: String,
    val icon: ImageVector,
    val route: Any,
)

/**
 * Canonical 5-tab order. Both bottom-bar and nav-rail render this list.
 */
val foldioNavItems: List<FoldioNavItem> = listOf(
    FoldioNavItem(
        label = "Home",
        icon = Icons.Default.Home,
        route = HomeRoute,
    ),
    FoldioNavItem(
        label = "Files",
        icon = Icons.Default.Folder,
        route = FileBrowserRoute(),
    ),
    FoldioNavItem(
        label = "Recents",
        icon = Icons.AutoMirrored.Default.List,
        route = RecentsRoute,
    ),
    FoldioNavItem(
        label = "Sync",
        icon = Icons.Default.CloudSync,
        route = SyncRoute,
    ),
    FoldioNavItem(
        label = "Settings",
        icon = Icons.Default.Settings,
        route = SettingsRoute,
    ),
)
