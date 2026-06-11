@file:OptIn(ExperimentalComposeUiApi::class)

package com.plcoding.foldio.auth.presentation.register

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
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
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.plcoding.foldio.auth.presentation.PassphraseSavedDialog
import com.plcoding.foldio.core.designsystem.components.FoldioAuthAdaptiveLayout
import com.plcoding.foldio.core.designsystem.components.FoldioBrandHeader
import com.plcoding.foldio.core.designsystem.components.FoldioInlineCard
import com.plcoding.foldio.core.designsystem.components.FoldioPasswordRulesChecklist
import com.plcoding.foldio.core.designsystem.components.InlineCardKind
import com.plcoding.foldio.core.designsystem.components.FoldioPasswordTextField
import com.plcoding.foldio.core.designsystem.components.FoldioPrimaryButton
import com.plcoding.foldio.core.designsystem.components.FoldioScaffold
import com.plcoding.foldio.core.designsystem.components.FoldioSegmentedToggle
import com.plcoding.foldio.core.designsystem.components.FoldioTextField
import com.plcoding.foldio.core.designsystem.components.VerticalSpacer
import com.plcoding.foldio.core.designsystem.theme.FoldioTheme
import com.plcoding.foldio.core.designsystem.theme.extended
import com.plcoding.foldio.core.presentation.util.ObserveAsEvents
import foldio.composeapp.generated.resources.Res
import foldio.composeapp.generated.resources.action_retry
import foldio.composeapp.generated.resources.auth_email_placeholder
import foldio.composeapp.generated.resources.auth_password_placeholder
import foldio.composeapp.generated.resources.auth_tab_create_account
import foldio.composeapp.generated.resources.auth_tab_sign_in
import foldio.composeapp.generated.resources.confirm_password_label
import foldio.composeapp.generated.resources.email_label
import foldio.composeapp.generated.resources.offline_banner
import foldio.composeapp.generated.resources.passphrases_match
import foldio.composeapp.generated.resources.password_label
import foldio.composeapp.generated.resources.register_button
import foldio.composeapp.generated.resources.register_passphrase_warning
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
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val signInLabel = stringResource(Res.string.auth_tab_sign_in)
    val createAccountLabel = stringResource(Res.string.auth_tab_create_account)

    FoldioScaffold(snackbarHostState = snackbarHostState) { innerPadding ->
        // FIX-LOOP-3 #1: adaptive layout (`Create Account — Tablet Portrait` 481:2,
        // `Create Account — Error — Landscape` 469:2).
        FoldioAuthAdaptiveLayout(
            modifier = Modifier.padding(innerPadding),
            brand = {
                VerticalSpacer(height = 40.dp)
                FoldioBrandHeader()
                VerticalSpacer(height = 36.dp)
            },
        ) {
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
                onValueChange = { onAction(RegisterAction.OnPasswordChange(it)) },
                label = stringResource(Res.string.password_label),
                placeholder = stringResource(Res.string.auth_password_placeholder),
                isPasswordVisible = state.isPasswordVisible,
                onTogglePasswordVisibility = {
                    onAction(RegisterAction.OnTogglePasswordVisibility)
                },
                error = state.passwordError?.asString(),
                imeAction = ImeAction.Next,
                keyboardActions = KeyboardActions(
                    onNext = { focusManager.moveFocus(FocusDirection.Down) },
                ),
                modifier = Modifier.fillMaxWidth(),
            )

            VerticalSpacer(height = spacing.md)

            // REG-RULES-1: live-validating 5-rule password checklist. Backed by
            // `AuthValidator.evaluatePasswordRules()` via `state.passwordRules`.
            FoldioPasswordRulesChecklist(
                rules = state.passwordRules,
                modifier = Modifier.fillMaxWidth(),
            )

            VerticalSpacer(height = spacing.md)

            // #227: confirm-passphrase field restored per revised Figma 1935:13064.
            // Must match the passphrase before the CTA enables (isFormValid).
            FoldioPasswordTextField(
                value = state.confirmPassword,
                onValueChange = { onAction(RegisterAction.OnConfirmPasswordChange(it)) },
                label = stringResource(Res.string.confirm_password_label),
                placeholder = stringResource(Res.string.auth_password_placeholder),
                isPasswordVisible = state.isConfirmPasswordVisible,
                onTogglePasswordVisibility = {
                    onAction(RegisterAction.OnToggleConfirmPasswordVisibility)
                },
                error = state.confirmPasswordError?.asString(),
                imeAction = ImeAction.Done,
                keyboardActions = KeyboardActions(
                    onDone = {
                        keyboardController?.hide()
                        // VM (requestRegister()) guards form validity.
                        onAction(RegisterAction.OnRegisterClick)
                    },
                ),
                modifier = Modifier.fillMaxWidth(),
            )

            if (state.passphrasesMatch) {
                VerticalSpacer(height = spacing.sm)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Default.Check,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.extended.success,
                        modifier = Modifier.size(13.dp),
                    )
                    Text(
                        text = stringResource(Res.string.passphrases_match),
                        style = FoldioTheme.authTypography.ruleItem,
                        color = MaterialTheme.colorScheme.extended.success,
                    )
                }
            }

            VerticalSpacer(height = spacing.md)

            // #227: passphrase-irrecoverability warning (Figma 526:13).
            FoldioInlineCard(
                text = stringResource(Res.string.register_passphrase_warning),
                kind = InlineCardKind.WARNING,
                modifier = Modifier.fillMaxWidth(),
            )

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
                onClick = {
                    keyboardController?.hide()
                    onAction(RegisterAction.OnRegisterClick)
                },
                enabled = state.isFormValid,
                isLoading = state.isLoading,
                modifier = Modifier.fillMaxWidth(),
            )

            // LOGIN-BOTTOM-1: removed the bottom "Already have an account?"
            // link — replaced by the top segmented toggle.

            VerticalSpacer(height = spacing.xl)
        }
    }

    // FIX-LOOP-5: confirmation gate before the register API call (Figma
    // 530:74). The user must acknowledge they have a copy of the passphrase
    // because the server cannot recover the master key once the wrapped
    // blob is stored.
    if (state.showPassphraseSavedDialog) {
        PassphraseSavedDialog(
            onConfirm = { onAction(RegisterAction.OnPassphraseSavedConfirm) },
            onDismiss = { onAction(RegisterAction.OnPassphraseSavedDismiss) },
        )
    }
}
