package com.plcoding.foldio.navigation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.unit.Dp
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.currentBackStackEntryAsState

/**
 * Side nav-rail counterpart to [FoldioBottomBar] for medium+ widths
 * (≥ 600dp). 80dp wide, labels always visible, same 5-tab order driven by
 * [foldioNavItems].
 *
 * PR #63 fix-loop-2 — App.kt swaps in the rail when
 * `DeviceConfiguration.isWideScreen` so tablets and desktop land with a
 * vertical nav anchored to the start edge instead of the phone-style bottom
 * bar.
 *
 * Behaviour mirrors the bottom bar:
 * - [syncConflictCount] shows a red dot on the Sync tab when count > 0.
 *
 * Issue #107-A: the Files tab previously rendered a sync-status dot
 * ([SyncDot] / [filesSyncDot]). Removed per user request — the Files icon
 * is now just the icon with no badge. The Sync-tab conflict dot
 * ([syncConflictCount]) is retained.
 */
@Composable
fun FoldioNavigationRail(
    navController: NavController,
    modifier: Modifier = Modifier,
    syncConflictCount: Int = 0,
    widthDp: Dp = 80.dp,
) {
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = navBackStackEntry?.destination
    val selectedItem = foldioNavItems.firstOrNull { item ->
        currentDestination?.hierarchy?.any { it.hasRoute(item.route::class) } == true
    }
    FoldioNavigationRail(
        items = foldioNavItems,
        selectedItem = selectedItem,
        onItemClick = { item ->
            // Issue #107-B: mirrors the fix in FoldioBottomBar — only set
            // launchSingleTop = true for same-tab re-taps. Cross-tab navigation
            // (e.g. Files → Home) must use launchSingleTop = false so that
            // after popUpTo exposes HomeRoute at the top of the back stack,
            // Navigation still fires a real nav event rather than silently
            // reusing the existing entry. See FoldioBottomBar KDoc for the
            // full root-cause explanation.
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
        widthDp = widthDp,
    )
}

/**
 * Stateless overload — see [FoldioBottomBar] equivalent for the rationale.
 *
 * `widthDp` defaults to Material 3's 80dp NavigationRail spec. Callers that
 * need to grow the rail on wider canvases (tablet, desktop) pass a custom
 * value — see `DeviceConfiguration.navigationRailWidth()`.
 */
@Composable
fun FoldioNavigationRail(
    items: List<FoldioNavItem>,
    selectedItem: FoldioNavItem?,
    onItemClick: (FoldioNavItem) -> Unit,
    modifier: Modifier = Modifier,
    syncConflictCount: Int = 0,
    widthDp: Dp = 80.dp,
) {
    NavigationRail(modifier = modifier.width(widthDp)) {
        // PR #63 fix-loop-2b — selected icon + label render in
        // `colorScheme.primary` (brand blue `#4F8EF7`) per the designer
        // drilldown of `nav` (home spec `home.md:611`). Default M3 selected
        // tint resolved to white in the dark theme, which contradicted the
        // captured spec.
        val itemColors = NavigationRailItemDefaults.colors(
            selectedIconColor = MaterialTheme.colorScheme.primary,
            selectedTextColor = MaterialTheme.colorScheme.primary,
            indicatorColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
            unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
            unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        items.forEach { item ->
            val selected = item == selectedItem
            val showSyncConflictDot = item.label == "Sync" && syncConflictCount > 0
            NavigationRailItem(
                selected = selected,
                onClick = { onItemClick(item) },
                colors = itemColors,
                icon = {
                    if (showSyncConflictDot) {
                        BadgedBox(
                            badge = { RailConflictDotBadge() },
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
                label = {
                    // PR #63 fix-loop-5 — labels constrained to a single line
                    // with ellipsis overflow. M3 NavigationRailItem allows
                    // multi-line labels by default; a live capture on a Pixel
                    // 8 Pro showed "Recents" / "Settings" wrapping mid-word at
                    // the previous 96dp rail width. Pairs with the width bump
                    // to 112dp in `DeviceConfiguration.navigationRailWidth()`
                    // as defence-in-depth: even if a future viewport gets
                    // cramped, labels clip with "…" instead of wrapping.
                    Text(
                        text = item.label,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                alwaysShowLabel = true,
            )
        }
    }
}

@Composable
private fun RailConflictDotBadge() {
    Box(
        modifier = Modifier
            .size(6.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.error),
        contentAlignment = Alignment.Center,
    ) {}
}
