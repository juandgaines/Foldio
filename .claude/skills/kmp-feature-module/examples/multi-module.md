# Multi-Module KMP Feature Structure (Production Projects)

Complete guide for building features across separate Gradle modules with strict layer separation.

## Directory Structure

```
composeApp/                          → Shared Compose Multiplatform entry point
  src/commonMain/kotlin/
    com/plcoding/
      App.kt                         → Root composable
      di/
        InitKoin.kt                  → Assemble all Koin modules
      navigation/
        NavigationRoot.kt            → Wire all feature navigation graphs

androidApp/                          → Android app wrapper
  src/main/
    AndroidManifest.xml
    kotlin/com/plcoding/MainActivity.kt

iosApp/                              → iOS Xcode project

core/
  domain/                            → Shared Result type, DataError, common interfaces
    src/commonMain/kotlin/com/plcoding/core/domain/
      util/
        Result.kt
        DataError.kt
  data/                              → Ktor HttpClient, DataStore, platform networking
    src/commonMain/kotlin/com/plcoding/core/data/
      networking/
        HttpClientExt.kt
        HttpClientFactory.kt
      datastore/
        UserPreferences.kt
      platform/
        (platform-specific networking implementations)
  database/                          → Shared AppDatabase with all feature entities
    src/commonMain/kotlin/com/plcoding/core/database/
      AppDatabase.kt                 → @Database with all entities
      di/
        DatabaseModule.kt            → Provide AppDatabase
  presentation/                      → Shared UI utilities (UiText, Permissions)
    src/commonMain/kotlin/com/plcoding/core/presentation/
      util/
        UiText.kt
        DataErrorExt.kt              → Convert DataError → UiText
  designsystem/                      → Reusable Compose components, Material3 theme
    src/commonMain/kotlin/com/plcoding/core/designsystem/
      components/
        ChirpButton.kt
        ChirpTextField.kt
        ChirpSnackbarScaffold.kt
      theme/
        Theme.kt
        Color.kt

build-logic/                         → Gradle convention plugins
  src/main/kotlin/com/plcoding/convention/
    KmpLibraryConventionPlugin.kt
    CmpFeatureConventionPlugin.kt
    AndroidApplicationConventionPlugin.kt
    RoomConventionPlugin.kt

auth/                                → Feature: Authentication
  domain/
    src/commonMain/kotlin/com/plcoding/auth/domain/
      models/
        User.kt
        AuthState.kt
      auth/
        AuthService.kt               (interface)
        EmailValidator.kt            (validation logic)
      di/
        (usually empty unless expecting platform-specific implementations)
  data/
    src/commonMain/kotlin/com/plcoding/auth/data/
      dto/
        LoginRequestDto.kt
        LoginResponseDto.kt
        UserDto.kt
      mappers/
        UserMappers.kt               (ext: UserDto.toDomain(), User.toDto())
        AuthMappers.kt
      auth/
        KtorAuthService.kt           (HttpClient-based implementation)
      di/
        AuthDataModule.kt            (Koin module with singleOf(::KtorAuthService))
    src/jvmCommonMain/kotlin/com/plcoding/auth/data/
      (shared Android + Desktop networking code, if needed)
    src/androidMain/kotlin/com/plcoding/auth/data/
      (Android-only implementations, if needed)
    src/iosMain/kotlin/com/plcoding/auth/data/
      (iOS-only implementations, if needed)
  presentation/
    src/commonMain/kotlin/com/plcoding/auth/presentation/
      login/
        LoginScreen.kt
        LoginViewModel.kt
        LoginState.kt
        LoginAction.kt
        LoginEvent.kt
      register/
        RegisterScreen.kt
        RegisterViewModel.kt
        RegisterState.kt
        RegisterAction.kt
        RegisterEvent.kt
      forgot_password/
        ForgotPasswordScreen.kt
        (ViewModel, State, Action, Event...)
      model/
        LoginUiModel.kt
        ValidationErrorUiModel.kt
      di/
        AuthPresentationModule.kt    (Koin viewModelOf(::LoginViewModel), etc.)
      navigation/
        AuthGraphRoutes.kt           (@Serializable routes as sealed interface)
        AuthGraph.kt                 (NavGraphBuilder extension)
  database/
    (only if auth needs local storage)
    src/commonMain/kotlin/com/plcoding/auth/database/
      entities/
        UserEntity.kt
      dao/
        UserDao.kt
      di/
        AuthDatabaseModule.kt        (provide DAOs)

chat/                                → Feature: Chat
  domain/
    src/commonMain/kotlin/com/plcoding/chat/domain/
      models/
        Chat.kt
        ChatMessage.kt
        ChatParticipant.kt
      chat/
        ChatService.kt               (interface)
        ChatRepository.kt            (interface for local queries)
        MessageService.kt
  data/
    src/commonMain/kotlin/com/plcoding/chat/data/
      dto/
        ChatDto.kt
        ChatMessageDto.kt
        request/
          SendMessageRequest.kt
          CreateChatRequest.kt
        response/
          ChatListResponse.kt
      mappers/
        ChatMappers.kt
        MessageMappers.kt
      chat/
        KtorChatService.kt
        KtorMessageService.kt
        ChatRepositoryImpl.kt         (Room-based, implements ChatRepository)
      websocket/
        WebSocketManager.kt          (WebSocket message handling)
      di/
        ChatDataModule.kt
    src/jvmCommonMain/kotlin/com/plcoding/chat/data/
      websocket/
        (JVM-specific WebSocket setup)
    src/iosMain/kotlin/com/plcoding/chat/data/
      websocket/
        (iOS-specific networking, e.g., URLSession)
  presentation/
    src/commonMain/kotlin/com/plcoding/chat/presentation/
      chat_list/
        ChatListScreen.kt
        ChatListViewModel.kt
        ChatListState.kt
        ChatListAction.kt
        ChatListEvent.kt
      chat_detail/
        ChatDetailScreen.kt
        ChatDetailViewModel.kt
        ChatDetailState.kt
        ChatDetailAction.kt
        ChatDetailEvent.kt
      create_chat/
        CreateChatScreen.kt
        CreateChatViewModel.kt
        CreateChatState.kt
        CreateChatAction.kt
        CreateChatEvent.kt
      model/
        ChatUiModel.kt
        ChatMessageUiModel.kt
      di/
        ChatPresentationModule.kt
      navigation/
        ChatGraphRoutes.kt
        ChatGraph.kt
  database/
    src/commonMain/kotlin/com/plcoding/chat/database/
      entities/
        ChatEntity.kt
        ChatMessageEntity.kt
        ChatParticipantEntity.kt
      dao/
        ChatDao.kt
        ChatMessageDao.kt
      di/
        ChatDatabaseModule.kt

settings.gradle.kts                  → Module registration
gradle/libs.versions.toml             → Centralized dependency versions
build.gradle.kts                     → Root build configuration
```

## Build Files

### Feature Domain Layer: `auth/domain/build.gradle.kts`

```kotlin
plugins {
    alias(libs.plugins.com.plcoding.convention.kmp.library)
}

kotlin {
    sourceSets {
        commonMain.dependencies {
            implementation(projects.core.domain)
        }
    }
}
```

### Feature Data Layer: `auth/data/build.gradle.kts`

```kotlin
plugins {
    alias(libs.plugins.com.plcoding.convention.kmp.library)
}

kotlin {
    sourceSets {
        commonMain.dependencies {
            implementation(projects.core.domain)
            implementation(projects.core.data)
            implementation(projects.auth.domain)
            
            // If data layer accesses database:
            // implementation(projects.core.database)
            
            implementation(libs.bundles.koin.common)
            implementation(libs.bundles.ktor)
        }
        
        jvmCommonMain.dependencies {
            // JVM-specific networking (Android + Desktop)
            implementation(libs.ktor.client.okhttp)
        }
        
        iosMain.dependencies {
            // iOS-specific networking
            implementation(libs.ktor.client.darwin)
        }
    }
}
```

### Feature Presentation Layer: `auth/presentation/build.gradle.kts`

```kotlin
plugins {
    alias(libs.plugins.com.plcoding.convention.cmp.feature)
}

kotlin {
    sourceSets {
        commonMain.dependencies {
            implementation(projects.auth.domain)
            // Automatically includes from convention.cmp.feature:
            // - core:presentation
            // - core:designsystem
            // - Koin DI
            // - Navigation
            // - Lifecycle
        }
    }
}
```

### Feature Database Layer: `auth/database/build.gradle.kts`

```kotlin
plugins {
    alias(libs.plugins.com.plcoding.convention.kmp.library)
    alias(libs.plugins.com.plcoding.convention.room)
}

kotlin {
    sourceSets {
        commonMain.dependencies {
            implementation(projects.core.domain)
            implementation(projects.auth.domain)
        }
    }
}
```

### settings.gradle.kts Module Registration

```kotlin
pluginManagement {
    includeBuild("build-logic")
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "chirp"

// Core modules
include(":core:domain")
include(":core:data")
include(":core:database")
include(":core:presentation")
include(":core:designsystem")

// App entry points
include(":composeApp")
include(":androidApp")

// Feature: Auth
include(":auth:domain")
include(":auth:data")
include(":auth:presentation")

// Feature: Chat
include(":chat:domain")
include(":chat:data")
include(":chat:presentation")
include(":chat:database")

// Additional features...
include(":notifications:domain")
include(":notifications:data")
include(":notifications:presentation")
```

## Shared Database Pattern

The key difference in a multi-module setup is that **all feature entities live in one database**:

### core/database/src/commonMain/kotlin/com/plcoding/core/database/AppDatabase.kt

```kotlin
@Database(
    entities = [
        // Auth entities (if they exist)
        UserEntity::class,
        
        // Chat entities
        ChatEntity::class,
        ChatMessageEntity::class,
        ChatParticipantEntity::class,
        
        // Other feature entities...
    ],
    version = 1
)
abstract class AppDatabase : RoomDatabase() {
    // Chat DAOs (example)
    abstract fun chatDao(): ChatDao
    abstract fun chatMessageDao(): ChatMessageDao
    
    // Auth DAOs (example)
    abstract fun userDao(): UserDao
    
    // More DAOs as needed...
}
```

Each feature's database layer provides its own DAOs:

### chat/database/src/commonMain/kotlin/com/plcoding/chat/database/dao/ChatDao.kt

```kotlin
@Dao
interface ChatDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertChat(chat: ChatEntity)
    
    @Query("SELECT * FROM chats")
    suspend fun getAllChats(): List<ChatEntity>
    
    @Query("SELECT * FROM chats WHERE id = :chatId")
    suspend fun getChatById(chatId: String): ChatEntity?
}
```

And the Koin module registers it:

### chat/database/src/commonMain/kotlin/com/plcoding/chat/database/di/ChatDatabaseModule.kt

```kotlin
val chatDatabaseModule = module {
    single<ChatDao> { get<AppDatabase>().chatDao() }
    single<ChatMessageDao> { get<AppDatabase>().chatMessageDao() }
}
```

## Dependency Rules

```
Presentation
  ↓ depends on
  • Feature domain (models, service interfaces)
  • core:presentation (UiText, utilities)
  • core:designsystem (components, theme)
  • Koin, Navigation, Lifecycle (from convention plugin)

Data
  ↓ depends on
  • Feature domain (interfaces, models)
  • core:domain (Result, DataError)
  • core:data (HttpClient, DataStore)
  • core:database (AppDatabase)
  • Koin

Domain
  ↓ depends on
  • core:domain (Result, Error types)

Database
  ↓ depends on
  • Feature domain (models to map to/from entities)
  • core:domain (Result type)
  • core:database (access AppDatabase if needed)
```

## Koin Module Organization

Each feature has Koin modules for its layers. All are wired in `composeApp/di/InitKoin.kt`:

### composeApp/src/commonMain/kotlin/com/plcoding/di/InitKoin.kt

```kotlin
fun initKoin() {
    startKoin {
        modules(
            // Core modules
            databaseModule,
            
            // Feature: Auth
            authDataModule,
            authPresentationModule,
            
            // Feature: Chat
            chatDataModule,
            chatDatabaseModule,
            chatPresentationModule,
            
            // More features...
        )
    }
}
```

## Navigation Setup

### Feature Navigation Routes: `auth/presentation/src/commonMain/kotlin/com/plcoding/auth/presentation/navigation/AuthGraphRoutes.kt`

```kotlin
@Serializable
sealed interface AuthGraphRoutes {
    @Serializable
    data object AuthGraph : AuthGraphRoutes
    
    @Serializable
    data object Login : AuthGraphRoutes
    
    @Serializable
    data object Register : AuthGraphRoutes
    
    @Serializable
    data object ForgotPassword : AuthGraphRoutes
}
```

### Feature Navigation Graph: `auth/presentation/src/commonMain/kotlin/com/plcoding/auth/presentation/navigation/AuthGraph.kt`

```kotlin
fun NavGraphBuilder.authGraph(
    onNavigateToChat: () -> Unit,
    onNavigateBack: () -> Unit
) {
    navigation<AuthGraphRoutes.AuthGraph>(
        startDestination = AuthGraphRoutes.Login
    ) {
        composable<AuthGraphRoutes.Login> {
            LoginScreenRoot(
                onNavigateToChat = onNavigateToChat,
                onNavigateToRegister = {
                    navController.navigate(AuthGraphRoutes.Register)
                },
                onNavigateToForgotPassword = {
                    navController.navigate(AuthGraphRoutes.ForgotPassword)
                }
            )
        }
        
        composable<AuthGraphRoutes.Register> {
            RegisterScreenRoot(
                onNavigateBack = onNavigateBack
            )
        }
        
        composable<AuthGraphRoutes.ForgotPassword> {
            ForgotPasswordScreenRoot(
                onNavigateBack = onNavigateBack
            )
        }
    }
}
```

### Main Navigation Root: `composeApp/src/commonMain/kotlin/com/plcoding/navigation/NavigationRoot.kt`

```kotlin
@Composable
fun NavigationRoot(
    navController: NavHostController = rememberNavController()
) {
    NavHost(
        navController = navController,
        startDestination = AuthGraphRoutes.AuthGraph
    ) {
        authGraph(
            onNavigateToChat = { navController.navigate(ChatGraphRoutes.ChatGraph) },
            onNavigateBack = { navController.navigateUp() }
        )
        
        chatGraph(
            onNavigateToProfile = { userId ->
                navController.navigate(ProfileGraphRoutes.Profile(userId))
            },
            onNavigateBack = { navController.navigateUp() }
        )
        
        // More feature graphs...
    }
}
```

## Naming Conventions

- **Feature names**: lowercase, single-word or hyphenated (e.g., `auth`, `chat`, `user-profile`)
- **Module paths**: `<name>/<layer>/` (e.g., `auth/domain/`, `chat/presentation/`)
- **Kotlin files**: PascalCase (e.g., `LoginScreen.kt`, `ChatService.kt`)
- **Packages**: lowercase, single-word (e.g., `domain`, `data`, `presentation`, `models`, `dto`)
- **DTOs**: Suffix with `Dto`, `Request`, `Response` (e.g., `ChatDto`, `SendMessageRequest`)
- **Screens**: Suffix with `Screen`, `ViewModel`, `State`, `Action`, `Event`
- **Entities**: Suffix with `Entity` (e.g., `ChatEntity`)
- **DAOs**: Suffix with `Dao` (e.g., `ChatDao`)
- **Services**: Suffix with `Service` or `Repository` (e.g., `ChatService`)
- **UI models**: Suffix with `UiModel` (e.g., `ChatUiModel`)

## Platform-Specific Code (expect/actual)

For platform-specific implementations, use `expect` in `commonMain` and `actual` in platform source sets.

Example: Platform-specific WebSocket handling in `chat/data/`:

### common
```kotlin
// chat/data/src/commonMain/kotlin/com/plcoding/chat/data/websocket/WebSocketManager.kt
expect class WebSocketManager {
    suspend fun connect(url: String): Result<Unit, DataError.Connection>
    suspend fun send(message: String): Result<Unit, DataError.Connection>
}
```

### jvm (Android + Desktop)
```kotlin
// chat/data/src/jvmCommonMain/kotlin/.../websocket/WebSocketManager.kt
actual class WebSocketManager(
    private val httpClient: HttpClient
) {
    actual suspend fun connect(url: String): Result<Unit, DataError.Connection> {
        // OkHttp WebSocket implementation
    }
}
```

### iOS
```kotlin
// chat/data/src/iosMain/kotlin/.../websocket/WebSocketManager.kt
actual class WebSocketManager {
    actual suspend fun connect(url: String): Result<Unit, DataError.Connection> {
        // URLSessionWebSocketTask implementation
    }
}
```

See the **kmp-platform-specific** skill for more details on expect/actual patterns.

## Migration: Single → Multi-Module

If you start with single-module and want to expand to multi-module:

1. Move `com.plcoding.auth` package → `auth/presentation/src/commonMain/kotlin/com/plcoding/auth/`
2. Move `com.plcoding.auth.data` → `auth/data/src/commonMain/kotlin/com/plcoding/auth/data/`
3. Create separate `build.gradle.kts` files with convention plugins
4. Register modules in `settings.gradle.kts`
5. Update imports (e.g., `implementation(projects.auth.data)`)
6. Refactor Koin setup into separate modules

The process is straightforward because the package structure remains the same.
