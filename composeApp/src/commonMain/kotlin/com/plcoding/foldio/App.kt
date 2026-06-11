package com.plcoding.foldio

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.plcoding.foldio.auth.domain.BiometricEnrolmentSignal
import com.plcoding.foldio.auth.domain.SessionEvent
import com.plcoding.foldio.auth.domain.SessionEventBus
import com.plcoding.foldio.auth.platform.AuthDeepLink
import com.plcoding.foldio.auth.platform.AuthDeepLinkRouter
import com.plcoding.foldio.auth.presentation.biometric.BiometricEnrolmentDialog
import com.plcoding.foldio.core.designsystem.components.FoldioLoadingIndicator
import com.plcoding.foldio.core.presentation.batch.GlobalBatchUploadSheetHost
import com.plcoding.foldio.core.designsystem.theme.FoldioTheme
import com.plcoding.foldio.core.designsystem.util.DeviceConfiguration
import com.plcoding.foldio.core.designsystem.util.currentDeviceConfiguration
import com.plcoding.foldio.core.designsystem.util.navigationRailWidth
import com.plcoding.foldio.notifications.NotificationsRationalePreferences
import com.plcoding.foldio.navigation.AuthGraph
import com.plcoding.foldio.navigation.BiometricUnlockRoute
import com.plcoding.foldio.navigation.EmailVerifyRoute
import com.plcoding.foldio.navigation.FileBrowserRoute
import com.plcoding.foldio.navigation.FoldioBottomBar
import com.plcoding.foldio.navigation.FoldioNavigationRail
import com.plcoding.foldio.navigation.HomeGraph
import com.plcoding.foldio.navigation.HomeRoute
import com.plcoding.foldio.navigation.LoginRoute
import com.plcoding.foldio.navigation.NotificationsRationaleRoute
import com.plcoding.foldio.navigation.OnboardingRoute
import com.plcoding.foldio.navigation.PasswordChangeConfirmRoute
import com.plcoding.foldio.navigation.RecentsRoute
import com.plcoding.foldio.navigation.SettingsRoute
import com.plcoding.foldio.navigation.SyncDot
import com.plcoding.foldio.navigation.SyncRoute
import com.plcoding.foldio.navigation.authNavGraph
import com.plcoding.foldio.navigation.homeNavGraph
import com.plcoding.foldio.settings.domain.SettingsPreferences
import com.plcoding.foldio.settings.domain.ThemeMode
import com.plcoding.foldio.sync.domain.SyncRepository
import com.plcoding.foldio.sync.domain.SyncStatus
import foldio.composeapp.generated.resources.Res
import foldio.composeapp.generated.resources.error_auth_inactivity_expired
import foldio.composeapp.generated.resources.error_auth_token_reuse
import foldio.composeapp.generated.resources.error_unauthorized
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.getString
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel

@Composable
fun App() {
    // AC-W6-appearance: the theme preference (System/Light/Dark) drives the whole
    // app's color scheme. Read it here — above FoldioTheme — so flipping it in
    // Settings re-themes everything live (SettingsPreferences.themeMode is a durable
    // DataStore Flow). SYSTEM defers to isSystemInDarkTheme(); LIGHT/DARK force it.
    val settingsPreferences = koinInject<SettingsPreferences>()
    val themeMode by settingsPreferences.themeMode
        .collectAsStateWithLifecycle(initialValue = ThemeMode.SYSTEM)
    val darkTheme = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }

    FoldioTheme(darkTheme = darkTheme) {
        // Root session gate (BUG-001). [MainViewModel] owns the single source of truth
        // for "which graph is the user currently allowed to see" by combining:
        //   1. SessionManager.isLoggedIn — hydrated asynchronously from encrypted
        //      storage on app start. Any future flip (login, logout, token-refresh
        //      failure, or SSE SESSION_REVOKED event in Wave 2) re-routes the user.
        //   2. SessionManager.isHydrated — flips to `true` after SessionManagerImpl
        //      finishes its init-block read of encrypted storage. Gating on this
        //      prevents a cold start with a persisted refresh token from briefly
        //      flashing the Login screen.
        //   3. OnboardingPreferences.isOnboardingComplete — one-shot device-local flag
        //      (AC-001-059). Cleared by uninstall.
        //
        // State lives in a ViewModel (not a composable-local `remember`) so it
        // survives configuration changes and is unit-testable in isolation.
        val mainViewModel: MainViewModel = koinViewModel()
        val uiState by mainViewModel.uiState.collectAsStateWithLifecycle()

        when (val state = uiState) {
            is MainUiState.Loading -> {
                // Loading branch — both async gates (onboarding flag + session hydration)
                // must resolve before we can pick the right start destination. Keeping
                // this inside the same composition scope as the NavHost branch
                // (when-expression instead of early return) avoids discarding downstream
                // state on recomposition.
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    FoldioLoadingIndicator()
                }
            }

            else -> {
                // Root NavHost only navigates between TOP-LEVEL graphs. OnboardingRoute,
                // LoginRoute, and BiometricUnlockRoute are all nested inside AuthGraph
                // — see `authNavGraph`. We tell the nested graph which inner destination
                // to start at via [authStartDestination] so a NavGraph can always
                // resolve its startDestination against its own children.
                //
                // UPG-001 cold-start unlock: even when the SessionManager reports
                // logged-in, we route through AuthGraph(BiometricUnlock or Login) until
                // the MasterKeyVault is populated. The master key never persists in
                // plaintext (UPG-001-022 / -024) so a cold start always starts in the
                // Locked state and must unwrap before reaching HomeGraph.
                val rootStartDestination: Any = when (state) {
                    is MainUiState.LoggedInUnlocked -> HomeGraph
                    is MainUiState.LoggedInLocked,
                    is MainUiState.NotLoggedIn -> AuthGraph
                    MainUiState.Loading -> AuthGraph // unreachable; guarded above
                }
                val authStartDestination: Any = when (state) {
                    is MainUiState.NotLoggedIn ->
                        if (!state.isOnboardingComplete) OnboardingRoute else LoginRoute
                    is MainUiState.LoggedInLocked ->
                        if (state.hasBiometricEnrolment) BiometricUnlockRoute else LoginRoute
                    is MainUiState.LoggedInUnlocked -> LoginRoute // unused; root is Home
                    MainUiState.Loading -> LoginRoute // unreachable; guarded above
                }

                val navController = rememberNavController()
                val navBackStackEntry by navController.currentBackStackEntryAsState()
                val currentDestination = navBackStackEntry?.destination

                // PR #63 fix-loop-2 — chrome (bottom-bar OR nav-rail) shows
                // on the 5 top-level shell destinations:
                // Home / Files / Recents / Sync / Settings. Auth flows,
                // MovePicker, Search etc. remain chromeless.
                val showChrome = currentDestination?.hierarchy?.any {
                    it.hasRoute(HomeRoute::class) ||
                        it.hasRoute(FileBrowserRoute::class) ||
                        it.hasRoute(RecentsRoute::class) ||
                        it.hasRoute(SyncRoute::class) ||
                        it.hasRoute(SettingsRoute::class)
                } == true

                // UPG-001 — process-wide auth deep-link consumer. Forwards the
                // emitted [AuthDeepLink] to the appropriate typed route so the
                // verification + password-change-confirm screens load with the
                // token already in their savedStateHandle.
                //
                // FIX-LOOP-4: cannot use `launchSingleTop = true` here. Navigation
                // Compose dedupes by destination *type* (NavDestination), not by
                // arg values. When the user is already on
                // `EmailVerifyRoute(email = X, token = null)` (post-register
                // Pending state) and a deep link delivers
                // `EmailVerifyRoute(token = Y)`, launchSingleTop reuses the
                // existing back-stack entry — keeping the old VM with the old
                // args and never starting the verify call. Pop the old entry
                // first (`popUpTo(...) { inclusive = true }`) so the new one
                // gets a fresh ViewModel created from the new args.
                val notificationsRationalePrefs = koinInject<NotificationsRationalePreferences>()
                val deepLinkRouter = koinInject<AuthDeepLinkRouter>()
                LaunchedEffect(navController, deepLinkRouter) {
                    deepLinkRouter.events.collect { link ->
                        when (link) {
                            is AuthDeepLink.EmailVerify -> {
                                navController.navigate(EmailVerifyRoute(token = link.token)) {
                                    popUpTo<EmailVerifyRoute> { inclusive = true }
                                }
                            }
                            is AuthDeepLink.PasswordChangeConfirm -> {
                                navController.navigate(
                                    PasswordChangeConfirmRoute(token = link.token)
                                ) {
                                    popUpTo<PasswordChangeConfirmRoute> { inclusive = true }
                                }
                            }
                        }
                        // Consume so a re-subscribe on rotation doesn't replay + re-navigate.
                        deepLinkRouter.consume()
                    }
                }

                // UPG-001 — root snackbar host for session-lifecycle messages
                // (TokenReuse, InactivityExpired, etc.). Lives at the root so
                // the message is surfaced regardless of which screen is active
                // when the bus fires.
                val sessionEventBus = koinInject<SessionEventBus>()
                val rootSnackbarHostState = remember { SnackbarHostState() }
                LaunchedEffect(sessionEventBus) {
                    sessionEventBus.events.collect { event ->
                        val messageRes = when (event) {
                            SessionEvent.TokenReuse -> Res.string.error_auth_token_reuse
                            SessionEvent.InactivityExpired ->
                                Res.string.error_auth_inactivity_expired
                            SessionEvent.TokenExpired,
                            SessionEvent.TokenInvalid -> Res.string.error_unauthorized
                            SessionEvent.Logout -> null
                        }
                        if (messageRes != null) {
                            rootSnackbarHostState.showSnackbar(getString(messageRes))
                        }
                    }
                }

                // SESSION_REVOKED handling (AC-001-022): the navigation reaction below
                // is the single point where UI responds to session loss. Wave 2's SSE
                // client will call sessionManager.clearSession() on SESSION_REVOKED
                // events, which flips the ViewModel's uiState and trips this flow to
                // route the user to login just like logout does. The same collector
                // also handles the positive case — a successful login (or biometric
                // unwrap) flips the state to LoggedInUnlocked and we jump into
                // HomeGraph, popping the entire auth stack.
                //
                // UPG-001 cold-start unlock adds a third terminal state
                // (LoggedInLocked) that keeps the user in AuthGraph until the master
                // key is in memory. Transitions involving this state are driven by
                // the same collector — we project the uiState to a small enum of
                // routing targets so reactive navigation is one-line and
                // exhaustive.
                //
                // We collect directly from the ViewModel's StateFlow (not snapshotFlow
                // on the Compose State) so the collector is decoupled from Compose
                // snapshot semantics. `.drop(1)` ensures the initial emission — which
                // already matches the startDestination computed above — does not
                // trigger a redundant navigation on first composition.
                LaunchedEffect(navController) {
                    mainViewModel.uiState
                        .mapNotNull { it.toRoutingTarget() }
                        .distinctUntilChanged()
                        .drop(1)
                        .collect { target ->
                            when (target) {
                                RoutingTarget.Home -> {
                                    navController.navigate(HomeGraph) {
                                        popUpTo(AuthGraph) { inclusive = true }
                                        launchSingleTop = true
                                    }
                                    // FIX-LOOP-5 — once the user is on
                                    // Home, optionally route to the
                                    // notifications rationale screen if it
                                    // hasn't been seen yet. Inside
                                    // HomeGraph so the bottom-bar context
                                    // stays correct; popBackStack returns
                                    // the user to FileBrowser.
                                    val seen = notificationsRationalePrefs
                                        .isRationaleSeen.first()
                                    if (!seen) {
                                        navController.navigate(NotificationsRationaleRoute) {
                                            launchSingleTop = true
                                        }
                                    }
                                }
                                RoutingTarget.AuthBiometric -> {
                                    navController.navigate(BiometricUnlockRoute) {
                                        popUpTo(HomeGraph) { inclusive = true }
                                        launchSingleTop = true
                                    }
                                }
                                RoutingTarget.AuthLogin -> {
                                    // U8 (#222): don't pre-empt the password-change
                                    // confirm success screen. confirmPasswordChange()
                                    // clears the session on success, which flips the
                                    // routing target to AuthLogin — but the user must
                                    // first SEE the success state and tap "Sign In".
                                    // While on PasswordChangeConfirmRoute the only
                                    // session-clearing event is that very success
                                    // (InvalidToken/Error stages never clear it), so
                                    // suppress the reactive redirect here and let the
                                    // screen's OnSignInClick → NavigateToLogin drive
                                    // navigation. `navController.currentDestination` is
                                    // read live (not the captured Compose state) so it
                                    // reflects the destination at emission time.
                                    val onPasswordChangeConfirm = navController
                                        .currentDestination
                                        ?.hierarchy
                                        ?.any { it.hasRoute(PasswordChangeConfirmRoute::class) } == true
                                    if (!onPasswordChangeConfirm) {
                                        // On session loss OR cold start without biometric
                                        // enrolment, re-enter the AuthGraph at Login. Pop
                                        // HomeGraph off the stack so Back exits the app.
                                        navController.navigate(LoginRoute) {
                                            popUpTo(HomeGraph) { inclusive = true }
                                            launchSingleTop = true
                                        }
                                    }
                                }
                            }
                        }
                }

                // Architecture (Option B from inset research):
                //   Replace the root Scaffold with a plain Column so each screen's
                //   FoldioScaffold owns its full inset chain (status bar via TopAppBar +
                //   IME + content). The bottom bar is a sibling of the NavHost, not a
                //   Scaffold slot — this avoids the double-padding bug we hit in Wave 2
                //   where root Scaffold's innerPadding stacked with each screen's
                //   TopAppBar status-bar inset. NavigationBar (used by FoldioBottomBar)
                //   already consumes the navigation-bar inset on its own, so gesture
                //   nav still has the correct bottom clearance.
                // SyncDot wiring (DSM-003 delta `nav` STATE_DRIFT). The Files tab
                // surfaces a 6dp dot driven by `SyncRepository.status` so the user
                // sees sync engine health without leaving their current screen.
                // Mapping (non-OFFLINE/PAUSED -> Syncing, ERROR -> Failed,
                // OFFLINE/PAUSED -> None) keeps the dot quiet during expected idle
                // states (Wi-Fi gate, no network) and only flags real problems.
                val syncRepository = koinInject<SyncRepository>()
                val syncStatus by syncRepository.status.collectAsStateWithLifecycle()
                val filesSyncDot = when (syncStatus) {
                    SyncStatus.CONNECTING, SyncStatus.SYNCED -> SyncDot.Syncing
                    SyncStatus.ERROR -> SyncDot.Failed
                    SyncStatus.OFFLINE, SyncStatus.PAUSED -> SyncDot.None
                }

                Box(modifier = Modifier.fillMaxSize()) {
                    // PR #63 fix-loop-2 — adaptive chrome. Compact widths
                    // (phone portrait) keep the bottom bar; medium+ widths
                    // (tablet / wide foldable / desktop / phone landscape)
                    // swap to a side nav-rail per `isWideScreen`.
                    //
                    // fix-loop-6 — `currentDeviceConfiguration()` now reads
                    // `LocalWindowInfo.containerSize` (the WHOLE window) via
                    // M3 adaptive's `currentWindowAdaptiveInfo`. No need for
                    // a `BoxWithConstraints` wrapper here; reading from the
                    // child of the rail-wrapping Row would mis-classify wide
                    // phone-landscape windows as DESKTOP because the rail
                    // would have already consumed horizontal space.
                    Box(modifier = Modifier.fillMaxSize()) {
                        val deviceConfig = currentDeviceConfiguration()
                        val useRail = showChrome && deviceConfig.isWideScreen
                        val useBottomBar = showChrome && !deviceConfig.isWideScreen

                        if (useRail) {
                            // PR #63 fix-loop-5 — consume the horizontal
                            // display-cutout inset at the Row level so the
                            // rail's content width is for ACTUAL content, not
                            // shared with a hole-punch / notch on the leading
                            // edge. Pixel-class phones in landscape have a
                            // camera cutout that, without this padding, eats
                            // into the 112dp rail width and clips icons.
                            Row(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .windowInsetsPadding(
                                        WindowInsets.displayCutout.only(
                                            WindowInsetsSides.Horizontal,
                                        ),
                                    ),
                            ) {
                                FoldioNavigationRail(
                                    navController = navController,
                                    filesSyncDot = filesSyncDot,
                                    widthDp = deviceConfig.navigationRailWidth(),
                                )
                                NavHost(
                                    navController = navController,
                                    startDestination = rootStartDestination,
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight(),
                                ) {
                                    authNavGraph(
                                        navController = navController,
                                        startDestination = authStartDestination,
                                    )
                                    homeNavGraph(navController = navController)
                                }
                            }
                        } else {
                            Column(modifier = Modifier.fillMaxSize()) {
                                NavHost(
                                    navController = navController,
                                    startDestination = rootStartDestination,
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxWidth(),
                                ) {
                                    authNavGraph(
                                        navController = navController,
                                        startDestination = authStartDestination,
                                    )
                                    homeNavGraph(navController = navController)
                                }
                                if (useBottomBar) {
                                    FoldioBottomBar(
                                        navController = navController,
                                        filesSyncDot = filesSyncDot,
                                    )
                                }
                            }
                        }
                    }

                    // Root snackbar overlay for SessionEventBus messages. Sits above
                    // the NavHost so the message renders regardless of which screen
                    // is currently visible when the bus fires.
                    androidx.compose.material3.SnackbarHost(
                        hostState = rootSnackbarHostState,
                        modifier = Modifier.align(Alignment.BottomCenter),
                    )

                    // FIX-LOOP-4 #28 — biometric enrolment overlay.
                    //
                    // The dialog used to live on LoginScreen, but
                    // AuthRepositoryImpl already populates the vault + flips
                    // isLoggedIn before LoginViewModel.handleLoginSuccess()
                    // could set its own visibility flag — by then the gate
                    // has navigated to HomeGraph and LoginScreen is gone.
                    //
                    // Hosting at the root with a process-wide
                    // [BiometricEnrolmentSignal] state means the dialog
                    // overlays HomeGraph (or whichever screen is current)
                    // and is dismissed by the user, not by navigation.
                    val biometricEnrolmentSignal = koinInject<BiometricEnrolmentSignal>()
                    val showBiometricOffer by biometricEnrolmentSignal.pending
                        .collectAsStateWithLifecycle()
                    val biometricOfferScope = rememberCoroutineScope()
                    // Gate to a primary shell tab so the offer never flashes over the permissions screen or auth flows; `pending` persists until it reaches one.
                    if (showBiometricOffer && showChrome) {
                        BiometricEnrolmentDialog(
                            onEnable = {
                                biometricOfferScope.launch {
                                    biometricEnrolmentSignal.confirm()
                                }
                            },
                            onDismiss = { biometricEnrolmentSignal.dismiss() },
                        )
                    }

                    // W5a-5 (ADR-015) — global mount for the ongoing
                    // batch-upload ops pill. Sits above NavHost so the user
                    // can see in-flight batch progress from Home / Files /
                    // Recents / Settings — not just the Files screen where
                    // the batch was kicked off. The [BatchUploadAggregator]
                    // is a Koin singleton so state survives navigation. Renders
                    // nothing when there is no live/failed work to summarise.
                    //
                    // Phase 6c device triage (issue #7): the global pill is
                    // HIDDEN on SyncRoute. The Sync screen renders its own
                    // SyncTransfersPill in the same bottom-end slot — pre-fix,
                    // both pills stacked at the same location and the user saw
                    // two overlapping sheets/pills. The Sync screen's
                    // pill is the canonical surface on that route (it has the
                    // full feed below); the global pill's "drill in" affordance
                    // is redundant when the user is already there.
                    //
                    // The pill's only action elsewhere is "drill into transfers":
                    // the host emits a one-shot NavigateToSync event which we
                    // map to SyncRoute here, so the ViewModel never learns nav
                    // types exist. launchSingleTop avoids stacking duplicate
                    // Sync entries on repeated taps.
                    val onSyncRoute = currentDestination?.hierarchy?.any {
                        it.hasRoute(SyncRoute::class)
                    } == true
                    if (!onSyncRoute) {
                        GlobalBatchUploadSheetHost(
                            onNavigateToSync = {
                                navController.navigate(SyncRoute) {
                                    launchSingleTop = true
                                }
                            },
                        )
                    }
                }
            }
        }
    }
}

/**
 * Three terminal navigation targets the root collector reacts to. The Loading
 * branch maps to `null` so the collector simply does not navigate while the
 * gate is still resolving its async inputs.
 */
private enum class RoutingTarget { Home, AuthBiometric, AuthLogin }

private fun MainUiState.toRoutingTarget(): RoutingTarget? = when (this) {
    MainUiState.Loading -> null
    MainUiState.LoggedInUnlocked -> RoutingTarget.Home
    is MainUiState.LoggedInLocked ->
        if (hasBiometricEnrolment) RoutingTarget.AuthBiometric else RoutingTarget.AuthLogin
    is MainUiState.NotLoggedIn -> RoutingTarget.AuthLogin
}
