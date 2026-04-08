# Text Input Components

The design system provides text input components with built-in validation states and error messaging. All text fields use `TextFieldState` for state management — the composable holds its own text buffer, and the ViewModel observes changes via `snapshotFlow`.

## AppTextField — Single-Line Input

Standard text input for usernames, emails, search queries.

```kotlin
@Composable
fun AppTextField(
    state: TextFieldState,
    label: String,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    isError: Boolean = false,
    errorMessage: String = "",
    leadingIcon: @Composable (() -> Unit)? = null,
    trailingIcon: @Composable (() -> Unit)? = null,
    keyboardType: KeyboardType = KeyboardType.Text,
    lineLimits: TextFieldLineLimits = TextFieldLineLimits.SingleLine
) {
    Column(modifier = modifier) {
        TextField(
            state = state,
            label = { Text(label) },
            placeholder = { Text(placeholder) },
            isError = isError,
            modifier = Modifier.fillMaxWidth(),
            leadingIcon = leadingIcon,
            trailingIcon = trailingIcon,
            keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
            lineLimits = lineLimits,
            colors = TextFieldDefaults.colors(
                focusedContainerColor = MaterialTheme.colorScheme.surface,
                unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                errorContainerColor = MaterialTheme.colorScheme.errorContainer
            )
        )
        if (isError && errorMessage.isNotEmpty()) {
            Text(
                errorMessage,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.padding(top = 4.dp)
            )
        }
    }
}
```

**Usage with validation:**
```kotlin
@Composable
fun LoginScreen(
    emailState: TextFieldState,
    state: LoginState,
    onAction: (LoginAction) -> Unit
) {
    AppTextField(
        state = emailState,
        label = "Email",
        placeholder = "your@email.com",
        isError = state.emailError != null,
        errorMessage = state.emailError?.asString() ?: "",
        keyboardType = KeyboardType.Email,
        modifier = Modifier.padding(16.dp)
    )
}
```

## PasswordTextField — Secure Password Input

Password field with visibility toggle and error states.

```kotlin
@Composable
fun PasswordTextField(
    state: TextFieldState,
    label: String,
    modifier: Modifier = Modifier,
    isError: Boolean = false,
    errorMessage: String = ""
) {
    var isPasswordVisible by remember { mutableStateOf(false) }

    Column(modifier = modifier) {
        TextField(
            state = state,
            label = { Text(label) },
            modifier = Modifier.fillMaxWidth(),
            visualTransformation = if (isPasswordVisible) {
                VisualTransformation.None
            } else {
                PasswordVisualTransformation()
            },
            trailingIcon = {
                IconButton(onClick = { isPasswordVisible = !isPasswordVisible }) {
                    Icon(
                        if (isPasswordVisible) Icons.Default.Visibility
                        else Icons.Default.VisibilityOff,
                        contentDescription = if (isPasswordVisible) "Hide password" else "Show password"
                    )
                }
            },
            isError = isError,
            lineLimits = TextFieldLineLimits.SingleLine,
            colors = TextFieldDefaults.colors(
                focusedContainerColor = MaterialTheme.colorScheme.surface,
                unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                errorContainerColor = MaterialTheme.colorScheme.errorContainer
            )
        )
        if (isError && errorMessage.isNotEmpty()) {
            Text(
                errorMessage,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.padding(top = 4.dp)
            )
        }
    }
}
```

**Usage:**
```kotlin
@Composable
fun LoginScreen(
    passwordState: TextFieldState,
    state: LoginState,
    onAction: (LoginAction) -> Unit
) {
    PasswordTextField(
        state = passwordState,
        label = "Password",
        isError = state.passwordError != null,
        errorMessage = state.passwordError?.asString() ?: "",
        modifier = Modifier.padding(16.dp)
    )
}
```

## MultiLineTextField — Expanded Text Area

For messages, bios, descriptions, and multi-line input.

```kotlin
@Composable
fun MultiLineTextField(
    state: TextFieldState,
    label: String,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    isError: Boolean = false,
    lineLimits: TextFieldLineLimits = TextFieldLineLimits.MultiLine(
        minHeightInLines = 4,
        maxHeightInLines = 8
    )
) {
    TextField(
        state = state,
        label = { Text(label) },
        placeholder = { Text(placeholder) },
        modifier = modifier.fillMaxWidth(),
        lineLimits = lineLimits,
        isError = isError,
        colors = TextFieldDefaults.colors(
            focusedContainerColor = MaterialTheme.colorScheme.surface,
            unfocusedContainerColor = MaterialTheme.colorScheme.surface
        )
    )
}
```

**Usage:**
```kotlin
@Composable
fun CreateItemScreen(
    descriptionState: TextFieldState,
    state: CreateItemState,
    onAction: (CreateItemAction) -> Unit
) {
    MultiLineTextField(
        state = descriptionState,
        label = "Description",
        placeholder = "Add a description...",
        lineLimits = TextFieldLineLimits.MultiLine(
            minHeightInLines = 3,
            maxHeightInLines = 6
        ),
        modifier = Modifier.padding(16.dp)
    )
}
```

## State Management Pattern

Manage `TextFieldState` instances in the ViewModel and observe changes via `snapshotFlow`:

```kotlin
class LoginViewModel(
    private val authService: AuthService,
    private val emailValidator: EmailValidator
) : ViewModel() {
    val emailState = TextFieldState()
    val passwordState = TextFieldState()

    private val _state = MutableStateFlow(LoginState())
    val state = _state.asStateFlow()

    init {
        // Observe text changes for validation
        viewModelScope.launch {
            snapshotFlow { emailState.text }
                .collect { text ->
                    validateEmail(text.toString())
                }
        }
    }

    private fun validateEmail(email: String) {
        val error = emailValidator.validate(email).onFailure { error ->
            _state.update { it.copy(emailError = error.toUiText()) }
        }
    }
}

data class LoginState(
    val emailError: UiText? = null,
    val passwordError: UiText? = null,
    val isLoading: Boolean = false
)
```

## Validation Error Handling

Map domain validation errors to user-facing `UiText`:

```kotlin
// In feature:auth:domain
sealed interface AuthError : Error {
    data object EmptyEmail : AuthError
    data object InvalidEmail : AuthError
    data object EmptyPassword : AuthError
    data object WeakPassword : AuthError
}

// In feature:auth:presentation
fun AuthError.toUiText(): UiText = when (this) {
    AuthError.EmptyEmail -> UiText.Resource(Res.string.error_empty_email)
    AuthError.InvalidEmail -> UiText.Resource(Res.string.error_invalid_email)
    AuthError.EmptyPassword -> UiText.Resource(Res.string.error_empty_password)
    AuthError.WeakPassword -> UiText.Resource(Res.string.error_weak_password)
}
```

## Keyboard Handling

Use `KeyboardType` to optimize mobile keyboards:

```kotlin
AppTextField(
    state = emailState,
    label = "Email",
    keyboardType = KeyboardType.Email  // Shows @ on mobile
)

AppTextField(
    state = phoneState,
    label = "Phone",
    keyboardType = KeyboardType.Phone  // Shows numeric keyboard
)

AppTextField(
    state = urlState,
    label = "URL",
    keyboardType = KeyboardType.Uri  // Shows / and . on keyboard
)
```

## Accessibility

- All text fields include descriptive labels or placeholders
- Error messages are displayed below the field in error red
- `contentDescription` is automatically derived from labels
- Keyboard types adapt to input content (email, phone, etc.)
- Focus states are properly announced to screen readers
