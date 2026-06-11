@file:OptIn(ExperimentalComposeUiApi::class)

package com.plcoding.foldio.auth.presentation.passwordchange

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MarkEmailRead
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.plcoding.foldio.auth.presentation.PassphraseSavedDialog
import com.plcoding.foldio.core.designsystem.components.FoldioAuthAdaptiveLayout
import com.plcoding.foldio.core.designsystem.components.FoldioBrandHeader
import com.plcoding.foldio.core.designsystem.components.FoldioInlineErrorBanner
import com.plcoding.foldio.core.designsystem.components.FoldioPasswordRulesChecklist
import com.plcoding.foldio.core.designsystem.components.FoldioPasswordTextField
import com.plcoding.foldio.core.designsystem.components.FoldioPrimaryButton
import com.plcoding.foldio.core.designsystem.components.FoldioScaffold
import com.plcoding.foldio.core.designsystem.components.FoldioSecondaryButton
import com.plcoding.foldio.core.designsystem.components.VerticalSpacer
import com.plcoding.foldio.core.designsystem.theme.FoldioTheme
import com.plcoding.foldio.core.presentation.util.ObserveAsEvents
import foldio.composeapp.generated.resources.Res
import foldio.composeapp.generated.resources.action_retry
import foldio.composeapp.generated.resources.auth_password_placeholder
import foldio.composeapp.generated.resources.email_verify_back_to_login
import foldio.composeapp.generated.resources.offline_banner
import foldio.composeapp.generated.resources.password_change_body
import foldio.composeapp.generated.resources.password_change_confirm_label
import foldio.composeapp.generated.resources.password_change_current_label
import foldio.composeapp.generated.resources.password_change_new_label
import foldio.composeapp.generated.resources.password_change_pending_description
import foldio.composeapp.generated.resources.password_change_pending_done
import foldio.composeapp.generated.resources.password_change_pending_title
import foldio.composeapp.generated.resources.password_change_submit
import foldio.composeapp.generated.resources.password_change_title
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource

/**
 * UPG-001 phase 1 — authenticated password change screen.
 *
 * Designer-debt: Figma frame for this screen does not exist yet. Layout reuses
 * the auth-form pattern from LoginScreen / RegisterScreen (centered column with
 * vertical scroll, FoldioTextField + FoldioPasswordRulesChecklist + primary CTA).
 */
@Composable
fun PasswordChangeScreenRoot(
    viewModel: PasswordChangeViewModel,
    onNavigateBack: () -> Unit,
    onNavigateToSettings: () -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    ObserveAsEvents(viewModel.events) { event ->
        when (event) {
            PasswordChangeEvent.NavigateBack -> onNavigateBack()
            PasswordChangeEvent.NavigateToSettings -> onNavigateToSettings()
            is PasswordChangeEvent.ShowError -> {
                scope.launch {
                    val retryLabel = if (event.isRetryable) {
                        getString(Res.string.action_retry)
                    } else null
                    val result = snackbarHostState.showSnackbar(
                        message = event.error.asStringAsync(),
                        actionLabel = retryLabel,
                    )
                    if (result == SnackbarResult.ActionPerformed && event.isRetryable) {
                        viewModel.onAction(PasswordChangeAction.OnSubmitClick)
                    }
                }
            }
        }
    }

    PasswordChangeScreen(
        state = state,
        snackbarHostState = snackbarHostState,
        onAction = viewModel::onAction,
    )
}

@Composable
fun PasswordChangeScreen(
    state: PasswordChangeState,
    snackbarHostState: SnackbarHostState,
    onAction: (PasswordChangeAction) -> Unit,
) {
    val spacing = FoldioTheme.spacing

    FoldioScaffold(snackbarHostState = snackbarHostState) { innerPadding ->
        // FIX-LOOP-3 #1: adaptive layout (`Passphrase — Tablet Portrait` 499:4,
        // `Passphrase — Landscape` 491:4 — Foldio brand left, form right).
        FoldioAuthAdaptiveLayout(
            modifier = Modifier.padding(innerPadding),
            brand = {
                VerticalSpacer(height = 40.dp)
                FoldioBrandHeader()
                VerticalSpacer(height = 36.dp)
            },
        ) {
            when (state.stage) {
                PasswordChangeState.Stage.Form -> FormContent(state = state, onAction = onAction)
                PasswordChangeState.Stage.Pending -> PendingContent(onAction = onAction)
            }
        }
    }

    // FIX-LOOP-5: passphrase-saved confirmation gate (Figma 547:78).
    if (state.showPassphraseSavedDialog) {
        PassphraseSavedDialog(
            onConfirm = { onAction(PasswordChangeAction.OnPassphraseSavedConfirm) },
            onDismiss = { onAction(PasswordChangeAction.OnPassphraseSavedDismiss) },
        )
    }
}

@Composable
private fun FormContent(
    state: PasswordChangeState,
    onAction: (PasswordChangeAction) -> Unit,
) {
    val spacing = FoldioTheme.spacing
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current

    Text(
        text = stringResource(Res.string.password_change_title),
        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.ExtraBold),
        color = MaterialTheme.colorScheme.onBackground,
    )

    VerticalSpacer(height = spacing.sm)

    Text(
        text = stringResource(Res.string.password_change_body),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
    )

    VerticalSpacer(height = spacing.lg)

    if (state.inlineError != null) {
        FoldioInlineErrorBanner(
            text = state.inlineError.asString(),
            onDismiss = { onAction(PasswordChangeAction.OnDismissInlineError) },
            modifier = Modifier.fillMaxWidth(),
        )
        VerticalSpacer(height = spacing.md)
    }

    FoldioPasswordTextField(
        value = state.currentPassword,
        onValueChange = { onAction(PasswordChangeAction.OnCurrentPasswordChange(it)) },
        label = stringResource(Res.string.password_change_current_label),
        placeholder = stringResource(Res.string.auth_password_placeholder),
        isPasswordVisible = state.isCurrentPasswordVisible,
        onTogglePasswordVisibility = {
            onAction(PasswordChangeAction.OnToggleCurrentPasswordVisibility)
        },
        error = state.currentPasswordError?.asString(),
        imeAction = ImeAction.Next,
        keyboardActions = KeyboardActions(
            onNext = { focusManager.moveFocus(FocusDirection.Down) },
        ),
        modifier = Modifier.fillMaxWidth(),
    )

    VerticalSpacer(height = spacing.md)

    FoldioPasswordTextField(
        value = state.newPassword,
        onValueChange = { onAction(PasswordChangeAction.OnNewPasswordChange(it)) },
        label = stringResource(Res.string.password_change_new_label),
        placeholder = stringResource(Res.string.auth_password_placeholder),
        isPasswordVisible = state.isNewPasswordVisible,
        onTogglePasswordVisibility = {
            onAction(PasswordChangeAction.OnToggleNewPasswordVisibility)
        },
        error = state.newPasswordError?.asString(),
        imeAction = ImeAction.Next,
        keyboardActions = KeyboardActions(
            onNext = { focusManager.moveFocus(FocusDirection.Down) },
        ),
        modifier = Modifier.fillMaxWidth(),
    )

    VerticalSpacer(height = spacing.md)

    FoldioPasswordRulesChecklist(
        rules = state.passwordRules,
        modifier = Modifier.fillMaxWidth(),
    )

    VerticalSpacer(height = spacing.md)

    FoldioPasswordTextField(
        value = state.confirmPassword,
        onValueChange = { onAction(PasswordChangeAction.OnConfirmPasswordChange(it)) },
        label = stringResource(Res.string.password_change_confirm_label),
        placeholder = stringResource(Res.string.auth_password_placeholder),
        isPasswordVisible = state.isConfirmPasswordVisible,
        onTogglePasswordVisibility = {
            onAction(PasswordChangeAction.OnToggleConfirmPasswordVisibility)
        },
        error = state.confirmPasswordError?.asString(),
        imeAction = ImeAction.Done,
        keyboardActions = KeyboardActions(
            onDone = {
                keyboardController?.hide()
                // VM (requestSubmit()) guards form validity / loading / offline.
                onAction(PasswordChangeAction.OnSubmitClick)
            },
        ),
        modifier = Modifier.fillMaxWidth(),
    )

    VerticalSpacer(height = spacing.lg)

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
        text = stringResource(Res.string.password_change_submit),
        onClick = {
            keyboardController?.hide()
            onAction(PasswordChangeAction.OnSubmitClick)
        },
        enabled = state.isFormValid && !state.isLoading && !state.isOffline,
        isLoading = state.isLoading,
        modifier = Modifier.fillMaxWidth(),
    )

    VerticalSpacer(height = spacing.md)

    FoldioSecondaryButton(
        text = stringResource(Res.string.email_verify_back_to_login),
        onClick = { onAction(PasswordChangeAction.OnBackClick) },
        modifier = Modifier.fillMaxWidth(),
    )

    VerticalSpacer(height = spacing.xl)
}

@Composable
private fun PendingContent(onAction: (PasswordChangeAction) -> Unit) {
    val spacing = FoldioTheme.spacing

    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            modifier = Modifier
                .size(76.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(MaterialTheme.colorScheme.primary),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Default.MarkEmailRead,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.size(36.dp),
            )
        }

        VerticalSpacer(height = spacing.lg)

        Text(
            text = stringResource(Res.string.password_change_pending_title),
            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.ExtraBold),
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center,
        )

        VerticalSpacer(height = spacing.sm)

        Text(
            text = stringResource(Res.string.password_change_pending_description),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = spacing.md),
        )

        VerticalSpacer(height = spacing.xl)

        FoldioPrimaryButton(
            text = stringResource(Res.string.password_change_pending_done),
            onClick = { onAction(PasswordChangeAction.OnBackToSettingsClick) },
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
