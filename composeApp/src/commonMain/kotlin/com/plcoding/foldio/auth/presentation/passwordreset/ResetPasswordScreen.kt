package com.plcoding.foldio.auth.presentation.passwordreset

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
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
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
import com.plcoding.foldio.core.designsystem.components.FoldioInlineErrorBanner
import com.plcoding.foldio.core.designsystem.components.FoldioPasswordRulesChecklist
import com.plcoding.foldio.core.designsystem.components.FoldioPasswordTextField
import com.plcoding.foldio.core.designsystem.components.FoldioPrimaryButton
import com.plcoding.foldio.core.designsystem.components.FoldioScaffold
import com.plcoding.foldio.core.designsystem.components.VerticalSpacer
import com.plcoding.foldio.core.designsystem.theme.FoldioMutedGray
import com.plcoding.foldio.core.designsystem.theme.FoldioNearWhite
import com.plcoding.foldio.core.designsystem.theme.FoldioTheme
import com.plcoding.foldio.core.designsystem.theme.extended
import com.plcoding.foldio.core.presentation.util.ObserveAsEvents
import foldio.composeapp.generated.resources.Res
import foldio.composeapp.generated.resources.passwords_do_not_match
import foldio.composeapp.generated.resources.passwords_match
import foldio.composeapp.generated.resources.reset_password_body
import foldio.composeapp.generated.resources.reset_password_confirm_password_label
import foldio.composeapp.generated.resources.reset_password_invalid_token_description
import foldio.composeapp.generated.resources.reset_password_new_password_label
import foldio.composeapp.generated.resources.reset_password_request_new_link
import foldio.composeapp.generated.resources.reset_password_submit
import foldio.composeapp.generated.resources.reset_password_title
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

@Composable
fun ResetPasswordScreenRoot(
    viewModel: ResetPasswordViewModel,
    onNavigateToLogin: () -> Unit,
    onNavigateToForgotPassword: () -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    ObserveAsEvents(viewModel.events) { event ->
        when (event) {
            ResetPasswordEvent.ResetSuccess -> Unit // navigation handled by NavigateToLogin below
            ResetPasswordEvent.NavigateToLogin -> onNavigateToLogin()
            ResetPasswordEvent.NavigateToForgotPassword -> onNavigateToForgotPassword()
            is ResetPasswordEvent.ShowError -> {
                scope.launch {
                    snackbarHostState.showSnackbar(message = event.error.asStringAsync())
                }
            }
        }
    }

    ResetPasswordScreen(
        state = state,
        snackbarHostState = snackbarHostState,
        onAction = viewModel::onAction,
    )
}

@Composable
fun ResetPasswordScreen(
    state: ResetPasswordState,
    snackbarHostState: SnackbarHostState,
    onAction: (ResetPasswordAction) -> Unit,
) {
    val spacing = FoldioTheme.spacing

    FoldioScaffold(snackbarHostState = snackbarHostState) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = spacing.lg, vertical = spacing.md),
        ) {
            // RP-BACK-1: back arrow at top-left.
            IconButton(
                onClick = { onAction(ResetPasswordAction.OnBackToLoginClick) },
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back",
                    tint = FoldioNearWhite,
                    modifier = Modifier.size(22.dp),
                )
            }

            VerticalSpacer(height = spacing.sm)

            Text(
                text = stringResource(Res.string.reset_password_title),
                style = MaterialTheme.typography.headlineMedium.copy(
                    fontWeight = FontWeight.ExtraBold,
                ),
                color = MaterialTheme.colorScheme.onBackground,
            )

            VerticalSpacer(height = spacing.sm)

            // RP-BODY-1: body copy under the heading.
            Text(
                text = stringResource(Res.string.reset_password_body),
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontWeight = FontWeight.Normal,
                ),
                color = FoldioMutedGray,
            )

            VerticalSpacer(height = spacing.lg)

            // RP-INVALID-1: if the token is invalid, surface an inline error
            // banner above the form but keep the form visible (so the user
            // still sees the context of what they were trying to do). The
            // "Request New Link" affordance lives below the form.
            if (state.isInvalidToken) {
                FoldioInlineErrorBanner(
                    text = stringResource(Res.string.reset_password_invalid_token_description),
                    onDismiss = { /* non-dismissable — user must request a new link */ },
                    modifier = Modifier.fillMaxWidth(),
                )
                VerticalSpacer(height = spacing.md)
            }

            FoldioPasswordTextField(
                value = state.newPassword,
                onValueChange = { onAction(ResetPasswordAction.OnPasswordChange(it)) },
                label = stringResource(Res.string.reset_password_new_password_label),
                placeholder = "••••••••",
                isPasswordVisible = state.isPasswordVisible,
                onTogglePasswordVisibility = {
                    onAction(ResetPasswordAction.OnTogglePasswordVisibility)
                },
                error = state.passwordError?.asString(),
                modifier = Modifier.fillMaxWidth(),
            )

            VerticalSpacer(height = spacing.md)

            // RP-RULES-1: 5-rule checklist between the new-password and
            // confirm-password fields.
            FoldioPasswordRulesChecklist(
                rules = state.passwordRules,
                modifier = Modifier.fillMaxWidth(),
            )

            VerticalSpacer(height = spacing.md)

            FoldioPasswordTextField(
                value = state.confirmPassword,
                onValueChange = { onAction(ResetPasswordAction.OnConfirmPasswordChange(it)) },
                label = stringResource(Res.string.reset_password_confirm_password_label),
                placeholder = "••••••••",
                isPasswordVisible = state.isConfirmPasswordVisible,
                onTogglePasswordVisibility = {
                    onAction(ResetPasswordAction.OnToggleConfirmPasswordVisibility)
                },
                error = state.confirmPasswordError?.asString(),
                modifier = Modifier.fillMaxWidth(),
            )

            // RP-MATCH-1: password match indicator — hidden when confirm is
            // empty, otherwise green check or red close + label.
            val matches = state.passwordsMatch
            if (matches != null) {
                VerticalSpacer(height = spacing.sm)
                PasswordMatchIndicator(matches = matches)
            }

            VerticalSpacer(height = spacing.lg)

            // RP-CTA-1: enabled only when all rules pass AND passwords match
            // AND not loading AND token is valid. All encapsulated in isFormValid.
            FoldioPrimaryButton(
                text = stringResource(Res.string.reset_password_submit),
                onClick = { onAction(ResetPasswordAction.OnSubmitClick) },
                enabled = state.isFormValid,
                isLoading = state.isLoading,
                modifier = Modifier.fillMaxWidth(),
            )

            // RP-INVALID-1: "Request New Link" affordance, only visible when
            // the token is invalid. Matches the spec call-out.
            if (state.isInvalidToken) {
                VerticalSpacer(height = spacing.md)
                val interactionSource = remember { MutableInteractionSource() }
                Text(
                    text = stringResource(Res.string.reset_password_request_new_link),
                    style = FoldioTheme.authTypography.inlineLink,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .clickable(
                            interactionSource = interactionSource,
                            indication = null,
                            onClick = {
                                onAction(ResetPasswordAction.OnRequestNewLinkClick)
                            },
                        ),
                )
            }

            // RP-BOTTOM-LINK-1: removed the bottom "Back to login" TextButton.

            VerticalSpacer(height = spacing.xl)
        }
    }
}

@Composable
private fun PasswordMatchIndicator(matches: Boolean) {
    val tint = if (matches) {
        MaterialTheme.colorScheme.extended.success
    } else {
        MaterialTheme.colorScheme.error
    }
    val label = if (matches) {
        stringResource(Res.string.passwords_match)
    } else {
        stringResource(Res.string.passwords_do_not_match)
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(
            imageVector = if (matches) Icons.Default.Check else Icons.Default.Close,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(13.dp),
        )
        Text(
            text = label,
            style = FoldioTheme.authTypography.ruleItem,
            color = tint,
        )
    }
}
