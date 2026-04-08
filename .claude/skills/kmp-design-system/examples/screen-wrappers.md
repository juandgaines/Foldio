# Screen Wrapper and Layout Components

Chirp provides layout wrapper components for consistent screen structure, insets, and snackbar handling across all platforms.

## ChirpSnackbarScaffold — Standard Screen Wrapper

Provides top/bottom insets, snackbar support, and standard spacing. Use this as the outermost composable for most screens.

```kotlin
@Composable
fun ChirpSnackbarScaffold(
    modifier: Modifier = Modifier,
    snackbarMessage: String? = null,
    onSnackbarDismiss: () -> Unit = {},
    topBar: @Composable () -> Unit = {},
    floatingActionButton: @Composable () -> Unit = {},
    content: @Composable (PaddingValues) -> Unit
) {
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(snackbarMessage) {
        snackbarMessage?.let {
            snackbarHostState.showSnackbar(
                message = it,
                duration = SnackbarDuration.Short
            )
            onSnackbarDismiss()
        }
    }

    Scaffold(
        modifier = modifier,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = topBar,
        floatingActionButton = floatingActionButton,
        contentWindowInsets = WindowInsets.systemBars
    ) { padding ->
        content(padding)
    }
}
```

**Root composable pattern:**
```kotlin
@Composable
fun LoginScreenRoot(
    viewModel: LoginViewModel = koinViewModel(),
    onNavigateToChatList: () -> Unit
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    ObserveAsEvents(viewModel.events) { event ->
        when (event) {
            LoginEvent.SignInSuccess -> onNavigateToChatList()
        }
    }

    LoginScreen(state = state, onAction = viewModel::onAction)
}

@Composable
fun LoginScreen(state: LoginState, onAction: (LoginAction) -> Unit) {
    ChirpSnackbarScaffold(
        snackbarMessage = (state.error as? UiText.Resource)?.stringResource(),
        onSnackbarDismiss = { onAction(LoginAction.ErrorDismissed) }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Screen content here
        }
    }
}
```

## ChirpSurface — Two-Tone Layout with Header

Provides a header section (with custom background color) and main content surface. Common pattern for auth and onboarding flows.

```kotlin
@Composable
fun ChirpSurface(
    modifier: Modifier = Modifier,
    headerContent: @Composable () -> Unit = {},
    mainContent: @Composable () -> Unit
) {
    Column(modifier = modifier.fillMaxSize()) {
        // Header with accent background
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.extended.accentBrand,
            tonalElevation = 4.dp
        ) {
            Box(modifier = Modifier.padding(16.dp)) {
                headerContent()
            }
        }

        // Main content surface
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
            shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 2.dp
        ) {
            Box(modifier = Modifier.padding(16.dp)) {
                mainContent()
            }
        }
    }
}
```

**Usage in auth flow:**
```kotlin
@Composable
fun RegisterScreen(state: RegisterState, onAction: (RegisterAction) -> Unit) {
    ChirpSurface(
        headerContent = {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    "Create Account",
                    style = MaterialTheme.typography.headlineLarge,
                    color = MaterialTheme.colorScheme.onPrimary
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    "Join Chirp today",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.7f)
                )
            }
        },
        mainContent = {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                ChirpTextField(
                    value = state.email,
                    onValueChange = { onAction(RegisterAction.EmailChanged(it)) },
                    label = "Email"
                )
                ChirpPasswordTextField(
                    value = state.password,
                    onValueChange = { onAction(RegisterAction.PasswordChanged(it)) },
                    label = "Password"
                )
                ChirpButton(
                    text = "Create Account",
                    onClick = { onAction(RegisterAction.RegisterClick) },
                    isLoading = state.isLoading
                )
            }
        }
    )
}
```

## Platform Insets and Safe Areas

Both scaffold components automatically respect system insets (status bar, navigation bar, notch):

- **Android:** `WindowInsets.systemBars` handles status bar, navigation bar
- **iOS:** Safe area insets from keyboard and notch
- **Desktop:** Standard padding for window chrome

No additional manual padding needed — the scaffold handles it.

## Snackbar Integration with ViewModels

Combine snackbar with error handling from the domain layer:

```kotlin
sealed interface ErrorAction {
    data class ShowError(val error: DataError) : ErrorAction
}

data class ChatListState(
    val chats: List<Chat> = emptyList(),
    val error: UiText? = null,
    val isLoading: Boolean = false
)

class ChatListViewModel(private val chatService: ChatService) : ViewModel() {
    private val _state = MutableStateFlow(ChatListState())
    val state = _state.asStateFlow()

    init {
        loadChats()
    }

    private fun loadChats() {
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true) }
            chatService.getChats().onSuccess { chats ->
                _state.update { it.copy(chats = chats, isLoading = false) }
            }.onFailure { error ->
                _state.update {
                    it.copy(
                        error = error.toUiText(),
                        isLoading = false
                    )
                }
            }
        }
    }
}

@Composable
fun ChatListScreen(state: ChatListState, onAction: (ChatListAction) -> Unit) {
    ChirpSnackbarScaffold(
        snackbarMessage = state.error?.asString(),
        onSnackbarDismiss = { onAction(ChatListAction.ErrorDismissed) }
    ) { paddingValues ->
        if (state.isLoading && state.chats.isEmpty()) {
            LoadingPlaceholder(modifier = Modifier.padding(paddingValues))
        } else {
            ChatListContent(
                chats = state.chats,
                onAction = onAction,
                modifier = Modifier.padding(paddingValues)
            )
        }
    }
}
```

## Layout Helpers

### ChirpSpacer

For consistent vertical spacing.

```kotlin
@Composable
fun ChirpSpacer(height: Dp = 8.dp) {
    Spacer(modifier = Modifier.height(height))
}

// Usage
Column {
    Text("Title")
    ChirpSpacer()  // 8.dp
    Text("Content")
    ChirpSpacer(height = 16.dp)  // 16.dp
    Button(onClick = { })
}
```

### ChirpHorizontalSpacer

For consistent horizontal spacing.

```kotlin
@Composable
fun ChirpHorizontalSpacer(width: Dp = 8.dp) {
    Spacer(modifier = Modifier.width(width))
}

// Usage
Row {
    Text("Label:")
    ChirpHorizontalSpacer()
    Text("Value")
}
```

### ChirpDivider

Semantic divider using theme colors.

```kotlin
@Composable
fun ChirpDivider(modifier: Modifier = Modifier) {
    HorizontalDivider(
        modifier = modifier,
        color = MaterialTheme.colorScheme.outlineVariant,
        thickness = 1.dp
    )
}

// Usage
Column {
    ChatItem(chat)
    ChirpDivider()
    ChatItem(chat)
}
```

## Touch Target and Spacing

- **Minimum touch target:** 48.dp (Material guidelines)
- **Standard spacing:** 16.dp horizontal padding on screens
- **Content spacing:** 8.dp or 12.dp between elements
- **Header/footer spacing:** 16.dp from edges and content

## Accessibility

- Scaffold automatically handles focus areas
- Snackbar messages use semantic roles for announcements
- Window insets ensure content isn't hidden by system UI
- Dividers are purely visual with `null` contentDescription
