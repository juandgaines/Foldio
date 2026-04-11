package com.plcoding.foldio.navigation

import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.navigation
import androidx.navigation.toRoute
import com.plcoding.foldio.auth.presentation.login.LoginScreenRoot
import com.plcoding.foldio.auth.presentation.login.LoginViewModel
import com.plcoding.foldio.auth.presentation.onboarding.OnboardingScreenRoot
import com.plcoding.foldio.auth.presentation.onboarding.OnboardingViewModel
import com.plcoding.foldio.auth.presentation.passwordreset.ForgotPasswordScreenRoot
import com.plcoding.foldio.auth.presentation.passwordreset.ForgotPasswordViewModel
import com.plcoding.foldio.auth.presentation.passwordreset.ResetPasswordScreenRoot
import com.plcoding.foldio.auth.presentation.passwordreset.ResetPasswordViewModel
import com.plcoding.foldio.auth.presentation.register.RegisterScreenRoot
import com.plcoding.foldio.auth.presentation.register.RegisterViewModel
import com.plcoding.foldio.core.designsystem.theme.AuthTheme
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
        // Every auth screen is wrapped in [AuthTheme] so the flow renders on
        // Figma's dark palette (#0F0F11 background, #F2F2F7 text) regardless
        // of the device system theme. See delta cross-cutting finding #1.
        composable<LoginRoute> {
            AuthTheme {
                val viewModel = koinViewModel<LoginViewModel>()
                LoginScreenRoot(
                    viewModel = viewModel,
                    // Step 1.5: LoginSuccess navigation is owned by the root session gate
                    // in App.kt. When LoginViewModel calls sessionManager.setSession(),
                    // isLoggedIn flips to true and the root snapshotFlow collector
                    // navigates to HomeGraph + pops the auth stack. This callback is
                    // intentionally a no-op so we don't race the root collector.
                    onLoginSuccess = { /* handled by root session gate */ },
                    onNavigateToRegister = {
                        navController.navigate(RegisterRoute)
                    },
                    onNavigateToForgotPassword = {
                        navController.navigate(ForgotPasswordRoute)
                    }
                )
            }
        }
        composable<RegisterRoute> {
            AuthTheme {
                val viewModel = koinViewModel<RegisterViewModel>()
                RegisterScreenRoot(
                    viewModel = viewModel,
                    // Step 1.5: RegisterSuccess navigation is owned by the root session
                    // gate in App.kt (same mechanism as LoginSuccess above).
                    onRegisterSuccess = { /* handled by root session gate */ },
                    onNavigateToLogin = {
                        navController.navigateUp()
                    }
                )
            }
        }
        composable<OnboardingRoute> {
            AuthTheme {
                val viewModel = koinViewModel<OnboardingViewModel>()
                OnboardingScreenRoot(
                    viewModel = viewModel,
                    onOnboardingComplete = {
                        // After onboarding finishes, push Login on top and pop Onboarding
                        // so back from Login exits the app instead of returning to the
                        // onboarding pager.
                        navController.navigate(LoginRoute) {
                            popUpTo(OnboardingRoute) { inclusive = true }
                            launchSingleTop = true
                        }
                    }
                )
            }
        }
        composable<ForgotPasswordRoute> {
            AuthTheme {
                val viewModel = koinViewModel<ForgotPasswordViewModel>()
                ForgotPasswordScreenRoot(
                    viewModel = viewModel,
                    onNavigateBack = {
                        navController.navigateUp()
                    },
                    onNavigateToLogin = {
                        navController.popBackStack(LoginRoute, inclusive = false)
                    }
                )
            }
        }
        composable<ResetPasswordRoute> { backStackEntry ->
            AuthTheme {
                val route = backStackEntry.toRoute<ResetPasswordRoute>()
                val viewModel = koinViewModel<ResetPasswordViewModel>(
                    parameters = { parametersOf(route.token) }
                )
                ResetPasswordScreenRoot(
                    viewModel = viewModel,
                    onNavigateToLogin = {
                        navController.navigate(LoginRoute) {
                            popUpTo(AuthGraph) { inclusive = false }
                            launchSingleTop = true
                        }
                    },
                    onNavigateToForgotPassword = {
                        navController.navigate(ForgotPasswordRoute) {
                            popUpTo(LoginRoute)
                        }
                    }
                )
            }
        }
    }
}
