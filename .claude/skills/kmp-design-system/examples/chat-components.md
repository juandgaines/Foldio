# Chat UI Components

Chirp-specific components for messaging, avatars, and chat interactions. All components are stateless and designed to work with KMP messaging architecture.

## ChirpChatBubble — Message Display

Message bubbles for sent and received messages with timestamps and sender info.

### Sent Message Bubble

```kotlin
@Composable
fun ChirpChatBubbleSent(
    message: String,
    timestamp: String,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.End
    ) {
        Surface(
            modifier = Modifier.widthIn(max = 300.dp),
            shape = RoundedCornerShape(12.dp, 12.dp, 0.dp, 12.dp),
            color = MaterialTheme.colorScheme.primaryContainer
        ) {
            Text(
                message,
                modifier = Modifier.padding(12.dp),
                color = MaterialTheme.colorScheme.onPrimaryContainer
            )
        }
        Text(
            timestamp,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp, end = 4.dp)
        )
    }
}
```

**Usage in ChatDetailScreen:**
```kotlin
LazyColumn(modifier = Modifier.fillMaxSize()) {
    items(state.messages) { message ->
        if (message.senderId == currentUserId) {
            ChirpChatBubbleSent(
                message = message.text,
                timestamp = message.timestamp.formatTime()
            )
        } else {
            ChirpChatBubbleReceived(
                message = message.text,
                timestamp = message.timestamp.formatTime(),
                senderName = message.senderName,
                senderAvatar = message.senderAvatarUrl
            )
        }
    }
}
```

### Received Message Bubble

```kotlin
@Composable
fun ChirpChatBubbleReceived(
    message: String,
    timestamp: String,
    senderName: String,
    senderAvatar: String?,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.Start
    ) {
        Row(verticalAlignment = Alignment.Center) {
            if (senderAvatar != null) {
                ChirpAvatar(url = senderAvatar, size = 32.dp)
                Spacer(modifier = Modifier.width(8.dp))
            }
            Text(
                senderName,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Surface(
            modifier = Modifier
                .widthIn(max = 300.dp)
                .padding(top = 4.dp),
            shape = RoundedCornerShape(12.dp, 12.dp, 12.dp, 0.dp),
            color = MaterialTheme.colorScheme.surfaceVariant
        ) {
            Text(
                message,
                modifier = Modifier.padding(12.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Text(
            timestamp,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp, start = 4.dp)
        )
    }
}
```

## ChirpAvatar — User Profile Picture

Displays user avatar with fallback to initials.

```kotlin
@Composable
fun ChirpAvatar(
    url: String?,
    name: String = "",
    size: Dp = 48.dp,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.size(size),
        shape = CircleShape,
        color = MaterialTheme.colorScheme.primaryContainer
    ) {
        if (url != null) {
            AsyncImage(
                model = url,
                contentDescription = name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            // Show initials
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.fillMaxSize()
            ) {
                Text(
                    name.take(2).uppercase(),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }
        }
    }
}
```

**Usage:**
```kotlin
@Composable
fun ChatListItem(chat: Chat) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ChirpAvatar(
            url = chat.avatarUrl,
            name = chat.name,
            size = 56.dp
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(chat.name, style = MaterialTheme.typography.titleMedium)
            Text(
                chat.lastMessage,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
```

## TypingIndicator — User Typing Status

Shows animated dots when another user is typing.

```kotlin
@Composable
fun TypingIndicator(modifier: Modifier = Modifier) {
    val infiniteTransition = rememberInfiniteTransition()
    val dot1Alpha by infiniteTransition.animateFloat(
        initialValue = 0.4f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(600, easing = EaseInOutQuad),
            repeatMode = RepeatMode.Reverse
        )
    )
    val dot2Alpha by infiniteTransition.animateFloat(
        initialValue = 0.4f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(600, 200, easing = EaseInOutQuad),
            repeatMode = RepeatMode.Reverse
        )
    )
    val dot3Alpha by infiniteTransition.animateFloat(
        initialValue = 0.4f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(600, 400, easing = EaseInOutQuad),
            repeatMode = RepeatMode.Reverse
        )
    )

    Row(
        modifier = modifier.padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Surface(
            modifier = Modifier
                .size(8.dp)
                .alpha(dot1Alpha),
            shape = CircleShape,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        ) {}

        Surface(
            modifier = Modifier
                .size(8.dp)
                .alpha(dot2Alpha),
            shape = CircleShape,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        ) {}

        Surface(
            modifier = Modifier
                .size(8.dp)
                .alpha(dot3Alpha),
            shape = CircleShape,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        ) {}
    }
}
```

**Usage in ChatDetailScreen:**
```kotlin
LazyColumn(modifier = Modifier.fillMaxSize()) {
    items(state.messages) { message ->
        // Render message bubbles
    }

    if (state.someoneIsTyping) {
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalAlignment = Alignment.Start
            ) {
                Text(
                    "${state.typingUserName} is typing...",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                TypingIndicator()
            }
        }
    }
}
```

## ReadReceipt — Message Delivery Status

Displays message delivery/read status with icons.

```kotlin
@Composable
fun ReadReceipt(
    status: MessageDeliveryStatus,
    modifier: Modifier = Modifier
) {
    Icon(
        imageVector = when (status) {
            MessageDeliveryStatus.SENDING -> Icons.Default.Clock
            MessageDeliveryStatus.SENT -> Icons.Default.Done
            MessageDeliveryStatus.DELIVERED -> Icons.Default.DoneAll
            MessageDeliveryStatus.READ -> Icons.Default.DoneAll
        },
        contentDescription = status.name,
        tint = when (status) {
            MessageDeliveryStatus.SENDING -> MaterialTheme.colorScheme.onSurfaceVariant
            MessageDeliveryStatus.SENT -> MaterialTheme.colorScheme.onSurfaceVariant
            MessageDeliveryStatus.DELIVERED -> MaterialTheme.colorScheme.primary
            MessageDeliveryStatus.READ -> MaterialTheme.colorScheme.primary
        },
        modifier = modifier.size(16.dp)
    )
}
```

## ChatListItem — Group/Chat Preview

Reusable list item for chat list screens.

```kotlin
@Composable
fun ChatListItem(
    chat: Chat,
    onClick: (Chat) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clickable { onClick(chat) }
            .padding(horizontal = 8.dp, vertical = 4.dp),
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surface
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            ChirpAvatar(
                url = chat.avatarUrl,
                name = chat.name,
                size = 56.dp
            )

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    chat.name,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    chat.lastMessage ?: "No messages yet",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Column(horizontalAlignment = Alignment.End) {
                Text(
                    chat.lastMessageTime?.formatShortTime() ?: "",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (chat.unreadCount > 0) {
                    Badge(
                        modifier = Modifier.padding(top = 4.dp),
                        containerColor = MaterialTheme.colorScheme.primary
                    ) {
                        Text(
                            chat.unreadCount.toString(),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                    }
                }
            }
        }
    }
}
```

## Message Input Field — SendMessage Area

Bottom input area for composing and sending messages.

```kotlin
@Composable
fun MessageInputField(
    message: String,
    onMessageChange: (String) -> Unit,
    onSendClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(8.dp),
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        ChirpTextField(
            value = message,
            onValueChange = onMessageChange,
            label = "Message",
            placeholder = "Type a message...",
            modifier = Modifier
                .weight(1f)
                .heightIn(min = 48.dp, max = 120.dp),
            enabled = enabled
        )

        ChirpFloatingActionButton(
            onClick = onSendClick,
            enabled = message.isNotBlank() && enabled
        ) {
            Icon(Icons.Default.Send, contentDescription = "Send")
        }
    }
}
```

## Accessibility

- All chat components include descriptive content descriptions
- Avatars use alt text from user names
- Typing indicators announce to screen readers
- Message bubbles are clearly visually distinguished (alignment, color)
- Read receipts use semantically meaningful icons
