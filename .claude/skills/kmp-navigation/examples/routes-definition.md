# Route Definitions

File: `chat/presentation/navigation/ChatGraphRoutes.kt`

All routes for a feature are defined in a sealed interface, with each route as a `@Serializable` object or class.

## Basic Pattern

```kotlin
package com.plcoding.chat.presentation.navigation

import kotlinx.serialization.Serializable

sealed interface ChatGraphRoutes {
    @Serializable
    data object Graph : ChatGraphRoutes
}
```

The `Graph` data object serves as the navigation graph root — it's the entry point that gets passed to `NavHost` or `navigation<>()`.

## Simple Routes (No Parameters)

```kotlin
sealed interface ChatGraphRoutes {
    @Serializable
    data object Graph : ChatGraphRoutes

    @Serializable
    data object ChatListRoute : ChatGraphRoutes

    @Serializable
    data object CreateChatRoute : ChatGraphRoutes

    @Serializable
    data object SettingsRoute : ChatGraphRoutes
}
```

Navigate to these routes without parameters:

```kotlin
navController.navigate(ChatGraphRoutes.ChatListRoute)
navController.navigate(ChatGraphRoutes.CreateChatRoute)
```

## Routes with Required Parameters

Use `data class` to define required parameters:

```kotlin
sealed interface ChatGraphRoutes {
    @Serializable
    data object Graph : ChatGraphRoutes

    @Serializable
    data object ChatListRoute : ChatGraphRoutes

    @Serializable
    data class ChatDetailRoute(val chatId: String) : ChatGraphRoutes

    @Serializable
    data class UserProfileRoute(val userId: String) : ChatGraphRoutes
}
```

Navigate with parameters:

```kotlin
navController.navigate(ChatGraphRoutes.ChatDetailRoute(chatId = "chat-123"))
navController.navigate(ChatGraphRoutes.UserProfileRoute(userId = "user-456"))
```

Extract parameters in the composable:

```kotlin
composable<ChatGraphRoutes.ChatDetailRoute> { backStackEntry ->
    val route = backStackEntry.toRoute<ChatGraphRoutes.ChatDetailRoute>()
    ChatDetailScreenRoot(chatId = route.chatId)
}
```

## Routes with Optional Parameters (Defaults)

Add default values to route fields:

```kotlin
sealed interface ChatGraphRoutes {
    @Serializable
    data object Graph : ChatGraphRoutes

    @Serializable
    data object ChatListRoute : ChatGraphRoutes

    @Serializable
    data class SearchChatsRoute(
        val query: String = "",
        val filterArchived: Boolean = false
    ) : ChatGraphRoutes
}
```

Navigate with or without parameters:

```kotlin
// Use defaults
navController.navigate(ChatGraphRoutes.SearchChatsRoute())

// Override defaults
navController.navigate(ChatGraphRoutes.SearchChatsRoute(query = "john", filterArchived = true))

// Override one parameter
navController.navigate(ChatGraphRoutes.SearchChatsRoute(query = "john"))
```

Extract in the composable:

```kotlin
composable<ChatGraphRoutes.SearchChatsRoute> { backStackEntry ->
    val route = backStackEntry.toRoute<ChatGraphRoutes.SearchChatsRoute>()
    SearchChatsScreenRoot(
        query = route.query,           // Empty string by default
        filterArchived = route.filterArchived  // False by default
    )
}
```

## Routes with Multiple Parameter Types

Routes can have Int, Boolean, List, or other serializable types:

```kotlin
sealed interface ChatGraphRoutes {
    @Serializable
    data object Graph : ChatGraphRoutes

    @Serializable
    data class MessageDetailRoute(
        val messageId: String,
        val pageNumber: Int = 1,
        val includeReplies: Boolean = true
    ) : ChatGraphRoutes

    @Serializable
    data class ChatListFilterRoute(
        val sortBy: String = "lastMessage",  // "lastMessage" or "alphabetical"
        val limit: Int = 50,
        val unreadOnly: Boolean = false
    ) : ChatGraphRoutes
}
```

Extract and use:

```kotlin
composable<ChatGraphRoutes.MessageDetailRoute> { backStackEntry ->
    val route = backStackEntry.toRoute<ChatGraphRoutes.MessageDetailRoute>()
    MessageDetailScreenRoot(
        messageId = route.messageId,
        pageNumber = route.pageNumber,
        includeReplies = route.includeReplies
    )
}

composable<ChatGraphRoutes.ChatListFilterRoute> { backStackEntry ->
    val route = backStackEntry.toRoute<ChatGraphRoutes.ChatListFilterRoute>()
    ChatListScreenRoot(
        sortBy = route.sortBy,
        limit = route.limit,
        unreadOnly = route.unreadOnly
    )
}
```

## Complex Example: Full Feature Routes

```kotlin
package com.plcoding.chat.presentation.navigation

import kotlinx.serialization.Serializable

sealed interface ChatGraphRoutes {
    @Serializable
    data object Graph : ChatGraphRoutes

    // List screens
    @Serializable
    data object ChatListRoute : ChatGraphRoutes

    @Serializable
    data class SearchChatsRoute(val query: String = "") : ChatGraphRoutes

    // Detail screens
    @Serializable
    data class ChatDetailRoute(val chatId: String) : ChatGraphRoutes

    @Serializable
    data class UserProfileRoute(val userId: String) : ChatGraphRoutes

    // Creation/edit screens
    @Serializable
    data object CreateChatRoute : ChatGraphRoutes

    @Serializable
    data class EditChatRoute(val chatId: String) : ChatGraphRoutes

    // Settings
    @Serializable
    data object ChatSettingsRoute : ChatGraphRoutes

    @Serializable
    data object NotificationSettingsRoute : ChatGraphRoutes
}
```

## Navigation Patterns with These Routes

**From list to detail:**

```kotlin
navController.navigate(ChatGraphRoutes.ChatDetailRoute(chatId = selectedChat.id))
```

**From detail to profile:**

```kotlin
navController.navigate(ChatGraphRoutes.UserProfileRoute(userId = message.userId))
```

**List with optional filter:**

```kotlin
// Search with query
navController.navigate(ChatGraphRoutes.SearchChatsRoute(query = "john"))

// Search with default (empty)
navController.navigate(ChatGraphRoutes.SearchChatsRoute())
```

**Back navigation:**

```kotlin
navController.navigateUp()  // Always works, handles back stack automatically
```
