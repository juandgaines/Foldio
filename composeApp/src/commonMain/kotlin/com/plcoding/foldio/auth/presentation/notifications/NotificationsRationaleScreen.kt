package com.plcoding.foldio.auth.presentation.notifications

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import com.plcoding.foldio.core.designsystem.components.FoldioPrimaryButton
import com.plcoding.foldio.core.designsystem.components.FoldioScaffold
import com.plcoding.foldio.core.designsystem.components.VerticalSpacer
import com.plcoding.foldio.core.designsystem.theme.FoldioTheme
import com.plcoding.foldio.core.presentation.util.ObserveAsEvents
import dev.icerock.moko.permissions.DeniedAlwaysException
import dev.icerock.moko.permissions.DeniedException
import dev.icerock.moko.permissions.compose.BindEffect
import dev.icerock.moko.permissions.compose.rememberPermissionsControllerFactory
import dev.icerock.moko.permissions.notifications.REMOTE_NOTIFICATION
import dev.icerock.moko.permissions.Permission
import foldio.composeapp.generated.resources.Res
import kotlinx.coroutines.launch
import foldio.composeapp.generated.resources.notifications_rationale_allow
import foldio.composeapp.generated.resources.notifications_rationale_body
import foldio.composeapp.generated.resources.notifications_rationale_not_now
import foldio.composeapp.generated.resources.notifications_rationale_title
import org.jetbrains.compose.resources.stringResource

/**
 * "Stay in the loop" rationale (Figma 1:1387). One-shot screen shown to
 * justify the OS-level notification permission request before the system
 * prompt fires. Two CTAs:
 *  - Allow notifications → triggers the platform permission request.
 *  - Not now → marks the rationale seen + dismisses.
 */
@Composable
fun NotificationsRationaleScreenRoot(
    viewModel: NotificationsRationaleViewModel,
    onDismissed: () -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    // MoKo's PermissionsController needs to bind to the host (Activity on
    // Android, current view on iOS). `rememberPermissionsControllerFactory`
    // resolves the platform impl; `BindEffect` performs the binding for the
    // lifetime of this composition.
    val permissionsFactory = rememberPermissionsControllerFactory()
    val permissionsController = remember(permissionsFactory) {
        permissionsFactory.createPermissionsController()
    }
    BindEffect(permissionsController)

    val scope = rememberCoroutineScope()

    ObserveAsEvents(viewModel.events) { event ->
        when (event) {
            NotificationsRationaleEvent.Dismissed -> onDismissed()
            NotificationsRationaleEvent.RequestPermission -> {
                scope.launch {
                    val granted = try {
                        permissionsController.providePermission(Permission.REMOTE_NOTIFICATION)
                        true
                    } catch (e: DeniedAlwaysException) {
                        false
                    } catch (e: DeniedException) {
                        false
                    }
                    viewModel.onAction(
                        NotificationsRationaleAction.OnPermissionResult(granted = granted),
                    )
                }
            }
        }
    }

    NotificationsRationaleScreen(
        state = state,
        snackbarHostState = snackbarHostState,
        onAction = viewModel::onAction,
    )
}

@Composable
fun NotificationsRationaleScreen(
    state: NotificationsRationaleState,
    snackbarHostState: SnackbarHostState,
    onAction: (NotificationsRationaleAction) -> Unit,
) {
    val spacing = FoldioTheme.spacing

    FoldioScaffold(snackbarHostState = snackbarHostState) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = spacing.lg),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Vertical-center the icon-plate + title + body (matches Figma).
            Spacer(modifier = Modifier.weight(1f))

            BellIconPlate()
            VerticalSpacer(height = spacing.lg)
            Text(
                text = stringResource(Res.string.notifications_rationale_title),
                style = MaterialTheme.typography.headlineSmall.copy(
                    fontWeight = FontWeight.ExtraBold,
                ),
                color = MaterialTheme.colorScheme.onBackground,
                textAlign = TextAlign.Center,
            )
            VerticalSpacer(height = spacing.sm)
            Text(
                text = stringResource(Res.string.notifications_rationale_body),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = spacing.md),
            )

            // Push the CTAs to the bottom, matching the Figma layout.
            Spacer(modifier = Modifier.weight(1f))

            FoldioPrimaryButton(
                text = stringResource(Res.string.notifications_rationale_allow),
                onClick = { onAction(NotificationsRationaleAction.OnAllowClick) },
                enabled = !state.isRequesting,
                isLoading = state.isRequesting,
                modifier = Modifier.fillMaxWidth(),
            )
            VerticalSpacer(height = spacing.sm)
            TextButton(
                onClick = { onAction(NotificationsRationaleAction.OnNotNowClick) },
                enabled = !state.isRequesting,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = stringResource(Res.string.notifications_rationale_not_now),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            VerticalSpacer(height = spacing.lg)
        }
    }
}

@Composable
private fun BellIconPlate() {
    val accent = MaterialTheme.colorScheme.primary
    Box(
        modifier = Modifier
            .size(76.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.8f)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.Default.Notifications,
            contentDescription = null,
            tint = accent,
            modifier = Modifier.size(36.dp),
        )
    }
}
