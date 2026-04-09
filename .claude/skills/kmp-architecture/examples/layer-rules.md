# Layer Rules — What Goes Where

## Domain Layer

The innermost layer. Pure Kotlin, no platform or framework dependencies.

### Contains
- **Service interfaces** — Contracts for network/data operations (e.g., `AuthService`, `FileService`)
- **Repository interfaces** — Contracts for local data access (e.g., `ChatRepository`)
- **Domain models** — Core business objects (e.g., `User`, `File`, `Folder`)
- **Use cases** — Optional, for complex orchestration spanning multiple services
- **Validation logic** — Pure business rules (e.g., `EmailValidator`)

### Allowed dependencies
- `core:domain` (Result type, DataError, DispatcherProvider interface)
- Kotlin stdlib, kotlinx.coroutines, kotlinx.serialization (for model annotations only)

### Forbidden
- Ktor, Room, Android SDK, iOS APIs, Compose, Koin
- Any `actual` implementation — domain is pure `commonMain`
- DTOs, entities, or any data-layer class

### Return types
- Always `Result<T, DataError>` from the custom Result type
- Never throw exceptions across the boundary — wrap in Result

### Example

```kotlin
// feature/auth/domain/auth/AuthService.kt
interface AuthService {
    suspend fun login(email: String, password: String): Result<AuthToken, DataError.Remote>
    suspend fun register(name: String, email: String, password: String): Result<AuthToken, DataError.Remote>
    suspend fun logout(): Result<Unit, DataError.Remote>
}
```

```kotlin
// feature/auth/domain/models/AuthToken.kt
data class AuthToken(
    val accessToken: String,
    val refreshToken: String,
    val expiresAt: Long
)
```

---

## Data Layer

Implements domain interfaces with concrete platform/network code.

### Contains
- **Ktor service implementations** — `KtorAuthService`, `KtorFileService`
- **DTOs** — `@Serializable` classes matching API JSON shapes
- **Mappers** — Extension functions: `Dto.toDomain()`, `Model.toDto()`
- **Repository implementations** — Room-backed local data access
- **Koin data module** — `singleOf(::KtorAuthService) bind AuthService::class`

### Allowed dependencies
- Feature domain (interfaces, models)
- `core:domain` (Result, DataError)
- `core:data` (HttpClient extensions, safeCall, SessionStorage)
- `core:database` (AppDatabase access, if needed)
- Ktor, kotlinx.serialization, Koin

### Forbidden
- Compose, Navigation, ViewModel, Lifecycle
- Directly referencing presentation layer classes
- Exposing DTOs outside the data layer — always map to domain models

### Platform source sets
- `commonMain` — Ktor service implementations, DTOs, mappers
- `jvmCommonMain` — Shared Android + Desktop code (e.g., OkHttp engine)
- `androidMain` — Android-specific implementations (WorkManager, Keystore)
- `iosMain` — iOS-specific implementations (BGTaskScheduler, Keychain)

### Example

```kotlin
// feature/auth/data/auth/KtorAuthService.kt
class KtorAuthService(
    private val httpClient: HttpClient
) : AuthService {

    override suspend fun login(
        email: String,
        password: String
    ): Result<AuthToken, DataError.Remote> {
        return httpClient.post<LoginRequestDto, LoginResponseDto>(
            route = "/auth/login",
            body = LoginRequestDto(email, password)
        ).map { it.toDomain() }
    }
}
```

```kotlin
// feature/auth/data/dto/LoginRequestDto.kt
@Serializable
data class LoginRequestDto(
    val email: String,
    val password: String
)

@Serializable
data class LoginResponseDto(
    @SerialName("access_token") val accessToken: String,
    @SerialName("refresh_token") val refreshToken: String,
    @SerialName("expires_at") val expiresAt: Long
)
```

```kotlin
// feature/auth/data/mappers/AuthMappers.kt
fun LoginResponseDto.toDomain(): AuthToken = AuthToken(
    accessToken = accessToken,
    refreshToken = refreshToken,
    expiresAt = expiresAt
)
```

---

## Presentation Layer

UI and state management. Consumes domain interfaces through DI.

### Contains
- **Screens** — Compose UI (Root + stateless Screen split)
- **ViewModels** — State management, business logic orchestration
- **State** — `data class` with all UI state fields and defaults
- **Action** — `sealed interface` for user interactions
- **Event** — `sealed interface` for one-time signals (navigate, snackbar)
- **UI models** — Presentation-specific models (e.g., `FileUiModel`, `ChatListItem`)
- **Navigation routes** — `@Serializable` route definitions + NavGraphBuilder extensions
- **Koin presentation module** — `viewModelOf(::LoginViewModel)`

### Allowed dependencies
- Feature domain (interfaces, models — consumed via DI)
- `core:presentation` (UiText, DataError extensions)
- `core:designsystem` (UI components, theme)
- Compose, Navigation, Lifecycle, Koin

### Forbidden
- Ktor, Room, HttpClient, DTOs, entities
- Direct data layer imports — only domain interfaces through DI
- Hardcoded strings — use `UiText.Resource(Res.string.xxx)` or `UiText.DynamicString`

### ViewModel rules
- State via `MutableStateFlow` → `.stateIn(viewModelScope, WhileSubscribed(5_000L), initial)`
- Events via `Channel<Event>` → `.receiveAsFlow()`
- Collect with `collectAsStateWithLifecycle`, NOT `collectAsState`
- Navigation-only actions handled in Root with `else -> Unit` in ViewModel
- Inject `DispatcherProvider` for background work

### Example

```kotlin
// feature/auth/presentation/login/LoginViewModel.kt
class LoginViewModel(
    private val authService: AuthService,  // Domain interface, injected by Koin
    private val dispatchers: DispatcherProvider
) : ViewModel() {

    private val _state = MutableStateFlow(LoginState())
    val state = _state
        .onStart { /* initial load if needed */ }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), LoginState())

    private val _events = Channel<LoginEvent>()
    val events = _events.receiveAsFlow()

    fun onAction(action: LoginAction) {
        when (action) {
            is LoginAction.OnLoginClick -> login()
            else -> Unit // Navigation-only actions handled in Root
        }
    }
}
```

---

## Database Layer

Room entities and DAOs that contribute to the shared AppDatabase.

### Contains
- **Entities** — `@Entity` annotated data classes
- **DAOs** — `@Dao` interfaces with Room queries
- **Koin database module** — Provides DAOs from the shared AppDatabase

### Allowed dependencies
- Feature domain (models, for mapping)
- `core:domain` (Result type)
- `core:database` (AppDatabase)
- Room, Koin

### Forbidden
- Ktor, Compose, Navigation, ViewModel
- Entities should NOT be used outside this layer — always map to domain models

### Key rule: ONE shared database
All features contribute entities to a single `AppDatabase` in `core:database`. Each feature's database module registers its DAOs via Koin.

### Example

```kotlin
// feature/auth/database/entities/UserEntity.kt
@Entity(tableName = "users")
data class UserEntity(
    @PrimaryKey val id: String,
    val name: String,
    val email: String,
    @ColumnInfo(name = "created_at") val createdAt: Long
)

// feature/auth/database/dao/UserDao.kt
@Dao
interface UserDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertUser(user: UserEntity)

    @Query("SELECT * FROM users WHERE id = :userId")
    suspend fun getUserById(userId: String): UserEntity?
}
```

---

## Cross-Layer Communication

```
User taps button
    ↓
Screen calls onAction(LoginAction.OnLoginClick)
    ↓
ViewModel receives Action, calls authService.login()     ← domain interface
    ↓
Koin resolves KtorAuthService (data layer)               ← DI bridge
    ↓
KtorAuthService calls Ktor HTTP, maps DTO → domain model
    ↓
Result<AuthToken, DataError.Remote> flows back to ViewModel
    ↓
ViewModel updates State or sends Event
    ↓
Screen recomposes / Root handles navigation event
```

The presentation layer **never knows** that Ktor, Room, or any specific technology is behind the domain interface. Swap implementations without touching UI code.
