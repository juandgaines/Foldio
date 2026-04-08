# NavGraphBuilder Extension (Graph Builder)

File: `chat/presentation/navigation/ChatGraph.kt`

The graph builder is a NavGraphBuilder extension function that wires Root composables to routes. It's called from `NavigationRoot` and receives navigation callbacks as lambda parameters.

## Basic Pattern

```kotlin
package com.plcoding.chat.presentation.navigation

import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.navigation
import androidx.navigation.toRoute
import com.plcoding.chat.presentation.list.ChatListRoot
import com.plcoding.chat.presentation.detail.ChatDetailRoot

fun NavGraphBuilder.chatGraph(
    navController: NavController,
    onNavigateAway: () -> Unit  // Cross-feature navigation callback
) {
    // Create a nested navigation graph with ChatGraphRoutes.Graph as root
    navigation<ChatGraphRoutes.Graph>(
        startDestination = ChatGraphRoutes.ChatListRoute
    ) {
        // Route 1: Chat List (no parameters)
        composable<ChatGraphRoutes.ChatListRoute> {
            ChatListRoot(
                onNavigateToDetail = { chatId ->
                    navController.navigate(ChatGraphRoutes.ChatDetailRoute(chatId))
                },
                onNavigateAway = onNavigateAway
            )
        }

        // Route 2: Chat Detail (with parameter)
        composable<ChatGraphRoutes.ChatDetailRoute> { backStackEntry ->
            // Type-safe parameter extraction
            val route = backStackEntry.toRoute<ChatGraphRoutes.ChatDetailRoute>()
            ChatDetailRoot(
                chatId = route.chatId,
                onNavigateBack = { navController.navigateUp() }
            )
        }
    }
}
```

## Type-Safe Parameter Extraction

The `backStackEntry.toRoute<T>()` function is the critical piece for type-safe navigation:

```kotlin
composable<ChatGraphRoutes.ChatDetailRoute> { backStackEntry ->
    // Deserialize the back stack entry to the strongly-typed route class
    val route = backStackEntry.toRoute<ChatGraphRoutes.ChatDetailRoute>()
    
    // Access parameters directly with full type safety
    ChatDetailRoot(
        chatId = route.chatId,
        onNavigateBack = { navController.navigateUp() }
    )
}
```

### Multiple Parameters with Defaults

When a route has optional parameters, they're already deserialized with their defaults:

```kotlin
@Serializable
data class SearchChatsRoute(
    val query: String = "",
    val filterArchived: Boolean = false
)

// In the graph builder:
composable<ChatGraphRoutes.SearchChatsRoute> { backStackEntry ->
    val route = backStackEntry.toRoute<ChatGraphRoutes.SearchChatsRoute>()
    
    SearchChatsRoot(
        query = route.query,                  // Default: ""
        filterArchived = route.filterArchived // Default: false
    )
}
```

## Complete Graph Builder Example

```kotlin
package com.plcoding.chat.presentation.navigation

import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.navigation
import androidx.navigation.toRoute
import com.plcoding.chat.presentation.create.CreateChatRoot
import com.plcoding.chat.presentation.detail.ChatDetailRoot
import com.plcoding.chat.presentation.edit.EditChatRoot
import com.plcoding.chat.presentation.list.ChatListRoot
import com.plcoding.chat.presentation.profile.UserProfileRoot
import com.plcoding.chat.presentation.search.SearchChatsRoot
import com.plcoding.chat.presentation.settings.ChatSettingsRoot

fun NavGraphBuilder.chatGraph(
    navController: NavController,
    onNavigateToAuth: () -> Unit,  // Cross-feature: logout
    onNavigateToProfile: (String) -> Unit  // Cross-feature: go to shared profile feature
) {
    navigation<ChatGraphRoutes.Graph>(
        startDestination = ChatGraphRoutes.ChatListRoute
    ) {
        // List screen
        composable<ChatGraphRoutes.ChatListRoute> {
            ChatListRoot(
                onNavigateToDetail = { chatId ->
                    navController.navigate(ChatGraphRoutes.ChatDetailRoute(chatId))
                },
                onNavigateToCreate = {
                    navController.navigate(ChatGraphRoutes.CreateChatRoute)
                },
                onNavigateToSearch = { query ->
                    navController.navigate(ChatGraphRoutes.SearchChatsRoute(query))
                },
                onNavigateToSettings = {
                    navController.navigate(ChatGraphRoutes.ChatSettingsRoute)
                },
                onLogout = onNavigateToAuth
            )
        }

        // Detail screen — type-safe parameter extraction
        composable<ChatGraphRoutes.ChatDetailRoute> { backStackEntry ->
            val route = backStackEntry.toRoute<ChatGraphRoutes.ChatDetailRoute>()
            ChatDetailRoot(
                chatId = route.chatId,
                onNavigateToUserProfile = { userId ->
                    onNavigateToProfile(userId)  // Cross-feature navigation
                },
                onNavigateToEdit = { chatId ->
                    navController.navigate(ChatGraphRoutes.EditChatRoute(chatId))
                },
                onNavigateBack = { navController.navigateUp() }
            )
        }

        // Search screen — optional parameters with defaults
        composable<ChatGraphRoutes.SearchChatsRoute> { backStackEntry ->
            val route = backStackEntry.toRoute<ChatGraphRoutes.SearchChatsRoute>()
            SearchChatsRoot(
                initialQuery = route.query,
                onNavigateToDetail = { chatId ->
                    navController.navigate(ChatGraphRoutes.ChatDetailRoute(chatId))
                },
                onNavigateBack = { navController.navigateUp() }
            )
        }

        // Create screen — flow replacement pattern
        composable<ChatGraphRoutes.CreateChatRoute> {
            CreateChatRoot(
                onChatCreated = { newChatId ->
                    // Navigate to detail and pop create screen
                    navController.navigate(ChatGraphRoutes.ChatDetailRoute(newChatId)) {
                        popUpTo(ChatGraphRoutes.ChatListRoute)
                    }
                },
                onNavigateBack = { navController.navigateUp() }
            )
        }

        // Edit screen
        composable<ChatGraphRoutes.EditChatRoute> { backStackEntry ->
            val route = backStackEntry.toRoute<ChatGraphRoutes.EditChatRoute>()
            EditChatRoot(
                chatId = route.chatId,
                onChatUpdated = {
                    // Simple back after edit
                    navController.navigateUp()
                },
                onNavigateBack = { navController.navigateUp() }
            )
        }

        // Settings screen
        composable<ChatGraphRoutes.ChatSettingsRoute> {
            ChatSettingsRoot(
                onNavigateBack = { navController.navigateUp() }
            )
        }
    }
}
```

## Navigation Callback Patterns

### Simple Navigation (No Parameters)

```kotlin
onNavigateToCreate = {
    navController.navigate(ChatGraphRoutes.CreateChatRoute)
}
```

### Navigation with Parameters

```kotlin
onNavigateToDetail = { chatId ->
    navController.navigate(ChatGraphRoutes.ChatDetailRoute(chatId))
}
```

### Pop and Navigate (Stay in Feature)

Replace the current screen, popping it from the back stack:

```kotlin
composable<ChatGraphRoutes.CreateChatRoute> {
    CreateChatRoot(
        onChatCreated = { newChatId ->
            // Go to detail, pop create
            navController.navigate(ChatGraphRoutes.ChatDetailRoute(newChatId)) {
                popUpTo(ChatGraphRoutes.ChatListRoute)  // Pop back to list
            }
        }
    )
}
```

### Pop Entire Graph (Flow Replacement)

Navigate to an entirely different feature, replacing the current graph:

```kotlin
onLogout = {
    // Go to auth, remove entire chat graph from back stack
    navController.navigate(AuthGraphRoutes.Graph) {
        popUpTo(ChatGraphRoutes.Graph) { inclusive = true }
    }
}
```

### Back Navigation

Always use `navigateUp()` — it handles the back stack automatically:

```kotlin
onNavigateBack = { navController.navigateUp() }
```

## Deep Links

Add deep link support to routes so they can be opened from external sources (push notifications, URLs, etc.):

```kotlin
composable<ChatGraphRoutes.ChatDetailRoute>(
    deepLinks = listOf(
        navDeepLink {
            uriPattern = "app://chat/detail/{chatId}"
        },
        navDeepLink {
            uriPattern = "https://myapp.com/chats/{chatId}"
        }
    )
) { backStackEntry ->
    val route = backStackEntry.toRoute<ChatGraphRoutes.ChatDetailRoute>()
    ChatDetailRoot(chatId = route.chatId)
}
```

When a deep link is opened, the route parameters are extracted automatically just like regular navigation.

## Cross-Feature Navigation

Pass lambdas from `NavigationRoot` to enable navigation between features without direct imports:

```kotlin
fun NavGraphBuilder.chatGraph(
    navController: NavController,
    onNavigateToProfile: (String) -> Unit  // Provided by NavigationRoot
) {
    composable<ChatGraphRoutes.ChatDetailRoute> { backStackEntry ->
        val route = backStackEntry.toRoute<ChatGraphRoutes.ChatDetailRoute>()
        ChatDetailRoot(
            chatId = route.chatId,
            onNavigateToUserProfile = { userId ->
                onNavigateToProfile(userId)  // Call callback from NavigationRoot
            }
        )
    }
}
```

The callback is implemented in `NavigationRoot`:

```kotlin
chatGraph(
    navController = navController,
    onNavigateToProfile = { userId ->
        navController.navigate(ProfileGraphRoutes.UserProfileRoute(userId))
    }
)
```
