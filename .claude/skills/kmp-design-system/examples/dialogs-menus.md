# Dialogs, Bottom Sheets, Menus, and FABs

Chirp provides modal and menu components for confirmations, selections, and floating actions.

## ChirpAlertDialog — Confirmation Dialog

Standard confirmation dialog for destructive or important user actions.

```kotlin
@Composable
fun ChirpAlertDialog(
    title: String,
    message: String,
    confirmText: String = "Confirm",
    dismissText: String = "Cancel",
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    isDestructive: Boolean = false
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(message) },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (isDestructive) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.primary
                    }
                )
            ) {
                Text(confirmText)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(dismissText)
            }
        }
    )
}
```

**Usage in ChatDetailScreen:**
```kotlin
data class ChatDetailState(
    val showDeleteDialog: Boolean = false,
    // ... other state
)

sealed interface ChatDetailAction {
    data object DeleteChatClick : ChatDetailAction
    data object ConfirmDeleteChat : ChatDetailAction
    data object DismissDeleteDialog : ChatDetailAction
}

@Composable
fun ChatDetailScreenRoot(
    viewModel: ChatDetailViewModel = koinViewModel()
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    ChatDetailScreen(
        state = state,
        onAction = viewModel::onAction
    )
}

@Composable
fun ChatDetailScreen(
    state: ChatDetailState,
    onAction: (ChatDetailAction) -> Unit
) {
    if (state.showDeleteDialog) {
        ChirpAlertDialog(
            title = "Delete Chat",
            message = "Are you sure? This action cannot be undone.",
            confirmText = "Delete",
            dismissText = "Cancel",
            onConfirm = { onAction(ChatDetailAction.ConfirmDeleteChat) },
            onDismiss = { onAction(ChatDetailAction.DismissDeleteDialog) },
            isDestructive = true
        )
    }

    ChirpSnackbarScaffold {
        // Screen content
    }
}
```

## ChirpBottomSheet — Modal Content

For larger multi-step actions or selections.

```kotlin
@Composable
fun ChirpBottomSheet(
    isVisible: Boolean,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    if (isVisible) {
        ModalBottomSheet(
            onDismissRequest = onDismiss,
            modifier = modifier,
            shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp),
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            Box(modifier = Modifier.padding(16.dp)) {
                content()
            }
        }
    }
}
```

**Usage for group settings:**
```kotlin
data class CreateChatState(
    val showPrivacySheet: Boolean = false,
    val selectedPrivacy: ChatPrivacy = ChatPrivacy.PUBLIC,
    // ... other state
)

@Composable
fun CreateChatScreen(state: CreateChatState, onAction: (CreateChatAction) -> Unit) {
    ChirpBottomSheet(
        isVisible = state.showPrivacySheet,
        onDismiss = { onAction(CreateChatAction.DismissPrivacySheet) }
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                "Privacy Settings",
                style = MaterialTheme.typography.headlineSmall
            )
            ChatPrivacy.entries.forEach { privacy ->
                PrivacyOption(
                    privacy = privacy,
                    isSelected = state.selectedPrivacy == privacy,
                    onSelect = { onAction(CreateChatAction.PrivacySelected(it)) }
                )
            }
        }
    }
}

@Composable
fun PrivacyOption(
    privacy: ChatPrivacy,
    isSelected: Boolean,
    onSelect: (ChatPrivacy) -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onSelect(privacy) }
            .padding(8.dp),
        shape = RoundedCornerShape(8.dp),
        color = if (isSelected) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surface
        }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            RadioButton(
                selected = isSelected,
                onClick = { onSelect(privacy) }
            )
            Column {
                Text(
                    privacy.displayName,
                    style = MaterialTheme.typography.titleSmall
                )
                Text(
                    privacy.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
```

## ChirpDropdownMenu — Selection Menu

For dropdown menus attached to buttons or UI elements.

```kotlin
@Composable
fun ChirpDropdownMenu(
    expanded: Boolean,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    items: List<Pair<String, () -> Unit>>
) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        modifier = modifier
    ) {
        items.forEach { (label, onClick) ->
            DropdownMenuItem(
                text = { Text(label) },
                onClick = {
                    onClick()
                    onDismiss()
                }
            )
        }
    }
}
```

**Usage in ChatListItem:**
```kotlin
data class ChatListItemState(
    val chat: Chat,
    val showMenu: Boolean = false
)

@Composable
fun ChatListItemWithMenu(
    state: ChatListItemState,
    onMenuItemClick: (String) -> Unit,
    onDismissMenu: () -> Unit,
    onToggleMenu: () -> Unit
) {
    Box(modifier = Modifier.fillMaxWidth()) {
        ChatListItem(chat = state.chat)

        ChirpDropdownMenu(
            expanded = state.showMenu,
            onDismiss = onDismissMenu,
            items = listOf(
                "Mute" to { onMenuItemClick("mute") },
                "Archive" to { onMenuItemClick("archive") },
                "Delete" to { onMenuItemClick("delete") }
            )
        )

        IconButton(
            onClick = onToggleMenu,
            modifier = Modifier.align(Alignment.TopEnd)
        ) {
            Icon(Icons.Default.MoreVert, contentDescription = "Options")
        }
    }
}
```

## ChirpContextMenu — Right-Click Menu

For context menus on items (long-press on mobile).

```kotlin
@Composable
fun ChirpContextMenu(
    items: List<Pair<String, () -> Unit>>,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    var expanded by remember { mutableStateOf(false) }

    Box(modifier = modifier) {
        content()
        ChirpDropdownMenu(
            expanded = expanded,
            onDismiss = { expanded = false },
            items = items
        )
    }
}

// Usage
ChirpContextMenu(
    items = listOf(
        "Reply" to { /* reply logic */ },
        "React" to { /* react logic */ },
        "Copy" to { /* copy logic */ },
        "Delete" to { /* delete logic */ }
    )
) {
    ChirpChatBubbleSent(message = message, timestamp = timestamp)
}
```

## ChirpFloatingActionButton — FAB

Primary action button for important screen actions (compose message, create chat, etc.).

```kotlin
@Composable
fun ChirpFloatingActionButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable () -> Unit
) {
    FloatingActionButton(
        onClick = onClick,
        modifier = modifier,
        containerColor = MaterialTheme.colorScheme.primary,
        contentColor = MaterialTheme.colorScheme.onPrimary,
        enabled = enabled
    ) {
        content()
    }
}
```

**Usage in ChatListScreen:**
```kotlin
@Composable
fun ChatListScreen(state: ChatListState, onAction: (ChatListAction) -> Unit) {
    ChirpSnackbarScaffold(
        floatingActionButton = {
            ChirpFloatingActionButton(
                onClick = { onAction(ChatListAction.CreateChatClick) }
            ) {
                Icon(Icons.Default.Edit, contentDescription = "Create chat")
            }
        }
    ) { paddingValues ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
        ) {
            items(state.chats) { chat ->
                ChatListItem(chat = chat)
            }
        }
    }
}
```

## ExtendedFloatingActionButton — FAB with Label

FAB with both icon and label for clarity.

```kotlin
@Composable
fun ExtendedChirpFloatingActionButton(
    onClick: () -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: @Composable () -> Unit
) {
    ExtendedFloatingActionButton(
        onClick = onClick,
        modifier = modifier,
        containerColor = MaterialTheme.colorScheme.primary,
        contentColor = MaterialTheme.colorScheme.onPrimary,
        enabled = enabled,
        icon = icon,
        text = { Text(label) }
    )
}

// Usage
ExtendedChirpFloatingActionButton(
    onClick = { onAction(ChatListAction.CreateChatClick) },
    label = "New Chat",
    icon = { Icon(Icons.Default.Edit, contentDescription = null) }
)
```

## SnackbarMessage — Error/Success Feedback

Use in combination with `ChirpSnackbarScaffold` for user feedback.

```kotlin
// In ViewModel:
sealed interface Action {
    data object ShowError : Action
    data class ShowSuccess(val message: String) : Action
}

// Display via Scaffold:
ChirpSnackbarScaffold(
    snackbarMessage = state.snackbarMessage,
    onSnackbarDismiss = { onAction(Action.SnackbarDismissed) }
) {
    // Screen content
}
```

## Dialog Patterns for Common Scenarios

### Delete Confirmation
```kotlin
ChirpAlertDialog(
    title = "Delete Message",
    message = "This message will be permanently deleted.",
    confirmText = "Delete",
    dismissText = "Keep",
    onConfirm = { deleteMessage() },
    onDismiss = { dismissDialog() },
    isDestructive = true
)
```

### Exit Confirmation
```kotlin
ChirpAlertDialog(
    title = "Leave Chat",
    message = "You will no longer be a member of this chat.",
    confirmText = "Leave",
    dismissText = "Stay",
    onConfirm = { leaveChat() },
    onDismiss = { dismissDialog() },
    isDestructive = true
)
```

### Success Confirmation
```kotlin
ChirpAlertDialog(
    title = "Chat Created",
    message = "Your new chat group is ready!",
    confirmText = "Done",
    dismissText = null,
    onConfirm = { navigateToChatDetail() },
    onDismiss = { /* no-op */ },
    isDestructive = false
)
```

## Accessibility

- Dialogs include semantic titles and descriptions
- Menus are announced with role information
- FABs have descriptive content descriptions
- Focus management returns to triggering element after dismissal
- Long-press (mobile) is handled separately from right-click (desktop)
