---
name: kmp-design-system
description: Shared Compose UI components, Material3 theming, and design tokens. Use when building buttons, text fields, dialogs, screen wrappers, chat UI, or theming in Android or Compose Multiplatform.
---

# KMP Design System

A shared design system in `core:designsystem` provides reusable Compose UI components, theme configuration, and consistent styling across Android, iOS, and Desktop.

## Quick Start

Load only the example file relevant to your current task:

| Category | File | Use When |
|---|---|---|
| **Buttons** | `examples/buttons.md` | Building sign-in, confirmation, or action buttons |
| **Text Input** | `examples/text-fields.md` | Creating forms, login screens, search fields |
| **Screen Wrappers** | `examples/screen-wrappers.md` | Building new screens with scaffolds and layouts |
| **Chat UI** | `examples/chat-components.md` | Building message bubbles, avatars, typing indicators |
| **Dialogs & Menus** | `examples/dialogs-menus.md` | Building modals, confirmations, FABs, dropdowns |
| **Theming** | `examples/theming.md` | Working with colors, dark/light mode, Material3 |

Each component is **stateless** — receives state and callbacks, no ViewModel references. Components live in `core/designsystem/src/commonMain/kotlin/com/plcoding/core/designsystem/components/`.

## Core Patterns

### Stateless Components

All design system components are pure composables that receive state and callbacks:

```kotlin
@Composable
fun MyComponentRoot(
    viewModel: MyViewModel = koinViewModel(),
    onNavigate: () -> Unit
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    MyComponent(state = state, onAction = viewModel::onAction)
}

@Composable
fun MyComponent(state: MyState, onAction: (MyAction) -> Unit) {
    ChirpButton(
        text = "Click me",
        onClick = { onAction(MyAction.ButtonClicked) }
    )
}
```

### Material3 Colors

Access colors automatically adapted to light/dark theme:

```kotlin
@Composable
fun MyComponent() {
    val primaryColor = MaterialTheme.colorScheme.primary
    val customColor = MaterialTheme.colorScheme.extended.accentBrand

    Text("Hello", color = primaryColor)
}
```

## Adaptive Layouts

Use `ListDetailPaneScaffold` from Material3 Adaptive for responsive UI:

- **Phone:** List or detail (single pane, navigation)
- **Tablet/Desktop:** List + detail (dual pane, side-by-side)
- **Foldable:** Spans fold, detects device posture

Automatically handles layout transitions and navigation state.

## Guidelines

- **No ad-hoc styling** — use design system components
- **Reusable states** — extract state management to ViewModels
- **Light + dark themes** — all colors auto-adapt via Material3
- **Accessibility** — include text labels, semantic roles, contrast ratios
- **Type-safe tokens** — define semantic colors (error, success, warning) vs raw RGB

## Related Skills

- **kmp-screen** — MVVM screen patterns, state/action/event management
- **CLAUDE.md in repository** — architecture guide, build commands, full module reference
