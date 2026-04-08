---
name: kmp-navigation
description: Set up type-safe Compose Navigation with @Serializable routes, NavGraphBuilder extensions, and deep links. Use when adding navigation, creating routes, or wiring screens in Android or Compose Multiplatform.
---

# KMP Navigation Setup

This skill uses Jetbrains Compose Navigation with `@Serializable` typed route objects. Each feature defines its own navigation graph (routes + graph builder) that gets wired into the central `NavigationRoot`.

## File Structure per Feature

```
<name>/presentation/navigation/
  <Name>GraphRoutes.kt    → Route definitions (sealed interface with @Serializable)
  <Name>Graph.kt          → NavGraphBuilder extension function (wires composables to routes)
```

Example for a chat feature:

```
chat/presentation/navigation/
  ChatGraphRoutes.kt
  ChatGraph.kt
```

## Navigation Conventions

| Aspect | Convention | Example |
|--------|-----------|---------|
| Route sealed interface | `<Feature>GraphRoutes` | `ChatGraphRoutes` |
| Graph root | Always `data object Graph` in sealed interface | `data object Graph : ChatGraphRoutes` |
| Screen route names | PascalCase with `Route` suffix | `ChatListRoute`, `ChatDetailRoute` |
| Route parameters | Use `data class` routes | `data class ChatDetailRoute(val id: String)` |
| Optional parameters | Add defaults to route fields | `data class SearchRoute(val query: String = "")` |
| Parameter retrieval | Use `backStackEntry.toRoute<T>()` for type-safe extraction | `val route = backStackEntry.toRoute<ChatDetailRoute>()` |
| Cross-feature navigation | Pass as lambda callbacks from `NavigationRoot` | `onNavigateToChat: (String) -> Unit` |
| Back navigation | Use `navController.navigateUp()` | Simple, handles back stack |
| Flow replacement | Use `popUpTo(Graph) { inclusive = true }` | Logout flow: go to auth, pop entire app graph |
| Deep links | Add `navDeepLink { uriPattern = "..." }` to `composable<>` | Deep link to detail from external source |

## Overview: 3 Steps to Add Navigation

1. **Define Routes** (`<Name>GraphRoutes.kt`) — sealed interface with `@Serializable` route objects/classes
2. **Create Graph Builder** (`<Name>Graph.kt`) — NavGraphBuilder extension that wires Root composables to routes
3. **Wire into NavigationRoot** (`composeApp/.../NavigationRoot.kt`) — call feature graph from central navigation hub

## Type-Safe Parameter Retrieval

The key difference from older navigation approaches: **never use `arguments?.getString("id")`**. Instead, use `backStackEntry.toRoute<T>()` to extract parameters directly from the type-safe route.

### Pattern

```kotlin
composable<DetailRoute> { backStackEntry ->
    // Type-safe: access route properties directly
    val route = backStackEntry.toRoute<DetailRoute>()
    DetailScreenRoot(
        id = route.id,
        title = route.title  // Optional parameter with default
    )
}
```

### Why This Works

- `DetailRoute` is a `@Serializable` data class defining the route structure
- `backStackEntry.toRoute<DetailRoute>()` deserializes the back stack entry into a strongly-typed route object
- All parameters are typed — no casting, no "parameter not found" runtime errors
- Optional parameters with defaults are handled automatically

### Example: Multiple Parameters and Defaults

```kotlin
@Serializable
data class SearchRoute(
    val query: String,
    val category: String = "all",
    val sortBy: String = "relevance"
)

composable<SearchRoute> { backStackEntry ->
    val route = backStackEntry.toRoute<SearchRoute>()
    SearchScreenRoot(
        query = route.query,              // Required
        category = route.category,        // Optional with default
        sortBy = route.sortBy             // Optional with default
    )
}
```

## Related Skills

- **[kmp-screen](../kmp-screen/)** — Create individual screen composables (Root + UI) with ViewModel, State, Action, Event pattern
- **[kmp-feature-module](../kmp-feature-module/)** — Set up a complete feature module with data/domain/presentation layers

## File Examples

See the **examples/** folder for complete, runnable code:

- **[routes-definition.md](examples/routes-definition.md)** — `@Serializable` route patterns: data objects, data classes, optional parameters, complex types
- **[graph-builder.md](examples/graph-builder.md)** — NavGraphBuilder extension with multiple screens, type-safe parameter extraction, nested graphs, flow replacement
- **[navigation-root.md](examples/navigation-root.md)** — Central NavigationRoot composable, wiring multiple feature graphs, cross-feature navigation, deep links
