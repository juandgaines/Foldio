package com.plcoding.foldio.auth.presentation.register

import androidx.compose.foundation.layout.Column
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
import com.plcoding.foldio.core.designsystem.components.FoldioPasswordRulesChecklist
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
import foldio.composeapp.generated.resources.auth_tab_create_account
import foldio.composeapp.generated.resources.auth_tab_sign_in
import foldio.composeapp.generated.resources.email_label
import foldio.composeapp.generated.resources.offline_banner
import foldio.composeapp.generated.resources.password_label
import foldio.composeapp.generated.resources.register_button
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource

@Composable
fun RegisterScreenRoot(
    viewModel: RegisterViewModel,
    onRegisterSuccess: () -> Unit,
    onNavigateToLogin: () -> Unit,
    onNavigateToEmailVerify: (email: String) -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    ObserveAsEvents(viewModel.events) { event ->
        when (event) {
            RegisterEvent.RegisterSuccess -> onRegisterSuccess()
            is RegisterEvent.NavigateToEmailVerify -> onNavigateToEmailVerify(event.email)
            RegisterEvent.NavigateToLogin -> onNavigateToLogin()
            is RegisterEvent.ShowError -> {
                scope.launch {
                    val retryLabel = if (event.isRetryable) {
                        getString(Res.string.action_retry)
                    } else null
                    val result = snackbarHostState.showSnackbar(
                        message = event.error.asStringAsync(),
                        actionLabel = retryLabel,
                    )
                    // AC-001-046 / REL-002: Retry re-fires the register submission.
                    if (result == SnackbarResult.ActionPerformed && event.isRetryable) {
                        viewModel.onAction(RegisterAction.OnRegisterClick)
                    }
                }
            }
        }
    }

    RegisterScreen(
        state = state,
        snackbarHostState = snackbarHostState,
        onAction = viewModel::onAction
    )
}

@Composable
fun RegisterScreen(
    state: RegisterState,
    snackbarHostState: SnackbarHostState,
    onAction: (RegisterAction) -> Unit
) {
    val spacing = FoldioTheme.spacing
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
            // LOGIN-SPC-1: 72dp total from safe-area to the app icon.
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
            // Register screen "Create Account" is selected; tapping "Sign In"
            // fires the back-navigation action.
            FoldioSegmentedToggle(
                options = listOf(signInLabel, createAccountLabel),
                selectedIndex = 1,
                onSelect = { index ->
                    if (index == 0) onAction(RegisterAction.OnLoginClick)
                },
                modifier = Modifier.fillMaxWidth(),
            )

            VerticalSpacer(height = spacing.lg)

            FoldioTextField(
                value = state.email,
                onValueChange = { onAction(RegisterAction.OnEmailChange(it)) },
                label = stringResource(Res.string.email_label),
                placeholder = "your@email.com",
                error = state.emailError?.asString(),
                modifier = Modifier.fillMaxWidth(),
            )

            VerticalSpacer(height = spacing.md)

            FoldioPasswordTextField(
                value = state.password,
                onValueChange = { onAction(RegisterAction.OnPasswordChange(it)) },
                label = stringResource(Res.string.password_label),
                placeholder = "••••••••",
                isPasswordVisible = state.isPasswordVisible,
                onTogglePasswordVisibility = {
                    onAction(RegisterAction.OnTogglePasswordVisibility)
                },
                error = state.passwordError?.asString(),
                modifier = Modifier.fillMaxWidth(),
            )

            VerticalSpacer(height = spacing.md)

            // REG-RULES-1: live-validating 5-rule password checklist. Backed by
            // `AuthValidator.evaluatePasswordRules()` via `state.passwordRules`.
            FoldioPasswordRulesChecklist(
                rules = state.passwordRules,
                modifier = Modifier.fillMaxWidth(),
            )

            // REG-CONFIRM-1: confirm-password field has been REMOVED — Figma's
            // Create Account screen relies on the rules checklist instead.

            VerticalSpacer(height = spacing.lg)

            // AC-001-053: offline indicator above the submit button.
            if (state.isOffline) {
                Text(
                    text = stringResource(Res.string.offline_banner),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.fillMaxWidth(),
                )
                VerticalSpacer(height = spacing.sm)
            }

            // REG-CTA-1: button is disabled until every rule passes AND email is
            // non-blank AND we aren't loading AND we aren't offline. All of that
            // is rolled into [state.isFormValid].
            FoldioPrimaryButton(
                text = stringResource(Res.string.register_button),
                onClick = { onAction(RegisterAction.OnRegisterClick) },
                enabled = state.isFormValid,
                isLoading = state.isLoading,
                modifier = Modifier.fillMaxWidth(),
            )

            // LOGIN-BOTTOM-1: removed the bottom "Already have an account?"
            // link — replaced by the top segmented toggle.

            VerticalSpacer(height = spacing.xl)
        }
    }
}
