---
name: kmp-observe-events
description: Process one-time UI events (navigation, snackbars, scroll commands) using the ObserveAsEvents utility with Channel + receiveAsFlow in ViewModels. Use when emitting one-shot events from a ViewModel, handling navigation triggers, showing snackbars from ViewModel logic, or wiring event-driven side effects in Compose Multiplatform screens.
---

# KMP One-Time UI Events (ObserveAsEvents)

One-time events are signals that should be consumed **exactly once** by the UI — navigation, snackbar messages, scroll commands, focus requests. They are distinct from UI state (which is continuous and re-emitted on recomposition).

## Why Not StateFlow for Events?

`StateFlow` replays the latest value to new collectors. If you put a navigation event in StateFlow, it re-triggers on configuration change or recomposition. `Channel` + `receiveAsFlow()` ensures each event is delivered exactly once.

## Architecture

```
ViewModel                          Root Composable
┌──────────────────────┐           ┌──────────────────────────┐
│ Channel<Event>()     │──send()──▶│ ObserveAsEvents(events)  │
│ .receiveAsFlow()     │           │   when(event) {          │
│                      │           │     Navigate → callback() │
│ viewModelScope.launch│           │     Error → snackbar()   │
│   eventChannel.send()│           │   }                      │
└──────────────────────┘           └──────────────────────────┘
```

## Key Components

| Component | Location | Role |
|---|---|---|
| `ObserveAsEvents` | `core/presentation/util/` | Lifecycle-aware composable that collects a Flow and invokes a callback per event |
| `Channel<Event>` | ViewModel | Buffered channel for sending one-shot events |
| `.receiveAsFlow()` | ViewModel | Converts Channel to Flow for collection |
| Event sealed interface | `<name>/presentation/<screen>/` | Defines all possible one-time events for a screen |

## Event vs Action vs State

| Concept | Direction | Delivery | Examples |
|---|---|---|---|
| **Action** | UI → ViewModel | Immediate function call | Button click, text input, toggle |
| **State** | ViewModel → UI | Continuous (StateFlow, replayable) | Loading flag, list items, form values |
| **Event** | ViewModel → UI | One-shot (Channel, consumed once) | Navigate, show snackbar, scroll to item, focus field |

**Rule of thumb:** If the UI should react to it *once* and forget, it's an Event. If the UI should reflect it *continuously*, it's State.

## ObserveAsEvents Implementation

The utility is lifecycle-aware — it only collects events when the screen is in the STARTED state (visible). Uses `Dispatchers.Main.immediate` to process events synchronously on the main thread, avoiding frame delays.

```kotlin
@Composable
fun <T> ObserveAsEvents(
    flow: Flow<T>,
    key1: Any? = null,
    key2: Any? = null,
    onEvent: suspend (T) -> Unit
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(lifecycleOwner, key1, key2) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            withContext(Dispatchers.Main.immediate) {
                flow.collect(onEvent)
            }
        }
    }
}
```

## Common Event Patterns

- **Navigation** — `NavigateToDetail(id)`, `NavigateBack`, `NavigateToLogin`
- **Snackbar / Toast** — `ShowError(error: UiText)`, `ShowSuccess(message: UiText)`
- **Scroll** — `ScrollToTop`, `ScrollToItem(index)`
- **Focus** — `RequestFocus(field)`, `ClearFocus`
- **External** — `OpenBrowser(url)`, `ShareContent(text)`

## Key Design Rules

- ✓ Use `Channel<Event>()` (default RENDEZVOUS) in ViewModel — one event at a time
- ✓ Expose as `val events = eventChannel.receiveAsFlow()` (read-only Flow)
- ✓ Send events inside `viewModelScope.launch { }` with `eventChannel.send()`
- ✓ Collect with `ObserveAsEvents` in the Root composable only (not the stateless Screen)
- ✓ Handle navigation events by invoking lambda callbacks passed from NavigationRoot
- ✓ Convert errors to `UiText` before sending as events (ViewModel responsibility)
- ✗ Do NOT use `SharedFlow(replay=1)` for events — replay causes duplicate delivery
- ✗ Do NOT put events in `StateFlow` — they re-trigger on recomposition
- ✗ Do NOT collect events in the stateless Screen composable — only in Root
- ✗ Do NOT call `eventChannel.send()` outside a coroutine scope

## Directory Structure

```
core/
  presentation/
    util/
      ObserveAsEvents.kt         # Shared utility (one file, all projects)
<name>/
  presentation/
    <screen>/
      <Screen>Event.kt           # Sealed interface defining events
      <Screen>ViewModel.kt       # Channel + send logic
      <Screen>Screen.kt          # Root collects via ObserveAsEvents
```

## See Also

- **examples/observe-events-template.md** — ObserveAsEvents utility, Event definitions, ViewModel patterns, Root composable wiring
- **kmp-screen** skill — Full MVVM screen pattern (Action, State, Event, ViewModel, Screen)
- **kmp-error-handling** skill — `DataError.toUiText()` for converting errors before sending as events
- **kmp-navigation** skill — Navigation callbacks that events trigger
- **kmp-design-system** skill — Snackbar scaffolds that display event-driven messages
