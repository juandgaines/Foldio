package com.plcoding.foldio.auth.presentation.login

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.plcoding.foldio.auth.presentation.biometric.BiometricEnrolmentDialog
import com.plcoding.foldio.core.designsystem.components.FoldioInlineErrorBanner
import com.plcoding.foldio.core.designsystem.components.FoldioPasswordTextField
import com.plcoding.foldio.core.designsystem.components.FoldioPrimaryButton
import com.plcoding.foldio.core.designsystem.components.FoldioScaffold
import com.plcoding.foldio.core.designsystem.components.FoldioSegmentedToggle
import com.plcoding.foldio.core.designsystem.components.FoldioTextField
import com.plcoding.foldio.core.designsystem.components.VerticalSpacer
import com.plcoding.foldio.core.designsystem.theme.FoldioTheme
import com.plcoding.foldio.core.presentation.util.ObserveAsEvents
import foldio.composeapp.generated.resources.Res
import foldio.composeapp.generated.resources.action_retry
import foldio.composeapp.generated.resources.app_name
import foldio.composeapp.generated.resources.auth_kdf_deriving
import foldio.composeapp.generated.resources.auth_tab_create_account
import foldio.composeapp.generated.resources.auth_tab_sign_in
import foldio.composeapp.generated.resources.email_label
import foldio.composeapp.generated.resources.login_button
import foldio.composeapp.generated.resources.offline_banner
import foldio.composeapp.generated.resources.password_label
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource

@Composable
fun LoginScreenRoot(
    viewModel: LoginViewModel,
    onLoginSuccess: () -> Unit,
    onNavigateToRegister: () -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    ObserveAsEvents(viewModel.events) { event ->
        when (event) {
            LoginEvent.LoginSuccess -> onLoginSuccess()
            LoginEvent.NavigateToRegister -> onNavigateToRegister()
            is LoginEvent.ShowError -> {
                scope.launch {
                    val retryLabel = if (event.isRetryable) {
                        getString(Res.string.action_retry)
                    } else null
                    val result = snackbarHostState.showSnackbar(
                        message = event.error.asStringAsync(),
                        actionLabel = retryLabel,
                    )
                    // AC-001-046 / REL-002: tapping the Retry action re-fires the
                    // original login submission. Form fields are preserved because
                    // they live in ViewModel state, not screen state.
                    if (result == SnackbarResult.ActionPerformed && event.isRetryable) {
                        viewModel.onAction(LoginAction.OnLoginClick)
                    }
                }
            }
        }
    }

    LoginScreen(
        state = state,
        snackbarHostState = snackbarHostState,
        onAction = viewModel::onAction
    )
}

@Composable
fun LoginScreen(
    state: LoginState,
    snackbarHostState: SnackbarHostState,
    onAction: (LoginAction) -> Unit
) {
    val spacing = FoldioTheme.spacing
    val authTypography = FoldioTheme.authTypography
    val signInLabel = stringResource(Res.string.auth_tab_sign_in)
    val createAccountLabel = stringResource(Res.string.auth_tab_create_account)

    FoldioScaffold(snackbarHostState = snackbarHostState) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = spacing.lg),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // LOGIN-SPC-1: 72dp from safe-area → app icon. Scaffold inset covers
            // ~32dp on most phones, so add a 40dp top spacer to land on ~72dp.
            VerticalSpacer(height = 40.dp)

            // LOGIN-HEADER-1: 44dp purple folder glyph above the wordmark.
            Icon(
                imageVector = Icons.Default.Folder,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.tertiary,
                modifier = Modifier.size(44.dp),
            )

            VerticalSpacer(height = 10.dp)

            Text(
                text = stringResource(Res.string.app_name),
                style = MaterialTheme.typography.headlineMedium.copy(
                    fontWeight = FontWeight.ExtraBold
                ),
                color = MaterialTheme.colorScheme.onBackground,
            )

            VerticalSpacer(height = 36.dp)

            // LOGIN-TAB-1: segmented Sign In / Create Account toggle. On the
            // Login screen "Sign In" is always selected; tapping "Create Account"
            // fires the existing register navigation action.
            FoldioSegmentedToggle(
                options = listOf(signInLabel, createAccountLabel),
                selectedIndex = 0,
                onSelect = { index ->
                    if (index == 1) onAction(LoginAction.OnRegisterClick)
                },
                modifier = Modifier.fillMaxWidth(),
            )

            VerticalSpacer(height = spacing.lg)

            // LOGIN-ERR-1: inline error banner between the toggle and the first
            // field, shown whenever an UNAUTHORIZED / NOT_FOUND credential error
            // fires. Dismissable via the close icon.
            if (state.inlineError != null) {
                FoldioInlineErrorBanner(
                    text = state.inlineError.asString(),
                    onDismiss = { onAction(LoginAction.OnDismissInlineError) },
                    modifier = Modifier.fillMaxWidth(),
                )
                VerticalSpacer(height = spacing.md)
            }

            FoldioTextField(
                value = state.email,
                onValueChange = { onAction(LoginAction.OnEmailChange(it)) },
                label = stringResource(Res.string.email_label),
                placeholder = "your@email.com",
                error = state.emailError?.asString(),
                modifier = Modifier.fillMaxWidth(),
            )

            VerticalSpacer(height = spacing.md)

            FoldioPasswordTextField(
                value = state.password,
                onValueChange = { onAction(LoginAction.OnPasswordChange(it)) },
                label = stringResource(Res.string.password_label),
                placeholder = "••••••••",
                isPasswordVisible = state.isPasswordVisible,
                onTogglePasswordVisibility = {
                    onAction(LoginAction.OnTogglePasswordVisibility)
                },
                error = state.passwordError?.asString(),
                modifier = Modifier.fillMaxWidth(),
            )

            // UPG-001: forgot-password link removed — flow is gone. Authenticated
            // users change passwords via Settings → PasswordChangeScreen.
            VerticalSpacer(height = spacing.lg)

            // AC-001-053: show an offline indicator above the submit button so
            // users understand why the button is disabled.
            if (state.isOffline) {
                Text(
                    text = stringResource(Res.string.offline_banner),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.fillMaxWidth(),
                )
                VerticalSpacer(height = spacing.sm)
            }

            FoldioPrimaryButton(
                text = stringResource(Res.string.login_button),
                onClick = { onAction(LoginAction.OnLoginClick) },
                enabled = !state.isLoading && !state.isOffline,
                isLoading = state.isLoading,
                modifier = Modifier.fillMaxWidth(),
            )

            // UPG-001-021: surface "Securing your session…" beneath the CTA
            // while the Argon2id derivation runs (~500ms-2s) so the user knows
            // the app isn't frozen.
            if (state.showKdfProgressLabel) {
                VerticalSpacer(height = spacing.sm)
                Text(
                    text = stringResource(Res.string.auth_kdf_deriving),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            // LOGIN-BOTTOM-1: the "Don't have an account?" text button has been
            // removed — the segmented toggle at the top replaces it.

            VerticalSpacer(height = spacing.xl)
        }

        // UPG-001-027: biometric enrolment one-shot prompt after first successful
        // login. The screen routes to Home only after the user picks Enable or
        // Maybe-later — see [LoginViewModel.enrolBiometric] / OnDismissBiometricPrompt.
        if (state.showBiometricEnrolmentPrompt) {
            BiometricEnrolmentDialog(
                onEnable = { onAction(LoginAction.OnEnrolBiometric) },
                onDismiss = { onAction(LoginAction.OnDismissBiometricPrompt) },
            )
        }
    }
}
