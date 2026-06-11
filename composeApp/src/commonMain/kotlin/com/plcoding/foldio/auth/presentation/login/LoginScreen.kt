@file:OptIn(ExperimentalComposeUiApi::class)

package com.plcoding.foldio.auth.presentation.login

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.plcoding.foldio.auth.domain.EmailVerifyOutcome
import com.plcoding.foldio.core.designsystem.components.FoldioAuthAdaptiveLayout
import com.plcoding.foldio.core.designsystem.components.FoldioBrandHeader
import com.plcoding.foldio.core.designsystem.components.FoldioInlineCard
import com.plcoding.foldio.core.designsystem.components.FoldioInlineErrorBanner
import com.plcoding.foldio.core.designsystem.components.InlineCardKind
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
import foldio.composeapp.generated.resources.auth_email_placeholder
import foldio.composeapp.generated.resources.auth_password_placeholder
import foldio.composeapp.generated.resources.auth_tab_create_account
import foldio.composeapp.generated.resources.auth_tab_sign_in
import foldio.composeapp.generated.resources.email_label
import foldio.composeapp.generated.resources.login_button
import foldio.composeapp.generated.resources.login_email_verified
import foldio.composeapp.generated.resources.login_email_verify_failed
import foldio.composeapp.generated.resources.login_email_verify_pending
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
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val signInLabel = stringResource(Res.string.auth_tab_sign_in)
    val createAccountLabel = stringResource(Res.string.auth_tab_create_account)

    FoldioScaffold(snackbarHostState = snackbarHostState) { innerPadding ->
        // FIX-LOOP-3 #1: adaptive layout with two-pane landscape composition
        // (brand left, form right) per Figma `Sign In — Landscape` 467:2 and
        // single-column tablet-portrait card per `Sign In — Tablet Portrait`
        // 479:2. Phone-portrait stays edge-to-edge.
        FoldioAuthAdaptiveLayout(
            modifier = Modifier.padding(innerPadding),
            brand = {
                // LOGIN-SPC-1 (phone): 72dp from safe-area → app icon. The
                // adaptive layout's vertical scroll already absorbs the
                // scaffold inset; the 40dp top spacer keeps the original
                // visual rhythm on phone.
                VerticalSpacer(height = 40.dp)
                FoldioBrandHeader()
                VerticalSpacer(height = 36.dp)
            },
        ) {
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

            // EMAIL-VERIFY-BANNER: the dedicated verify screen was removed; the
            // deep-link handler / register flow push an outcome that we surface
            // here. Success/Failure from the link, Pending right after register.
            state.emailVerifyOutcome?.let { outcome ->
                val (kind, bannerText) = when (outcome) {
                    EmailVerifyOutcome.Success ->
                        InlineCardKind.SUCCESS to stringResource(Res.string.login_email_verified)

                    EmailVerifyOutcome.Failure ->
                        InlineCardKind.ERROR to stringResource(Res.string.login_email_verify_failed)

                    is EmailVerifyOutcome.Pending ->
                        InlineCardKind.INFO to stringResource(
                            Res.string.login_email_verify_pending,
                            outcome.email,
                        )
                }
                FoldioInlineCard(
                    text = bannerText,
                    kind = kind,
                    onDismiss = { onAction(LoginAction.OnDismissVerifyBanner) },
                    modifier = Modifier.fillMaxWidth(),
                )
                VerticalSpacer(height = spacing.md)
            }

            FoldioTextField(
                value = state.email,
                onValueChange = { onAction(LoginAction.OnEmailChange(it)) },
                label = stringResource(Res.string.email_label),
                placeholder = stringResource(Res.string.auth_email_placeholder),
                error = state.emailError?.asString(),
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Email,
                    imeAction = ImeAction.Next,
                ),
                keyboardActions = KeyboardActions(
                    onNext = { focusManager.moveFocus(FocusDirection.Down) },
                ),
                modifier = Modifier.fillMaxWidth(),
            )

            VerticalSpacer(height = spacing.md)

            FoldioPasswordTextField(
                value = state.password,
                onValueChange = { onAction(LoginAction.OnPasswordChange(it)) },
                label = stringResource(Res.string.password_label),
                placeholder = stringResource(Res.string.auth_password_placeholder),
                isPasswordVisible = state.isPasswordVisible,
                onTogglePasswordVisibility = {
                    onAction(LoginAction.OnTogglePasswordVisibility)
                },
                error = state.passwordError?.asString(),
                imeAction = ImeAction.Done,
                keyboardActions = KeyboardActions(
                    onDone = {
                        keyboardController?.hide()
                        // VM (login()) guards offline/loading/validity.
                        onAction(LoginAction.OnLoginClick)
                    },
                ),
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
                onClick = {
                    keyboardController?.hide()
                    onAction(LoginAction.OnLoginClick)
                },
                enabled = !state.isLoading && !state.isOffline,
                isLoading = state.isLoading,
                modifier = Modifier.fillMaxWidth(),
            )

            // LOGIN-BOTTOM-1: the "Don't have an account?" text button has been
            // removed — the segmented toggle at the top replaces it.

            VerticalSpacer(height = spacing.xl)
        }

        // FIX-LOOP-4 #28: BiometricEnrolmentDialog removed from this screen.
        // The dialog now lives at the root composition (App.kt) so it
        // overlays HomeGraph after login success — putting it on LoginScreen
        // meant the dialog never showed because LoginScreen was popped off
        // the back stack before LoginViewModel could set the visibility flag.
    }
}
