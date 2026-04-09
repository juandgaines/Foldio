# Wave 0 -- Infrastructure Foundation

**Goal:** Build core modules and cross-cutting infrastructure that every feature depends on.
**Blocks:** Everything in Wave 1+
**Steps:** 9 code + 1 review

---

## Step 0.1 -- Error Handling & Domain Primitives

**Agents:** shared-dev
**Scope:** `core/domain/util/`, `core/domain/coroutines/`
**Skill refs:** `kmp-error-handling`, `kmp-dispatcher-provider`

**Deliverables:**

**Result type** (`core/domain/util/Result.kt`):
```kotlin
sealed interface Result<out D, out E: Error> {
    data class Success<D>(val data: D): Result<D, Nothing>
    data class Failure<E: Error>(val error: E): Result<Nothing, E>
}
```

**EmptyResult typealias** (`core/domain/util/Result.kt`):
```kotlin
typealias EmptyResult<E> = Result<Unit, E>
```

**Result extensions** (`core/domain/util/ResultExtensions.kt`):
- `map(transform)` -- transform success data
- `onSuccess(block)` / `onFailure(block)` -- side-effect callbacks
- `asEmptyResult()` -- erase data type to `EmptyResult<E>`

**Error base** (`core/domain/util/Error.kt`):
```kotlin
interface Error
```

**DataError hierarchy** (`core/domain/util/DataError.kt`):
```kotlin
sealed interface DataError : Error {
    enum class Remote : DataError {
        BAD_REQUEST, UNAUTHORIZED, FORBIDDEN, NOT_FOUND,
        REQUEST_TIMEOUT, CONFLICT, TOO_MANY_REQUESTS, PAYLOAD_TOO_LARGE,
        SERVER_ERROR, SERVICE_UNAVAILABLE,
        NO_INTERNET, SERIALIZATION, UNKNOWN
    }
    enum class Local : DataError {
        DISK_FULL, NOT_FOUND, UNKNOWN
    }
    enum class Connection : DataError {
        NOT_CONNECTED, MESSAGE_SEND_FAILED
    }
}
```

**DispatcherProvider** (`core/domain/coroutines/DispatcherProvider.kt`):
```kotlin
interface DispatcherProvider {
    val main: CoroutineDispatcher
    val io: CoroutineDispatcher
    val default: CoroutineDispatcher
}
```

**Why first:** Every other module depends on Result, DataError, and DispatcherProvider.

---

## Step 0.2 -- Gradle Dependencies & Build Config

**Agents:** shared-dev
**Scope:** `libs.versions.toml`, `build.gradle.kts` files

**Deliverables:**
- Add Ktor (client, content-negotiation, auth, serialization)
- Add Room (runtime, compiler, KSP)
- Add Kotlinx Serialization, Kotlinx DateTime
- Add SQLCipher
- Add Coil (image loading)
- Add WorkManager (Android), configure KSP for Room
- Verify `./gradlew :composeApp:assembleDebug` passes

**Why:** Dependencies must exist before any data layer code.

---

## Step 0.3 -- Encryption Infrastructure

**Agents:** shared-dev (expect), android-dev (actual), ios-dev (actual)
**Scope:** `core/data/encryption/` + platform actuals
**Skill ref:** `kmp-encryption`

**Deliverables:**
- `expect class CryptoProvider` -- encrypt/decrypt byte arrays, generate AES key
- Android `actual`: Keystore-backed AES-256-CBC
- iOS `actual`: Keychain-backed AES-256-CBC via CryptoKit
- `android:allowBackup=false` in AndroidManifest
- iOS backup exclusion via NSURLIsExcludedFromBackupKey

**Parallel:** android-dev and ios-dev work simultaneously (zero file overlap).

---

## Step 0.4 -- Networking & Database Foundation

**Agents:** shared-dev (expect + common), android-dev (actual), ios-dev (actual)
**Scope:** `core/data/network/`, `core/database/`, platform actuals
**Skill refs:** `kmp-api-service`, `kmp-room-database`, `kmp-platform-specific`

**Deliverables:**

**Ktor HttpClient** (`core/data/network/HttpClientFactory.kt`):
- Content negotiation (JSON + Kotlinx Serialization)
- Logging plugin
- Default request configuration (base URL, headers)

**Platform HTTP engines:**
- `expect/actual` HttpEngine (OkHttp for Android, Darwin for iOS)

**Room database** (`core/database/`):
- `AppDatabase` abstract class with SQLCipher encryption
- Encrypted TypeConverters for sensitive fields
- Base entity patterns

**Network monitoring:**
- `expect/actual` NetworkObserver -> `StateFlow<Boolean>` (online/offline)
- Android: ConnectivityManager + NetworkCallback via `callbackFlow`
- iOS: NWPathMonitor via `callbackFlow`

**Data layer safety** (`core/data/util/SafeDatabaseUpdate.kt`):
```kotlin
suspend inline fun <T> safeDatabaseUpdate(
    dispatcher: CoroutineDispatcher,
    update: suspend () -> T
): Result<T, DataError.Local>
```

**Parallel:** android-dev and ios-dev work simultaneously.

---

## Step 0.5 -- Data Layer Utilities

**Agents:** shared-dev
**Scope:** `core/data/coroutines/`, `core/data/util/`, `core/data/pagination/`
**Skill refs:** `kmp-dispatcher-provider`, `kmp-coroutines`, `kmp-pagination`
**Depends on:** Step 0.1, Step 0.4

**Deliverables:**

**StandardDispatcherProvider** (`core/data/coroutines/StandardDispatcherProvider.kt`):
```kotlin
object StandardDispatcherProvider : DispatcherProvider {
    override val main = Dispatchers.Main
    override val io = Dispatchers.IO
    override val default = Dispatchers.Default
}
```

**Pagination infrastructure** (`core/data/pagination/`):
```kotlin
@Entity(tableName = "remote_keys")
data class RemoteKeysEntity(
    @PrimaryKey val itemId: String,
    val prevCursor: String?,
    val nextCursor: String?
)

@Dao
interface RemoteKeysDao {
    @Query("SELECT * FROM remote_keys WHERE itemId = :itemId")
    suspend fun getRemoteKeys(itemId: String): RemoteKeysEntity?
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(remoteKeys: List<RemoteKeysEntity>)
    @Query("DELETE FROM remote_keys")
    suspend fun clearAll()
}
```

**Test infrastructure** (`core/test/`):
```kotlin
class TestDispatcherProvider(
    val testDispatcher: TestDispatcher = UnconfinedTestDispatcher()
) : DispatcherProvider {
    override val main = testDispatcher
    override val io = testDispatcher
    override val default = testDispatcher
}
```

---

## Step 0.6 -- DI & App Initialization

**Agents:** shared-dev, android-dev, ios-dev
**Scope:** `core/di/`, platform app entry points
**Skill ref:** `kmp-di-module`
**Depends on:** Steps 0.1-0.5

**Deliverables:**
- Koin `coreModule` (bindings: DispatcherProvider, HttpClient, AppDatabase, CryptoProvider, NetworkObserver, RemoteKeysDao)
- `initKoin()` function callable from both platforms
- Android: `FoldioApplication` class with `initKoin()` in `onCreate`
- iOS: `initKoin()` call in `MainViewController`
- DataStore setup for user preferences

---

## Step 0.7 -- Design System

**Agents:** designer (Figma), presentation-dev (code)
**Scope:** `core/designsystem/`
**Skill ref:** `kmp-design-system`
**Parallel with:** Steps 0.3-0.6 (no file overlap)

**Pipeline:** Designer creates component library in Figma -> writes design cache -> presentation-dev implements.

**Deliverables:**

**Theme** (`core/designsystem/theme/`):
- `FoldioTheme` -- colors, typography, shapes, spacing
- Light/dark mode support via MaterialTheme

**Button components** (`core/designsystem/components/`):
```kotlin
@Composable
fun FoldioPrimaryButton(text: String, onClick: () -> Unit, enabled: Boolean = true, isLoading: Boolean = false)
@Composable
fun FoldioSecondaryButton(text: String, onClick: () -> Unit, ...)
@Composable
fun FoldioDestructiveButton(text: String, onClick: () -> Unit, ...)
```

**Text fields:**
```kotlin
@Composable
fun FoldioTextField(value: String, onValueChange: (String) -> Unit, error: String? = null, ...)
@Composable
fun FoldioPasswordTextField(value: String, onValueChange: (String) -> Unit, ...)
```

**Note:** Error parameter uses `String?` (not `UiText`) since UiText is defined in step 0.8. Callers convert `UiText -> String` at the call site via `uiText.asString()`.

**Screen wrappers:**
```kotlin
@Composable
fun FoldioScaffold(topBar: @Composable () -> Unit = {}, fab: @Composable () -> Unit = {}, content: @Composable (PaddingValues) -> Unit)
```

**State composables:**
- `FoldioLoadingIndicator` -- centered circular progress
- `FoldioErrorState` -- error message + retry button
- `FoldioEmptyState` -- illustration + message

**Layout helpers:**
- `VerticalSpacer(height: Dp)`, `HorizontalSpacer(width: Dp)`, `FoldioDivider`

---

## Step 0.8 -- Presentation Utilities

**Agents:** presentation-dev (code), shared-dev (UiText mappers)
**Scope:** `core/presentation/util/`
**Skill refs:** `kmp-observe-events`, `kmp-error-handling`, `kmp-screen`
**Depends on:** Step 0.1 (DataError), Step 0.7 (design system)

**Deliverables:**

**ObserveAsEvents** (`core/presentation/util/ObserveAsEvents.kt`):
```kotlin
@Composable
fun <T> ObserveAsEvents(
    flow: Flow<T>,
    key1: Any? = null,
    key2: Any? = null,
    onEvent: suspend (T) -> Unit
)
```
- Uses `LocalLifecycleOwner` with `repeatOnLifecycle(Lifecycle.State.STARTED)`
- Uses `Dispatchers.Main.immediate` for synchronous event delivery (no frame delay)
- Paired with `Channel<Event>()` in ViewModels, exposed via `receiveAsFlow()`

**UiText** (`core/presentation/util/UiText.kt`):
```kotlin
sealed interface UiText {
    data class Resource(@StringRes val stringResource: Int) : UiText
    data class DynamicString(val value: String) : UiText
}
```

**DataError -> UiText mappers** (`core/presentation/util/DataErrorToUiText.kt`):
```kotlin
fun DataError.toUiText(): UiText  // Maps every DataError variant to a localized string resource
```

**Why separate step:** These utilities depend on both domain types (Result, DataError) AND the design system (UiText renders in UI). They bridge the two layers.

---

## Step 0.9 -- Navigation Scaffold

**Agents:** presentation-dev
**Scope:** root navigation setup
**Skill ref:** `kmp-navigation`
**Depends on:** Step 0.7 (design system), Step 0.8 (presentation utilities)

**Deliverables:**
- Root `NavHost` with `@Serializable` route stubs:
  - `AuthGraph` (login, register, onboarding, password reset)
  - `HomeGraph` (file browser, recents, search)
  - `SettingsRoute`
- Bottom navigation bar with placeholder destinations (Files, Recents, Settings)
- Navigation type-safe route objects
- `NavController` wiring in root `App.kt`

---

## Step 0.R -- Wave 0 Review

**Agents:** code-reviewer, acceptance-verifier
**Skill refs:** `kmp-architecture` (Clean Architecture rules to review against)
**Scope:** All Wave 0 code

**Checklist:**
- [ ] Clean Architecture boundaries (domain has zero platform imports)
- [ ] Result<D, E> follows skill pattern (not kotlin.Result)
- [ ] DataError covers all HTTP status codes from API spec
- [ ] DispatcherProvider injected everywhere (no hardcoded Dispatchers.IO)
- [ ] ObserveAsEvents uses Dispatchers.Main.immediate
- [ ] UiText has Resource + DynamicString variants
- [ ] safeDatabaseUpdate wraps Room calls in Result
- [ ] RemoteKeysEntity registered in AppDatabase
- [ ] Encryption correctness (AES-256-CBC, keys never leave secure enclave)
- [ ] Room + SQLCipher integration works
- [ ] Koin graph resolves without runtime crashes
- [ ] Design system components are stateless (no ViewModel refs)
- [ ] Navigation compiles and renders empty shell
- [ ] `./gradlew :composeApp:assembleDebug` passes
