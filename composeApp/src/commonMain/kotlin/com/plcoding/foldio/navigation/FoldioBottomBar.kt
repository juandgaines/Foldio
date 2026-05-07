package com.plcoding.foldio.navigation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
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

private data class BottomNavItem(
    val label: String,
    val icon: ImageVector,
    val route: Any,
)

private val bottomNavItems = listOf(
    BottomNavItem(
        label = "Files",
        icon = Icons.Default.Folder,
        route = FileBrowserRoute()
    ),
    BottomNavItem(
        label = "Recents",
        icon = Icons.AutoMirrored.Default.List,
        route = RecentsRoute
    ),
    BottomNavItem(
        label = "Settings",
        icon = Icons.Default.Settings,
        route = SettingsRoute
    ),
)

@Composable
fun FoldioBottomBar(
    navController: NavController,
    modifier: Modifier = Modifier,
    filesSyncDot: SyncDot = SyncDot.None,
) {
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = navBackStackEntry?.destination

    NavigationBar(modifier = modifier) {
        bottomNavItems.forEach { item ->
            val selected = currentDestination?.hierarchy?.any {
                it.hasRoute(item.route::class)
            } == true

            NavigationBarItem(
                selected = selected,
                onClick = {
                    navController.navigate(item.route) {
                        popUpTo(navController.graph.findStartDestination().id) {
                            saveState = true
                        }
                        launchSingleTop = true
                        restoreState = true
                    }
                },
                icon = {
                    val showSyncDot = item.label == "Files" && filesSyncDot != SyncDot.None
                    if (showSyncDot) {
                        BadgedBox(
                            badge = { SyncDotBadge(filesSyncDot) },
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
                    Text(text = item.label)
                }
            )
        }
    }
}

@Composable
private fun SyncDotBadge(state: SyncDot) {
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
