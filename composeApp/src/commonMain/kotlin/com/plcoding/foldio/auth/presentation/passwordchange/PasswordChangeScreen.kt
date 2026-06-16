@file:OptIn(ExperimentalComposeUiApi::class)

package com.plcoding.foldio.auth.presentation.passwordchange

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.plcoding.foldio.auth.presentation.PassphraseSavedDialog
import com.plcoding.foldio.core.designsystem.components.BrowseTopBarVariant
import com.plcoding.foldio.core.designsystem.components.FoldioBrowseTopBar
import com.plcoding.foldio.core.designsystem.components.FoldioInlineErrorBanner
import com.plcoding.foldio.core.designsystem.components.FoldioPasswordRulesChecklist
import com.plcoding.foldio.core.designsystem.components.FoldioPasswordTextField
import com.plcoding.foldio.core.designsystem.components.FoldioPrimaryButton
import com.plcoding.foldio.core.designsystem.components.FoldioScaffold
import com.plcoding.foldio.core.designsystem.components.FoldioSnackbarKind
import com.plcoding.foldio.core.designsystem.components.FoldioSnackbarVisuals
import com.plcoding.foldio.core.designsystem.components.VerticalSpacer
import com.plcoding.foldio.core.designsystem.theme.FoldioTheme
import com.plcoding.foldio.core.presentation.util.ObserveAsEvents
import foldio.composeapp.generated.resources.Res
import foldio.composeapp.generated.resources.auth_password_placeholder
import foldio.composeapp.generated.resources.error_passwords_dont_match
import foldio.composeapp.generated.resources.password_change_body
import foldio.composeapp.generated.resources.password_change_confirm_label
import foldio.composeapp.generated.resources.password_change_current_label
import foldio.composeapp.generated.resources.password_change_new_label
import foldio.composeapp.generated.resources.password_change_rules_all_met
import foldio.composeapp.generated.resources.password_change_rules_partial
import foldio.composeapp.generated.resources.password_change_submit
import foldio.composeapp.generated.resources.password_change_success
import foldio.composeapp.generated.resources.password_change_title
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource

/**
 * UPG-001 phase 1 — authenticated "Change master password" screen
 * ([1614:9737](https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=1614-9737)).
 *
 * In-app Settings sub-screen: a [FoldioBrowseTopBar] (back arrow + title) over a
 * scrolling form — intro paragraph, CURRENT / NEW (with the live rules checklist)
 * / CONFIRM password fields, and the primary CTA. The save/network failure
 * surfaces in a top [FoldioInlineErrorBanner]; success surfaces as a
 * "Master password changed" snackbar (Figma 1642:10311) before popping back.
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
            PasswordChangeEvent.Succeeded -> {
                scope.launch {
                    // Show the success snackbar on this screen (Figma 1642:10311),
                    // then pop back to Settings once it has been seen.
                    snackbarHostState.showSnackbar(
                        FoldioSnackbarVisuals(
                            message = getString(Res.string.password_change_success),
                            kind = FoldioSnackbarKind.SUCCESS,
                        ),
                    )
                    onNavigateToSettings()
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
    FoldioScaffold(
        topBar = {
            FoldioBrowseTopBar(
                title = stringResource(Res.string.password_change_title),
                variant = BrowseTopBarVariant.DEFAULT_LIST,
                onNavBack = { onAction(PasswordChangeAction.OnBackClick) },
            )
        },
        snackbarHostState = snackbarHostState,
    ) { innerPadding ->
        FormContent(
            state = state,
            onAction = onAction,
            modifier = Modifier.padding(innerPadding),
        )
    }

    // FIX-LOOP-5: passphrase-saved confirmation gate (Figma 547:78). The master
    // key can't be recovered once the new wrappedMasterKey lands.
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
    modifier: Modifier = Modifier,
) {
    val spacing = FoldioTheme.spacing
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = spacing.lg)
            .padding(top = spacing.md, bottom = spacing.xl),
    ) {
        // Top save/network error banner (Figma 1667:10504) — above the intro.
        if (state.inlineError != null) {
            FoldioInlineErrorBanner(
                text = state.inlineError.asString(),
                onDismiss = { onAction(PasswordChangeAction.OnDismissInlineError) },
                modifier = Modifier.fillMaxWidth(),
            )
            VerticalSpacer(height = spacing.md)
        }

        Text(
            text = stringResource(Res.string.password_change_body),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        VerticalSpacer(height = spacing.lg)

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

        // Live rules checklist with a dynamic header — only once the user starts
        // typing a new password (Figma: "Partially met (typing)" → "All met ✓").
        if (state.newPassword.isNotEmpty()) {
            val allMet = state.passwordRules.isNotEmpty() && state.passwordRules.all { it.passed }
            VerticalSpacer(height = spacing.md)
            FoldioPasswordRulesChecklist(
                rules = state.passwordRules,
                header = stringResource(
                    if (allMet) {
                        Res.string.password_change_rules_all_met
                    } else {
                        Res.string.password_change_rules_partial
                    },
                ),
                modifier = Modifier.fillMaxWidth(),
            )
        }

        VerticalSpacer(height = spacing.md)

        // Live mismatch (Figma 1614:9737 right): red border + "Passwords don't
        // match." as soon as a non-empty confirm diverges from the new password.
        val confirmError = state.confirmPasswordError?.asString()
            ?: if (state.confirmPassword.isNotEmpty() && !state.passwordsMatch) {
                stringResource(Res.string.error_passwords_dont_match)
            } else {
                null
            }

        FoldioPasswordTextField(
            value = state.confirmPassword,
            onValueChange = { onAction(PasswordChangeAction.OnConfirmPasswordChange(it)) },
            label = stringResource(Res.string.password_change_confirm_label),
            placeholder = stringResource(Res.string.auth_password_placeholder),
            isPasswordVisible = state.isConfirmPasswordVisible,
            onTogglePasswordVisibility = {
                onAction(PasswordChangeAction.OnToggleConfirmPasswordVisibility)
            },
            error = confirmError,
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
    }
}
