package com.plcoding.foldio

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import com.plcoding.foldio.core.designsystem.theme.FoldioTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.plcoding.foldio.navigation.AuthGraph
import com.plcoding.foldio.navigation.FoldioBottomBar
import com.plcoding.foldio.navigation.FileBrowserRoute
import com.plcoding.foldio.navigation.HomeGraph
import com.plcoding.foldio.navigation.RecentsRoute
import com.plcoding.foldio.navigation.SettingsRoute
import com.plcoding.foldio.navigation.authNavGraph
import com.plcoding.foldio.navigation.homeNavGraph

@Composable
fun App() {
    FoldioTheme {
        val navController = rememberNavController()
        val navBackStackEntry by navController.currentBackStackEntryAsState()
        val currentDestination = navBackStackEntry?.destination

        val showBottomBar = currentDestination?.hierarchy?.any {
            it.hasRoute(FileBrowserRoute::class) ||
                it.hasRoute(RecentsRoute::class) ||
                it.hasRoute(SettingsRoute::class)
        } == true

        Scaffold(
            bottomBar = {
                if (showBottomBar) {
                    FoldioBottomBar(navController = navController)
                }
            }
        ) { innerPadding ->
            NavHost(
                navController = navController,
                startDestination = HomeGraph,
                modifier = Modifier.padding(innerPadding)
            ) {
                authNavGraph(navController = navController)
                homeNavGraph(navController = navController)
            }
        }
    }
}
