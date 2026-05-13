package com.plcoding.foldio.navigation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.currentBackStackEntryAsState

/**
 * Sync-dot overlay for the Files tab per Figma `nav` (1052:763) `SyncDot`
 * sub-axis. None hides the dot, Syncing renders a primary dot, Failed renders
 * an error dot. The pulse animation is intentionally omitted in BottomBar to
 * avoid drawing the eye away from the active tab.
 */
enum class SyncDot {
    None,
    Syncing,
    Failed,
}

/**
 * 5-tab bottom navigation per Figma home section (755:3). Tab order:
 *   Home / Files / Recents / Sync / Settings
 *
 * PR #63 fix-loop-2 added the Sync tab (4th position). Item list lives in
 * [foldioNavItems] so this bar and [FoldioNavigationRail] stay in lock-step.
 *
 * - [filesSyncDot] surfaces a 6dp dot on the Files tab when the sync engine
 *   is actively pulling cached files (Syncing) or has hit a failure (Failed).
 * - [syncConflictCount] surfaces a small red dot on the Sync tab when one or
 *   more unresolved sync conflicts exist (count > 0). The dot is visual-only;
 *   wiring of the real conflict count is a follow-up — App.kt passes 0 today.
 */
@Composable
fun FoldioBottomBar(
    navController: NavController,
    modifier: Modifier = Modifier,
    filesSyncDot: SyncDot = SyncDot.None,
    syncConflictCount: Int = 0,
) {
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = navBackStackEntry?.destination
    val selectedItem = foldioNavItems.firstOrNull { item ->
        currentDestination?.hierarchy?.any { it.hasRoute(item.route::class) } == true
    }
    FoldioBottomBar(
        items = foldioNavItems,
        selectedItem = selectedItem,
        onItemClick = { item ->
            navController.navigate(item.route) {
                popUpTo(navController.graph.findStartDestination().id) {
                    saveState = true
                }
                launchSingleTop = true
                restoreState = true
            }
        },
        modifier = modifier,
        filesSyncDot = filesSyncDot,
        syncConflictCount = syncConflictCount,
    )
}

/**
 * Stateless overload — accepts pre-resolved [selectedItem] and an explicit
 * click callback. Used by screenshot previews and by the navController-aware
 * overload above. Per `feedback_no_remember_in_ds_components`, no nav-state
 * is read here.
 */
@Composable
fun FoldioBottomBar(
    items: List<FoldioNavItem>,
    selectedItem: FoldioNavItem?,
    onItemClick: (FoldioNavItem) -> Unit,
    modifier: Modifier = Modifier,
    filesSyncDot: SyncDot = SyncDot.None,
    syncConflictCount: Int = 0,
) {
    NavigationBar(modifier = modifier) {
        // PR #63 fix-loop-2b — selected icon + label render in
        // `colorScheme.primary` (brand blue `#4F8EF7`) per the designer
        // drilldown of `nav` (home spec `home.md:611`). Default M3 selected
        // tint resolved to white in the dark theme, which contradicted the
        // captured spec.
        val itemColors = NavigationBarItemDefaults.colors(
            selectedIconColor = MaterialTheme.colorScheme.primary,
            selectedTextColor = MaterialTheme.colorScheme.primary,
            indicatorColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
            unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
            unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        items.forEach { item ->
            val selected = item == selectedItem
            val showFilesSyncDot = item.label == "Files" && filesSyncDot != SyncDot.None
            val showSyncConflictDot = item.label == "Sync" && syncConflictCount > 0
            NavigationBarItem(
                selected = selected,
                onClick = { onItemClick(item) },
                colors = itemColors,
                icon = {
                    when {
                        showFilesSyncDot -> {
                            BadgedBox(
                                badge = { SyncStatusDotBadge(filesSyncDot) },
                            ) {
                                Icon(
                                    imageVector = item.icon,
                                    contentDescription = item.label,
                                )
                            }
                        }
                        showSyncConflictDot -> {
                            BadgedBox(
                                badge = { ConflictDotBadge() },
                            ) {
                                Icon(
                                    imageVector = item.icon,
                                    contentDescription = item.label,
                                )
                            }
                        }
                        else -> {
                            Icon(
                                imageVector = item.icon,
                                contentDescription = item.label,
                            )
                        }
                    }
                },
                label = { Text(text = item.label) },
            )
        }
    }
}

@Composable
private fun SyncStatusDotBadge(state: SyncDot) {
    val color = when (state) {
        SyncDot.None -> return
        SyncDot.Syncing -> MaterialTheme.colorScheme.primary
        SyncDot.Failed -> MaterialTheme.colorScheme.error
    }
    Box(
        modifier = Modifier
            .size(6.dp)
            .clip(CircleShape)
            .background(color),
        contentAlignment = Alignment.Center,
    ) {}
}

@Composable
private fun ConflictDotBadge() {
    Box(
        modifier = Modifier
            .size(6.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.error),
        contentAlignment = Alignment.Center,
    ) {}
}
