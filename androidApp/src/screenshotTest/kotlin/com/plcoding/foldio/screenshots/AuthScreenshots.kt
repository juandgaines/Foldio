package com.plcoding.foldio.screenshots

import android.content.res.Configuration
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.tooling.preview.Preview
import com.android.tools.screenshot.PreviewTest
import com.plcoding.foldio.auth.presentation.login.LoginScreen
import com.plcoding.foldio.auth.presentation.login.LoginState
import com.plcoding.foldio.auth.presentation.onboarding.OnboardingScreen
import com.plcoding.foldio.auth.presentation.onboarding.OnboardingState
import com.plcoding.foldio.auth.presentation.passwordreset.ForgotPasswordScreen
import com.plcoding.foldio.auth.presentation.passwordreset.ForgotPasswordState
import com.plcoding.foldio.auth.presentation.passwordreset.ResetPasswordScreen
import com.plcoding.foldio.auth.presentation.passwordreset.ResetPasswordState
import com.plcoding.foldio.auth.presentation.register.RegisterScreen
import com.plcoding.foldio.auth.presentation.register.RegisterState
import com.plcoding.foldio.core.designsystem.theme.FoldioTheme

// ---------------------------------------------------------------------------
// Login
// ---------------------------------------------------------------------------

@PreviewTest
@Preview(name = "Login - Light", showBackground = true)
@Composable
fun LoginScreenLightPreview() {
    FoldioTheme(darkTheme = false) {
        LoginScreen(
            state = LoginState(),
            snackbarHostState = remember { SnackbarHostState() },
            onAction = {}
        )
    }
}

@PreviewTest
@Preview(
    name = "Login - Dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES
)
@Composable
fun LoginScreenDarkPreview() {
    FoldioTheme(darkTheme = true) {
        LoginScreen(
            state = LoginState(),
            snackbarHostState = remember { SnackbarHostState() },
            onAction = {}
        )
    }
}

// ---------------------------------------------------------------------------
// Register
// ---------------------------------------------------------------------------

@PreviewTest
@Preview(name = "Register - Light", showBackground = true)
@Composable
fun RegisterScreenLightPreview() {
    FoldioTheme(darkTheme = false) {
        RegisterScreen(
            state = RegisterState(),
            snackbarHostState = remember { SnackbarHostState() },
            onAction = {}
        )
    }
}

@PreviewTest
@Preview(
    name = "Register - Dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES
)
@Composable
fun RegisterScreenDarkPreview() {
    FoldioTheme(darkTheme = true) {
        RegisterScreen(
            state = RegisterState(),
            snackbarHostState = remember { SnackbarHostState() },
            onAction = {}
        )
    }
}

// ---------------------------------------------------------------------------
// Onboarding (page 0)
// ---------------------------------------------------------------------------

@PreviewTest
@Preview(name = "Onboarding - Light", showBackground = true)
@Composable
fun OnboardingScreenLightPreview() {
    FoldioTheme(darkTheme = false) {
        OnboardingScreen(
            state = OnboardingState(),
            pagerState = rememberPagerState(pageCount = { 3 }),
            onAction = {}
        )
    }
}

@PreviewTest
@Preview(
    name = "Onboarding - Dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES
)
@Composable
fun OnboardingScreenDarkPreview() {
    FoldioTheme(darkTheme = true) {
        OnboardingScreen(
            state = OnboardingState(),
            pagerState = rememberPagerState(pageCount = { 3 }),
            onAction = {}
        )
    }
}

// ---------------------------------------------------------------------------
// Forgot Password
// ---------------------------------------------------------------------------

@PreviewTest
@Preview(name = "ForgotPassword - Light", showBackground = true)
@Composable
fun ForgotPasswordScreenLightPreview() {
    FoldioTheme(darkTheme = false) {
        ForgotPasswordScreen(
            state = ForgotPasswordState(),
            snackbarHostState = remember { SnackbarHostState() },
            onAction = {}
        )
    }
}

@PreviewTest
@Preview(
    name = "ForgotPassword - Dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES
)
@Composable
fun ForgotPasswordScreenDarkPreview() {
    FoldioTheme(darkTheme = true) {
        ForgotPasswordScreen(
            state = ForgotPasswordState(),
            snackbarHostState = remember { SnackbarHostState() },
            onAction = {}
        )
    }
}

// ---------------------------------------------------------------------------
// Reset Password
// ---------------------------------------------------------------------------

@PreviewTest
@Preview(name = "ResetPassword - Light", showBackground = true)
@Composable
fun ResetPasswordScreenLightPreview() {
    FoldioTheme(darkTheme = false) {
        ResetPasswordScreen(
            state = ResetPasswordState(),
            snackbarHostState = remember { SnackbarHostState() },
            onAction = {}
        )
    }
}

@PreviewTest
@Preview(
    name = "ResetPassword - Dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES
)
@Composable
fun ResetPasswordScreenDarkPreview() {
    FoldioTheme(darkTheme = true) {
        ResetPasswordScreen(
            state = ResetPasswordState(),
            snackbarHostState = remember { SnackbarHostState() },
            onAction = {}
        )
    }
}
