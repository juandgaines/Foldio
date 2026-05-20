# Compose UI + Navigation Tests

Track B test-infra (2026-05-20). Establishes the Robot pattern + Compose
UI test stack so feature PRs can add screen-level coverage without
reinventing the wheel each time.

The stack:

| Layer | Tool | Why |
|---|---|---|
| Test runner | JUnit4 + `AndroidJUnit4` | Required by Android Compose UI test rules (`createComposeRule`, `TestNavHostController`) on Robolectric. JUnit5 is not used here even though the user-supplied `android-testing` skill leans on it — JUnit5 needs extra glue on Android and the team's existing `commonTest` suite is `kotlin.test`. |
| Compose runner (JVM/Android) | `androidx.compose.ui:ui-test-junit4-android` + Robolectric | Headless rendering with `setContent` — no emulator. `org.jetbrains.compose.ui:ui-test-junit4` does not ship a JVM artifact for Android, so we use the AndroidX coordinates here. |
| Compose UI test manifest | `androidx.compose.ui:ui-test-manifest` via `debugImplementation` | Registers `ComponentActivity` in the merged debug manifest so `createComposeRule()`'s `ActivityScenario` can launch it. Must be `debugImplementation` (NOT `testImplementation`) — Robolectric reads the merged debug manifest, not test-classpath manifests. |
| Compose runner (KMP common) | `org.jetbrains.compose.ui:ui-test` (`runComposeUiTest`) | Runs on every KMP target including iOS simulator. Used for stateless DS atoms only. |
| Navigation | `androidx.navigation:navigation-testing` (`TestNavHostController`) | Drive nav transitions in a test, then assert current destination + arguments. |
| Assertions | AssertK | Fluent + DSL-aligned with the user-supplied skill. |
| Flow assertions | Turbine | Available for VM tests that surface `Channel<Event>` or `StateFlow`. |
| Coroutines | `UnconfinedTestDispatcher` via `kotlinx-coroutines-test` | Already configured project-wide via `DispatcherProvider`. |

## Where each kind of test lives

The choice of source set is constrained — see ADR-? for the long version.

| Test kind | Source set | Why here |
|---|---|---|
| Full screen UI tests + navigation tests | `androidApp/src/test/` | `:composeApp` uses `com.android.kotlin.multiplatform.library` which does **not** generate Android JVM unit-test tasks (only `iosSimulatorArm64Test`). Real Compose-on-Robolectric tests therefore live in `:androidApp` where `com.android.application` provides a normal `test/` source set. |
| Cross-platform DS atom tests | `composeApp/src/commonTest/` | Stateless DS components (FoldioFab, FoldioSnackbar) should pass on Android AND iOS. `runComposeUiTest` from `org.jetbrains.compose.ui:ui-test` is multiplatform. |
| Hardware-backed tests (real Keystore, real WorkManager, real Room) | `androidApp/src/androidTest/` | Track A — see `docs/testing/instrumented-tests.md`. |

## Robot pattern

Every screen gets a `Robot` (subclass of `com.plcoding.foldio.testing.robot.Robot`).
The base class provides the generic Compose helpers (`assertTextVisible`,
`assertTagVisible`, `assertTagHidden`, `clickTag`, `clickText`,
`assertContentDescriptionVisible`); subclasses add screen-specific verbs
that read in business vocabulary.

### Three-step recipe for a new screen

#### 1. Add `testTag`s to the screen for non-text affordances

```kotlin
// In FileBrowserScreen.kt
FoldioFab(
    onClick = { onAction(FileBrowserAction.OnFabClick) },
    modifier = Modifier.testTag(FileBrowserTestTags.UPLOAD_FAB),
    ...
)

object FileBrowserTestTags {
    const val UPLOAD_FAB: String = "fileBrowserUploadFab"
}
```

Rule of thumb: only add a testTag when there's no user-visible text or
`contentDescription` to match on, OR when the text/CD is ambiguous (two
buttons on the same screen with the same label). Otherwise prefer
`assertTextVisible` / `assertContentDescriptionVisible` so tests double as
accessibility coverage.

#### 2. Create the screen's Robot

```kotlin
// In androidApp/src/test/kotlin/.../FileBrowserRobot.kt
internal class FileBrowserRobot(
    composeTestRule: ComposeContentTestRule,
) : Robot(composeTestRule) {

    fun setContent(
        state: FileBrowserState,
        items: List<Item>? = null,
        onAction: (FileBrowserAction) -> Unit = {},
    ) = apply {
        val pagingFlow = flowOf(PagingData.from(items.orEmpty(), terminalLoadStates))
        composeTestRule.setContent {
            FoldioTheme {
                FileBrowserScreen(
                    state = state,
                    pagedItems = pagingFlow,
                    refreshSignal = emptyFlow(),
                    onAction = onAction,
                    snackbarHostState = remember { SnackbarHostState() },
                )
            }
        }
    }

    fun assertFabVisible() = apply { assertTagVisible(FileBrowserTestTags.UPLOAD_FAB) }
    fun clickFab() = apply { clickTag(FileBrowserTestTags.UPLOAD_FAB) }
    fun assertEmptyStateVisible() = apply { assertTextVisible("No files yet") }
}
```

Notes:
- Always wrap in `FoldioTheme` — that's how the app renders in production.
- Use the stateless `Screen` composable, not the `ScreenRoot` (which uses Koin).
- Default `onAction = {}` so happy-path render-only tests stay terse.
- Every method returns `apply { ... }` so call sites chain.

#### 3. Write the test class

```kotlin
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = TestApplication::class)
internal class FileBrowserScreenTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val robot by lazy { FileBrowserRobot(composeTestRule) }

    @Test
    fun `FAB click dispatches OnFabClick`() {
        var lastAction: FileBrowserAction? = null
        robot
            .setContent(
                state = FileBrowserState(isOffline = false),
                onAction = { lastAction = it },
            )
            .assertFabVisible()
            .clickFab()
        assertThat(lastAction).isEqualTo(FileBrowserAction.OnFabClick)
    }
}
```

**Always set `application = TestApplication::class`.** The real `FoldioApplication.onCreate` calls `initKoin(...)` which eagerly resolves the full DI graph (Keystore-backed token store, SyncDispatcher, etc.) — Robolectric has no AndroidKeyStore so that boot crashes before your test runs. `TestApplication` is an empty `Application` in `com.plcoding.foldio.testing` exactly for this.

## Navigation test recipe

`TestNavHostController` drives a `NavHost` in a test. Because production
graphs depend on Koin (each `composable<Route>` calls `koinViewModel(...)`),
**don't render the real `homeNavGraph()` in tests** — that pulls the whole
DI graph. Instead, wire a tiny test-only NavHost that uses the SAME typed
route classes:

```kotlin
@Test
fun `navigating to FileBrowserRoute extracts openParentId via toRoute`() {
    lateinit var navController: TestNavHostController
    var extractedParentId: String? = "<not-set>"
    composeTestRule.setContent {
        navController = TestNavHostController(ApplicationProvider.getApplicationContext()).apply {
            navigatorProvider.addNavigator(ComposeNavigator())
        }
        FoldioTheme {
            NavHost(navController = navController, startDestination = HomeRoute) {
                composable<HomeRoute> { Text("home") }
                composable<FileBrowserRoute> { backStackEntry ->
                    extractedParentId = backStackEntry.toRoute<FileBrowserRoute>().openParentId
                    Text("file-browser")
                }
            }
        }
    }
    composeTestRule.runOnIdle {
        navController.navigate(FileBrowserRoute(openParentId = "rootId"))
    }
    composeTestRule.onNodeWithText("file-browser").assertExists()
    assertThat(extractedParentId).isEqualTo("rootId")
}
```

This validates the navigation INFRASTRUCTURE (typed routes serialise,
`toRoute<>()` extracts args, the back-stack updates) without coupling the
test to whatever the destination screen renders.

## When to use `commonTest + runComposeUiTest` instead

Use it when the composable under test is:

- **Stateless** — receives all state via parameters.
- **Self-contained** — no nav graph, no ViewModel.
- **Cross-platform** — needs to work identically on Android + iOS.

`FoldioFab` is the canonical example. The test in
`composeApp/src/commonTest/kotlin/.../FoldioFabTest.kt` uses
`runComposeUiTest { setContent { ... } }` and asserts on
`Role.Button` semantics — no Robolectric, no `ComposeTestRule`.

## Running the tests

```bash
# Run Compose UI + Navigation tests (Robolectric, JVM, fast)
./gradlew :androidApp:testDebugUnitTest

# Compile cross-platform commonTest into the iOS sim klibrary (verifies the
# common test source set still type-checks against every target).
./gradlew :composeApp:compileTestKotlinIosSimulatorArm64

# Run cross-platform commonTest on the iOS simulator. NOTE: currently blocked
# by a pre-existing Clibsodium link error in `linkDebugTestIosSimulatorArm64`
# (see project memory: feedback_ios_embedandsign_vs_cocoapods). The CMP
# `runComposeUiTest` body compiles correctly into the klibrary; only the
# native link step fails, and unblocking it is out of scope for Track B.
./gradlew :composeApp:allTests
```

Pre-existing: `:composeApp` uses `com.android.kotlin.multiplatform.library`
which does not generate an Android JVM unit test task, so the `commonTest`
FoldioFab cases cannot run on a JVM today — they run only on `iosSimulatorArm64Test`
(once the Clibsodium link is unblocked). For now, the same FoldioFab behaviour
is implicitly covered on Android by `FileBrowserScreenTest` (which clicks the
FAB via Robolectric).

## Coordination with Track A

Track A (`docs/testing/instrumented-tests.md`) covers `androidApp/src/androidTest/`
— real device / emulator tests that exercise the platform actuals (Keystore,
WorkManager, Room migrations). The two tracks are orthogonal: Track B
verifies what happens in the UI; Track A verifies what happens on the
hardware.

If both tracks added to `gradle/libs.versions.toml`, merge by union — the
keys (`turbine`, `assertk`, `kotlin-test-junit`) are intentionally shared.

## Out of scope (intentionally not covered here)

- Migrating the 43 existing `commonTest` ViewModel tests to AssertK/Turbine —
  they're `kotlin.test` and they work; rewrite when there's a reason, not
  pre-emptively.
- Per-screen tests for every screen — only FileBrowser ships starter
  coverage; feature PRs (W5a, W5b, ...) add their own using the same Robot
  pattern.
- Espresso / device-level UI tests — Track A handles real-device coverage.
- Visual / golden screenshot tests — see the `kmp-compose-screenshot` skill
  and `androidApp/src/screenshotTest/` for that pipeline.
