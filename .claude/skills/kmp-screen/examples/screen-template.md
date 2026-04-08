# Screen Template — Full 5-File Set

## 1. State

```kotlin
package com.<yourcompany>.<feature>.presentation.<screen_name>

import com.<yourcompany>.core.presentation.util.UiText

data class <Screen>State(
    val isLoading: Boolean = false,
    val error: UiText? = null,
    // Add screen-specific fields with defaults
)
```

## 2. Action

```kotlin
package com.<yourcompany>.<feature>.presentation.<screen_name>

sealed interface <Screen>Action {
    data class OnTextChange(val text: String): <Screen>Action
    data object OnSubmitClick: <Screen>Action
    data object OnBackClick: <Screen>Action  // Navigation-only
}
```

## 3. Event

```kotlin
package com.<yourcompany>.<feature>.presentation.<screen_name>

import com.<yourcompany>.core.presentation.util.UiText

sealed interface <Screen>Event {
    data object OnSuccess: <Screen>Event
    data class OnError(val error: UiText): <Screen>Event
}
```

## 4. ViewModel

```kotlin
package com.<yourcompany>.<feature>.presentation.<screen_name>

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

class <Screen>ViewModel(
    private val someService: SomeService
) : ViewModel() {

    private val eventChannel = Channel<<Screen>Event>()
    val events = eventChannel.receiveAsFlow()

    private val _state = MutableStateFlow(<Screen>State())
    val state = _state
        .onStart { loadInitialData() }
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5_000L),
            <Screen>State()
        )

    fun onAction(action: <Screen>Action) {
        when (action) {
            <Screen>Action.OnSubmitClick -> handleSubmit()
            else -> Unit  // Navigation actions handled in Root
        }
    }

    private fun loadInitialData() {
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true) }
            // Load data, handle Result
        }
    }

    private fun handleSubmit() {
        viewModelScope.launch {
            someService.doSomething()
                .onSuccess { eventChannel.send(<Screen>Event.OnSuccess) }
                .onFailure { error ->
                    _state.update { it.copy(error = error.toUiText()) }
                }
        }
    }
}
```

## 5. Screen (Root + Stateless)

```kotlin
package com.<yourcompany>.<feature>.presentation.<screen_name>

import androidx.compose.runtime.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.<yourcompany>.core.presentation.util.ObserveAsEvents
import org.koin.compose.viewmodel.koinViewModel

@Composable
fun <Screen>Root(
    viewModel: <Screen>ViewModel = koinViewModel(),
    onNavigateBack: () -> Unit
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    ObserveAsEvents(viewModel.events) { event ->
        when (event) {
            <Screen>Event.OnSuccess -> onNavigateBack()
            is <Screen>Event.OnError -> { /* Show snackbar */ }
        }
    }

    <Screen>Screen(
        state = state,
        onAction = viewModel::onAction
    )
}

@Composable
fun <Screen>Screen(
    state: <Screen>State,
    onAction: (<Screen>Action) -> Unit
) {
    // Use your design system scaffold as the screen wrapper
    // Pure UI — no ViewModel reference
}
```
