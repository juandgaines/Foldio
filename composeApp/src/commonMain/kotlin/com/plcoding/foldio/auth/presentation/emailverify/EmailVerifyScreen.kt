package com.plcoding.foldio.auth.presentation.emailverify

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.MarkEmailRead
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.plcoding.foldio.core.presentation.util.ObserveAsEvents
import foldio.composeapp.generated.resources.action_retry
import foldio.composeapp.generated.resources.email_verify_resend_confirmation
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.getString
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.plcoding.foldio.core.designsystem.components.FoldioAuthAdaptiveLayout
import com.plcoding.foldio.core.designsystem.components.FoldioInlineCard
import com.plcoding.foldio.core.designsystem.components.authStageMaxSizeModifier
import com.plcoding.foldio.core.designsystem.components.FoldioPrimaryButton
import com.plcoding.foldio.core.designsystem.components.FoldioScaffold
import com.plcoding.foldio.core.designsystem.components.InlineCardKind
import com.plcoding.foldio.core.designsystem.components.VerticalSpacer
import com.plcoding.foldio.core.designsystem.theme.FoldioTheme
import com.plcoding.foldio.core.designsystem.theme.extended
import foldio.composeapp.generated.resources.Res
import foldio.composeapp.generated.resources.email_verify_back_to_login
import foldio.composeapp.generated.resources.email_verify_error_description
import foldio.composeapp.generated.resources.email_verify_error_title
import foldio.composeapp.generated.resources.email_verify_pending_description
import foldio.composeapp.generated.resources.email_verify_pending_title
import foldio.composeapp.generated.resources.email_verify_resend_button
import foldio.composeapp.generated.resources.email_verify_resend_confirmation
import foldio.composeapp.generated.resources.email_verify_resend_cooldown
import foldio.composeapp.generated.resources.email_verify_spam_hint
import foldio.composeapp.generated.resources.email_verify_success_action
import foldio.composeapp.generated.resources.email_verify_success_description
import foldio.composeapp.generated.resources.email_verify_success_title
import foldio.composeapp.generated.resources.email_verify_verifying
import kotlin.time.Duration
import org.jetbrains.compose.resources.stringResource

/**
 * Root host — wires the [EmailVerifyViewModel] to the screen, runs `onStart()`
 * on entry (which fires the verifyEmail call when a deep-link token is present),
 * and renders snackbars for [EmailVerifyEvent.ResendConfirmed] / [EmailVerifyEvent.ShowError].
 */
@Composable
fun EmailVerifyScreenRoot(
    viewModel: EmailVerifyViewModel,
    onNavigateToLogin: () -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) { viewModel.onStart() }

    ObserveAsEvents(viewModel.events) { event ->
        when (event) {
            EmailVerifyEvent.NavigateToLogin -> onNavigateToLogin()
            EmailVerifyEvent.ResendConfirmed -> {
                // FIX-LOOP-2 #2: success is surfaced by the inline banner in
                // [PendingContent], not a transient snackbar. We keep the event
                // so other consumers (e.g. analytics, accessibility announce)
                // can still react, but no UI side-effect lives here.
            }
            is EmailVerifyEvent.ShowError -> {
                scope.launch {
                    val retryLabel = if (event.isRetryable) {
                        getString(Res.string.action_retry)
                    } else null
                    val result = snackbarHostState.showSnackbar(
                        message = event.error.asStringAsync(),
                        actionLabel = retryLabel,
                    )
                    if (result == SnackbarResult.ActionPerformed && event.isRetryable) {
                        viewModel.onAction(EmailVerifyAction.OnResendClick)
                    }
                }
            }
        }
    }

    EmailVerifyScreen(
        state = state,
        snackbarHostState = snackbarHostState,
        onAction = viewModel::onAction,
    )
}

/**
 * EmailVerifyScreen — UPG-001-008 to -013.
 *
 * NOTE: Designer-debt. No Figma frame exists for this screen. Layout reuses the
 * icon-plate + heading + body + CTA pattern.
 */
@Composable
fun EmailVerifyScreen(
    state: EmailVerifyState,
    snackbarHostState: SnackbarHostState,
    onAction: (EmailVerifyAction) -> Unit,
) {
    val spacing = FoldioTheme.spacing

    FoldioScaffold(snackbarHostState = snackbarHostState) { innerPadding ->
        // FIX-LOOP-3 #1: adaptive layout — Verify Email has no brand pane on
        // landscape (Figma `Verify Email — Pending — Landscape` 472:2 is a
        // single centered card) so we pass `brand = null`.
        FoldioAuthAdaptiveLayout(modifier = Modifier.padding(innerPadding)) {
            when (state.stage) {
                EmailVerifyState.Stage.Pending -> PendingContent(
                    email = state.email,
                    isResending = state.isResending,
                    isResendOnCooldown = state.isResendOnCooldown,
                    showResendBanner = state.showResendBanner,
                    cooldownRemaining = state.cooldownRemaining,
                    onAction = onAction,
                )
                EmailVerifyState.Stage.Verifying -> VerifyingContent()
                EmailVerifyState.Stage.Success -> SuccessContent(onAction = onAction)
                EmailVerifyState.Stage.Error -> ErrorContent(
                    isResending = state.isResending,
                    isResendOnCooldown = state.isResendOnCooldown,
                    showResendBanner = state.showResendBanner,
                    cooldownRemaining = state.cooldownRemaining,
                    onAction = onAction,
                )
            }
        }
    }
}

@Composable
private fun PendingContent(
    email: String,
    isResending: Boolean,
    isResendOnCooldown: Boolean,
    showResendBanner: Boolean,
    cooldownRemaining: Duration?,
    onAction: (EmailVerifyAction) -> Unit,
) {
    val spacing = FoldioTheme.spacing

    Column(
        modifier = authStageMaxSizeModifier(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        IconPlate(
            icon = Icons.Default.MarkEmailRead,
            background = MaterialTheme.colorScheme.primary,
            tint = MaterialTheme.colorScheme.onPrimary,
        )

        VerticalSpacer(height = spacing.lg)

        Text(
            text = stringResource(Res.string.email_verify_pending_title),
            style = MaterialTheme.typography.headlineSmall.copy(
                fontWeight = FontWeight.ExtraBold,
            ),
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center,
        )

        VerticalSpacer(height = spacing.sm)

        val descriptionTemplate = stringResource(Res.string.email_verify_pending_description)
        Text(
            text = buildEmailEmphasis(
                template = descriptionTemplate,
                email = email,
                emphasisColor = MaterialTheme.colorScheme.onBackground,
            ),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = spacing.md),
        )

        VerticalSpacer(height = spacing.xl)

        // FIX-LOOP-2 #2: inline success banner above the button after resend
        // (Figma `Verify Email — Resent` 458:14). Persists for the cooldown
        // window — does not fade like a snackbar — and is dismissable.
        if (showResendBanner) {
            FoldioInlineCard(
                text = stringResource(Res.string.email_verify_resend_confirmation),
                kind = InlineCardKind.SUCCESS,
                onDismiss = { onAction(EmailVerifyAction.OnDismissResendBanner) },
                modifier = Modifier.fillMaxWidth(),
            )
            VerticalSpacer(height = spacing.md)
        }

        FoldioPrimaryButton(
            text = resendButtonText(isResendOnCooldown, cooldownRemaining),
            onClick = { onAction(EmailVerifyAction.OnResendClick) },
            // UPG-001-013: rapid double-tap dedupe — disable while in-flight or on cooldown.
            enabled = !isResending && !isResendOnCooldown,
            isLoading = isResending,
            modifier = Modifier.fillMaxWidth(),
        )

        VerticalSpacer(height = spacing.md)

        TextButton(onClick = { onAction(EmailVerifyAction.OnBackToLoginClick) }) {
            Text(
                text = stringResource(Res.string.email_verify_back_to_login),
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.primary,
            )
        }

        VerticalSpacer(height = spacing.md)

        // FIX-LOOP-2 #2: helper hint below "Back to sign in" (Figma `Verify Email
        // — Pending (Default)` 455:14). Stays visible across all pending sub-states.
        Text(
            text = stringResource(Res.string.email_verify_spam_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun VerifyingContent() {
    Column(
        modifier = authStageMaxSizeModifier(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
        VerticalSpacer(height = FoldioTheme.spacing.lg)
        Text(
            text = stringResource(Res.string.email_verify_verifying),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun SuccessContent(onAction: (EmailVerifyAction) -> Unit) {
    val spacing = FoldioTheme.spacing
    Column(
        modifier = authStageMaxSizeModifier(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        IconPlate(
            icon = Icons.Default.CheckCircle,
            background = MaterialTheme.colorScheme.extended.success,
            tint = MaterialTheme.colorScheme.extended.onSuccess,
        )

        VerticalSpacer(height = spacing.lg)

        Text(
            text = stringResource(Res.string.email_verify_success_title),
            style = MaterialTheme.typography.headlineSmall.copy(
                fontWeight = FontWeight.ExtraBold,
            ),
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center,
        )

        VerticalSpacer(height = spacing.sm)

        Text(
            text = stringResource(Res.string.email_verify_success_description),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = spacing.md),
        )

        VerticalSpacer(height = spacing.xl)

        FoldioPrimaryButton(
            text = stringResource(Res.string.email_verify_success_action),
            onClick = { onAction(EmailVerifyAction.OnSignInClick) },
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun ErrorContent(
    isResending: Boolean,
    isResendOnCooldown: Boolean,
    showResendBanner: Boolean,
    cooldownRemaining: Duration?,
    onAction: (EmailVerifyAction) -> Unit,
) {
    val spacing = FoldioTheme.spacing
    Column(
        modifier = authStageMaxSizeModifier(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        IconPlate(
            icon = Icons.Default.ErrorOutline,
            background = MaterialTheme.colorScheme.error,
            tint = MaterialTheme.colorScheme.onError,
        )

        VerticalSpacer(height = spacing.lg)

        Text(
            text = stringResource(Res.string.email_verify_error_title),
            style = MaterialTheme.typography.headlineSmall.copy(
                fontWeight = FontWeight.ExtraBold,
            ),
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center,
        )

        VerticalSpacer(height = spacing.sm)

        Text(
            text = stringResource(Res.string.email_verify_error_description),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = spacing.md),
        )

        VerticalSpacer(height = spacing.xl)

        if (showResendBanner) {
            FoldioInlineCard(
                text = stringResource(Res.string.email_verify_resend_confirmation),
                kind = InlineCardKind.SUCCESS,
                onDismiss = { onAction(EmailVerifyAction.OnDismissResendBanner) },
                modifier = Modifier.fillMaxWidth(),
            )
            VerticalSpacer(height = spacing.md)
        }

        FoldioPrimaryButton(
            text = resendButtonText(isResendOnCooldown, cooldownRemaining),
            onClick = { onAction(EmailVerifyAction.OnResendClick) },
            enabled = !isResending && !isResendOnCooldown,
            isLoading = isResending,
            modifier = Modifier.fillMaxWidth(),
        )

        VerticalSpacer(height = spacing.md)

        TextButton(onClick = { onAction(EmailVerifyAction.OnBackToLoginClick) }) {
            Text(
                text = stringResource(Res.string.email_verify_back_to_login),
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

/**
 * Returns the resend CTA copy based on cooldown state. While the timer is ticking
 * we render "Resend email in M:SS"; once it expires (or has never started) we
 * fall back to the static "Resend email" label. FIX-LOOP-2 #2.
 */
@Composable
private fun resendButtonText(
    isResendOnCooldown: Boolean,
    cooldownRemaining: Duration?,
): String = if (isResendOnCooldown && cooldownRemaining != null) {
    stringResource(
        Res.string.email_verify_resend_cooldown,
        formatCooldown(cooldownRemaining),
    )
} else {
    stringResource(Res.string.email_verify_resend_button)
}

/**
 * Formats a [Duration] as `M:SS`. Rounds up to the next whole second so the
 * countdown never displays "0:00" while the cooldown is still active.
 */
private fun formatCooldown(remaining: Duration): String {
    val totalSeconds = ((remaining.inWholeMilliseconds + 999) / 1000).toInt().coerceAtLeast(0)
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60
    val secondsStr = if (seconds < 10) "0$seconds" else seconds.toString()
    return "$minutes:$secondsStr"
}

@Composable
private fun IconPlate(
    icon: ImageVector,
    background: Color,
    tint: Color,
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

private fun buildEmailEmphasis(
    template: String,
    email: String,
    emphasisColor: Color,
): AnnotatedString {
    val placeholder = "%1\$s"
    val index = template.indexOf(placeholder)
    return buildAnnotatedString {
        if (index < 0) {
            append(template)
            return@buildAnnotatedString
        }
        append(template.substring(0, index))
        withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = emphasisColor)) {
            append(email)
        }
        append(template.substring(index + placeholder.length))
    }
}
