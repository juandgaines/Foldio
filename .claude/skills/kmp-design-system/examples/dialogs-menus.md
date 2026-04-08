# Dialogs, Bottom Sheets, Menus, and FABs

The design system provides modal and menu components for confirmations, selections, and floating actions.

## ConfirmationDialog — Confirmation Dialog

Standard confirmation dialog for destructive or important user actions.

```kotlin
@Composable
fun ConfirmationDialog(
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

**Usage in ItemDetailScreen:**
```kotlin
data class ItemDetailState(
    val showDeleteDialog: Boolean = false,
    // ... other state
)

sealed interface ItemDetailAction {
    data object DeleteItemClick : ItemDetailAction
    data object ConfirmDeleteItem : ItemDetailAction
    data object DismissDeleteDialog : ItemDetailAction
}

@Composable
fun ItemDetailScreenRoot(
    viewModel: ItemDetailViewModel = koinViewModel()
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    ItemDetailScreen(
        state = state,
        onAction = viewModel::onAction
    )
}

@Composable
fun ItemDetailScreen(
    state: ItemDetailState,
    onAction: (ItemDetailAction) -> Unit
) {
    if (state.showDeleteDialog) {
        ConfirmationDialog(
            title = "Delete Item",
            message = "Are you sure? This action cannot be undone.",
            confirmText = "Delete",
            dismissText = "Cancel",
            onConfirm = { onAction(ItemDetailAction.ConfirmDeleteItem) },
            onDismiss = { onAction(ItemDetailAction.DismissDeleteDialog) },
            isDestructive = true
        )
    }

    AppScaffold {
        // Screen content
    }
}
```

## AppBottomSheet — Modal Content

For larger multi-step actions or selections.

```kotlin
@Composable
fun AppBottomSheet(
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
data class CreateItemState(
    val showPrivacySheet: Boolean = false,
    val selectedPrivacy: PrivacySetting = PrivacySetting.PUBLIC,
    // ... other state
)

@Composable
fun CreateItemScreen(state: CreateItemState, onAction: (CreateItemAction) -> Unit) {
    AppBottomSheet(
        isVisible = state.showPrivacySheet,
        onDismiss = { onAction(CreateItemAction.DismissPrivacySheet) }
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                "Privacy Settings",
                style = MaterialTheme.typography.headlineSmall
            )
            PrivacySetting.entries.forEach { privacy ->
                PrivacyOption(
                    privacy = privacy,
                    isSelected = state.selectedPrivacy == privacy,
                    onSelect = { onAction(CreateItemAction.PrivacySelected(it)) }
                )
            }
        }
    }
}

@Composable
fun PrivacyOption(
    privacy: PrivacySetting,
    isSelected: Boolean,
    onSelect: (PrivacySetting) -> Unit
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

## AppDropdownMenu — Selection Menu

For dropdown menus attached to buttons or UI elements.

```kotlin
@Composable
fun AppDropdownMenu(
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

**Usage in ListItem:**
```kotlin
data class ListItemMenuState(
    val item: Item,
    val showMenu: Boolean = false
)

@Composable
fun ListItemWithMenu(
    state: ListItemMenuState,
    onMenuItemClick: (String) -> Unit,
    onDismissMenu: () -> Unit,
    onToggleMenu: () -> Unit
) {
    Box(modifier = Modifier.fillMaxWidth()) {
        ListItem(item = state.item)

        AppDropdownMenu(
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

## AppContextMenu — Right-Click Menu

For context menus on items (long-press on mobile).

```kotlin
@Composable
fun AppContextMenu(
    items: List<Pair<String, () -> Unit>>,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    var expanded by remember { mutableStateOf(false) }

    Box(modifier = modifier) {
        content()
        AppDropdownMenu(
            expanded = expanded,
            onDismiss = { expanded = false },
            items = items
        )
    }
}

// Usage
AppContextMenu(
    items = listOf(
        "Reply" to { /* reply logic */ },
        "React" to { /* react logic */ },
        "Copy" to { /* copy logic */ },
        "Delete" to { /* delete logic */ }
    )
) {
    ContentCard(message = message, timestamp = timestamp)
}
```

## AppFab — FAB

Primary action button for important screen actions (compose message, create item, etc.).

```kotlin
@Composable
fun AppFab(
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

**Usage in ItemListScreen:**
```kotlin
@Composable
fun ItemListScreen(state: ItemListState, onAction: (ItemListAction) -> Unit) {
    AppScaffold(
        floatingActionButton = {
            AppFab(
                onClick = { onAction(ItemListAction.CreateItemClick) }
            ) {
                Icon(Icons.Default.Edit, contentDescription = "Create item")
            }
        }
    ) { paddingValues ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
        ) {
            items(state.items) { item ->
                ListItem(item = item)
            }
        }
    }
}
```

## ExtendedFloatingActionButton — FAB with Label

FAB with both icon and label for clarity.

```kotlin
@Composable
fun ExtendedAppFab(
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
ExtendedAppFab(
    onClick = { onAction(ItemListAction.CreateItemClick) },
    label = "New Item",
    icon = { Icon(Icons.Default.Edit, contentDescription = null) }
)
```

## SnackbarMessage — Error/Success Feedback

Use in combination with `AppScaffold` for user feedback.

```kotlin
// In ViewModel:
sealed interface Action {
    data object ShowError : Action
    data class ShowSuccess(val message: String) : Action
}

// Display via Scaffold:
AppScaffold(
    snackbarMessage = state.snackbarMessage,
    onSnackbarDismiss = { onAction(Action.SnackbarDismissed) }
) {
    // Screen content
}
```

## Dialog Patterns for Common Scenarios

### Delete Confirmation
```kotlin
ConfirmationDialog(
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
ConfirmationDialog(
    title = "Leave Group",
    message = "You will no longer be a member of this group.",
    confirmText = "Leave",
    dismissText = "Stay",
    onConfirm = { leaveGroup() },
    onDismiss = { dismissDialog() },
    isDestructive = true
)
```

### Success Confirmation
```kotlin
ConfirmationDialog(
    title = "Item Created",
    message = "Your new item is ready!",
    confirmText = "Done",
    dismissText = null,
    onConfirm = { navigateToDetail() },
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
