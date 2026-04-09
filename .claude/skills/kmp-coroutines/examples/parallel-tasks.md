# Parallel Tasks — supervisorScope, coroutineScope, async/Deferred

When you need to run multiple tasks concurrently, choose the right scope based on how failures should propagate.

## Decision: coroutineScope vs supervisorScope

```
                  Task A fails
                       │
        ┌──────────────┼──────────────┐
        ▼                             ▼
  coroutineScope                supervisorScope
  Task B CANCELLED              Task B CONTINUES
  Task C CANCELLED              Task C CONTINUES
  Parent gets exception         Each await() handles own error
```

| | `coroutineScope` | `supervisorScope` |
|---|---|---|
| On child failure | All siblings cancelled | Other siblings continue |
| Use case | All-or-nothing (both results needed) | Best-effort (partial results OK) |
| Error surfaces at | The scope itself throws | Each `await()` call throws |
| Example | Fetch user profile + settings (need both) | Transform N chat items in parallel |

---

## Pattern 1: supervisorScope — Independent Parallel Tasks

When each task is independent and partial results are acceptable:

```kotlin
// Transform chat participants in parallel — if one fails, others still complete
suspend fun enrichChats(
    chats: List<ChatWithParticipants>
): List<Chat> = supervisorScope {
    chats
        .map { chatWithParticipants ->
            async {
                ChatWithParticipants(
                    chat = chatWithParticipants.chat,
                    participants = chatWithParticipants
                        .participants
                        .onlyActive(chatWithParticipants.chat.chatId),
                    lastMessage = chatWithParticipants.lastMessage
                )
            }
        }
        .awaitAll()
        .map { it.toDomain() }
}
```

---

## Pattern 2: coroutineScope — All-or-Nothing Tasks

When ALL results are needed and a single failure means the whole operation fails:

```kotlin
// Need both user profile AND preferences — useless without both
suspend fun loadUserData(userId: String): UserData = coroutineScope {
    val profileDeferred = async { userRepository.getProfile(userId) }
    val preferencesDeferred = async { settingsRepository.getPreferences(userId) }

    // If either fails, both are cancelled and the exception propagates
    val profile = profileDeferred.await()
    val preferences = preferencesDeferred.await()

    UserData(profile = profile, preferences = preferences)
}
```

---

## Pattern 3: supervisorScope with Error Handling Per Task

When you want to collect results and errors separately:

```kotlin
suspend fun syncAllItems(
    items: List<SyncItem>
): SyncReport = supervisorScope {
    val results = items.map { item ->
        async {
            try {
                repository.sync(item)
                SyncResult.Success(item.id)
            } catch (e: Exception) {
                coroutineContext.ensureActive()
                SyncResult.Failed(item.id, e.message ?: "Unknown error")
            }
        }
    }.awaitAll()

    SyncReport(
        succeeded = results.filterIsInstance<SyncResult.Success>(),
        failed = results.filterIsInstance<SyncResult.Failed>()
    )
}
```

---

## Pattern 4: Deferred with Timeout

Combine async with timeout for tasks that might hang:

```kotlin
suspend fun fetchWithFallback(itemId: String): Item = coroutineScope {
    val networkDeferred = async {
        withTimeoutOrNull(5.seconds) {
            api.fetchItem(itemId)
        }
    }
    val cacheDeferred = async {
        database.getItem(itemId)
    }

    // Try network first, fall back to cache
    networkDeferred.await() ?: cacheDeferred.await()
        ?: throw ItemNotFoundException(itemId)
}
```

---

## Pattern 5: Limiting Parallelism with Semaphore

When you need parallel work but want to limit concurrency (e.g., upload max 3 chunks at once):

```kotlin
suspend fun uploadChunks(
    chunks: List<Chunk>,
    maxConcurrency: Int = 3
): List<UploadResult> {
    val semaphore = Semaphore(maxConcurrency)

    return supervisorScope {
        chunks.map { chunk ->
            async {
                semaphore.withPermit {
                    uploadService.uploadChunk(chunk)
                }
            }
        }.awaitAll()
    }
}
```

---

## Pattern 6: Application-Scoped CoroutineScope

For work that should outlive any single screen (e.g., background sync):

```kotlin
// Koin module — provides a long-lived scope
val appModule = module {
    single {
        CoroutineScope(SupervisorJob() + Dispatchers.Default)
    }
}

// Usage — inject and launch work that survives screen changes
class SyncManager(
    private val applicationScope: CoroutineScope,
    private val repository: SyncRepository
) {
    fun startPeriodicSync() {
        applicationScope.launch {
            while (isActive) {
                repository.syncPendingChanges()
                delay(5.minutes)
            }
        }
    }
}
```

`SupervisorJob()` ensures that if one launched coroutine fails, it doesn't cancel the entire application scope.

---

## Pattern 7: coroutineScope in ViewModel for Grouped Work

When a ViewModel action triggers multiple operations that should succeed or fail together:

```kotlin
class ProfileViewModel(
    private val userRepository: UserRepository,
    private val imageRepository: ImageRepository
) : ViewModel() {

    fun onAction(action: ProfileAction) {
        when (action) {
            is ProfileAction.OnSaveProfile -> saveProfile(action)
            else -> Unit
        }
    }

    private fun saveProfile(action: ProfileAction.OnSaveProfile) {
        viewModelScope.launch {
            _state.update { it.copy(isSaving = true) }

            try {
                // Both must succeed — if image upload fails, don't save profile
                coroutineScope {
                    val imageUrl = action.newImage?.let {
                        async { imageRepository.upload(it) }
                    }

                    val profileDeferred = async {
                        userRepository.updateProfile(
                            name = action.name,
                            imageUrl = imageUrl?.await()
                        )
                    }

                    profileDeferred.await()
                }

                eventChannel.send(ProfileEvent.SaveSuccess)
            } catch (e: Exception) {
                coroutineContext.ensureActive()
                eventChannel.send(ProfileEvent.SaveError(e.toUiText()))
            } finally {
                _state.update { it.copy(isSaving = false) }
            }
        }
    }
}
```

---

## Anti-Patterns

```kotlin
// ❌ WRONG — launch inside launch without scope (fire and forget, no error handling)
viewModelScope.launch {
    launch { taskA() }  // Errors silently swallowed
    launch { taskB() }
}

// ✅ CORRECT — use coroutineScope/supervisorScope for structured grouping
viewModelScope.launch {
    supervisorScope {
        val a = async { taskA() }
        val b = async { taskB() }
        // Results or errors are handled at await()
    }
}

// ❌ WRONG — sequential when parallel is possible
val users = api.getUsers()      // Waits...
val settings = api.getSettings() // Then waits...

// ✅ CORRECT — parallel when tasks are independent
coroutineScope {
    val users = async { api.getUsers() }
    val settings = async { api.getSettings() }
    // Both run concurrently, total time = max(users, settings)
    Pair(users.await(), settings.await())
}
```

---

## Summary

| Need | Pattern |
|---|---|
| All tasks must succeed | `coroutineScope { async { } }` |
| Tasks are independent, partial OK | `supervisorScope { async { } }` |
| Wait for all results | `.awaitAll()` |
| Limit concurrency | `Semaphore(n).withPermit { }` |
| Outlive screens | `CoroutineScope(SupervisorJob())` via Koin |
| Add timeout | `withTimeoutOrNull(duration) { }` |
