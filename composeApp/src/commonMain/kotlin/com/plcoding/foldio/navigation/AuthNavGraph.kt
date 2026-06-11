package com.plcoding.foldio.navigation

import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.navigation
import androidx.navigation.toRoute
import com.plcoding.foldio.auth.presentation.biometric.BiometricUnlockScreenRoot
import com.plcoding.foldio.auth.presentation.biometric.BiometricUnlockViewModel
import com.plcoding.foldio.auth.presentation.emailverify.EmailVerifyScreenRoot
import com.plcoding.foldio.auth.presentation.emailverify.EmailVerifyViewModel
import com.plcoding.foldio.auth.presentation.login.LoginScreenRoot
import com.plcoding.foldio.auth.presentation.login.LoginViewModel
import com.plcoding.foldio.auth.presentation.onboarding.OnboardingScreenRoot
import com.plcoding.foldio.auth.presentation.onboarding.OnboardingViewModel
import com.plcoding.foldio.auth.presentation.passwordchange.PasswordChangeScreenRoot
import com.plcoding.foldio.auth.presentation.passwordchange.PasswordChangeViewModel
import com.plcoding.foldio.auth.presentation.passwordchangeconfirm.PasswordChangeConfirmScreenRoot
import com.plcoding.foldio.auth.presentation.passwordchangeconfirm.PasswordChangeConfirmViewModel
import com.plcoding.foldio.auth.presentation.register.RegisterScreenRoot
import com.plcoding.foldio.auth.presentation.register.RegisterViewModel
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

/**
 * Builds the Auth nested navigation graph.
 *
 * The caller (App.kt root session gate) decides the inner start destination via
 * [startDestination] — typically [OnboardingRoute] for a fresh install (device-local
 * onboarding flag unset) or [LoginRoute] otherwise. Keeping Onboarding as a composable
 * inside this graph (rather than promoting it to the root NavHost) means the root only
 * needs to navigate between `AuthGraph` and `HomeGraph`, and `popUpTo(AuthGraph)` after
 * login cleanly clears the entire auth stack including any intermediate onboarding
 * frames.
 */
fun NavGraphBuilder.authNavGraph(
    navController: NavController,
    startDestination: Any = LoginRoute,
) {
    navigation<AuthGraph>(startDestination = startDestination) {
        composable<LoginRoute> {
            val viewModel = koinViewModel<LoginViewModel>()
            LoginScreenRoot(
                viewModel = viewModel,
                onLoginSuccess = { /* handled by root session gate */ },
                onNavigateToRegister = {
                    navController.navigate(RegisterRoute)
                }
            )
        }
        composable<RegisterRoute> {
            val viewModel = koinViewModel<RegisterViewModel>()
            RegisterScreenRoot(
                viewModel = viewModel,
                // UPG-001-006 / -007 — registration always returns 202
                // PENDING_VERIFICATION, so this callback is unused; the new
                // path is `onNavigateToEmailVerify` below.
                onRegisterSuccess = { /* handled by root session gate */ },
                onNavigateToLogin = { navController.navigateUp() },
                onNavigateToEmailVerify = { email ->
                    navController.navigate(EmailVerifyRoute(email = email)) {
                        popUpTo(RegisterRoute) { inclusive = true }
                        launchSingleTop = true
                    }
                },
            )
        }
        composable<OnboardingRoute> {
            val viewModel = koinViewModel<OnboardingViewModel>()
            OnboardingScreenRoot(
                viewModel = viewModel,
                onOnboardingComplete = {
                    navController.navigate(LoginRoute) {
                        popUpTo(OnboardingRoute) { inclusive = true }
                        launchSingleTop = true
                    }
                }
            )
        }

        // UPG-001 — email verification (post-register pending state + deep-link target).
        composable<EmailVerifyRoute> { backStackEntry ->
            val route = backStackEntry.toRoute<EmailVerifyRoute>()
            val viewModel = koinViewModel<EmailVerifyViewModel>(
                parameters = { parametersOf(route.email, route.token) },
            )
            EmailVerifyScreenRoot(
                viewModel = viewModel,
                onNavigateToLogin = {
                    navController.navigate(LoginRoute) {
                        popUpTo(AuthGraph) { inclusive = false }
                        launchSingleTop = true
                    }
                },
            )
        }

        // UPG-001 phase 1 — password change form (entered from Settings while logged in).
        composable<PasswordChangeRoute> {
            val viewModel = koinViewModel<PasswordChangeViewModel>()
            PasswordChangeScreenRoot(
                viewModel = viewModel,
                onNavigateBack = { navController.navigateUp() },
                onNavigateToSettings = { navController.navigateUp() },
            )
        }

        // UPG-001 phase 2 — password change confirm deep-link target.
        composable<PasswordChangeConfirmRoute> { backStackEntry ->
            val route = backStackEntry.toRoute<PasswordChangeConfirmRoute>()
            val viewModel = koinViewModel<PasswordChangeConfirmViewModel>(
                parameters = { parametersOf(route.token) },
            )
            PasswordChangeConfirmScreenRoot(
                viewModel = viewModel,
                onNavigateToLogin = {
                    // Reset the whole back stack to Login. The confirm screen is
                    // reached via deep link from EITHER a cold start (stack:
                    // [AuthGraph(Login), confirm]) OR a warm, logged-in session
                    // (stack: [HomeGraph, confirm]). A `popUpTo(AuthGraph)` only
                    // cleans the cold path; on the warm path AuthGraph isn't on
                    // the stack, so it would leave [HomeGraph, Login] and Back
                    // would return to an authenticated shell with no session.
                    // Popping the NavHost root inclusive clears both shapes to a
                    // single [Login], since the session is gone after confirm.
                    navController.navigate(LoginRoute) {
                        popUpTo(navController.graph.id) { inclusive = true }
                        launchSingleTop = true
                    }
                },
            )
        }

        // UPG-001 — biometric unlock cold-start gate.
        composable<BiometricUnlockRoute> {
            val viewModel = koinViewModel<BiometricUnlockViewModel>()
            BiometricUnlockScreenRoot(
                viewModel = viewModel,
                onUnlocked = { /* handled by root session gate when unwrap completes */ },
                onUsePassword = {
                    navController.navigate(LoginRoute) {
                        popUpTo(BiometricUnlockRoute) { inclusive = true }
                        launchSingleTop = true
                    }
                },
            )
        }
    }
}
