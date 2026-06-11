@file:OptIn(ExperimentalComposeUiApi::class)

package com.plcoding.foldio.auth.presentation.biometric

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.plcoding.foldio.core.designsystem.components.FoldioAuthAdaptiveLayout
import com.plcoding.foldio.core.designsystem.components.FoldioPasswordTextField
import com.plcoding.foldio.core.designsystem.components.FoldioPrimaryButton
import com.plcoding.foldio.core.designsystem.components.FoldioScaffold
import com.plcoding.foldio.core.designsystem.components.FoldioSecondaryButton
import com.plcoding.foldio.core.designsystem.components.VerticalSpacer
import com.plcoding.foldio.core.designsystem.theme.FoldioTheme
import com.plcoding.foldio.core.presentation.util.ObserveAsEvents
import foldio.composeapp.generated.resources.Res
import foldio.composeapp.generated.resources.auth_password_placeholder
import foldio.composeapp.generated.resources.relock_locked_chip
import foldio.composeapp.generated.resources.relock_master_password_label
import foldio.composeapp.generated.resources.relock_sign_in_different_account
import foldio.composeapp.generated.resources.relock_unlock_cta
import foldio.composeapp.generated.resources.relock_use_biometric_cta
import foldio.composeapp.generated.resources.relock_welcome_back
import org.jetbrains.compose.resources.stringResource

/**
 * Re-lock screen — Figma `Re-lock — Phone` 1949:13004.
 *
 * Layout (phone portrait):
 *  - Brand pane: "Welcome back" + cached email + "🔒 Locked" chip.
 *  - Form: master-password field + Unlock CTA + (optional) Use biometric
 *    + Sign in to a different account.
 *
 * The biometric secondary CTA is rendered only when a BIOMETRIC enrolment is
 * on file. With DEVICE_CREDENTIAL only, the cold-start gate auto-unwraps
 * silently and this screen is never reached.
 */
@Composable
fun BiometricUnlockScreenRoot(
    viewModel: BiometricUnlockViewModel,
    onUnlocked: () -> Unit,
    onUsePassword: () -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    ObserveAsEvents(viewModel.events) { event ->
        when (event) {
            BiometricUnlockEvent.Unlocked -> onUnlocked()
            BiometricUnlockEvent.NavigateToLogin -> onUsePassword()
        }
    }

    BiometricUnlockScreen(
        state = state,
        snackbarHostState = snackbarHostState,
        onAction = viewModel::onAction,
    )
}

@Composable
fun BiometricUnlockScreen(
    state: BiometricUnlockState,
    snackbarHostState: SnackbarHostState,
    onAction: (BiometricUnlockAction) -> Unit,
) {
    val spacing = FoldioTheme.spacing
    val keyboardController = LocalSoftwareKeyboardController.current
    val isAuthenticating = state.stage == BiometricUnlockState.Stage.Authenticating

    FoldioScaffold(snackbarHostState = snackbarHostState) { innerPadding ->
        FoldioAuthAdaptiveLayout(
            modifier = Modifier.padding(innerPadding),
            verticalArrangement = Arrangement.Center,
            brand = {
                Text(
                    text = stringResource(Res.string.relock_welcome_back),
                    style = MaterialTheme.typography.headlineSmall.copy(
                        fontWeight = FontWeight.ExtraBold,
                    ),
                    color = MaterialTheme.colorScheme.onBackground,
                    textAlign = TextAlign.Center,
                )
                VerticalSpacer(height = spacing.xs)
                Text(
                    text = state.email,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                VerticalSpacer(height = spacing.md)
                LockedChip()
                VerticalSpacer(height = spacing.xl)
            },
        ) {
            FoldioPasswordTextField(
                value = state.password,
                onValueChange = { onAction(BiometricUnlockAction.OnPasswordChange(it)) },
                label = stringResource(Res.string.relock_master_password_label),
                placeholder = stringResource(Res.string.auth_password_placeholder),
                isPasswordVisible = state.isPasswordVisible,
                onTogglePasswordVisibility = {
                    onAction(BiometricUnlockAction.OnTogglePasswordVisibility)
                },
                error = state.errorBanner?.asString(),
                imeAction = ImeAction.Done,
                keyboardActions = KeyboardActions(
                    onDone = {
                        keyboardController?.hide()
                        // VM (unlockWithPassword()) guards blank/authenticating.
                        onAction(BiometricUnlockAction.OnUnlockClick)
                    },
                ),
                modifier = Modifier.fillMaxWidth(),
            )

            VerticalSpacer(height = spacing.xl)

            FoldioPrimaryButton(
                text = stringResource(Res.string.relock_unlock_cta),
                onClick = {
                    keyboardController?.hide()
                    onAction(BiometricUnlockAction.OnUnlockClick)
                },
                enabled = !isAuthenticating && state.password.isNotBlank(),
                isLoading = isAuthenticating,
                modifier = Modifier.fillMaxWidth(),
            )

            if (state.hasBiometric) {
                VerticalSpacer(height = spacing.md)
                FoldioSecondaryButton(
                    text = stringResource(Res.string.relock_use_biometric_cta),
                    onClick = { onAction(BiometricUnlockAction.OnUseBiometricClick) },
                    enabled = !isAuthenticating,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            VerticalSpacer(height = spacing.lg)

            // Tertiary text-only CTA. Implemented as a Text with clickable
            // padding instead of a Button to match the Figma 1949:13004
            // bottom link rendering (no surface, just centered label).
            Text(
                text = stringResource(Res.string.relock_sign_in_different_account),
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontWeight = FontWeight.SemiBold,
                ),
                color = MaterialTheme.colorScheme.onBackground,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onAction(BiometricUnlockAction.OnSignInDifferentAccountClick) }
                    .padding(vertical = spacing.sm),
            )
        }
    }
}

@Composable
private fun LockedChip() {
    val shape = RoundedCornerShape(percent = 50)
    val accent = MaterialTheme.colorScheme.primary
    Row(
        modifier = Modifier
            .clip(shape)
            .background(accent.copy(alpha = 0.16f))
            .padding(PaddingValues(horizontal = 12.dp, vertical = 6.dp)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(14.dp),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Default.Lock,
                contentDescription = null,
                tint = accent,
            )
        }
        VerticalSpacer(height = 0.dp)
        Text(
            text = " " + stringResource(Res.string.relock_locked_chip),
            style = MaterialTheme.typography.labelMedium.copy(
                fontWeight = FontWeight.SemiBold,
            ),
            color = accent,
        )
    }
}
