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
import com.plcoding.foldio.auth.presentation.register.RegisterScreenRoot
import com.plcoding.foldio.auth.presentation.register.RegisterViewModel
import org.koin.compose.viewmodel.koinViewModel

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
        // Auth screens follow the system theme via the root FoldioTheme.
        // Figma light page 309:2 and dark page 1:705 are variable-bound
        // mirrors of each other, so the auth flow adapts to light/dark
        // like every other feature surface.
        composable<LoginRoute> {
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
                }
            )
        }
        composable<RegisterRoute> {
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
        composable<OnboardingRoute> {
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
        // UPG-001: ForgotPasswordRoute / ResetPasswordRoute removed — old password-reset
        // flow (`/auth/password-reset/*`) was replaced by the in-session password-change
        // flow (`/auth/password-change` + `/auth/password-change/confirm`). The new
        // EmailVerifyRoute / PasswordChangeRoute / PasswordChangeConfirmRoute / BiometricUnlockRoute
        // composables wire the screens scaffolded under
        // auth/presentation/{emailverify,passwordchange,passwordchangeconfirm,biometric}/.
        // Their ViewModels and Screen composables are still pending the AuthRepository
        // rewrite (shared-dev's task #6) and will be wired in a follow-up commit.
    }
}
