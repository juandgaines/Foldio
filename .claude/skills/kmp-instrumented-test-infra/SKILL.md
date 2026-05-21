---
name: kmp-instrumented-test-infra
description: Wire the androidDeviceTest source set in a KMP module that uses com.android.kotlin.multiplatform.library — registration via withDeviceTestBuilder, the androidDeviceTest vs androidInstrumentedTest name quirk, dependencies (androidx.test runner + ext.junit-ktx + rules + work-testing), GrantPermissionRule, WorkManagerTestInitHelper, the sourceSetTreeName deliberately-unset gotcha, and the androidDeviceTest manifest override for FGS-type Workers. Use when writing instrumented tests for real Keystore / real WorkManager / real Room or whenever a test needs a real Android API surface (Context, Keystore, WorkManager, SQLCipher) that can't run on a vanilla JVM.
---

# KMP Instrumented Test Infra

Setup + patterns for `androidDeviceTest` in a KMP module that uses the new `com.android.kotlin.multiplatform.library` plugin. Codifies what `docs/testing/instrumented-tests.md` documents + the PR #105 additions (GrantPermissionRule, FGS-type manifest override) that landed after the original infra in Track A PR #104.

## TL;DR — How to run

```bash
adb devices                                       # confirm "device" status, not offline
./gradlew :composeApp:connectedAndroidDeviceTest  # runs all instrumented tests
open composeApp/build/outputs/androidTest-results/connected/androidMain/TEST-*.xml
```

## Gradle wiring

In a KMP library module's `build.gradle.kts`:

```kotlin
kotlin {
    android {
        // ... existing config ...

        withDeviceTestBuilder {
            // intentionally unset — see "sourceSetTreeName gotcha" below
        }.configure {
            instrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        }
    }

    sourceSets {
        // ... existing source sets ...

        getByName("androidDeviceTest").dependencies {
            implementation(libs.kotlin.testJunit)
            implementation(libs.androidx.test.runner)
            implementation(libs.androidx.test.core.ktx)
            implementation(libs.androidx.test.rules)                  // PR #105 — GrantPermissionRule
            implementation(libs.androidx.testExt.junit.ktx)
            implementation(libs.androidx.work.testing)                 // for WorkManagerTestInitHelper
            implementation(libs.kotlinx.coroutines.test)
        }
    }
}
```

## Three name quirks you will hit

### 1. Source set is `androidDeviceTest`, not `androidInstrumentedTest`

AGP derives the name as `"android" + capitalize(compilationName)`; the default `compilationName = "deviceTest"`. The legacy `androidInstrumentedTest` name does NOT exist on KMP library modules. Place tests under `<module>/src/androidDeviceTest/kotlin/...`.

### 2. Task is `:composeApp:connectedAndroidDeviceTest`, not `:connectedDebugAndroidTest`

KMP library modules have no buildType variants — no Debug/Release split — so the legacy `connected<BuildType>AndroidTest` task name family doesn't apply.

### 3. Typesafe accessor `androidDeviceTest.dependencies { }` doesn't work

Use `getByName("androidDeviceTest").dependencies { }`. The KMP plugin registers the compilation lazily after the `kotlin {}` block is evaluated, so Gradle hasn't generated the typesafe accessor yet.

## `sourceSetTreeName` deliberately-unset gotcha

Don't set `withDeviceTestBuilder { sourceSetTreeName = "test" }`. That makes `androidDeviceTest` inherit from `commonTest`, which dexes every JVM-only test class into the test APK. Many `commonTest` tests use Kotlin backtick-quoted names with spaces (e.g. `` `subscribe transitions loading to loaded with storage + recents` ``), and D8 refuses to dex method names with spaces in `SimpleName` for `minSdk < 36`.

Keeping the default `sourceSetTreeName = null` isolates `androidDeviceTest` from `commonTest`. The two source sets share NO code. If a future test needs cross-platform `expect`/`actual` for instrumented coverage, the fix is per-test: add a curated subset to a separate tree, or manually `srcDir` files into `androidDeviceTest`.

## WorkManager test recipe

Use `androidx.work:work-testing` with `WorkManagerTestInitHelper`:

```kotlin
@RunWith(AndroidJUnit4::class)
class MyWorkerInstrumentedTest {
    private lateinit var context: Context

    @Before fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        val config = Configuration.Builder()
            .setExecutor(SynchronousExecutor())              // run on the calling thread
            .setMinimumLoggingLevel(android.util.Log.DEBUG)
            .build()
        WorkManagerTestInitHelper.initializeTestWorkManager(context, config)
    }

    @Test fun worker_succeeds() = runTest {
        val req = OneTimeWorkRequestBuilder<MyWorker>().build()
        val wm = WorkManager.getInstance(context)
        wm.enqueue(req).result.get()

        val info = wm.getWorkInfoById(req.id).get()
            ?: error("getWorkInfoById returned null")
        assertEquals(WorkInfo.State.SUCCEEDED, info.state)
    }
}
```

`SynchronousExecutor` runs `doWork()` on the test thread — by the time `enqueue(req).result.get()` returns, the Worker has completed. No `Thread.sleep`, no polling.

### Constraint-gated Workers — advance via the test driver

```kotlin
val driver = WorkManagerTestInitHelper.getTestDriver(context)!!
driver.setAllConstraintsMet(req.id)            // satisfy network / charging / idle
// driver.setInitialDelayMet(req.id)           // for OneTimeWorkRequest.setInitialDelay
// driver.setPeriodDelayMet(req.id)            // for PeriodicWorkRequest
```

### Koin DI inside the Worker

If your Worker uses `KoinComponent.by inject()`, stand up a minimal Koin graph in `@Before`:

```kotlin
@Before fun setUp() {
    if (KoinPlatformTools.defaultContext().getOrNull() != null) stopKoin()
    startKoin {
        modules(
            module {
                single<UploadRepository> { fakeRepository }
                single<MasterKeyStore> { fakeStore }
                single { WorkerMasterKeyProvider(get()) }
            }
        )
    }
    // ... initializeTestWorkManager ...
}

@After fun tearDown() {
    stopKoin()
}
```

## GrantPermissionRule for runtime permissions

Pre-grant POST_NOTIFICATIONS (and other runtime permissions) so they don't gate the test. Requires `androidx.test:rules` on the classpath:

```kotlin
@get:Rule
val notificationsPermission: GrantPermissionRule =
    GrantPermissionRule.grant(Manifest.permission.POST_NOTIFICATIONS)
```

Self-skips on API ≤ 32 (no runtime permission needed there). On API 33+ this removes the flake where the foreground-promoted notification silently degrades on emulators that don't auto-grant.

## `androidDeviceTest/AndroidManifest.xml` override (FGS-type Workers)

If your Worker calls `setForeground(...)` with `FOREGROUND_SERVICE_TYPE_DATA_SYNC` (typical for upload / download / sync), the test APK needs the SAME permission + `SystemForegroundService` override that the production `androidApp` manifest has. The test APK builds in isolation — the production manifest doesn't reach it.

Create `<module>/src/androidDeviceTest/AndroidManifest.xml`:

```xml
<?xml version="1.0" encoding="utf-8"?>
<manifest xmlns:android="http://schemas.android.com/apk/res/android"
    xmlns:tools="http://schemas.android.com/tools">

    <uses-permission android:name="android.permission.FOREGROUND_SERVICE" />
    <uses-permission android:name="android.permission.FOREGROUND_SERVICE_DATA_SYNC" />
    <uses-permission android:name="android.permission.POST_NOTIFICATIONS" />

    <application>
        <!-- Replace WorkManager's library-manifest SystemForegroundService entry
             with one that declares android:foregroundServiceType. tools:replace
             (not tools:node="merge") is required to propagate the attribute. -->
        <service
            android:name="androidx.work.impl.foreground.SystemForegroundService"
            android:foregroundServiceType="dataSync"
            tools:replace="android:foregroundServiceType" />
    </application>
</manifest>
```

Without this, every test calling `setForeground` will crash with `InvalidForegroundServiceTypeException: Starting FGS with type none... has been prohibited`. The exception fires from inside SystemForegroundService's background thread and propagates across system_server IPC — your test class's try/catch in `doWork` won't catch it.

Verify the merged test manifest after build:

```bash
grep -E "FOREGROUND_SERVICE_DATA_SYNC|SystemForegroundService|foregroundServiceType" \
  composeApp/build/intermediates/packaged_manifests/androidDeviceTest/processAndroidDeviceTestManifest/AndroidManifest.xml
```

Should show all three lines.

## What belongs where

| Test target | Source set | Examples |
|---|---|---|
| Pure domain / data logic (no `Context`) | `commonTest` | Repo tests with fakes, VM tests with `runTest` |
| Real AndroidKeystore / real Keychain | `androidDeviceTest` / `iosTest` | `MasterKeyStoreWorkerSlotInstrumentedTest` |
| Real WorkManager pipeline | `androidDeviceTest` | `WorkManagerInfrastructureInstrumentedTest`, `UploadWorkerInstrumentedTest` |
| Real Room driver / SQLCipher native open | `androidDeviceTest` | (future) |
| Compose UI screen tests | `androidApp/src/test/` Robolectric | Track B `FileBrowserScreenTest` |
| JVM-only crypto actual (BouncyCastle Argon2id) | `androidApp/src/test/` | `Argon2idKdfTest` |

**Rule of thumb:** if the test needs a real Android API surface (Context, Keystore, WorkManager, SQLCipher native lib) and can't run on a vanilla JVM, it belongs in `androidDeviceTest`. Everything else stays in `commonTest`.

## Verify no test deps leak to release

The instrumented test deps should only land on `androidDeviceTestRuntimeClasspath`. Verify with:

```bash
./gradlew :composeApp:dependencies --configuration androidCompileClasspath | grep -E 'work-testing|test:runner|test:core'
./gradlew :androidApp:dependencies --configuration debugRuntimeClasspath  | grep work-testing
```

Both should be empty. If they're not, the dep was added to the wrong source set or the wrong configuration.

## Common pitfalls

| Pitfall | Why | Fix |
|---|---|---|
| `:composeApp:connectedDebugAndroidTest` task not found | KMP library module has no buildType variants | Use `:composeApp:connectedAndroidDeviceTest` |
| D8 rejects test class with "Space characters in SimpleName ... not allowed" | `sourceSetTreeName = "test"` linked `commonTest` (which has backtick-quoted names) | Leave `sourceSetTreeName` unset; isolated `androidDeviceTest` |
| `androidDeviceTest.dependencies { }` typesafe accessor unresolved | KMP plugin registers the compilation lazily | `getByName("androidDeviceTest").dependencies { }` |
| `InvalidForegroundServiceTypeException` on every Worker test | Test APK manifest missing `FOREGROUND_SERVICE_DATA_SYNC` + service override | Add `<module>/src/androidDeviceTest/AndroidManifest.xml` per above |
| `Permission Denial` on test that calls `setForeground` on API 33+ | POST_NOTIFICATIONS not granted on test emulator | Add `@get:Rule GrantPermissionRule.grant(...)` |
| Worker test times out / never completes | Default WorkManager executor races test thread | Use `Configuration.Builder().setExecutor(SynchronousExecutor())` in test init |
| Test runs locally but fails on CI | Different emulator API level; check FGS type behavior across API 33 / 34 / 36 | Match CI emulator API to local emulator API; or use multiple emulator targets in `connectedAndroidDeviceTest` |
| No connected device error | No emulator running / phone unauthorized | `adb devices`, accept the on-device USB-debugging prompt, or boot an emulator |

## Cross-references

- **kmp-testing** — the test pattern stack (Turbine, AssertK, Robot pattern, fakes) that the assertions inside instrumented tests use.
- **kmp-background-task** — Flavor B Worker pattern that needs FGS-type manifest overrides + GrantPermissionRule in the test APK.
- **kmp-encryption** — `MasterKeyStore` slots the instrumented Keystore tests exercise.
- `docs/testing/instrumented-tests.md` — Foldio's local reference doc this skill summarizes (use that for deeper rationale + build-system internals).
- `composeApp/src/androidDeviceTest/kotlin/com/plcoding/foldio/upload/data/UploadWorkerInstrumentedTest.kt` — reference impl for Koin + WorkManagerTestInitHelper + GrantPermissionRule.
- `composeApp/src/androidDeviceTest/AndroidManifest.xml` — reference manifest with the FGS-type override.
