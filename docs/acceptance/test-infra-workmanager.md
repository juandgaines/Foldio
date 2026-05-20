# Feature: Test Infra — WorkManager + instrumented-test source set

## Primary Spec: plan section "Track A — WorkManager + instrumented-test infrastructure" in `.claude/plans/continue-with-the-r5-2-cheerful-horizon.md`
## Related Specs: `docs/decisions/011-worker-accessible-master-key.md`, `docs/acceptance/r5-2b-worker-key-slot.md` (AC-014, -015, -051)

---

## Acceptance Criteria

### 1. Source-set wiring

- [ ] [AC-TI-WM-001] [ARCH] The KMP Android Library plugin's `withDeviceTestBuilder { } .configure { }` block is present in `composeApp/build.gradle.kts` inside `kotlin { android { } }`. Without it, the KMP Android library plugin does not create a deviceTest compilation and no `androidDeviceTest` source set exists.
- [ ] [AC-TI-WM-002] [ARCH] `withDeviceTestBuilder` deliberately does NOT set `sourceSetTreeName = "test"`. Setting it would link the deviceTest source set to `commonTest`, which would pull every JVM-only backtick-quoted test name (e.g. `subscribe transitions loading to loaded with storage + recents`) into the D8 dexer and fail with "Space characters in SimpleName ... are not allowed prior to DEX version 040". The default (`None`) keeps `androidDeviceTest` isolated.
- [ ] [AC-TI-WM-003] [ARCH] The configured instrumentation runner is `androidx.test.runner.AndroidJUnitRunner` via `.configure { instrumentationRunner = "..." }`.
- [ ] [AC-TI-WM-004] [ARCH] The instrumented source set lives at `composeApp/src/androidDeviceTest/kotlin/...`. (The KMP Android plugin derives source-set names as `"android" + capitalize(compilationName)`; the default compilation name is `deviceTest`, so the source set is `androidDeviceTest` — not the `androidInstrumentedTest` name used in legacy AGP DSL.)

### 2. Dependency hygiene

- [ ] [AC-TI-WM-005] [ARCH] Instrumented-test dependencies are declared via `kotlin.sourceSets.getByName("androidDeviceTest").dependencies { ... }` (typesafe accessor is not available because the KMP plugin registers the compilation lazily). Block includes `androidx.test:runner`, `androidx.test.ext:junit-ktx`, `androidx.test:core-ktx`, `androidx.work:work-testing`, `kotlin-test-junit`, `kotlinx-coroutines-test`.
- [ ] [AC-TI-WM-006] [SECURITY] `androidx.work:work-testing` does NOT appear on `:androidApp:debugRuntimeClasspath`. Verify via `./gradlew :androidApp:dependencies --configuration debugRuntimeClasspath | grep work-testing` → empty.
- [ ] [AC-TI-WM-007] [SECURITY] `androidx.test:runner` and `androidx.test:core-ktx` do NOT appear on `:composeApp:androidCompileClasspath`. Verify via `./gradlew :composeApp:dependencies --configuration androidCompileClasspath | grep -E 'test:runner|test:core'` → empty.
- [ ] [AC-TI-WM-008] [ARCH] All version entries (`androidx-test-runner = "1.6.2"`, `androidx-test-core = "1.6.1"`) live in `gradle/libs.versions.toml`; no inline versions in `composeApp/build.gradle.kts`. `androidx-work-testing` reuses the existing `androidx-work` version key (2.11.2).

### 3. Deferred R5.2b tests unblocked

- [ ] [AC-TI-WM-009] [FUNCTIONAL] `composeApp/src/androidDeviceTest/kotlin/com/plcoding/foldio/core/domain/crypto/MasterKeyStoreWorkerSlotInstrumentedTest.kt` no longer carries the `TODO(R5.2c-followup): wire androidInstrumentedTest source set + runner` header — the infra now exists.
- [ ] [AC-TI-WM-010] [FUNCTIONAL] `MasterKeyStoreWorkerSlotInstrumentedTest` is discoverable: the JUnit run report at `composeApp/build/outputs/androidTest-results/connected/androidMain/TEST-*.xml` lists all 3 cases (`enroll_then_unwrap_returns_same_bytes`, `clearWorkerKey_then_unwrap_returns_null`, `unwrap_after_cold_start_returns_same_key`).
- [ ] [AC-TI-WM-011] [FUNCTIONAL] All 3 `MasterKeyStoreWorkerSlotInstrumentedTest` cases PASS on a running emulator/device. Re-mark `AC-R5-2b-014` and `AC-R5-2b-015` in `docs/acceptance/r5-2b-worker-key-slot.md` as PASS once Track A merges.

### 4. WorkManager smoke test

- [ ] [AC-TI-WM-012] [FUNCTIONAL] `composeApp/src/androidDeviceTest/kotlin/com/plcoding/foldio/upload/data/WorkManagerInfrastructureInstrumentedTest.kt` exists, runs `WorkManagerTestInitHelper.initializeTestWorkManager(context, config)` in `@Before`, enqueues a `SmokeTestWorker` (one-time CoroutineWorker returning `Result.success()`), and asserts the resulting `WorkInfo.State == SUCCEEDED`.
- [ ] [AC-TI-WM-013] [FUNCTIONAL] `WorkManagerInfrastructureInstrumentedTest.smoke_worker_runs_and_succeeds` PASSes on a running emulator/device. This proves the WorkManager test framework (`work-testing` + `SynchronousExecutor`) is wired and that R5.2c can copy the pattern verbatim for the real `UploadWorker`.
- [ ] [AC-TI-WM-014] [ARCH] `SmokeTestWorker` is declared `internal` (file-private to the test source set), so it does not pollute the main library's public symbol surface.

### 5. Build verification

- [ ] [AC-TI-WM-015] [ARCH] `./gradlew :composeApp:assemble` succeeds (KMP library plugin uses `assemble`, not `assembleDebug` — that task does not exist on this module).
- [ ] [AC-TI-WM-016] [ARCH] `./gradlew :composeApp:assembleAndroidTest` succeeds. Proves the new source set + deps compile and dex.
- [ ] [AC-TI-WM-017] [ARCH] `./gradlew :androidApp:assembleDebug` succeeds. (Release is known-broken on the parent branch due to a pre-existing `Preview` import in `MainActivity.kt`; tracked separately — not in this PR's scope.)
- [ ] [AC-TI-WM-018] [FUNCTIONAL] `./gradlew :composeApp:connectedAndroidDeviceTest` succeeds when an emulator/device is attached. Test report lists 4 PASSes (3 worker-slot + 1 smoke), 0 failures.

### 6. R5.2b retro-PASS

- [ ] [AC-TI-WM-019] [FUNCTIONAL] `AC-R5-2b-014` (worker-slot `enroll_then_cold_read_returns_same_key`): retroactively passes via `unwrap_after_cold_start_returns_same_key` in the worker-slot test class.
- [ ] [AC-TI-WM-020] [FUNCTIONAL] `AC-R5-2b-015` (worker-slot `clearWorkerKey_then_unwrap_returns_null`): retroactively passes via the identically-named test in the worker-slot test class.
- [ ] [AC-TI-WM-021] [FUNCTIONAL] `AC-R5-2b-051` (`./gradlew :androidApp:connectedDebugAndroidTest` succeeds): the equivalent KMP task `:composeApp:connectedAndroidDeviceTest` succeeds. The legacy task name does not exist on the KMP Android library plugin — document the rename in `docs/testing/instrumented-tests.md`.

### 7. Documentation

- [ ] [AC-TI-WM-022] [DOC] `docs/testing/instrumented-tests.md` exists and documents: (a) `./gradlew :composeApp:connectedAndroidDeviceTest` invocation, (b) which test code belongs in `androidDeviceTest` vs `commonTest` vs androidUnitTest, (c) the WorkManager test recipe (`WorkManagerTestInitHelper.initializeTestWorkManager` + `SynchronousExecutor` + `TestDriver.setAllConstraintsMet(id)`), (d) link to ADR-011 and AC-R5-2b-014/-015/-051.

---

### 9. Out of Scope (Track A)

> Items below are intentionally deferred. The acceptance-verifier must mark these [OUT-OF-SCOPE] and must not FAIL this PR for their absence.

- [ ] [AC-TI-WM-OS-001] [OUT-OF-SCOPE] `androidUnitTest` source set (Robolectric-driven, for Compose UI tests that don't need a real device) — Track B.
- [ ] [AC-TI-WM-OS-002] [OUT-OF-SCOPE] Real `UploadWorkerInstrumentedTest` against the production `UploadWorker` (no such worker exists yet) — R5.2c.
- [ ] [AC-TI-WM-OS-003] [OUT-OF-SCOPE] iOS test infrastructure (XCTest, `BGTaskSchedulerTestSupport`) — separate iOS-track work.
- [ ] [AC-TI-WM-OS-004] [OUT-OF-SCOPE] Migration of any existing `commonTest` test into `androidDeviceTest` — no existing test currently needs a real device.
- [ ] [AC-TI-WM-OS-005] [OUT-OF-SCOPE] Managed-device / Gradle-managed emulator config — not required by R5.2c.
- [ ] [AC-TI-WM-OS-006] [OUT-OF-SCOPE] Fix for `androidApp:assembleRelease` `Unresolved reference 'Preview'` — pre-existing on `main`, tracked separately.

---

## Summary

| Category | Count |
|---|---|
| [ARCH] | 9 |
| [FUNCTIONAL] | 8 |
| [SECURITY] | 2 |
| [DOC] | 1 |
| [OUT-OF-SCOPE] | 6 |
| **Total** | **26** |

### Key files the verifier must inspect

| File | What to check |
|---|---|
| `composeApp/build.gradle.kts` | `withDeviceTestBuilder { }.configure { instrumentationRunner = "..." }` block inside `kotlin { android { } }`; `getByName("androidDeviceTest").dependencies { ... }` block |
| `gradle/libs.versions.toml` | `androidx-test-runner`, `androidx-test-core`, `androidx-work-testing`, `androidx-testExt-junit-ktx` entries |
| `composeApp/src/androidDeviceTest/kotlin/com/plcoding/foldio/core/domain/crypto/MasterKeyStoreWorkerSlotInstrumentedTest.kt` | Header `TODO(R5.2c-followup)` block removed |
| `composeApp/src/androidDeviceTest/kotlin/com/plcoding/foldio/upload/data/WorkManagerInfrastructureInstrumentedTest.kt` | New smoke test using `WorkManagerTestInitHelper` + `SynchronousExecutor` + internal `SmokeTestWorker` |
| `docs/testing/instrumented-tests.md` | Recipe doc exists |
