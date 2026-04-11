package com.plcoding.foldio

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.plcoding.foldio.auth.domain.SessionManager
import com.plcoding.foldio.core.designsystem.components.FoldioLoadingIndicator
import com.plcoding.foldio.core.designsystem.theme.FoldioTheme
import com.plcoding.foldio.core.preferences.OnboardingPreferences
import com.plcoding.foldio.navigation.AuthGraph
import com.plcoding.foldio.navigation.FileBrowserRoute
import com.plcoding.foldio.navigation.FoldioBottomBar
import com.plcoding.foldio.navigation.HomeGraph
import com.plcoding.foldio.navigation.LoginRoute
import com.plcoding.foldio.navigation.OnboardingRoute
import com.plcoding.foldio.navigation.RecentsRoute
import com.plcoding.foldio.navigation.SettingsRoute
import com.plcoding.foldio.navigation.authNavGraph
import com.plcoding.foldio.navigation.homeNavGraph
import kotlinx.coroutines.flow.drop
import org.koin.compose.koinInject

@Composable
fun App() {
    FoldioTheme {
        // Root session gate (Step 1.5). Owns the single source of truth for "which
        // graph is the user currently allowed to see" by combining two inputs:
        //   1. SessionManager.isLoggedIn — hydrated asynchronously from encrypted
        //      storage on app start. Any future flip (login, logout, token-refresh
        //      failure, or SSE SESSION_REVOKED event in Wave 2) re-routes the user.
        //   2. OnboardingPreferences.isOnboardingComplete — one-shot device-local
        //      flag (AC-001-059). Cleared by uninstall.
        val sessionManager = koinInject<SessionManager>()
        val onboardingPreferences = koinInject<OnboardingPreferences>()

        val isLoggedIn by sessionManager.isLoggedIn.collectAsStateWithLifecycle(
            initialValue = false
        )

        // `isHydrated` flips to true after SessionManagerImpl finishes its init-block
        // read of encrypted storage (whether or not a session was found). Without
        // gating on this, a cold start with a persisted refresh token briefly shows
        // the Login screen because `isLoggedIn` starts at `false` until hydration
        // resolves.
        val isHydrated by sessionManager.isHydrated.collectAsStateWithLifecycle()

        // One-shot async read. Null means "not yet resolved" — we render a loading
        // indicator until it flips to true/false so the UI never flashes the wrong
        // start destination on cold start.
        var isOnboardingComplete by remember { mutableStateOf<Boolean?>(null) }
        LaunchedEffect(Unit) {
            isOnboardingComplete = onboardingPreferences.isOnboardingComplete()
        }

        val onboardingState = isOnboardingComplete
        if (onboardingState == null || !isHydrated) {
            // Loading branch — both async gates (onboarding flag + session hydration)
            // must resolve before we can pick the right start destination. Keeping this
            // inside the same composition scope as the NavHost branch (if/else instead
            // of early return) avoids discarding downstream state on recomposition.
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                FoldioLoadingIndicator()
            }
        } else {
            // Root NavHost only navigates between TOP-LEVEL graphs. OnboardingRoute and
            // LoginRoute are both nested inside AuthGraph — see `authNavGraph`. We tell
            // the nested graph which inner destination to start at via [authStartDestination]
            // so a NavGraph can always resolve its startDestination against its own
            // children.
            val rootStartDestination: Any = if (isLoggedIn) HomeGraph else AuthGraph
            val authStartDestination: Any = if (!onboardingState) OnboardingRoute else LoginRoute

            val navController = rememberNavController()
            val navBackStackEntry by navController.currentBackStackEntryAsState()
            val currentDestination = navBackStackEntry?.destination

            val showBottomBar = currentDestination?.hierarchy?.any {
                it.hasRoute(FileBrowserRoute::class) ||
                    it.hasRoute(RecentsRoute::class) ||
                    it.hasRoute(SettingsRoute::class)
            } == true

            // SESSION_REVOKED handling (AC-001-022): the navigation reaction below is the
            // single point where UI responds to session loss. Wave 2's SSE client will call
            // sessionManager.clearSession() on SESSION_REVOKED events, which will trip this
            // flow and route the user to login just like logout does. The same collector
            // also handles the positive case — a successful login (or register) flips
            // isLoggedIn to true and we jump into HomeGraph, popping the entire auth stack.
            //
            // We use snapshotFlow { isLoggedIn }.drop(1) so the initial emission (which
            // matches the startDestination computed above) does NOT trigger a redundant
            // navigation on first composition.
            LaunchedEffect(navController) {
                snapshotFlow { isLoggedIn }
                    .drop(1)
                    .collect { loggedIn ->
                        if (loggedIn) {
                            navController.navigate(HomeGraph) {
                                popUpTo(AuthGraph) { inclusive = true }
                                launchSingleTop = true
                            }
                        } else {
                            // On session loss, re-enter the AuthGraph (which will pick up
                            // LoginRoute as its inner start destination at this point —
                            // onboarding has already been completed if we ever got to
                            // HomeGraph). Pop HomeGraph off the stack so Back exits.
                            navController.navigate(AuthGraph) {
                                popUpTo(HomeGraph) { inclusive = true }
                                launchSingleTop = true
                            }
                        }
                    }
            }

            Scaffold(
                bottomBar = {
                    if (showBottomBar) {
                        FoldioBottomBar(navController = navController)
                    }
                }
            ) { innerPadding ->
                NavHost(
                    navController = navController,
                    startDestination = rootStartDestination,
                    modifier = Modifier.padding(innerPadding)
                ) {
                    authNavGraph(
                        navController = navController,
                        startDestination = authStartDestination,
                    )
                    homeNavGraph(navController = navController)
                }
            }
        }
    }
}
