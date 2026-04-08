# Text Input Components

Chirp provides text input components with built-in validation states and error messaging. All text fields are stateless — they receive value, callbacks, and state from the parent ViewModel.

## ChirpTextField — Single-Line Input

Standard text input for usernames, emails, search queries.

```kotlin
@Composable
fun ChirpTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    isError: Boolean = false,
    errorMessage: String = "",
    leadingIcon: @Composable (() -> Unit)? = null,
    trailingIcon: @Composable (() -> Unit)? = null,
    keyboardType: KeyboardType = KeyboardType.Text
) {
    Column(modifier = modifier) {
        TextField(
            value = value,
            onValueChange = onValueChange,
            label = { Text(label) },
            placeholder = { Text(placeholder) },
            isError = isError,
            modifier = Modifier.fillMaxWidth(),
            leadingIcon = leadingIcon,
            trailingIcon = trailingIcon,
            keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
            singleLine = true,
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
fun LoginScreen(state: LoginState, onAction: (LoginAction) -> Unit) {
    ChirpTextField(
        value = state.email,
        onValueChange = { onAction(LoginAction.EmailChanged(it)) },
        label = "Email",
        placeholder = "your@email.com",
        isError = state.emailError != null,
        errorMessage = state.emailError?.asString() ?: "",
        keyboardType = KeyboardType.Email,
        modifier = Modifier.padding(16.dp)
    )
}
```

## ChirpPasswordTextField — Secure Password Input

Password field with visibility toggle and error states.

```kotlin
@Composable
fun ChirpPasswordTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    isError: Boolean = false,
    errorMessage: String = ""
) {
    var isPasswordVisible by remember { mutableStateOf(false) }

    Column(modifier = modifier) {
        TextField(
            value = value,
            onValueChange = onValueChange,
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
            singleLine = true,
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
fun LoginScreen(state: LoginState, onAction: (LoginAction) -> Unit) {
    ChirpPasswordTextField(
        value = state.password,
        onValueChange = { onAction(LoginAction.PasswordChanged(it)) },
        label = "Password",
        isError = state.passwordError != null,
        errorMessage = state.passwordError?.asString() ?: "",
        modifier = Modifier.padding(16.dp)
    )
}
```

## ChirpMultiLineTextField — Expanded Text Area

For messages, bios, descriptions, and multi-line input.

```kotlin
@Composable
fun ChirpMultiLineTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    minLines: Int = 4,
    maxLines: Int = 8,
    isError: Boolean = false
) {
    TextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        placeholder = { Text(placeholder) },
        modifier = modifier.fillMaxWidth(),
        minLines = minLines,
        maxLines = maxLines,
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
fun CreateChatScreen(state: CreateChatState, onAction: (CreateChatAction) -> Unit) {
    ChirpMultiLineTextField(
        value = state.description,
        onValueChange = { onAction(CreateChatAction.DescriptionChanged(it)) },
        label = "Group description",
        placeholder = "Tell members what this group is about...",
        minLines = 3,
        maxLines = 6,
        modifier = Modifier.padding(16.dp)
    )
}
```

## State Management Pattern

Always manage text field state in the ViewModel, not in the Composable:

```kotlin
sealed interface LoginAction {
    data class EmailChanged(val value: String) : LoginAction
    data class PasswordChanged(val value: String) : LoginAction
    data object SignInClick : LoginAction
}

data class LoginState(
    val email: String = "",
    val password: String = "",
    val emailError: UiText? = null,
    val passwordError: UiText? = null,
    val isLoading: Boolean = false
)

class LoginViewModel(
    private val authService: AuthService,
    private val emailValidator: EmailValidator
) : ViewModel() {
    private val _state = MutableStateFlow(LoginState())
    val state = _state.asStateFlow()

    fun onAction(action: LoginAction) {
        when (action) {
            is LoginAction.EmailChanged -> {
                _state.update { it.copy(email = action.value) }
                validateEmail(action.value)
            }
            is LoginAction.PasswordChanged -> {
                _state.update { it.copy(password = action.value) }
            }
            LoginAction.SignInClick -> signIn()
        }
    }

    private fun validateEmail(email: String) {
        val error = emailValidator.validate(email).onFailure { error ->
            _state.update { it.copy(emailError = error.toUiText()) }
        }
    }
}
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
ChirpTextField(
    value = state.email,
    onValueChange = { onAction(LoginAction.EmailChanged(it)) },
    keyboardType = KeyboardType.Email  // Shows @ on mobile
)

ChirpTextField(
    value = state.phone,
    onValueChange = { onAction(LoginAction.PhoneChanged(it)) },
    keyboardType = KeyboardType.Phone  // Shows numeric keyboard
)

ChirpTextField(
    value = state.url,
    onValueChange = { onAction(LoginAction.UrlChanged(it)) },
    keyboardType = KeyboardType.Uri  // Shows / and . on keyboard
)
```

## Accessibility

- All text fields include descriptive labels or placeholders
- Error messages are displayed below the field in error red
- `contentDescription` is automatically derived from labels
- Keyboard types adapt to input content (email, phone, etc.)
- Focus states are properly announced to screen readers
