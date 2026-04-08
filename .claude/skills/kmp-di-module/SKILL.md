---
name: kmp-di-module
description: Set up Koin dependency injection modules with proper scoping and bindings. Use when creating DI modules, registering services, binding interfaces, or wiring Koin in Android or KMP projects.
---

# KMP Koin Dependency Injection

Koin modules organize DI for each layer in a Kotlin Multiplatform project. This skill covers module types, registration patterns, and consumption in ViewModels and Composables.

## Module Types

| Type | Purpose | Location | Pattern |
|------|---------|----------|---------|
| **Presentation** | Register ViewModels | `<name>/presentation/src/commonMain/kotlin/.../di/<Name>PresentationModule.kt` | `viewModelOf(::MyViewModel)` |
| **Data** | Singleton services, repositories | `<name>/data/src/commonMain/kotlin/.../di/<Name>DataModule.kt` | `singleOf(::MyService, bind = MyInterface::class)` |
| **Platform-Specific** | OS-specific implementations (Android/iOS/Desktop) | `<layer>/src/<platform>Main/kotlin/.../di/Platform<Name>Module.kt` | `actual val platformMyModule: Module` |
| **Database** | Room DAOs, Database factory | `<name>/database/src/commonMain/kotlin/.../di/<Name>DatabaseModule.kt` | `singleOf(::DatabaseFactory)` |

## Registration Patterns

- **Presentation:** `viewModelOf(::MyViewModel)` — ViewModels are scoped to screens
- **Data:** `singleOf(::ServiceImpl, bind = Interface::class)` — Singletons with interface binding
- **Platform:** `expect/actual val platformModule: Module` — OS-specific implementations per source set
- **Database:** `singleOf(::DatabaseFactory)` — Factory provides database instance

## Assembling Modules

All modules combine in a central `initKoin()` function (typically in `composeApp`):

```kotlin
fun initKoin() {
    startKoin {
        modules(
            // Core
            coreDataModule,
            corePresentationModule,
            // Features
            authPresentationModule,
            authDataModule,
            chatPresentationModule,
            chatDataModule,
            chatDatabaseModule,
            platformNetworkingModule,
            platformStorageModule
        )
    }
}
```

## Consuming in Code

ViewModels use constructor injection — Koin auto-provides `singleOf` dependencies. Composables use `koinViewModel()` to retrieve registered ViewModels.

## See Also

- **Full code examples:** `kmp-di-module/examples/koin-modules.md` — presentation, data, platform, database modules + initKoin assembly
- **kmp-feature-module** — Creating new feature modules with proper layer structure
- **kmp-platform-specific** — Expect/actual patterns for platform DI modules
- **CoroutineScope registration:** See examples for proper scope management
