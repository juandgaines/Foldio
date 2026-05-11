package com.plcoding.foldio.screenshots

import android.content.res.Configuration
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.tooling.preview.Preview
import com.android.tools.screenshot.PreviewTest
import com.plcoding.foldio.auth.presentation.biometric.BiometricUnlockScreen
import com.plcoding.foldio.auth.presentation.biometric.BiometricUnlockState
import com.plcoding.foldio.auth.presentation.emailverify.EmailVerifyScreen
import com.plcoding.foldio.auth.presentation.emailverify.EmailVerifyState
import com.plcoding.foldio.auth.presentation.login.LoginScreen
import com.plcoding.foldio.auth.presentation.login.LoginState
import com.plcoding.foldio.auth.presentation.onboarding.OnboardingScreen
import com.plcoding.foldio.auth.presentation.onboarding.OnboardingState
import com.plcoding.foldio.auth.presentation.passwordchange.PasswordChangeScreen
import com.plcoding.foldio.auth.presentation.passwordchange.PasswordChangeState
import com.plcoding.foldio.auth.presentation.passwordchangeconfirm.PasswordChangeConfirmScreen
import com.plcoding.foldio.auth.presentation.passwordchangeconfirm.PasswordChangeConfirmState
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

// Forgot/Reset Password previews removed — flows superseded by /auth/password-change
// in UPG-001 (see commit 0078806).

// ---------------------------------------------------------------------------
// FIX-LOOP-3 #1 — Tablet Portrait + Landscape responsive variants
//
// Each screen renders with three preview variants: phone-portrait (above),
// tablet-portrait (~834×1194), and landscape (~844×390). The composition is
// driven by FoldioAuthAdaptiveLayout's window-size-class detection (Compact
// width <600dp, Medium <840dp, Expanded ≥840dp).
//
// Figma references:
//   Sign In Tablet  : 479:2     Sign In Landscape  : 467:2
//   Register Tablet : 481:2     Register Landscape : 469:2
//   Verify  Tablet  : 481:55    Verify  Landscape  : 472:2
//   Passphrase Tablet: 499:4    Passphrase Landscape: 491:4
//   Re-lock Tablet  : 1949:13005 Re-lock Landscape : 1949:13003
// ---------------------------------------------------------------------------

private const val TABLET_W = 834
private const val TABLET_H = 1194
// FIX-LOOP-6: bumped from 844×390 (phone landscape) to 972×518 so the canvas
// matches the Figma `Sign In — Landscape` 467:2 frame (tablet-class landscape)
// and falls into DeviceConfiguration.TABLET_LANDSCAPE — phone-class landscape
// stays phone-portrait composition by design.
private const val LANDSCAPE_W = 972
private const val LANDSCAPE_H = 518

@PreviewTest
@Preview(
    name = "Login - Tablet Portrait",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = TABLET_W,
    heightDp = TABLET_H,
)
@Composable
fun LoginScreenTabletPortraitPreview() {
    FoldioTheme(darkTheme = true) {
        LoginScreen(
            state = LoginState(),
            snackbarHostState = remember { SnackbarHostState() },
            onAction = {},
        )
    }
}

@PreviewTest
@Preview(
    name = "Login - Landscape",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = LANDSCAPE_W,
    heightDp = LANDSCAPE_H,
)
@Composable
fun LoginScreenLandscapePreview() {
    FoldioTheme(darkTheme = true) {
        LoginScreen(
            state = LoginState(),
            snackbarHostState = remember { SnackbarHostState() },
            onAction = {},
        )
    }
}

@PreviewTest
@Preview(
    name = "Register - Tablet Portrait",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = TABLET_W,
    heightDp = TABLET_H,
)
@Composable
fun RegisterScreenTabletPortraitPreview() {
    FoldioTheme(darkTheme = true) {
        RegisterScreen(
            state = RegisterState(),
            snackbarHostState = remember { SnackbarHostState() },
            onAction = {},
        )
    }
}

@PreviewTest
@Preview(
    name = "Register - Landscape",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = LANDSCAPE_W,
    heightDp = LANDSCAPE_H,
)
@Composable
fun RegisterScreenLandscapePreview() {
    FoldioTheme(darkTheme = true) {
        RegisterScreen(
            state = RegisterState(),
            snackbarHostState = remember { SnackbarHostState() },
            onAction = {},
        )
    }
}

@PreviewTest
@Preview(
    name = "EmailVerify - Tablet Portrait",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = TABLET_W,
    heightDp = TABLET_H,
)
@Composable
fun EmailVerifyScreenTabletPortraitPreview() {
    FoldioTheme(darkTheme = true) {
        EmailVerifyScreen(
            state = EmailVerifyState(email = "philipp@example.com"),
            snackbarHostState = remember { SnackbarHostState() },
            onAction = {},
        )
    }
}

@PreviewTest
@Preview(
    name = "EmailVerify - Landscape",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = LANDSCAPE_W,
    heightDp = LANDSCAPE_H,
)
@Composable
fun EmailVerifyScreenLandscapePreview() {
    FoldioTheme(darkTheme = true) {
        EmailVerifyScreen(
            state = EmailVerifyState(email = "philipp@example.com"),
            snackbarHostState = remember { SnackbarHostState() },
            onAction = {},
        )
    }
}

@PreviewTest
@Preview(
    name = "PasswordChange - Tablet Portrait",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = TABLET_W,
    heightDp = TABLET_H,
)
@Composable
fun PasswordChangeScreenTabletPortraitPreview() {
    FoldioTheme(darkTheme = true) {
        PasswordChangeScreen(
            state = PasswordChangeState(),
            snackbarHostState = remember { SnackbarHostState() },
            onAction = {},
        )
    }
}

@PreviewTest
@Preview(
    name = "PasswordChange - Landscape",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = LANDSCAPE_W,
    heightDp = LANDSCAPE_H,
)
@Composable
fun PasswordChangeScreenLandscapePreview() {
    FoldioTheme(darkTheme = true) {
        PasswordChangeScreen(
            state = PasswordChangeState(),
            snackbarHostState = remember { SnackbarHostState() },
            onAction = {},
        )
    }
}

@PreviewTest
@Preview(
    name = "PasswordChangeConfirm - Tablet Portrait",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = TABLET_W,
    heightDp = TABLET_H,
)
@Composable
fun PasswordChangeConfirmScreenTabletPortraitPreview() {
    FoldioTheme(darkTheme = true) {
        PasswordChangeConfirmScreen(
            state = PasswordChangeConfirmState(),
            snackbarHostState = remember { SnackbarHostState() },
            onAction = {},
        )
    }
}

@PreviewTest
@Preview(
    name = "PasswordChangeConfirm - Landscape",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = LANDSCAPE_W,
    heightDp = LANDSCAPE_H,
)
@Composable
fun PasswordChangeConfirmScreenLandscapePreview() {
    FoldioTheme(darkTheme = true) {
        PasswordChangeConfirmScreen(
            state = PasswordChangeConfirmState(),
            snackbarHostState = remember { SnackbarHostState() },
            onAction = {},
        )
    }
}

@PreviewTest
@Preview(
    name = "BiometricUnlock - Tablet Portrait",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = TABLET_W,
    heightDp = TABLET_H,
)
@Composable
fun BiometricUnlockScreenTabletPortraitPreview() {
    FoldioTheme(darkTheme = true) {
        BiometricUnlockScreen(
            state = BiometricUnlockState(),
            snackbarHostState = remember { SnackbarHostState() },
            onAction = {},
        )
    }
}

@PreviewTest
@Preview(
    name = "BiometricUnlock - Landscape",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    widthDp = LANDSCAPE_W,
    heightDp = LANDSCAPE_H,
)
@Composable
fun BiometricUnlockScreenLandscapePreview() {
    FoldioTheme(darkTheme = true) {
        BiometricUnlockScreen(
            state = BiometricUnlockState(),
            snackbarHostState = remember { SnackbarHostState() },
            onAction = {},
        )
    }
}
