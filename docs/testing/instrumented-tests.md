# Instrumented (`androidDeviceTest`) tests

This guide covers Android instrumented tests in `composeApp` — the source set
that runs against a real device or emulator (real AndroidKeystore, real
WorkManager, real Room driver, real `Context.filesDir`).

For unit-test patterns (commonTest, MockK, Turbine, JVM-only), see ADR-002 and
the existing test files under `composeApp/src/commonTest/`.

## TL;DR — How to run

Requires a connected device (USB-attached phone) or a running emulator:

```bash
# 1. Boot or attach a device
adb devices                                  # confirm "device" status (not "offline" / "unauthorized")
# (or:  emulator -avd <YourAvdName> &)

# 2. Run all instrumented tests
./gradlew :composeApp:connectedAndroidDeviceTest

# 3. Inspect the JUnit XML report
open composeApp/build/outputs/androidTest-results/connected/androidMain/TEST-*.xml
```

If no device is attached, the task fails fast with
`No connected devices!`. There is no headless / Robolectric mode for this
source set — that's what `androidUnitTest` (Track B, future) will be for.

> **Task name gotcha.** The legacy AGP task `:composeApp:connectedDebugAndroidTest`
> does NOT exist on this module. The KMP Android library plugin
> (`com.android.kotlin.multiplatform.library`) has no buildType variants for
> library modules and exposes a single `connectedAndroidDeviceTest` task
> instead.

## What belongs where

| Test target | Source set | Layout | Examples |
|---|---|---|---|
| Pure domain / data logic (no Android `Context`) | `commonTest` | `composeApp/src/commonTest/kotlin/...` | Repository tests with fakes, ViewModel tests with `runTest` |
| Real AndroidKeystore / real Keychain | `androidDeviceTest` / `iosTest` | `composeApp/src/androidDeviceTest/kotlin/...` | `MasterKeyStoreWorkerSlotInstrumentedTest` |
| Real WorkManager pipeline | `androidDeviceTest` | `composeApp/src/androidDeviceTest/kotlin/...` | `WorkManagerInfrastructureInstrumentedTest` |
| Real Room driver / SQLCipher open | `androidDeviceTest` / `iosTest` | `composeApp/src/androidDeviceTest/kotlin/...` | (future — none yet) |
| Compose UI rendering | `androidUnitTest` (Robolectric) | TBD — Track B | (future — none yet) |
| JVM-only crypto actual (BouncyCastle Argon2id) | `androidApp/src/test` | already in repo | `Argon2idKdfTest` |

**Rule of thumb:** if the test needs a real Android API surface (Context,
Keystore, WorkManager, Room+SQLCipher native lib) and can't run on a vanilla
JVM, it belongs in `androidDeviceTest`. Everything else — including most
ViewModel tests, most repository tests, all domain logic — stays in
`commonTest`.

### Why not put everything in `commonTest`?

`commonTest` runs on the JVM via `:composeApp:allTests` (no emulator
required) and shares with iOS (`:composeApp:iosSimulatorArm64Test`). It's
strictly faster. But the JVM has no Android Keystore, no WorkManager, no
SQLCipher native library. Anything that touches those must run on a real
runtime.

### Why a separate dir, not just `commonTest` with `expect`/`actual`?

`commonTest` tests are dexed into the `androidDeviceTest` APK if the source
set tree links them (`withDeviceTestBuilder { sourceSetTreeName = "test" }`).
We **deliberately don't** link them — many `commonTest` tests use Kotlin
backtick-quoted method names with spaces (e.g.
`` `subscribe transitions loading to loaded with storage + recents` ``),
and D8 rejects spaces in `SimpleName` for `minSdk < 36`. Keeping the
deviceTest source set isolated (default `sourceSetTreeName = null`) sidesteps
the dex-time crash without forcing a global rename of well-named JVM tests.

If we ever need cross-platform `expect`/`actual` for instrumented tests, the
fix is per-test: add the JVM `commonTest` variant to a *separate* tree, or
manually `srcDir` a curated subset into `androidDeviceTest`.

## WorkManager test recipe

Use `androidx.work:work-testing` with `WorkManagerTestInitHelper`:

```kotlin
@RunWith(AndroidJUnit4::class)
class MyWorkerInstrumentedTest {
    private lateinit var context: Context

    @Before fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        val config = Configuration.Builder()
            .setExecutor(SynchronousExecutor())  // run on the calling thread
            .setMinimumLoggingLevel(Log.DEBUG)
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

**For constraint-gated workers** (network type, charging, idle), advance
constraints via the test driver:

```kotlin
val driver = WorkManagerTestInitHelper.getTestDriver(context)!!
driver.setAllConstraintsMet(req.id)
// or driver.setPeriodDelayMet(req.id) for periodic
// or driver.setInitialDelayMet(req.id) for delayed
```

`SynchronousExecutor` runs the worker on the test thread, so by the time
`enqueue(req).result.get()` returns, `doWork()` has completed (success or
failure). No `Thread.sleep`, no polling.

See `composeApp/src/androidDeviceTest/kotlin/com/plcoding/foldio/upload/data/WorkManagerInfrastructureInstrumentedTest.kt`
for a working pattern. R5.2c's `UploadWorkerInstrumentedTest` will copy this
verbatim, swapping `SmokeTestWorker` for the real `UploadWorker`.

## Tests currently in `androidDeviceTest`

| Test class | What it proves | Related AC |
|---|---|---|
| `MasterKeyStoreWorkerSlotInstrumentedTest` | Worker-accessible master key slot wraps/unwraps via AndroidKeyStore + disk blob, survives cold-start, clears synchronously | `AC-R5-2b-014`, `AC-R5-2b-015`, `AC-R5-2b-051`; see [ADR-011](../decisions/011-worker-accessible-master-key.md) |
| `WorkManagerInfrastructureInstrumentedTest` | `work-testing` is wired and `WorkManagerTestInitHelper.initializeTestWorkManager` runs a worker end-to-end | `AC-TI-WM-012`, `AC-TI-WM-013` |

## Build system internals

The `androidDeviceTest` source set is created by AGP's KMP Android library
plugin only when `withDeviceTestBuilder { } .configure { }` is called in
`composeApp/build.gradle.kts`. Without it, no compilation, no source set,
no task. The source-set name is fixed by AGP as `"android" +
capitalize("deviceTest")` — you cannot rename it without going through the
internal `KotlinMultiplatformAndroidCompilationBuilderImpl` (not exposed in
the public DSL).

Dependencies must be added via
`kotlin.sourceSets.getByName("androidDeviceTest").dependencies { ... }`. The
typesafe accessor `androidDeviceTest.dependencies { }` does NOT work because
the KMP plugin registers the compilation lazily after the `kotlin {}` block
is evaluated, so Gradle hasn't generated the accessor at evaluation time.

The instrumented test deps (`androidx.test:runner`, `androidx.test.ext:junit-ktx`,
`androidx.test:core-ktx`, `androidx.work:work-testing`, `kotlin-test-junit`,
`kotlinx-coroutines-test`) only land on the `androidDeviceTestRuntimeClasspath`
configuration. They are NOT present on `androidCompileClasspath` (the main
library) or `debugRuntimeClasspath` (the `:androidApp` runtime), so they
never ship in a release APK. Verify with:

```bash
./gradlew :composeApp:dependencies --configuration androidCompileClasspath | grep -E 'work-testing|test:runner|test:core'   # must be empty
./gradlew :androidApp:dependencies --configuration debugRuntimeClasspath  | grep work-testing                              # must be empty
```
