# Core Modules — Responsibilities & Boundaries

Core modules provide shared infrastructure used by all features. Each has a focused responsibility.

## Module Map

```
core/
  domain/          Pure Kotlin: Result type, error types, shared interfaces
  data/            Networking infrastructure, session storage, platform HTTP
  presentation/    UiText, DataError → UI conversion, shared Compose utilities
  designsystem/    Material3 theme, reusable UI components
  database/        Shared AppDatabase, migrations, database factory
  test/            Test utilities, TestDispatcherProvider
```

---

## core:domain

**Purpose:** Foundation types that every feature's domain layer depends on.

**Contains:**
- `Result<D, E>` — Custom sealed interface for success/failure (NOT `kotlin.Result`)
- `DataError` — Sealed hierarchy: `DataError.Remote`, `DataError.Local`, `DataError.Connection`
- `DispatcherProvider` — Interface for injectable coroutine dispatchers
- `EmptyResult<E>` — Type alias for `Result<Unit, E>`
- Common domain interfaces shared across features

**Depends on:** Nothing except Kotlin stdlib and kotlinx.coroutines

**Key rule:** This is the innermost module. It must have ZERO platform or framework dependencies.

```kotlin
// core/domain/util/Result.kt
sealed interface Result<out D, out E : Error> {
    data class Success<out D>(val data: D) : Result<D, Nothing>
    data class Failure<out E : Error>(val error: E) : Result<Nothing, E>
}

inline fun <D, E : Error> Result<D, E>.onSuccess(action: (D) -> Unit): Result<D, E> { ... }
inline fun <D, E : Error> Result<D, E>.onFailure(action: (E) -> Unit): Result<D, E> { ... }
```

---

## core:data

**Purpose:** Networking infrastructure shared by all feature data layers.

**Contains:**
- `HttpClientExt.kt` — `safeCall`, `responseToResult`, `constructRoute` in commonMain
- `HttpClientExt.jvm.common.kt` — `platformSafeCall` for Android + Desktop (jvmCommonMain)
- `HttpClientExt.ios.kt` — `platformSafeCall` for iOS (iosMain)
- `HttpClientFactory.kt` — `HttpClient` configuration with plugins (ContentNegotiation, Auth, Logging)
- `UrlConstants.kt` — `BASE_URL_HTTP`, `BASE_URL_WS`
- `SessionStorage` — Token persistence interface and implementations

**Depends on:** `core:domain`, Ktor, kotlinx.serialization, Koin

**Key rule:** This module owns the HTTP client setup. Features use the extension functions (`httpClient.get<T>()`, `httpClient.post<Req, Res>()`) — they do NOT configure their own HttpClient instances.

**Platform split:**
- `commonMain` — `safeCall` wraps Ktor calls in try/catch, maps to `Result<T, DataError.Remote>`
- `jvmCommonMain` — `platformSafeCall` handles JVM-specific exceptions (SocketTimeoutException, etc.)
- `iosMain` — `platformSafeCall` handles iOS-specific exceptions (NSURLError, etc.)

---

## core:presentation

**Purpose:** Shared UI utilities consumed by all feature presentation layers.

**Contains:**
- `UiText` — Sealed class for string resources and dynamic strings
- `DataErrorExt.kt` — `DataError.toUiText()` extension for converting errors to user-facing messages
- Shared Compose utilities (formatters, modifiers, etc.)

**Depends on:** `core:domain`, Compose runtime, string resources

**Key rule:** This module bridges domain types to presentation types. The `DataError.toUiText()` function is the standard way to convert errors to UI messages — never hardcode error strings in ViewModels.

```kotlin
// core/presentation/util/UiText.kt
sealed interface UiText {
    data class DynamicString(val value: String) : UiText
    class Resource(val id: StringResource, vararg val args: Any) : UiText
}
```

---

## core:designsystem

**Purpose:** Reusable Compose UI components and Material3 theme.

**Contains:**
- `Theme.kt`, `Color.kt`, `Typography.kt` — Material3 theme configuration
- `PrimaryButton.kt`, `SecondaryButton.kt` — Styled button components
- `AppTextField.kt` — Standard text field with `TextFieldState`
- `AppScaffold.kt` — Screen wrapper with top bar and loading states
- `Dialogs.kt`, `Menus.kt` — Common dialog and menu patterns

**Depends on:** Compose Material3, Compose Foundation

**Key rule:** Components in designsystem are generic and feature-agnostic. They accept parameters like `text`, `onClick`, `state` — never domain models. Feature-specific UI logic stays in the feature's presentation layer.

---

## core:database

**Purpose:** Single shared Room database for all features.

**Contains:**
- `AppDatabase.kt` — `@Database` annotation with ALL feature entities
- `DatabaseFactory.kt` — Platform-specific database construction (expect/actual)
- Migrations — Version-to-version schema migrations
- `DatabaseModule.kt` — Koin module providing `AppDatabase`

**Depends on:** Room, `core:domain`, all feature database modules (for entity classes)

**Key rule:** There is ONE database, not one per feature. When a feature adds a new entity:
1. Define the entity and DAO in the feature's `database/` module
2. Add the entity class to `AppDatabase`'s `@Database(entities = [...])` annotation
3. Increment the database version and add a migration
4. Register the DAO in the feature's database Koin module: `single { get<AppDatabase>().myDao() }`

---

## core:test

**Purpose:** Test utilities shared across all test source sets.

**Contains:**
- `TestDispatcherProvider` — `DispatcherProvider` backed by `UnconfinedTestDispatcher`
- Test helpers, fake implementations, assertion utilities

**Depends on:** `core:domain`, kotlinx.coroutines-test, kotlin-test

**Key rule:** Only used in test source sets (`commonTest`, `androidTest`, etc.). Never referenced from main source sets.

---

## Dependency Graph

```
                     ┌─────────────┐
                     │ core:domain │  ← No deps (foundation)
                     └──────┬──────┘
                ┌───────────┼───────────┐
                ▼           ▼           ▼
         ┌──────────┐ ┌──────────┐ ┌──────────┐
         │ core:data│ │core:pres.│ │core:test │
         └────┬─────┘ └────┬─────┘ └──────────┘
              │            │
              ▼            ▼
      ┌──────────────┐ ┌────────────────┐
      │core:database │ │core:designsys. │
      └──────────────┘ └────────────────┘

Features depend on core modules per their layer:
  feature/domain  → core:domain
  feature/data    → core:domain, core:data, core:database
  feature/present.→ core:presentation, core:designsystem
  feature/database→ core:domain, core:database
```
