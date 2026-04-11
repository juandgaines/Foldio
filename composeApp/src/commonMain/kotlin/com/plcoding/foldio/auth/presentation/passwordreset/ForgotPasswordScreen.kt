package com.plcoding.foldio.auth.presentation.passwordreset

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.MarkEmailRead
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.plcoding.foldio.core.designsystem.components.FoldioPrimaryButton
import com.plcoding.foldio.core.designsystem.components.FoldioScaffold
import com.plcoding.foldio.core.designsystem.components.FoldioTextField
import com.plcoding.foldio.core.designsystem.components.VerticalSpacer
import com.plcoding.foldio.core.designsystem.theme.FoldioMutedGray
import com.plcoding.foldio.core.designsystem.theme.FoldioNearWhite
import com.plcoding.foldio.core.designsystem.theme.FoldioTheme
import com.plcoding.foldio.core.presentation.util.ObserveAsEvents
import foldio.composeapp.generated.resources.Res
import foldio.composeapp.generated.resources.action_retry
import foldio.composeapp.generated.resources.email_label
import foldio.composeapp.generated.resources.forgot_password_back_to_login
import foldio.composeapp.generated.resources.forgot_password_description
import foldio.composeapp.generated.resources.forgot_password_email_sent_description
import foldio.composeapp.generated.resources.forgot_password_email_sent_title
import foldio.composeapp.generated.resources.forgot_password_send_link
import foldio.composeapp.generated.resources.forgot_password_title
import foldio.composeapp.generated.resources.offline_banner
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource

@Composable
fun ForgotPasswordScreenRoot(
    viewModel: ForgotPasswordViewModel,
    onNavigateBack: () -> Unit,
    onNavigateToLogin: () -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    ObserveAsEvents(viewModel.events) { event ->
        when (event) {
            ForgotPasswordEvent.NavigateBack -> onNavigateBack()
            ForgotPasswordEvent.NavigateToLogin -> onNavigateToLogin()
            is ForgotPasswordEvent.ShowError -> {
                scope.launch {
                    val retryLabel = if (event.isRetryable) {
                        getString(Res.string.action_retry)
                    } else null
                    val result = snackbarHostState.showSnackbar(
                        message = event.error.asStringAsync(),
                        actionLabel = retryLabel,
                    )
                    // AC-001-046 / REL-002: Retry re-fires the password-reset request.
                    if (result == SnackbarResult.ActionPerformed && event.isRetryable) {
                        viewModel.onAction(ForgotPasswordAction.OnSubmitClick)
                    }
                }
            }
        }
    }

    ForgotPasswordScreen(
        state = state,
        snackbarHostState = snackbarHostState,
        onAction = viewModel::onAction,
    )
}

@Composable
fun ForgotPasswordScreen(
    state: ForgotPasswordState,
    snackbarHostState: SnackbarHostState,
    onAction: (ForgotPasswordAction) -> Unit,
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
            // Back button (top-left). Always enabled so the user can escape the
            // loading state if needed. Icon size trimmed to 22dp per FP-BACK-1.
            IconButton(
                onClick = { onAction(ForgotPasswordAction.OnBackClick) },
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back",
                    tint = FoldioNearWhite,
                    modifier = Modifier.size(22.dp),
                )
            }

            VerticalSpacer(height = spacing.sm)

            if (state.isEmailSent) {
                EmailSentContent(
                    email = state.email,
                    onBackToLoginClick = {
                        onAction(ForgotPasswordAction.OnBackToLoginClick)
                    },
                )
            } else {
                RequestResetContent(
                    state = state,
                    onAction = onAction,
                )
            }
        }
    }
}

@Composable
private fun RequestResetContent(
    state: ForgotPasswordState,
    onAction: (ForgotPasswordAction) -> Unit,
) {
    val spacing = FoldioTheme.spacing

    // FP-LAYOUT-1: heading left-aligned; form filling top → CTA pinned via weight.
    Column(
        modifier = Modifier.fillMaxSize(),
    ) {
        Text(
            text = stringResource(Res.string.forgot_password_title),
            style = MaterialTheme.typography.headlineMedium.copy(
                fontWeight = FontWeight.ExtraBold
            ),
            color = MaterialTheme.colorScheme.onBackground,
        )

        VerticalSpacer(height = spacing.sm)

        Text(
            text = stringResource(Res.string.forgot_password_description),
            style = MaterialTheme.typography.bodyMedium.copy(
                fontWeight = FontWeight.Normal,
            ),
            color = FoldioMutedGray,
        )

        VerticalSpacer(height = spacing.xl)

        FoldioTextField(
            value = state.email,
            onValueChange = { onAction(ForgotPasswordAction.OnEmailChange(it)) },
            label = stringResource(Res.string.email_label),
            placeholder = "your@email.com",
            error = state.emailError?.asString(),
            modifier = Modifier.fillMaxWidth(),
        )

        // FP-CTA-1: pin the "Send reset link" button to the bottom of the screen.
        Spacer(modifier = Modifier.weight(1f))

        // AC-001-054: offline indicator above the submit button.
        if (state.isOffline) {
            Text(
                text = stringResource(Res.string.offline_banner),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
            VerticalSpacer(height = spacing.sm)
        }

        FoldioPrimaryButton(
            text = stringResource(Res.string.forgot_password_send_link),
            onClick = { onAction(ForgotPasswordAction.OnSubmitClick) },
            enabled = !state.isLoading && !state.isOffline && state.email.isNotBlank(),
            isLoading = state.isLoading,
            modifier = Modifier.fillMaxWidth(),
        )

        VerticalSpacer(height = spacing.lg)
    }
}

@Composable
private fun EmailSentContent(
    email: String,
    onBackToLoginClick: () -> Unit,
) {
    val spacing = FoldioTheme.spacing

    // ES-LAYOUT-1: icon + heading + body + link vertically centered.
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
            text = stringResource(Res.string.forgot_password_email_sent_title),
            style = MaterialTheme.typography.headlineSmall.copy(
                fontWeight = FontWeight.ExtraBold
            ),
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center,
        )

        VerticalSpacer(height = spacing.sm)

        // ES-EMAIL-BOLD-1: render the email portion of the body in SemiBold
        // `onBackground`, with the surrounding copy in Regular `mutedGray`.
        // The string resource embeds %1$s for the email; we split on it and
        // build an AnnotatedString manually so we can style the middle span.
        val descriptionTemplate = stringResource(Res.string.forgot_password_email_sent_description)
        val annotated = buildEmailSentDescription(
            template = descriptionTemplate,
            email = email,
            boldColor = MaterialTheme.colorScheme.onBackground,
        )
        Text(
            text = annotated,
            style = MaterialTheme.typography.bodyMedium.copy(
                fontWeight = FontWeight.Normal,
            ),
            color = FoldioMutedGray,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = spacing.md),
        )

        VerticalSpacer(height = spacing.xl)

        TextButton(onClick = onBackToLoginClick) {
            Text(
                text = stringResource(Res.string.forgot_password_back_to_login),
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontWeight = FontWeight.Medium,
                ),
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

/**
 * Split the localised description on the `%1$s` placeholder and rebuild as an
 * [AnnotatedString] so the middle span (the email address) can render in
 * SemiBold [boldColor] while the rest stays in the caller's text style.
 */
private fun buildEmailSentDescription(
    template: String,
    email: String,
    boldColor: androidx.compose.ui.graphics.Color,
): AnnotatedString {
    val placeholder = "%1\$s"
    val index = template.indexOf(placeholder)
    return buildAnnotatedString {
        if (index < 0) {
            // Defensive: placeholder missing -> render template verbatim.
            append(template)
            append(' ')
            withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = boldColor)) {
                append(email)
            }
            return@buildAnnotatedString
        }
        append(template.substring(0, index))
        withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = boldColor)) {
            append(email)
        }
        append(template.substring(index + placeholder.length))
    }
}
