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
 * 5-tab bottom navigation per Figma home section (755:3). Tab order:
 *   Home / Files / Recents / Sync / Settings
 *
 * PR #63 fix-loop-2 added the Sync tab (4th position). Item list lives in
 * [foldioNavItems] so this bar and [FoldioNavigationRail] stay in lock-step.
 *
 * - [syncConflictCount] surfaces a small red dot on the Sync tab when one or
 *   more unresolved sync conflicts exist (count > 0). The dot is visual-only;
 *   wiring of the real conflict count is a follow-up — App.kt passes 0 today.
 *
 * Issue #107-A: the Files tab previously rendered a sync-status dot driven by
 * [SyncRepository.status]. Per user request the Files icon is now just the
 * icon with no badge. The [SyncDot] enum, the [filesSyncDot] parameter, and
 * the [SyncStatusDotBadge] private composable have all been removed. Only the
 * Sync-tab conflict dot ([syncConflictCount]) is retained.
 */
@Composable
fun FoldioBottomBar(
    navController: NavController,
    modifier: Modifier = Modifier,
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
            // Issue #107-B: intermittent Home-tab no-op from inside Files.
            //
            // Root cause: the previous code used `launchSingleTop = true`
            // unconditionally. When the user taps Home from FileBrowserRoute,
            // `popUpTo(HomeRoute.id)` pops FileBrowserRoute and exposes
            // HomeRoute as the current back-stack top. The subsequent
            // `navigate(HomeRoute) { launchSingleTop = true }` then sees
            // HomeRoute ALREADY at the top and silently reuses the existing
            // back-stack entry — no new navigation event fires, so the NavHost
            // does not re-render and the user perceives the tap as a no-op.
            //
            // Fix: only set `launchSingleTop = true` when the user is
            // tapping the ALREADY-SELECTED tab (to prevent stacking duplicate
            // entries for the same tab). For cross-tab navigation (e.g.
            // Files → Home), `launchSingleTop = false` lets Navigation push
            // a fresh entry even if the destination exists on the stack,
            // guaranteeing that the NavHost transitions to it visibly.
            val isCurrentTab = item == selectedItem
            navController.navigate(item.route) {
                popUpTo(navController.graph.findStartDestination().id) {
                    saveState = true
                }
                launchSingleTop = isCurrentTab
                restoreState = true
            }
        },
        modifier = modifier,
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
            val showSyncConflictDot = item.label == "Sync" && syncConflictCount > 0
            NavigationBarItem(
                selected = selected,
                onClick = { onItemClick(item) },
                colors = itemColors,
                icon = {
                    if (showSyncConflictDot) {
                        BadgedBox(
                            badge = { ConflictDotBadge() },
                        ) {
                            Icon(
                                imageVector = item.icon,
                                contentDescription = item.label,
                            )
                        }
                    } else {
                        Icon(
                            imageVector = item.icon,
                            contentDescription = item.label,
                        )
                    }
                },
                label = { Text(text = item.label) },
            )
        }
    }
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
