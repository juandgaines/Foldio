# Acceptance Checklist — Track B: Compose UI + Navigation Test Infrastructure

Branch: `feature/test-infra-compose-navigation`
Worktree: `/Users/juandroiddev/Documents/pl-coding/mentorship/foldio-test-infra-ui`
Date: 2026-05-20

## Scope

Establish the Compose UI + Navigation test infrastructure (Robot pattern,
Compose test runner, `TestNavHostController`) with starter tests that prove
the stack works end-to-end. Future feature PRs (W5a, W5b, …) extend with
their own screen tests using the same pattern.

## Acceptance Criteria

| ID | Criterion | Evidence |
|---|---|---|
| AC-TI-UI-001 | `:androidApp` declares `testImplementation` deps for Compose UI test (AndroidX `ui-test-junit4-android`), Robolectric, `androidx.navigation:navigation-testing`, `androidx.test.ext:junit`, Turbine, AssertK, `kotlin-test-junit`. Also declares `debugImplementation(libs.androidx.compose.ui.test.manifest)` so AGP merges `ComponentActivity` into the manifest Robolectric reads. | `androidApp/build.gradle.kts` `dependencies { ... }` block — Track B section. |
| AC-TI-UI-002 | `:composeApp commonTest` exposes Compose Multiplatform `ui-test` so `runComposeUiTest { ... }` is callable from `commonTest`. | `composeApp/build.gradle.kts` `commonTest.dependencies { implementation(libs.compose.ui.test) }`. |
| AC-TI-UI-003 | `gradle/libs.versions.toml` declares Robolectric, CMP `compose-ui-test`, AndroidX `compose-ui-test-junit4-android` + `compose-ui-test-manifest`, AndroidX `navigation-testing`, Turbine, AssertK with deterministic versions (no `+` ranges). | `[versions]` block has `robolectric`, `turbine`, `assertk`, `androidxComposeUiTest`, `androidxNavigationTesting`; `[libraries]` block declares each artifact. |
| AC-TI-UI-004 | `androidApp` exposes `unitTests.isIncludeAndroidResources = true` so Robolectric can resolve Compose resources at test time. | `androidApp/build.gradle.kts` `android { testOptions { ... } }` block — already configured for screenshot tests; reused for Track B. |
| AC-TI-UI-005 | Robot base class exists with helpers for `assertTextVisible`, `assertTagVisible`, `assertTagHidden`, `assertContentDescriptionVisible`, `clickTag`, `clickText`. All helpers return `apply { ... }` so calls chain. | `androidApp/src/test/kotlin/com/plcoding/foldio/testing/robot/Robot.kt`. |
| AC-TI-UI-006 | `FileBrowserRobot` extends `Robot` and exposes at minimum: `setContent(state, items?, onAction)`, `assertFabVisible`, `assertFabHidden`, `clickFab`, `assertItemVisible(name)`, `assertEmptyStateVisible`. | `androidApp/src/test/kotlin/com/plcoding/foldio/filemanagement/presentation/browser/FileBrowserRobot.kt`. |
| AC-TI-UI-007 | `FileBrowserScreenTest` defines four passing JUnit4 tests using `AndroidJUnit4` + Robolectric SDK 34: empty state, populated list, FAB hidden in selection mode, FAB click dispatches `OnFabClick`. | `androidApp/src/test/kotlin/com/plcoding/foldio/filemanagement/presentation/browser/FileBrowserScreenTest.kt`. Run `./gradlew :androidApp:testDebugUnitTest --tests "*FileBrowserScreenTest*"`. |
| AC-TI-UI-008 | `HomeNavGraphTest` defines two passing `TestNavHostController` tests: start destination resolves to `HomeRoute`; `navController.navigate(FileBrowserRoute(openParentId = "rootId"))` lands on `FileBrowserRoute` AND `toRoute<FileBrowserRoute>()` returns `openParentId == "rootId"`. | `androidApp/src/test/kotlin/com/plcoding/foldio/navigation/HomeNavGraphTest.kt`. |
| AC-TI-UI-009 | `FoldioFabTest` defines three `runComposeUiTest` cases in `commonTest`: enabled click fires, disabled click is ignored, FAB exposes `Role.Button` semantics. The test compiles cleanly into the iOS sim klibrary (`./gradlew :composeApp:compileTestKotlinIosSimulatorArm64`). Pre-existing Clibsodium link blocker (project memory `feedback_ios_embedandsign_vs_cocoapods`) prevents `iosSimulatorArm64Test` from running today; unblocking it is out of scope. `:composeApp` does not generate Android JVM unit-test tasks under `androidMultiplatform`, so JVM-side coverage of the FAB lives in `FileBrowserScreenTest`. | `composeApp/src/commonTest/kotlin/com/plcoding/foldio/core/designsystem/components/FoldioFabTest.kt`. |
| AC-TI-UI-010 | Production `FileBrowserScreen` adds `Modifier.testTag(FileBrowserTestTags.UPLOAD_FAB)` to the upload FAB. Constants live in a top-level `object FileBrowserTestTags` in the same file. | `composeApp/.../FileBrowserScreen.kt` — `FoldioFab(modifier = Modifier.testTag(FileBrowserTestTags.UPLOAD_FAB), ...)` plus `object FileBrowserTestTags` at file end. |
| AC-TI-UI-011 | `docs/testing/compose-ui-tests.md` documents: stack table, where each kind of test lives, 3-step recipe for a new screen Robot, `TestNavHostController` recipe, when to use `commonTest + runComposeUiTest`, run commands, coordination with Track A, out-of-scope items. | `docs/testing/compose-ui-tests.md`. |
| AC-TI-UI-012 | `./gradlew :androidApp:assembleDebug` succeeds (`:composeApp` has no `assembleDebug` task under `androidMultiplatform`; the host app build covers compilation of all `:composeApp` source sets transitively). | Build log (Phase verification). |
| AC-TI-UI-013 | `./gradlew :androidApp:testDebugUnitTest` runs and passes the 4 + 2 = 6 starter Robolectric tests AND the pre-existing `PasswordKdfTest`. | Test report at `androidApp/build/reports/tests/testDebugUnitTest/`. |
| AC-TI-UI-014 | `./gradlew :composeApp:compileTestKotlinIosSimulatorArm64` succeeds, proving the new `FoldioFabTest` type-checks against every KMP target. Actual `iosSimulatorArm64Test` execution is blocked by pre-existing Clibsodium link error (NOT regressed by Track B). | Build log. |
| AC-TI-UI-015 | `./gradlew :androidApp:assembleRelease` outcome unchanged by Track B. (Pre-existing release-build break in `MainActivity.kt:8` references `androidx.compose.ui.tooling.preview.Preview` which is `debugImplementation` only — confirmed identical on `git stash` baseline.) | Build log + stash bisection. |
| AC-TI-UI-016 | `./gradlew :androidApp:lintDebug` passes. `:composeApp` has no lint task under `androidMultiplatform`. | Lint report at `androidApp/build/reports/lint-results-debug.html`. |

## Out of scope (explicit non-goals)

| ID | Item | Why |
|---|---|---|
| OOS-001 | Migrating the 43 existing `commonTest` ViewModel tests from `kotlin.test` to AssertK + Turbine. | They work today; rewrite is churn. Existing patterns and the new ones can coexist. |
| OOS-002 | Per-screen Compose UI tests for every screen in the codebase. | Track B ships infrastructure + one starter (FileBrowser). Feature PRs add screen tests for whatever surface they touch. |
| OOS-003 | Espresso instrumented UI tests, real-device device-farm runs. | Track A covers hardware-backed instrumentation. |
| OOS-004 | Golden screenshot tests / Figma-vs-code visual comparison. | Already handled by the `kmp-compose-screenshot` + `kmp-visual-comparison` skills and the `androidApp/src/screenshotTest/` source set. |
| OOS-005 | A test for the real `homeNavGraph(navController)` rendering with Koin VMs wired. | Pulls the whole DI graph — wrong shape for navigation infra verification. Navigation tests stand up a tiny test-only NavHost using the same typed route classes. |
| OOS-006 | A populated paging-list golden screenshot test for FileBrowser. | Known limitation: `collectAsLazyPagingItems` renders `LoadState.Loading` on first frame; covered by Recents (non-paged) screenshot tests instead. Track B's `FileBrowserScreenTest.populated list renders item rows` works because it asserts on text presence after idle, not pixels. |

## Verification commands

```bash
# 1. Compile
./gradlew :composeApp:assembleDebug

# 2. Run Track B starter tests (Robolectric, JVM)
./gradlew :androidApp:testDebugUnitTest --tests "com.plcoding.foldio.filemanagement.presentation.browser.FileBrowserScreenTest" \
                                       --tests "com.plcoding.foldio.navigation.HomeNavGraphTest"

# 3. Run cross-platform commonTest (incl. FoldioFabTest on Android JVM)
./gradlew :composeApp:allTests

# 4. Verify no test-dep leakage to release
./gradlew :androidApp:assembleRelease

# 5. Lint
./gradlew :composeApp:lint
```

## Robot pattern conformance (per android-testing skill)

| Skill rule | Track B compliance |
|---|---|
| Methods return `apply { ... }` for chaining | Yes — every helper in `Robot.kt` and `FileBrowserRobot.kt`. |
| Base class with composeTestRule + common helpers | Yes — `Robot` base. |
| One Robot subclass per screen | Yes — `FileBrowserRobot` is the seed; future screens follow the same shape. |
| Inject test dispatchers via `DispatcherProvider` | Already established — Track B doesn't change VM injection. |
| Use Turbine for Flow assertions | Available — not exercised yet because starter tests are UI-level. |
| Use AssertK for fluent assertions | Yes — `assertThat(...).isEqualTo(...)`. |
