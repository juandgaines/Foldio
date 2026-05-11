package com.plcoding.foldio.auth.presentation.biometric

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Fingerprint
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.plcoding.foldio.core.designsystem.components.FoldioPrimaryButton
import com.plcoding.foldio.core.designsystem.components.FoldioScaffold
import com.plcoding.foldio.core.designsystem.components.FoldioSecondaryButton
import com.plcoding.foldio.core.designsystem.components.VerticalSpacer
import com.plcoding.foldio.core.designsystem.theme.FoldioTheme
import com.plcoding.foldio.core.presentation.util.ObserveAsEvents
import foldio.composeapp.generated.resources.Res
import foldio.composeapp.generated.resources.biometric_unlock_action
import foldio.composeapp.generated.resources.biometric_unlock_body
import foldio.composeapp.generated.resources.biometric_unlock_title
import foldio.composeapp.generated.resources.biometric_unlock_use_password
import org.jetbrains.compose.resources.stringResource

/**
 * Cold-start biometric unlock gate (UPG-001-029 to -034).
 *
 * Designer-debt: no Figma frame exists. Layout reuses the icon-plate + heading +
 * body + CTA pattern from [com.plcoding.foldio.auth.presentation.emailverify.EmailVerifyScreen].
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

    FoldioScaffold(snackbarHostState = snackbarHostState) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = spacing.lg, vertical = spacing.lg),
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
                    imageVector = Icons.Default.Fingerprint,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(40.dp),
                )
            }

            VerticalSpacer(height = spacing.lg)

            Text(
                text = stringResource(Res.string.biometric_unlock_title),
                style = MaterialTheme.typography.headlineSmall.copy(
                    fontWeight = FontWeight.ExtraBold,
                ),
                color = MaterialTheme.colorScheme.onBackground,
                textAlign = TextAlign.Center,
            )

            VerticalSpacer(height = spacing.sm)

            Text(
                text = stringResource(Res.string.biometric_unlock_body),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = spacing.md),
            )

            if (state.errorBanner != null) {
                VerticalSpacer(height = spacing.md)
                Text(
                    text = state.errorBanner.asString(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            VerticalSpacer(height = spacing.xl)

            FoldioPrimaryButton(
                text = stringResource(Res.string.biometric_unlock_action),
                onClick = { onAction(BiometricUnlockAction.OnUnlockClick) },
                enabled = state.stage != BiometricUnlockState.Stage.Authenticating,
                isLoading = state.stage == BiometricUnlockState.Stage.Authenticating,
                modifier = Modifier.fillMaxWidth(),
            )

            VerticalSpacer(height = spacing.md)

            FoldioSecondaryButton(
                text = stringResource(Res.string.biometric_unlock_use_password),
                onClick = { onAction(BiometricUnlockAction.OnUsePasswordClick) },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
