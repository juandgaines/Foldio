package com.plcoding.foldio.auth.presentation.passwordchangeconfirm

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.plcoding.foldio.core.designsystem.components.FoldioAuthAdaptiveLayout
import com.plcoding.foldio.core.designsystem.components.FoldioPrimaryButton
import com.plcoding.foldio.core.designsystem.components.FoldioScaffold
import com.plcoding.foldio.core.designsystem.components.VerticalSpacer
import com.plcoding.foldio.core.designsystem.theme.FoldioTheme
import com.plcoding.foldio.core.designsystem.theme.extended
import com.plcoding.foldio.core.presentation.util.ObserveAsEvents
import foldio.composeapp.generated.resources.Res
import foldio.composeapp.generated.resources.action_retry
import foldio.composeapp.generated.resources.password_change_confirm_error_description
import foldio.composeapp.generated.resources.password_change_confirm_error_title
import foldio.composeapp.generated.resources.password_change_confirm_in_progress
import foldio.composeapp.generated.resources.password_change_confirm_request_new_link
import foldio.composeapp.generated.resources.password_change_confirm_success_action
import foldio.composeapp.generated.resources.password_change_confirm_success_description
import foldio.composeapp.generated.resources.password_change_confirm_success_title
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource

/**
 * UPG-001 phase 2 — sessionless password change confirm.
 *
 * Designer-debt: no Figma frame. Reuses the EmailVerifyScreen icon-plate +
 * heading + body + CTA layout pattern.
 */
@Composable
fun PasswordChangeConfirmScreenRoot(
    viewModel: PasswordChangeConfirmViewModel,
    onNavigateToLogin: () -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) { viewModel.onStart() }

    ObserveAsEvents(viewModel.events) { event ->
        when (event) {
            PasswordChangeConfirmEvent.NavigateToLogin -> onNavigateToLogin()
            is PasswordChangeConfirmEvent.ShowError -> {
                scope.launch {
                    val retryLabel = if (event.isRetryable) {
                        getString(Res.string.action_retry)
                    } else null
                    val result = snackbarHostState.showSnackbar(
                        message = event.error.asStringAsync(),
                        actionLabel = retryLabel,
                    )
                    if (result == SnackbarResult.ActionPerformed && event.isRetryable) {
                        viewModel.onAction(PasswordChangeConfirmAction.OnRetryClick)
                    }
                }
            }
        }
    }

    PasswordChangeConfirmScreen(
        state = state,
        snackbarHostState = snackbarHostState,
        onAction = viewModel::onAction,
    )
}

@Composable
fun PasswordChangeConfirmScreen(
    state: PasswordChangeConfirmState,
    snackbarHostState: SnackbarHostState,
    onAction: (PasswordChangeConfirmAction) -> Unit,
) {
    val spacing = FoldioTheme.spacing

    FoldioScaffold(snackbarHostState = snackbarHostState) { innerPadding ->
        // FIX-LOOP-3 #1: adaptive layout (no Figma frame for the confirm-deep-link
        // landing — falls back to the same single-pane composition as Verify Email
        // since the screen has no brand pane).
        FoldioAuthAdaptiveLayout(
            modifier = Modifier.padding(innerPadding),
            verticalArrangement = Arrangement.Center,
        ) {
            when (state.stage) {
                PasswordChangeConfirmState.Stage.InProgress -> InProgressContent()
                PasswordChangeConfirmState.Stage.Success -> SuccessContent(onAction = onAction)
                PasswordChangeConfirmState.Stage.InvalidToken -> InvalidTokenContent(onAction = onAction)
                PasswordChangeConfirmState.Stage.Error -> ErrorContent(onAction = onAction)
            }
        }
    }
}

@Composable
private fun InProgressContent() {
    val spacing = FoldioTheme.spacing
    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
    VerticalSpacer(height = spacing.lg)
    Text(
        text = stringResource(Res.string.password_change_confirm_in_progress),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
    )
}

@Composable
private fun SuccessContent(onAction: (PasswordChangeConfirmAction) -> Unit) {
    val spacing = FoldioTheme.spacing
    IconPlate(
        icon = Icons.Default.CheckCircle,
        background = MaterialTheme.colorScheme.extended.success,
        tint = MaterialTheme.colorScheme.extended.onSuccess,
    )
    VerticalSpacer(height = spacing.lg)
    Text(
        text = stringResource(Res.string.password_change_confirm_success_title),
        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.ExtraBold),
        color = MaterialTheme.colorScheme.onBackground,
        textAlign = TextAlign.Center,
    )
    VerticalSpacer(height = spacing.sm)
    Text(
        text = stringResource(Res.string.password_change_confirm_success_description),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = Modifier.padding(horizontal = spacing.md),
    )
    VerticalSpacer(height = spacing.xl)
    FoldioPrimaryButton(
        text = stringResource(Res.string.password_change_confirm_success_action),
        onClick = { onAction(PasswordChangeConfirmAction.OnSignInClick) },
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun InvalidTokenContent(onAction: (PasswordChangeConfirmAction) -> Unit) {
    val spacing = FoldioTheme.spacing
    IconPlate(
        icon = Icons.Default.ErrorOutline,
        background = MaterialTheme.colorScheme.error,
        tint = MaterialTheme.colorScheme.onError,
    )
    VerticalSpacer(height = spacing.lg)
    Text(
        text = stringResource(Res.string.password_change_confirm_error_title),
        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.ExtraBold),
        color = MaterialTheme.colorScheme.onBackground,
        textAlign = TextAlign.Center,
    )
    VerticalSpacer(height = spacing.sm)
    Text(
        text = stringResource(Res.string.password_change_confirm_error_description),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = Modifier.padding(horizontal = spacing.md),
    )
    VerticalSpacer(height = spacing.xl)
    FoldioPrimaryButton(
        text = stringResource(Res.string.password_change_confirm_request_new_link),
        onClick = { onAction(PasswordChangeConfirmAction.OnRequestNewLinkClick) },
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun ErrorContent(onAction: (PasswordChangeConfirmAction) -> Unit) {
    val spacing = FoldioTheme.spacing
    IconPlate(
        icon = Icons.Default.ErrorOutline,
        background = MaterialTheme.colorScheme.error,
        tint = MaterialTheme.colorScheme.onError,
    )
    VerticalSpacer(height = spacing.lg)
    Text(
        text = stringResource(Res.string.password_change_confirm_error_title),
        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.ExtraBold),
        color = MaterialTheme.colorScheme.onBackground,
        textAlign = TextAlign.Center,
    )
    VerticalSpacer(height = spacing.xl)
    FoldioPrimaryButton(
        text = stringResource(Res.string.action_retry),
        onClick = { onAction(PasswordChangeConfirmAction.OnRetryClick) },
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun IconPlate(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    background: androidx.compose.ui.graphics.Color,
    tint: androidx.compose.ui.graphics.Color,
) {
    Box(
        modifier = Modifier
            .size(76.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(background),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(36.dp),
        )
    }
}
