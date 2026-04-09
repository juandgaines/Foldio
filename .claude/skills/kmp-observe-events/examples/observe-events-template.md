# ObserveAsEvents — Full Implementation

## Part A: ObserveAsEvents Utility

Lives in `core/presentation/src/commonMain/kotlin/com/yourcompany/core/presentation/util/ObserveAsEvents.kt`.

This is a **single shared file** used across all features. Create it once in `core:presentation`.

```kotlin
package com.yourcompany.core.presentation.util

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

/**
 * Collects a Flow of one-time events in a lifecycle-aware manner.
 *
 * - Only collects when the lifecycle is at least STARTED (screen visible)
 * - Uses Dispatchers.Main.immediate for synchronous event processing
 * - Each event is consumed exactly once (pair with Channel in ViewModel)
 *
 * @param flow The event flow to observe (typically ViewModel.events)
 * @param key1 Optional recomposition key (e.g., a screen ID)
 * @param key2 Optional second recomposition key
 * @param onEvent Callback invoked for each event — handle navigation, snackbars, etc.
 */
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

**Why `Dispatchers.Main.immediate`?** Without it, events are dispatched to the next frame via `Dispatchers.Main`, which can cause visual glitches (e.g., a brief flash before navigation). `.immediate` processes the event synchronously if already on the main thread.

**Why `repeatOnLifecycle(STARTED)`?** Prevents events from being collected when the screen is in the background. Without this, a navigation event could fire while the screen is not visible, causing crashes or unexpected behavior.

---

## Part B: Event Sealed Interface

Each screen defines its own Event sealed interface. Events carry only the data the UI needs to act on — no domain models, no raw exceptions.

### Simple Event — Navigation Only

```kotlin
// auth/presentation/login/LoginEvent.kt
package com.yourcompany.auth.presentation.login

sealed interface LoginEvent {
    data object LoginSuccess : LoginEvent
}
```

### Event with Error Messages

```kotlin
// chat/presentation/chat_list/ChatListEvent.kt
package com.yourcompany.chat.presentation.chat_list

import com.yourcompany.core.presentation.util.UiText

sealed interface ChatListEvent {
    data object OnLogoutSuccess : ChatListEvent
    data class OnLogoutError(val error: UiText) : ChatListEvent
}
```

### Event with Multiple Types

```kotlin
// chat/presentation/chat_detail/ChatDetailEvent.kt
package com.yourcompany.chat.presentation.chat_detail

import com.yourcompany.core.presentation.util.UiText

sealed interface ChatDetailEvent {
    data object OnChatLeft : ChatDetailEvent
    data object OnNewMessage : ChatDetailEvent
    data class OnError(val error: UiText) : ChatDetailEvent
}
```

### Event with Payload

```kotlin
// files/presentation/file_upload/FileUploadEvent.kt
package com.yourcompany.files.presentation.file_upload

import com.yourcompany.core.presentation.util.UiText

sealed interface FileUploadEvent {
    data class UploadComplete(val fileUrl: String) : FileUploadEvent
    data class UploadFailed(val error: UiText) : FileUploadEvent
    data class ShareFile(val url: String, val fileName: String) : FileUploadEvent
}
```

---

## Part C: ViewModel — Channel Setup and Event Emission

### Pattern: Channel + receiveAsFlow

Every ViewModel that emits events follows the same two-line setup:

```kotlin
private val eventChannel = Channel<MyScreenEvent>()
val events = eventChannel.receiveAsFlow()
```

### Full ViewModel Example — Login

```kotlin
// auth/presentation/login/LoginViewModel.kt
package com.yourcompany.auth.presentation.login

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yourcompany.core.domain.auth.AuthService
import com.yourcompany.core.domain.auth.SessionStorage
import com.yourcompany.core.domain.util.onFailure
import com.yourcompany.core.domain.util.onSuccess
import com.yourcompany.core.presentation.util.toUiText
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class LoginViewModel(
    private val authService: AuthService,
    private val sessionStorage: SessionStorage
) : ViewModel() {

    // --- Events (one-shot) ---
    private val eventChannel = Channel<LoginEvent>()
    val events = eventChannel.receiveAsFlow()

    // --- State (continuous) ---
    private val _state = MutableStateFlow(LoginState())
    val state = _state
        .onStart { /* initial load if needed */ }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), LoginState())

    // --- Actions ---
    fun onAction(action: LoginAction) {
        when (action) {
            is LoginAction.OnEmailChange -> {
                _state.update { it.copy(email = action.email) }
            }
            is LoginAction.OnPasswordChange -> {
                _state.update { it.copy(password = action.password) }
            }
            LoginAction.OnLoginClick -> login()
            else -> Unit // Navigation-only actions handled in Root
        }
    }

    private fun login() {
        viewModelScope.launch {
            _state.update { it.copy(isLoggingIn = true) }

            authService
                .login(
                    email = state.value.email,
                    password = state.value.password
                )
                .onSuccess { authInfo ->
                    sessionStorage.set(authInfo)
                    _state.update { it.copy(isLoggingIn = false) }

                    // One-time event: navigate away
                    eventChannel.send(LoginEvent.LoginSuccess)
                }
                .onFailure { error ->
                    _state.update {
                        it.copy(
                            isLoggingIn = false,
                            errorMessage = error.toUiText()
                        )
                    }
                }
        }
    }
}
```

### Full ViewModel Example — ChatList (Multiple Event Types)

```kotlin
// chat/presentation/chat_list/ChatListViewModel.kt
package com.yourcompany.chat.presentation.chat_list

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yourcompany.core.domain.auth.AuthService
import com.yourcompany.core.domain.auth.SessionStorage
import com.yourcompany.core.domain.util.onFailure
import com.yourcompany.core.domain.util.onSuccess
import com.yourcompany.core.presentation.util.toUiText
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class ChatListViewModel(
    private val repository: ChatRepository,
    private val sessionStorage: SessionStorage,
    private val authService: AuthService
) : ViewModel() {

    private val eventChannel = Channel<ChatListEvent>()
    val events = eventChannel.receiveAsFlow()

    private val _state = MutableStateFlow(ChatListState())
    // ... state setup ...

    fun onAction(action: ChatListAction) {
        when (action) {
            ChatListAction.OnLogoutConfirm -> logout()
            else -> Unit
        }
    }

    private fun logout() {
        _state.update { it.copy(showLogoutConfirmation = false) }

        viewModelScope.launch {
            authService
                .logout()
                .onSuccess {
                    sessionStorage.set(null)
                    repository.deleteAllChats()

                    // Success event → Root navigates to login
                    eventChannel.send(ChatListEvent.OnLogoutSuccess)
                }
                .onFailure { error ->
                    // Error event → Root shows snackbar
                    eventChannel.send(
                        ChatListEvent.OnLogoutError(error.toUiText())
                    )
                }
        }
    }
}
```

### Full ViewModel Example — ChatDetail (Events from Flow Observation)

Events can also be sent from reactive flow observations, not just user-triggered actions:

```kotlin
// chat/presentation/chat_detail/ChatDetailViewModel.kt (excerpt)

class ChatDetailViewModel(
    private val messageRepository: MessageRepository
) : ViewModel() {

    private val eventChannel = Channel<ChatDetailEvent>()
    val events = eventChannel.receiveAsFlow()

    // Send event from a flow observation (new messages arriving)
    private fun observeNewMessages() {
        messageRepository.observeMessages(chatId)
            .onEach { messages ->
                val hasNewMessage = /* check if newest message changed */
                if (hasNewMessage && isNearBottom) {
                    eventChannel.send(ChatDetailEvent.OnNewMessage)
                }
            }
            .launchIn(viewModelScope)
    }

    // Send event from a user action
    private fun deleteMessage(messageId: String) {
        viewModelScope.launch {
            messageRepository
                .deleteMessage(messageId)
                .onFailure { error ->
                    eventChannel.send(ChatDetailEvent.OnError(error.toUiText()))
                }
        }
    }

    private fun leaveChat() {
        viewModelScope.launch {
            repository
                .leaveChat(chatId)
                .onSuccess {
                    eventChannel.send(ChatDetailEvent.OnChatLeft)
                }
                .onFailure { error ->
                    eventChannel.send(ChatDetailEvent.OnError(error.toUiText()))
                }
        }
    }
}
```

---

## Part D: Root Composable — Collecting Events

Events are always collected in the **Root** composable (the stateful wrapper), never in the stateless Screen composable. The Root uses `ObserveAsEvents` to wire events to side effects.

### Pattern: Navigation Event

```kotlin
// auth/presentation/login/LoginScreen.kt
@Composable
fun LoginRoot(
    viewModel: LoginViewModel = koinViewModel(),
    onLoginSuccess: () -> Unit,
    onForgotPasswordClick: () -> Unit,
    onCreateAccountClick: () -> Unit
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    // Collect one-time events
    ObserveAsEvents(viewModel.events) { event ->
        when (event) {
            LoginEvent.LoginSuccess -> onLoginSuccess()
        }
    }

    // Stateless screen — no ViewModel reference
    LoginScreen(
        state = state,
        onAction = { action ->
            // Navigation-only actions handled here in Root
            when (action) {
                LoginAction.OnForgotPasswordClick -> onForgotPasswordClick()
                LoginAction.OnSignUpClick -> onCreateAccountClick()
                else -> Unit
            }
            viewModel.onAction(action)
        }
    )
}
```

### Pattern: Snackbar Event

```kotlin
// chat/presentation/chat_list/ChatListScreen.kt
@Composable
fun ChatListRoot(
    onSuccessfulLogout: () -> Unit,
    onChatClick: (String?) -> Unit,
    viewModel: ChatListViewModel = koinViewModel()
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    ObserveAsEvents(viewModel.events) { event ->
        when (event) {
            ChatListEvent.OnLogoutSuccess -> onSuccessfulLogout()
            is ChatListEvent.OnLogoutError -> {
                scope.launch {
                    snackbarHostState.showSnackbar(
                        message = event.error.asStringAsync()
                    )
                }
            }
        }
    }

    ChatListScreen(
        state = state,
        onAction = { action ->
            when (action) {
                is ChatListAction.OnSelectChat -> onChatClick(action.chatId)
                else -> Unit
            }
            viewModel.onAction(action)
        },
        snackbarHostState = snackbarHostState
    )
}
```

### Pattern: Scroll + Navigation + Error Events

```kotlin
// chat/presentation/chat_detail/ChatDetailScreen.kt
@Composable
fun ChatDetailRoot(
    chatId: String?,
    onBack: () -> Unit,
    onChatMembersClick: () -> Unit,
    viewModel: ChatDetailViewModel = koinViewModel()
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbarState = remember { SnackbarHostState() }
    val messageListState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    ObserveAsEvents(viewModel.events) { event ->
        when (event) {
            // Navigation event
            ChatDetailEvent.OnChatLeft -> onBack()

            // Scroll event
            ChatDetailEvent.OnNewMessage -> {
                scope.launch {
                    messageListState.animateScrollToItem(0)
                }
            }

            // Error event → snackbar
            is ChatDetailEvent.OnError -> {
                scope.launch {
                    snackbarState.showSnackbar(
                        event.error.asStringAsync()
                    )
                }
            }
        }
    }

    ChatDetailScreen(
        state = state,
        messageListState = messageListState,
        snackbarState = snackbarState,
        onAction = { action ->
            when (action) {
                ChatDetailAction.OnBackClick -> onBack()
                ChatDetailAction.OnChatMembersClick -> onChatMembersClick()
                else -> Unit
            }
            viewModel.onAction(action)
        }
    )
}
```

---

## Part E: Using the key Parameters

The `key1` and `key2` parameters restart the `LaunchedEffect` when they change. Use them when the same composable instance needs to re-subscribe to a different flow source:

```kotlin
// When the screen identity changes (e.g., detail screen showing different items)
@Composable
fun DetailRoot(
    itemId: String,
    viewModel: DetailViewModel = koinViewModel()
) {
    // Restart event collection when itemId changes
    ObserveAsEvents(
        flow = viewModel.events,
        key1 = itemId
    ) { event ->
        when (event) {
            // ...
        }
    }
}
```

Most screens don't need keys — the default `null` values work for standard screen lifecycles.

---

## Summary

| Step | Where | What |
|---|---|---|
| 1. Create utility | `core/presentation/util/ObserveAsEvents.kt` | One shared composable, created once |
| 2. Define events | `<name>/presentation/<screen>/<Screen>Event.kt` | Sealed interface per screen |
| 3. Set up channel | `<Screen>ViewModel.kt` | `Channel<Event>()` + `.receiveAsFlow()` |
| 4. Send events | `<Screen>ViewModel.kt` | `eventChannel.send(Event)` inside `viewModelScope.launch` |
| 5. Collect events | `<Screen>Screen.kt` (Root only) | `ObserveAsEvents(viewModel.events) { ... }` |
| 6. Handle events | Root composable | Navigation callbacks, snackbar, scroll, etc. |
