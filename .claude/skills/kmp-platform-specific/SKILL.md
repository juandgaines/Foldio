---
name: kmp-platform-specific
description: Write platform-specific code using expect/actual declarations organized by source set. Use when implementing platform APIs, adding expect/actual functions, or handling Android/iOS/Desktop differences.
---

# KMP Platform-Specific Code

Kotlin Multiplatform projects share code across Android, iOS, and Desktop. Use `expect`/`actual` declarations to provide platform-specific implementations while maintaining a common interface.

## Source Set Hierarchy

```
commonMain
├── mobileMain (Android + iOS)
│   ├── androidMain
│   └── iosMain (iosArm64, iosSimulatorArm64)
├── jvmCommonMain (Android + Desktop)
└── desktopMain (JVM Desktop only)
```

## When to Use Each Source Set

| Source Set | Platforms | Use Case |
|---|---|---|
| `commonMain` | All (Android, iOS, Desktop) | Shared business logic, interfaces, expect declarations |
| `mobileMain` | Android + iOS only | Mobile-specific code (sensors, notifications) |
| `androidMain` | Android only | Android SDK APIs, Android-specific implementations |
| `iosMain` | iOS only (all simulators + devices) | Swift interop, iOS-only frameworks |
| `jvmCommonMain` | Android + Desktop | JVM-specific networking (OkHttp), file I/O |
| `desktopMain` | Desktop only | Desktop UI integration, file system APIs |

## expect/actual Pattern

**In commonMain:**
```kotlin
expect class MyService {
    suspend fun doSomething(): String
}

expect fun getPlatformName(): String
```

**Provide actual implementations in each target:**
- `androidMain/kotlin/.../MyService.kt` — Android impl
- `iosMain/kotlin/.../MyService.kt` — iOS impl
- `desktopMain/kotlin/.../MyService.kt` — Desktop impl

Compiler verifies all expect declarations have actuals.

## Common Platform Patterns

1. **Connectivity Monitoring** — Android: BroadcastReceiver, iOS: NWPathMonitor, Desktop: periodic polling
2. **File Storage** — Android: Context.filesDir, iOS: DocumentsDirectory, Desktop: app data folder
3. **Network Engine** — Android: OkHttp, iOS: Darwin, Desktop: OkHttp
4. **Push Notifications** — Android: Firebase, iOS: APNs, Desktop: local notifications
5. **Thread/Coroutine Scheduling** — Common via kotlinx.coroutines, platform Dispatchers for native
6. **Logging** — Android: Logcat, iOS: NSLog, Desktop: stdout
7. **Exception Handling** — Use `platformSafeCall` for exception wrapping per platform

## See Also

- **Expect/Actual patterns:** `kmp-platform-specific/examples/expect-actual-patterns.md` — ConnectivityObserver, platformSafeCall, DI modules, Ktor engines
- **kmp-di-module** — Registering platform-specific modules with Koin
- **kmp-api-service** — Platform-specific HTTP client configuration
- **kmp-dispatcher-provider** — Platform-specific coroutine dispatchers
