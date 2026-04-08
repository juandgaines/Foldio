# Single-Module KMP Feature Structure (Simpler Projects)

Complete guide for building features with package-based clean architecture within a single Gradle module.

## When to Use Single-Module

- Solo developer or small team (1-2 people)
- MVP or prototype phase
- All features are relatively simple
- Quick time-to-market priority
- Easy migration path to multi-module later

## Directory Structure

```
myapp/                              → Single Gradle module

src/
  commonMain/kotlin/com/plcoding/
    
    core/                           → Shared utilities (not in separate module)
      domain/
        util/
          Result.kt
          DataError.kt
      data/
        networking/
          HttpClientExt.kt
          HttpClientFactory.kt
        datastore/
          UserPreferences.kt
      presentation/
        util/
          UiText.kt
          DataErrorExt.kt
      designsystem/
        components/
          ChirpButton.kt
          ChirpTextField.kt
        theme/
          Theme.kt
          Color.kt
    
    auth/                           → Feature: Authentication
      domain/
        models/
          User.kt
          AuthState.kt
        AuthService.kt              (interface)
        EmailValidator.kt           (validation logic)
      data/
        dto/
          LoginRequestDto.kt
          LoginResponseDto.kt
        mappers/
          UserMappers.kt
        KtorAuthService.kt          (implementation)
      presentation/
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
        model/
          LoginUiModel.kt
          ValidationErrorUiModel.kt
        navigation/
          AuthGraphRoutes.kt
          AuthGraph.kt
    
    chat/                           → Feature: Chat
      domain/
        models/
          Chat.kt
          ChatMessage.kt
          ChatParticipant.kt
        ChatService.kt              (interface)
        ChatRepository.kt           (interface)
        MessageService.kt           (interface)
      data/
        dto/
          ChatDto.kt
          ChatMessageDto.kt
          request/
            SendMessageRequest.kt
          response/
            ChatListResponse.kt
        mappers/
          ChatMappers.kt
          MessageMappers.kt
        KtorChatService.kt
        KtorMessageService.kt
        ChatRepositoryImpl.kt        (Room-based)
        websocket/
          WebSocketManager.kt
      presentation/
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
        navigation/
          ChatGraphRoutes.kt
          ChatGraph.kt
    
    database/                       → Shared App Database
      entities/
        UserEntity.kt               (auth feature)
        ChatEntity.kt               (chat feature)
        ChatMessageEntity.kt
        ChatParticipantEntity.kt
      dao/
        UserDao.kt
        ChatDao.kt
        ChatMessageDao.kt
      AppDatabase.kt                (@Database with all entities)
    
    di/
      AppModule.kt                  → Single Koin module with all registrations
    
    App.kt                          → Root composable
    
    navigation/
      NavigationRoot.kt             → Wire all feature graphs
    
    MainActivity.kt                 (Android entry point)

  androidMain/kotlin/com/plcoding/
    core/data/networking/
      (Android-specific networking setup)
    auth/data/
      (Android-specific auth code, if needed)
    
  iosMain/kotlin/com/plcoding/
    core/data/networking/
      (iOS-specific networking setup)
    chat/data/websocket/
      (iOS-specific WebSocket implementation)
    
  desktopMain/kotlin/com/plcoding/
    (Desktop-specific code, if needed)

build.gradle.kts                     → Single module build file (see below)
gradle/libs.versions.toml            → Centralized dependencies
```

## Build File

### build.gradle.kts (Single Module)

```kotlin
plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.kotlin.plugin.compose)
    alias(libs.plugins.kotlin.plugin.serialization)
    alias(libs.plugins.jetbrains.compose)
    alias(libs.plugins.room)
    alias(libs.plugins.ksp)
}

kotlin {
    // Define all targets
    androidTarget {
        compilations.all {
            kotlinOptions {
                jvmTarget = "17"
            }
        }
    }
    
    iosArm64()
    iosSimulatorArm64()
    
    jvm("desktop") {
        jvmToolchain(17)
    }
    
    sourceSets {
        val commonMain by getting {
            dependencies {
                // Kotlin & Coroutines
                implementation(kotlin("stdlib"))
                implementation(libs.kotlinx.coroutines.core)
                
                // Serialization
                implementation(libs.kotlinx.serialization.json)
                
                // Ktor Client
                implementation(libs.ktor.client.core)
                implementation(libs.ktor.client.logging)
                implementation(libs.ktor.client.content.negotiation)
                implementation(libs.ktor.serialization.kotlinx.json)
                
                // Room Database
                implementation(libs.androidx.room.runtime)
                
                // Koin DI
                implementation(libs.bundles.koin.common)
                
                // Compose Multiplatform
                implementation(compose.runtime)
                implementation(compose.foundation)
                implementation(compose.material3)
                
                // Navigation
                implementation(libs.jetbrains.navigation.compose)
                
                // Lifecycle
                implementation(libs.androidx.lifecycle.viewmodel.compose)
                implementation(libs.androidx.lifecycle.runtime.compose)
                
                // Moko Permissions
                implementation(libs.moko.permissions)
                implementation(libs.moko.permissions.compose)
            }
        }
        
        val jvmCommonMain by creating {
            dependsOn(commonMain)
            dependencies {
                implementation(libs.ktor.client.okhttp)
            }
        }
        
        val androidMain by getting {
            dependsOn(jvmCommonMain)
            dependencies {
                implementation(libs.androidx.appcompat)
                implementation(libs.androidx.core)
                implementation(libs.androidx.activity.compose)
                implementation(libs.androidx.work.runtime.ktx)
                implementation(libs.play.services.tasks)
                
                // Firebase
                implementation(libs.firebase.messaging)
                implementation(libs.firebase.analytics)
            }
        }
        
        val desktopMain by getting {
            dependsOn(jvmCommonMain)
            dependencies {
                implementation(compose.desktop.common)
                implementation(libs.kotlinx.coroutines.swing)
            }
        }
        
        val iosArm64Main by getting
        val iosSimulatorArm64Main by getting
        val iosMain by creating {
            dependsOn(commonMain)
            iosArm64Main.dependsOn(this)
            iosSimulatorArm64Main.dependsOn(this)
            dependencies {
                implementation(libs.ktor.client.darwin)
            }
        }
    }
}

android {
    namespace = "com.plcoding.chirp"
    compileSdk = 36
    
    defaultConfig {
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "1.0"
    }
    
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

room {
    schemaDirectory("$projectDir/schemas")
}

ksp {
    arg("room.incremental", "true")
}

compose {
    kotlinCompilerPlugin.set(libs.versions.kotlin.compiler.plugin.get())
}
```

## Package Structure & Naming Conventions

### Feature Packages

```
com.plcoding.<feature>
  ├── domain/          (business logic interfaces & models)
  ├── data/            (implementations, DTOs, mappers)
  └── presentation/    (screens, ViewModels, UI models)
```

### Naming Conventions

- **Features**: lowercase, single-word or hyphenated (e.g., `auth`, `chat`, `user_profile`)
- **Kotlin files**: PascalCase (e.g., `LoginScreen.kt`, `ChatService.kt`)
- **Packages**: lowercase, single-word (e.g., `domain`, `data`, `presentation`, `models`, `dto`)
- **DTOs**: Suffix with `Dto`, `Request`, `Response`
  - `LoginRequestDto.kt`
  - `ChatListResponseDto.kt`
- **Screens**: Suffix with `Screen`, `ViewModel`, `State`, `Action`, `Event`
  - `LoginScreen.kt`, `LoginViewModel.kt`, `LoginState.kt`, `LoginAction.kt`, `LoginEvent.kt`
- **Services**: Suffix with `Service`, `Repository`
  - `ChatService.kt`, `ChatRepository.kt`, `AuthService.kt`
- **Entities**: Suffix with `Entity`
  - `ChatEntity.kt`, `UserEntity.kt`
- **DAOs**: Suffix with `Dao`
  - `ChatDao.kt`, `UserDao.kt`
- **UI models**: Suffix with `UiModel`, `ListItem`, or `Item`
  - `ChatUiModel.kt`, `ChatMessageListItem.kt`

## Shared Database Pattern

In single-module, the database is **one central location** with all entities and DAOs:

### database/AppDatabase.kt

```kotlin
@Database(
    entities = [
        UserEntity::class,
        ChatEntity::class,
        ChatMessageEntity::class,
        ChatParticipantEntity::class,
    ],
    version = 1
)
abstract class AppDatabase : RoomDatabase() {
    // Auth DAOs
    abstract fun userDao(): UserDao
    
    // Chat DAOs
    abstract fun chatDao(): ChatDao
    abstract fun chatMessageDao(): ChatMessageDao
}
```

All feature repositories use the injected `AppDatabase`:

### chat/data/ChatRepositoryImpl.kt

```kotlin
class ChatRepositoryImpl(
    private val database: AppDatabase
) : ChatRepository {
    
    override suspend fun saveChat(chat: Chat): EmptyResult<DataError.Local> {
        return try {
            database.chatDao().insertChat(chat.toEntity())
            Result.Success(Unit)
        } catch (e: Exception) {
            Result.Failure(DataError.Local.DISK_FULL)
        }
    }
    
    override suspend fun getAllChats(): Result<List<Chat>, DataError.Local> {
        return try {
            val entities = database.chatDao().getAllChats()
            Result.Success(entities.map { it.toDomain() })
        } catch (e: Exception) {
            Result.Failure(DataError.Local.NOT_FOUND)
        }
    }
}
```

## Koin DI Setup

### di/AppModule.kt

Single Koin module with all registrations:

```kotlin
val appModule = module {
    
    // Database
    single {
        val context = androidContext() // Or getPlatformContext() for expect/actual
        Room.databaseBuilder(
            context = context,
            klass = AppDatabase::class.java,
            name = "chirp.db"
        ).build()
    }
    
    // Database DAOs (singleOf injects AppDatabase automatically)
    single { get<AppDatabase>().userDao() }
    single { get<AppDatabase>().chatDao() }
    single { get<AppDatabase>().chatMessageDao() }
    
    // Core networking
    single {
        val httpClient = HttpClient {
            install(ContentNegotiation) {
                json(Json {
                    prettyPrint = true
                    isLenient = true
                })
            }
            install(Logging) {
                logger = Logger.DEFAULT
                level = LogLevel.ALL
            }
        }
        httpClient
    }
    
    // Core platform-specific modules
    includes(platformModule)
    
    // Auth services
    single<AuthService> { KtorAuthService(get()) }
    singleOf(::EmailValidator)
    
    // Auth ViewModels
    viewModelOf(::LoginViewModel)
    viewModelOf(::RegisterViewModel)
    viewModelOf(::ForgotPasswordViewModel)
    
    // Chat services
    single<ChatService> { KtorChatService(get()) }
    single<MessageService> { KtorMessageService(get()) }
    single<ChatRepository> { ChatRepositoryImpl(get()) }
    single { WebSocketManager(get()) }
    
    // Chat ViewModels
    viewModelOf(::ChatListViewModel)
    viewModelOf(::ChatDetailViewModel)
    viewModelOf(::CreateChatViewModel)
}
```

### App.kt

```kotlin
@Composable
fun App() {
    initKoin {
        modules(appModule)
    }
    
    MaterialTheme {
        NavigationRoot()
    }
}
```

## Navigation Setup

All navigation routes in a single place (or split by feature if desired):

### navigation/NavigationRoot.kt

```kotlin
@Composable
fun NavigationRoot(
    navController: NavHostController = rememberNavController()
) {
    NavHost(
        navController = navController,
        startDestination = AuthGraphRoutes.AuthGraph
    ) {
        // Auth feature routes
        navigation<AuthGraphRoutes.AuthGraph>(
            startDestination = AuthGraphRoutes.Login
        ) {
            composable<AuthGraphRoutes.Login> {
                LoginScreenRoot(
                    onNavigateToChat = { navController.navigate(ChatGraphRoutes.ChatGraph) },
                    onNavigateToRegister = { navController.navigate(AuthGraphRoutes.Register) }
                )
            }
            
            composable<AuthGraphRoutes.Register> {
                RegisterScreenRoot(
                    onNavigateBack = { navController.navigateUp() }
                )
            }
        }
        
        // Chat feature routes
        navigation<ChatGraphRoutes.ChatGraph>(
            startDestination = ChatGraphRoutes.ChatList
        ) {
            composable<ChatGraphRoutes.ChatList> {
                ChatListScreenRoot(
                    onNavigateToDetail = { chatId ->
                        navController.navigate(ChatGraphRoutes.ChatDetail(chatId))
                    },
                    onNavigateToCreate = { navController.navigate(ChatGraphRoutes.CreateChat) }
                )
            }
            
            composable<ChatGraphRoutes.ChatDetail> { backStackEntry ->
                val args = backStackEntry.toRoute<ChatGraphRoutes.ChatDetail>()
                ChatDetailScreenRoot(
                    chatId = args.chatId,
                    onNavigateBack = { navController.navigateUp() }
                )
            }
            
            composable<ChatGraphRoutes.CreateChat> {
                CreateChatScreenRoot(
                    onNavigateBack = { navController.navigateUp() },
                    onChatCreated = { chatId ->
                        navController.navigate(ChatGraphRoutes.ChatDetail(chatId))
                    }
                )
            }
        }
    }
}
```

### auth/presentation/navigation/AuthGraphRoutes.kt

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

### chat/presentation/navigation/ChatGraphRoutes.kt

```kotlin
@Serializable
sealed interface ChatGraphRoutes {
    @Serializable
    data object ChatGraph : ChatGraphRoutes
    
    @Serializable
    data object ChatList : ChatGraphRoutes
    
    @Serializable
    data class ChatDetail(val chatId: String) : ChatGraphRoutes
    
    @Serializable
    data object CreateChat : ChatGraphRoutes
}
```

## Platform-Specific Code (expect/actual)

Even in single-module, use `expect`/`actual` for platform differences:

### commonMain

```kotlin
// core/data/networking/HttpClientFactory.kt
expect fun createHttpClient(): HttpClient

// core/data/networking/PlatformContext.kt
expect fun getPlatformContext(): Context
```

### androidMain

```kotlin
// core/data/networking/HttpClientFactory.kt (Android)
actual fun createHttpClient(): HttpClient {
    return HttpClient(OkHttp) {
        install(ContentNegotiation) { ... }
    }
}

// AndroidContext.kt
@Composable
actual fun getPlatformContext(): Context = LocalContext.current
```

### iosMain

```kotlin
// core/data/networking/HttpClientFactory.kt (iOS)
actual fun createHttpClient(): HttpClient {
    return HttpClient(Darwin) {
        install(ContentNegotiation) { ... }
    }
}

// IosContext.kt (implementation depends on your app's architecture)
actual fun getPlatformContext(): Context { ... }
```

See the **kmp-platform-specific** skill for more details on expect/actual patterns.

## Migration: Single → Multi-Module

When your project grows and you want to split into multi-module:

1. **Create module directories**:
   ```
   auth/
     domain/
       src/commonMain/kotlin/com/plcoding/auth/domain/
       build.gradle.kts
     data/
       src/commonMain/kotlin/com/plcoding/auth/data/
       build.gradle.kts
     presentation/
       src/commonMain/kotlin/com/plcoding/auth/presentation/
       build.gradle.kts
   ```

2. **Move packages**: Move `com.plcoding.auth` → `auth/presentation/src/commonMain/kotlin/com/plcoding/auth/`, etc.

3. **Create build.gradle.kts files** with convention plugins (see multi-module.md)

4. **Register in settings.gradle.kts**

5. **Update imports**: `implementation(projects.auth.data)` instead of internal packages

6. **Split Koin modules**: Create separate `AuthDataModule`, `AuthPresentationModule`, etc.

7. **Update NavigationRoot.kt**: Call feature graph extension functions

The package structure remains identical, so migration is straightforward.

## Example: Adding a New Feature (Single-Module)

Let's add a `user_profile` feature:

1. **Create packages**:
   ```
   user_profile/
     domain/
       models/
         UserProfile.kt
       UserProfileService.kt
     data/
       dto/
         UserProfileDto.kt
       mappers/
         UserProfileMappers.kt
       KtorUserProfileService.kt
     presentation/
       user_profile/
         UserProfileScreen.kt
         UserProfileViewModel.kt
         UserProfileState.kt
         UserProfileAction.kt
         UserProfileEvent.kt
       model/
         UserProfileUiModel.kt
       navigation/
         UserProfileGraphRoutes.kt
   ```

2. **Define domain interface**: `user_profile/domain/UserProfileService.kt`

3. **Implement with DTOs**: `user_profile/data/KtorUserProfileService.kt`

4. **Create screen**: `user_profile/presentation/UserProfileScreen.kt` with ViewModel

5. **Add routes**: `user_profile/presentation/navigation/UserProfileGraphRoutes.kt`

6. **Register ViewModel in AppModule**: `viewModelOf(::UserProfileViewModel)`

7. **Wire in NavigationRoot.kt**: Add route navigation composables

Done! No build.gradle.kts changes needed.
