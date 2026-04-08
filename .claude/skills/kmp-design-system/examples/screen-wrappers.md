# Screen Wrapper and Layout Components

The design system provides layout wrapper components for consistent screen structure, insets, and snackbar handling across all platforms.

## AppScaffold — Standard Screen Wrapper

Provides top/bottom insets, snackbar support, and standard spacing. Use this as the outermost composable for most screens.

```kotlin
@Composable
fun AppScaffold(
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
    onNavigateToHome: () -> Unit
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    ObserveAsEvents(viewModel.events) { event ->
        when (event) {
            LoginEvent.SignInSuccess -> onNavigateToHome()
        }
    }

    LoginScreen(state = state, onAction = viewModel::onAction)
}

@Composable
fun LoginScreen(state: LoginState, onAction: (LoginAction) -> Unit) {
    AppScaffold(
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

## TwoToneSurface — Two-Tone Layout with Header

Provides a header section (with custom background color) and main content surface. Common pattern for auth and onboarding flows.

```kotlin
@Composable
fun TwoToneSurface(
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
    TwoToneSurface(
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
                    "Get started today",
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
                AppTextField(
                    value = state.email,
                    onValueChange = { onAction(RegisterAction.EmailChanged(it)) },
                    label = "Email"
                )
                AppPasswordTextField(
                    value = state.password,
                    onValueChange = { onAction(RegisterAction.PasswordChanged(it)) },
                    label = "Password"
                )
                AppButton(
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

data class ItemListState(
    val items: List<Item> = emptyList(),
    val error: UiText? = null,
    val isLoading: Boolean = false
)

class ItemListViewModel(private val itemService: ItemService) : ViewModel() {
    private val _state = MutableStateFlow(ItemListState())
    val state = _state.asStateFlow()

    init {
        loadItems()
    }

    private fun loadItems() {
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true) }
            itemService.getItems().onSuccess { items ->
                _state.update { it.copy(items = items, isLoading = false) }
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
fun ItemListScreen(state: ItemListState, onAction: (ItemListAction) -> Unit) {
    AppScaffold(
        snackbarMessage = state.error?.asString(),
        onSnackbarDismiss = { onAction(ItemListAction.ErrorDismissed) }
    ) { paddingValues ->
        if (state.isLoading && state.items.isEmpty()) {
            LoadingPlaceholder(modifier = Modifier.padding(paddingValues))
        } else {
            ItemListContent(
                items = state.items,
                onAction = onAction,
                modifier = Modifier.padding(paddingValues)
            )
        }
    }
}
```

## Layout Helpers

### VerticalSpacer

For consistent vertical spacing.

```kotlin
@Composable
fun VerticalSpacer(height: Dp = 8.dp) {
    Spacer(modifier = Modifier.height(height))
}

// Usage
Column {
    Text("Title")
    VerticalSpacer()  // 8.dp
    Text("Content")
    VerticalSpacer(height = 16.dp)  // 16.dp
    Button(onClick = { })
}
```

### HorizontalSpacer

For consistent horizontal spacing.

```kotlin
@Composable
fun HorizontalSpacer(width: Dp = 8.dp) {
    Spacer(modifier = Modifier.width(width))
}

// Usage
Row {
    Text("Label:")
    HorizontalSpacer()
    Text("Value")
}
```

### AppDivider

Semantic divider using theme colors.

```kotlin
@Composable
fun AppDivider(modifier: Modifier = Modifier) {
    HorizontalDivider(
        modifier = modifier,
        color = MaterialTheme.colorScheme.outlineVariant,
        thickness = 1.dp
    )
}

// Usage
Column {
    ListItem(item)
    AppDivider()
    ListItem(item)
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
