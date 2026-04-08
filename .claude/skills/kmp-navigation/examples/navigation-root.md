# NavigationRoot — Central Navigation Hub

File: `composeApp/src/commonMain/kotlin/com/plcoding/app/navigation/NavigationRoot.kt`

The `NavigationRoot` composable is the single hub where all feature graphs are wired together. It's called from the main app entry point and receives a `NavHostController` and a start destination.

## Basic Pattern

```kotlin
package com.plcoding.app.navigation

import androidx.compose.runtime.Composable
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import com.plcoding.auth.presentation.navigation.AuthGraphRoutes
import com.plcoding.auth.presentation.navigation.authGraph
import com.plcoding.chat.presentation.navigation.ChatGraphRoutes
import com.plcoding.chat.presentation.navigation.chatGraph

@Composable
fun NavigationRoot(
    navController: NavHostController,
    startDestination: Any  // Usually AuthGraphRoutes.Graph or ChatGraphRoutes.Graph
) {
    NavHost(
        navController = navController,
        startDestination = startDestination
    ) {
        // Wire feature graphs here
        authGraph(
            navController = navController,
            onLoginSuccess = {
                // Navigate to chat after login, removing auth graph from back stack
                navController.navigate(ChatGraphRoutes.Graph) {
                    popUpTo(AuthGraphRoutes.Graph) { inclusive = true }
                }
            }
        )

        chatGraph(
            navController = navController,
            onNavigateAway = {
                // Logout: go back to auth
                navController.navigate(AuthGraphRoutes.Graph) {
                    popUpTo(ChatGraphRoutes.Graph) { inclusive = true }
                }
            }
        )
    }
}
```

## Call NavigationRoot from App Entry Point

File: `composeApp/src/commonMain/kotlin/com/plcoding/app/App.kt`

```kotlin
package com.plcoding.app

import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.navigation.compose.rememberNavController
import com.plcoding.app.navigation.NavigationRoot
import com.plcoding.auth.presentation.navigation.AuthGraphRoutes
import com.plcoding.designsystem.theme.ChirpTheme

@Composable
fun App() {
    val navController = rememberNavController()
    
    ChirpTheme {
        Surface {
            NavigationRoot(
                navController = navController,
                startDestination = AuthGraphRoutes.Graph  // Always start at auth
            )
        }
    }
}
```

## Complete Example with Three Feature Graphs

```kotlin
package com.plcoding.app.navigation

import androidx.compose.runtime.Composable
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import com.plcoding.auth.presentation.navigation.AuthGraphRoutes
import com.plcoding.auth.presentation.navigation.authGraph
import com.plcoding.chat.presentation.navigation.ChatGraphRoutes
import com.plcoding.chat.presentation.navigation.chatGraph
import com.plcoding.profile.presentation.navigation.ProfileGraphRoutes
import com.plcoding.profile.presentation.navigation.profileGraph

@Composable
fun NavigationRoot(
    navController: NavHostController,
    startDestination: Any
) {
    NavHost(
        navController = navController,
        startDestination = startDestination
    ) {
        // ============ Auth Feature ============
        authGraph(
            navController = navController,
            onLoginSuccess = {
                // After login, go to chat and pop auth off back stack
                navController.navigate(ChatGraphRoutes.Graph) {
                    popUpTo(AuthGraphRoutes.Graph) { inclusive = true }
                }
            }
        )

        // ============ Chat Feature ============
        chatGraph(
            navController = navController,
            onNavigateToProfile = { userId ->
                // Navigate to profile without popping chat
                navController.navigate(ProfileGraphRoutes.UserDetailRoute(userId))
            },
            onLogout = {
                // Logout: go to auth, remove chat graph
                navController.navigate(AuthGraphRoutes.Graph) {
                    popUpTo(ChatGraphRoutes.Graph) { inclusive = true }
                }
            }
        )

        // ============ Profile Feature ============
        profileGraph(
            navController = navController,
            onNavigateToChat = { chatId ->
                // Navigate to specific chat from profile
                navController.navigate(ChatGraphRoutes.ChatDetailRoute(chatId))
            },
            onNavigateBack = {
                // Simple back — could come from chat or standalone
                navController.navigateUp()
            }
        )
    }
}
```

## Cross-Feature Navigation Callbacks

Pass lambdas to feature graphs to enable navigation between features without creating circular dependencies:

### Pattern 1: Feature → Another Feature

```kotlin
chatGraph(
    navController = navController,
    onNavigateToProfile = { userId ->
        navController.navigate(ProfileGraphRoutes.UserDetailRoute(userId))
    }
)
```

Inside `chatGraph`, call the callback:

```kotlin
fun NavGraphBuilder.chatGraph(
    navController: NavController,
    onNavigateToProfile: (String) -> Unit  // Callback parameter
) {
    composable<ChatGraphRoutes.ChatDetailRoute> { backStackEntry ->
        val route = backStackEntry.toRoute<ChatGraphRoutes.ChatDetailRoute>()
        ChatDetailRoot(
            chatId = route.chatId,
            onTapUser = { userId ->
                onNavigateToProfile(userId)  // Call the callback
            }
        )
    }
}
```

### Pattern 2: Feature → Root (Logout, Navigate to Auth)

```kotlin
chatGraph(
    navController = navController,
    onLogout = {
        // Navigate to auth, pop entire chat graph
        navController.navigate(AuthGraphRoutes.Graph) {
            popUpTo(ChatGraphRoutes.Graph) { inclusive = true }
        }
    }
)
```

Inside `chatGraph`, use it from any screen:

```kotlin
composable<ChatGraphRoutes.ChatListRoute> {
    ChatListRoot(
        onLogout = onLogout  // Pass the callback through
    )
}
```

## Setting Start Destination

The start destination determines which feature loads when the app starts. Typically, this is the auth graph (login/register) unless the user is already authenticated:

```kotlin
// In App.kt or root ViewModel
val isLoggedIn = remember { /* check auth state */ false }
val startDestination = if (isLoggedIn) ChatGraphRoutes.Graph else AuthGraphRoutes.Graph

NavigationRoot(
    navController = navController,
    startDestination = startDestination
)
```

Or, check auth state and navigate programmatically after the app loads:

```kotlin
@Composable
fun App(viewModel: AppViewModel = koinViewModel()) {
    val navController = rememberNavController()
    val appState by viewModel.state.collectAsStateWithLifecycle()
    
    LaunchedEffect(appState.isLoggedIn) {
        if (appState.isLoggedIn) {
            navController.navigate(ChatGraphRoutes.Graph) {
                popUpTo(AuthGraphRoutes.Graph) { inclusive = true }
            }
        }
    }
    
    ChirpTheme {
        Surface {
            NavigationRoot(
                navController = navController,
                startDestination = AuthGraphRoutes.Graph
            )
        }
    }
}
```

## Deep Links

Add deep link support at the feature graph level. When a deep link is opened (e.g., from a push notification), it navigates directly to that screen:

```kotlin
// In chatGraph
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

When a user taps a deep link (e.g., a notification), Compose Navigation automatically:
1. Parses the URI pattern
2. Extracts parameters (chatId)
3. Navigates to the composable with those parameters

## Handling Back Navigation in NavigationRoot

Jetbrains Compose Navigation handles back navigation automatically. Each `navigateUp()` call pops the current destination from the back stack.

For app-level back behavior (e.g., exiting the app):

```kotlin
@Composable
fun App(viewModel: AppViewModel = koinViewModel()) {
    val navController = rememberNavController()
    
    BackHandler {
        if (!navController.navigateUp()) {
            // Back stack is empty — exit app
            // (Handled by platform: finish() on Android, exit() on Desktop)
        }
    }
    
    NavigationRoot(
        navController = navController,
        startDestination = AuthGraphRoutes.Graph
    )
}
```

## Navigation State Management

You can observe the current route and manage app-level state (e.g., show/hide nav bar):

```kotlin
@Composable
fun NavigationRoot(
    navController: NavHostController,
    startDestination: Any
) {
    // Observe current destination
    val currentRoute = navController.currentBackStackEntryAsState().value?.destination?.route
    
    val shouldShowBottomNav = currentRoute?.contains("ChatListRoute") == true
    
    Column {
        NavHost(
            navController = navController,
            startDestination = startDestination,
            modifier = Modifier.weight(1f)
        ) {
            // Feature graphs...
        }
        
        if (shouldShowBottomNav) {
            BottomNavBar(navController)
        }
    }
}
```

Note: `currentRoute` is a serialized string. For cleaner route matching, consider a shared `RouteObserver` that's updated by each feature as needed.
