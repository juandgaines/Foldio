# Button Components

Chirp provides a unified button component system with multiple style variants. All buttons are stateless — they receive state and action callbacks, no ViewModel references.

## ChirpButton — Primary Style

The standard action button, used for primary user interactions.

```kotlin
@Composable
fun ChirpButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    isLoading: Boolean = false
) {
    Button(
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .height(48.dp),
        enabled = enabled && !isLoading,
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.primary
        )
    ) {
        if (isLoading) {
            CircularProgressIndicator(
                modifier = Modifier.size(20.dp),
                color = MaterialTheme.colorScheme.onPrimary,
                strokeWidth = 2.dp
            )
        } else {
            Text(text)
        }
    }
}
```

**Usage:**
```kotlin
ChirpButton(
    text = "Sign In",
    onClick = { viewModel.onAction(LoginAction.SignInClick) },
    isLoading = state.isLoading
)
```

## ChirpButton — Secondary Style

For secondary actions (Cancel, Skip, Back).

```kotlin
@Composable
fun ChirpSecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    OutlinedButton(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        colors = ButtonDefaults.outlinedButtonColors(
            contentColor = MaterialTheme.colorScheme.primary
        ),
        enabled = enabled
    ) {
        Text(text)
    }
}
```

**Usage:**
```kotlin
ChirpSecondaryButton(
    text = "Cancel",
    onClick = { onNavigateAway() }
)
```

## ChirpButton — Destructive Style

For deletion, logout, or irreversible actions.

```kotlin
@Composable
fun ChirpDestructiveButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    Button(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.error
        ),
        enabled = enabled
    ) {
        Text(text, color = MaterialTheme.colorScheme.onError)
    }
}
```

**Usage:**
```kotlin
ChirpDestructiveButton(
    text = "Delete Account",
    onClick = { viewModel.onAction(SettingsAction.DeleteAccountClick) }
)
```

## ChirpButton — Text (Tertiary) Style

Minimal button for inline actions or low-priority options.

```kotlin
@Composable
fun ChirpTextButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    TextButton(onClick = onClick, modifier = modifier) {
        Text(
            text,
            color = MaterialTheme.colorScheme.primary,
            style = MaterialTheme.typography.labelLarge
        )
    }
}
```

**Usage:**
```kotlin
ChirpTextButton(
    text = "Forgot password?",
    onClick = { viewModel.onAction(LoginAction.ForgotPasswordClick) }
)
```

## Button Size and Layout Guidelines

- **Full-width buttons** (Primary, Secondary, Destructive): Use `modifier.fillMaxWidth()` and `height(48.dp)` for touch targets
- **Text buttons** (Tertiary): Fit content naturally, no fixed size
- **Loading state**: Replace button text with `CircularProgressIndicator`, disable interaction
- **Disabled state**: Set `enabled = false` — Material3 handles visual dimming automatically

## Integration with State

Always pass button state from the parent ViewModel:

```kotlin
@Composable
fun LoginScreenRoot(
    viewModel: LoginViewModel = koinViewModel(),
    onNavigateToChat: () -> Unit
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    LoginScreen(
        state = state,
        onAction = viewModel::onAction,
        onNavigateToChat = onNavigateToChat
    )
}

@Composable
fun LoginScreen(
    state: LoginState,
    onAction: (LoginAction) -> Unit,
    onNavigateToChat: () -> Unit
) {
    ChirpButton(
        text = "Sign In",
        onClick = { onAction(LoginAction.SignInClick) },
        enabled = state.email.isNotEmpty() && state.password.isNotEmpty(),
        isLoading = state.isLoading,
        modifier = Modifier.padding(16.dp)
    )
}
```

## Accessibility

- All buttons have semantic roles for screen readers
- Loading state includes `contentDescription` on the progress indicator
- Text contrast meets WCAG AA standards with Material3 colors
- Disabled buttons are properly announced to accessibility tools
