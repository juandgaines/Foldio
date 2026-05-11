# DI wiring (Koin)

Three pieces register across the source sets:

| What | Where | Scope |
|---|---|---|
| `MasterKeyVault` | commonMain auth module | `single` |
| `BiometricEnrolmentSignal` | commonMain auth module | `single` |
| `MasterKeyStore` actual | platform module (android/ios) | `single` |
| `BiometricActivityHolder` | androidMain platform module | `single` |
| `BiometricUnlockViewModel` | commonMain auth module | `viewModel` |

## commonMain — authModule

```kotlin
val authModule = module {
    // InMemoryMasterKeyVault is internal; bind via the public MasterKeyVault interface
    // so consumers depend on the contract, not the impl.
    single<MasterKeyVault> { InMemoryMasterKeyVault() }

    // MasterKeyStore is bound by each platform module (PlatformModule.android.kt /
    // PlatformModule.ios.kt) — the actual depends on platform args.

    singleOf(::BiometricEnrolmentSignal)

    viewModelOf(::BiometricUnlockViewModel)

    // ... rest of auth bindings (AuthRepository, SessionManager, etc.)
}
```

## androidMain — PlatformModule.android.kt

```kotlin
actual val platformModule: Module = module {
    single { BiometricActivityHolder() }

    single<MasterKeyStore> {
        AndroidMasterKeyStore(
            context = androidContext(),
            activityHolder = get(),
            dispatchers = get(),
        )
    }

    // ... other Android-only bindings
}
```

## iosMain — PlatformModule.ios.kt

```kotlin
actual val platformModule: Module = module {
    // IosMasterKeyStore takes only DispatcherProvider + AppLogger — no equivalent
    // of BiometricActivityHolder is needed because LAContext is window-agnostic.
    single<MasterKeyStore> {
        IosMasterKeyStore(
            dispatchers = get(),
            logger = get(),
        )
    }

    // ... other iOS-only bindings
}
```

## Don't bind `MasterKeyStore` in commonMain

You cannot bind the interface in `authModule` and rely on `expect/actual` constructor resolution — Koin would try to instantiate the interface itself. The `single<MasterKeyStore> { ... }` declaration must live in each platform module so each side picks its concrete class.

## Verifying the wiring

A common bug: forgetting to register `BiometricActivityHolder` in the Android platform module → `MasterKeyStore` injection fails at startup with `NoBeanDefFoundException`. The unit test below catches it without running the app:

```kotlin
@Test
fun `Koin graph resolves MasterKeyStore on Android`() {
    val koin = startKoin {
        modules(authModule, coreModule, platformModule)
    }.koin
    val store: MasterKeyStore = koin.get()
    assertNotNull(store)
    stopKoin()
}
```
