---
name: kmp-testing
description: Testing patterns for KMP — ViewModel unit tests with Turbine + AssertK + UnconfinedTestDispatcher, fakes-over-mocks, SavedStateHandle, Compose UI tests with ComposeTestRule + Robot pattern (Robolectric on androidUnitTest), cross-platform DS atom tests with runComposeUiTest in commonTest. Use whenever writing or reviewing tests for ViewModels, repositories, use cases, Compose screens, or shared flows. Trigger on phrases like "write a test", "unit test the VM", "test a repository", "Turbine", "fake repository", "UnconfinedTestDispatcher", "runTest", "ComposeTestRule", "Robot pattern", "runComposeUiTest".
---

# KMP Testing

The canonical test stack for new Foldio test code. **Existing 43 commonTest VM tests using `kotlin.test` + stdlib `assertEquals` are NOT being bulk-migrated** — they stay on their current shape. New tests adopt this stack; reviewers don't push back on the old shape unless the test is being rewritten anyway.

## The stack

| Concern | Library | Foldio source-set scope |
|---|---|---|
| Test framework | `kotlin.test` (commonTest) / JUnit4 + AndroidJUnit4 (androidDeviceTest, androidUnitTest) | All |
| Assertions | `assertk` for new tests; stdlib `assertEquals` etc. tolerated in existing | commonTest, androidUnitTest, androidDeviceTest, iosTest |
| Flow / Channel assertions | Turbine `app.cash.turbine:turbine:1.2.1` | commonTest (KMP-native since 1.0.0) |
| Coroutine testing | `kotlinx-coroutines-test` + `UnconfinedTestDispatcher` for VM tests | All |
| Cross-platform UI | `compose.uiTest` (`runComposeUiTest { setContent { … } }`) | commonTest |
| Android UI | `androidx.compose.ui:ui-test-junit4-android` + Robolectric | androidUnitTest (composeApp KMP module has no JVM target — Robolectric tests live in `androidApp/src/test/` per Track B PR #103) |
| Navigation | `androidx.navigation:navigation-testing` | androidUnitTest / `androidApp/src/test/` |
| Instrumented | androidx.test:runner + ext:junit-ktx + rules + work-testing | androidDeviceTest (see `kmp-instrumented-test-infra` skill) |

## Where new tests go

```
composeApp/src/
  commonTest/                                   ← VM, repo, mapper, sealed-class assertions (KMP-shared)
    ...VmTest.kt                                ← Turbine + AssertK + UnconfinedTestDispatcher
    ...RepositoryTest.kt                        ← fakes via interface impl
    .../FoldioFabTest.kt                        ← runComposeUiTest for stateless DS atoms
  androidDeviceTest/                            ← real Keystore + real WorkManager (kmp-instrumented-test-infra)
  iosTest/                                      ← iOS-specific platform tests (Keychain, BGTask handlers)
androidApp/src/test/                            ← Robolectric Compose UI + Navigation tests (Track B pattern)
```

`:composeApp` is a KMP `com.android.kotlin.multiplatform.library` module — no JVM target → no `androidUnitTest` task. Robolectric tests live in `androidApp/src/test/` per the existing `PasswordKdfTest` pattern; Track B PR #103 extended this with the Robot base class.

## ViewModel unit test pattern

### Setup (UnconfinedTestDispatcher + setMain)

```kotlin
@OptIn(ExperimentalCoroutinesApi::class)
class FileBrowserViewModelUploadTest {

    private val testDispatcher = UnconfinedTestDispatcher()

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }
}
```

### State assertion with Turbine

```kotlin
@Test
fun `loading transitions through expected states`() = runTest {
    val vm = FileBrowserViewModel(FakeFileRepository(), ...)

    vm.state.test {
        vm.onAction(FileBrowserAction.OnRefreshClick)
        assertThat(awaitItem().isLoading).isTrue()
        assertThat(awaitItem().items).isNotEmpty()
        cancelAndIgnoreRemainingEvents()
    }
}
```

### Sequential event assertion (the pattern that matters for one-time events)

```kotlin
@Test
fun `Synchronous enqueue failure emits UploadStarted then UploadFailed`() = runTest {
    val vm = createViewModel(uploadRepository = FakeUploadRepository().apply {
        nextUploadResult = Result.Failure(UploadError.VaultLocked)
    })

    vm.uploadEvents.test {
        vm.onAction(FileBrowserAction.PickerResult(PickResult.Picked(pickedFile("contract.docx"))))

        // UploadStarted fires optimistically (R5.2c — snackbar appears in <50ms
        // instead of waiting for upload() to settle).
        val started = awaitItem()
        assertTrue(started is FileBrowserUploadEvent.UploadStarted)
        assertEquals("contract.docx", started.displayName)

        // Then UploadFailed fires when upload() returns Failure. HomeNavGraph
        // dismisses + replaces the Started snackbar — both events must be in
        // the channel for the dismiss-then-show path to produce the right
        // final visual.
        val failed = awaitItem()
        assertTrue(failed is FileBrowserUploadEvent.UploadFailed)
        assertNotNull(failed.reason)

        cancelAndIgnoreRemainingEvents()
    }
}
```

Reference impl: `composeApp/src/commonTest/kotlin/.../filemanagement/presentation/browser/FileBrowserViewModelUploadTest.kt`.

## Fakes-over-mocks

Foldio uses plain Kotlin fakes that implement the same interface as the production class. NO Mockk, NO MockK-Mockito-style frameworks. Two reasons:

1. **Fakes catch real bugs.** A fake `UploadRepository` that records `uploadCalls.add(...)` exercises real serialization / type checks; a mock just stubs the return.
2. **Fakes survive refactors.** Adding a new method to `UploadRepository` makes the fake stop compiling — you can't accidentally leave a test method un-stubbed. Mocks default to throw-on-unstubbed-call, which is the same outcome at runtime but later.

### Fake shape

```kotlin
internal class FakeUploadRepository : UploadRepository {
    val uploadCalls = mutableListOf<UploadCall>()
    var nextUploadResult: Result<String, UploadError> = Result.Success("uploaded-id")

    var cancelAllUploadsCallCount: Int = 0
        private set

    override suspend fun upload(...): Result<String, UploadError> {
        uploadCalls += UploadCall(...)
        return nextUploadResult
    }

    override suspend fun cancelAllUploads() {
        cancelAllUploadsCallCount++
    }

    // ... rest of interface, each with the simplest implementation that exercises the path
}
```

### Where fakes live

- **commonTest:** under the same package as the type being tested (e.g., `FileBrowserViewModelTest.kt` + `FakeUploadCollaborators.kt` in the same package).
- **androidDeviceTest / iosTest:** extract fakes into a separate file (`UploadWorkerTestFakes.kt`) when multiple test classes share them — see PR #105 review feedback (extraction was added in `46dffdc`).

## SavedStateHandle in tests

Instantiate directly — no mocking needed:

```kotlin
val savedStateHandle = SavedStateHandle(mapOf("noteId" to "123"))
val vm = NoteEditorViewModel(savedStateHandle, FakeNoteRepository())
```

## Dispatcher injection — only when needed

VMs that use only `viewModelScope` do NOT need an injected `DispatcherProvider` — `Dispatchers.setMain()` in `@BeforeTest` is enough. Inject the provider only when:
1. The class dispatches to a non-main dispatcher via `withContext(...)`, AND
2. The class is unit-tested directly (not transitively through a VM that uses fakes).

Then test injects an `UnconfinedTestDispatcher`:

```kotlin
class FileEncoder(private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO) {
    suspend fun encode(bytes: ByteArray): ByteArray = withContext(ioDispatcher) { ... }
}

// in test
val encoder = FileEncoder(ioDispatcher = UnconfinedTestDispatcher())
```

## Cross-platform UI: `runComposeUiTest` in commonTest

For stateless DS atoms (FoldioFab, FoldioSnackbar, FoldioTextField) the test runs on every KMP target including `iosSimulatorArm64Test`:

```kotlin
@OptIn(ExperimentalTestApi::class)
class FoldioFabTest {

    @Test
    fun click_fires_onClick() = runComposeUiTest {
        var clicked = false
        setContent {
            FoldioTheme {
                FoldioFab(onClick = { clicked = true })
            }
        }
        onNodeWithRole(Role.Button).performClick()
        assertEquals(true, clicked)
    }
}
```

Reference: Track B PR #103 added the canonical `FoldioFabTest`.

## Android Compose UI tests (Robolectric, in `androidApp/src/test/`)

Full-screen tests with VM + Navigation. Live in `androidApp/src/test/` because `:composeApp` (KMP library) has no JVM target.

### Boot bypass

The real `FoldioApplication.onCreate` runs `initKoin(...)` which eagerly resolves the Keystore-backed token store — Robolectric has no AndroidKeyStore. Use a `TestApplication` to bypass:

```kotlin
@RunWith(AndroidJUnit4::class)
@Config(application = TestApplication::class, sdk = [34])
internal class FileBrowserScreenTest { /* ... */ }
```

`TestApplication.kt` is an empty `class TestApplication : Application()` — tests that need Koin call `startKoin {}` themselves in `@Before`.

### `ui-test-manifest` MUST be `debugImplementation`

`createComposeRule()` launches `ActivityScenario<ComponentActivity>`. Robolectric reads the merged debug manifest — the manifest merger only sees `debugImplementation` deps:

```kotlin
debugImplementation(libs.androidx.compose.ui.test.manifest)
testImplementation(libs.androidx.compose.ui.test.junit4.android)
```

## Robot pattern (3+ test cases per screen)

When a screen has 3+ UI test cases, extract a Robot class so each test reads as intent-only:

### Base class

```kotlin
abstract class Robot(protected val composeTestRule: ComposeContentTestRule) {
    fun assertTextVisible(text: String) = apply {
        composeTestRule.onNodeWithText(text).assertIsDisplayed()
    }
    fun assertTagVisible(tag: String) = apply {
        composeTestRule.onNodeWithTag(tag).assertIsDisplayed()
    }
    fun assertTagHidden(tag: String) = apply {
        composeTestRule.onNodeWithTag(tag).assertIsNotDisplayed()
    }
    fun clickTag(tag: String) = apply {
        composeTestRule.onNodeWithTag(tag).performClick()
    }
    // ... etc.
}
```

### Concrete Robot per screen

```kotlin
internal class FileBrowserRobot(composeTestRule: ComposeContentTestRule) : Robot(composeTestRule) {

    fun setContent(state: FileBrowserState, onAction: (FileBrowserAction) -> Unit = {}) = apply {
        composeTestRule.setContent {
            FoldioTheme {
                FileBrowserScreen(
                    state = state,
                    pagedItems = flowOf(PagingData.from(emptyList())),
                    refreshSignal = emptyFlow(),
                    onAction = onAction,
                )
            }
        }
    }

    fun assertFabVisible() = apply { assertTagVisible(FAB_TAG) }
    fun assertFabHidden() = apply { assertTagHidden(FAB_TAG) }
    fun clickFab() = apply { clickTag(FAB_TAG) }
    fun assertEmptyStateVisible() = apply { assertTextVisible("No files yet") }

    companion object {
        const val FAB_TAG = "fileBrowserUploadFab"
    }
}
```

### Usage

```kotlin
private val robot by lazy { FileBrowserRobot(composeTestRule) }

@Test
fun fab_hidden_in_selection_mode() {
    robot
        .setContent(FileBrowserState(isSelectionMode = true))
        .assertFabHidden()
}
```

Reference: Track B PR #103.

## Test tags on production code

To use `onNodeWithTag` cleanly, add `Modifier.testTag(...)` to the production composable + expose the tag via a `companion object` constant:

```kotlin
// FileBrowserScreen.kt
FoldioFab(
    onClick = { onAction(FileBrowserAction.OnFabClick) },
    modifier = Modifier.testTag(FileBrowserTestTags.UPLOAD_FAB),
)

object FileBrowserTestTags {
    const val UPLOAD_FAB = "fileBrowserUploadFab"
}
```

Yes, this is production code. The `testTag` modifier has no runtime cost in release builds (semantics tree only). Better than the alternative — coupling tests to display text that changes with translations.

## Navigation tests — render real screens, not stubs

Per PR #103 code review (juandgaines), navigation tests MUST render the real production composables inside the test NavHost, not `Text("home-screen")` stubs. Use the stateless overloads + default state objects to avoid Koin DI boot:

```kotlin
NavHost(navController = navController, startDestination = HomeRoute) {
    composable<HomeRoute> {
        HomeScreen(state = HomeState(), onAction = {})
    }
    composable<FileBrowserRoute> { backStackEntry ->
        val route = backStackEntry.toRoute<FileBrowserRoute>()
        FileBrowserScreen(
            state = FileBrowserState(),
            pagedItems = emptyPagedItems(),     // helper returning flowOf(PagingData.from(emptyList(), ...))
            refreshSignal = emptyFlow(),
            onAction = {},
        )
    }
}
```

Reference: `androidApp/src/test/kotlin/.../navigation/HomeNavGraphTest.kt`.

## Async-flow patterns specific to R5.2c bugs

Two recurring bug shapes that need explicit test patterns:

### First-emission flush (Android WorkInfo flows)

`WorkManager.getWorkInfosByTagFlow` re-emits historical terminals on every subscribe. The observer must register them in a dedup set on first emission but NOT emit user-visible events. Test pattern:

See `WorkManagerUploadProgressSource` in production + `feedback_first_emission_flush_workinfos_flow` memory. Unit test would mock the flow with an initial state containing a SUCCEEDED WorkInfo, then a second emission with a new SUCCEEDED — assert only the second event fires.

### Late-subscriber-drops (iOS bus, MutableSharedFlow(replay=0))

```kotlin
@Test
fun late_subscriber_misses_pre_subscription_emissions() = runTest {
    val source = IosUploadProgressSource()
    val observer = UploadProgressObserver(source)

    // Emit BEFORE subscribe — must be dropped.
    IosUploadTerminalEventBus.emit(UploadTerminalEvent.Completed("missed", "dropped.bin"))

    observer.observe().test {
        IosUploadTerminalEventBus.emit(UploadTerminalEvent.Completed("received", "kept.bin"))
        assertEquals("received", awaitItem().uploadId)   // "missed" must NOT appear
        cancelAndIgnoreRemainingEvents()
    }
}
```

Reference: `composeApp/src/iosTest/kotlin/.../IosUploadProgressObserverTest.kt`.

## When to use which target

| You want to test | Source set | Notes |
|---|---|---|
| ViewModel logic, state transitions, fake-driven flows | `commonTest` | Turbine + UnconfinedTestDispatcher + Fake* |
| Repository → DAO → API integration | `commonTest` | InMemoryTempCipherStore (etc.) as test seam |
| Stateless DS atom (FoldioFab, FoldioSnackbar) | `commonTest` | `runComposeUiTest` — runs on every KMP target |
| Full screen with VM + state, Navigation, fakes | `androidApp/src/test/` | Robolectric + TestApplication + Robot pattern |
| Real Keystore, real WorkManager, real Room | `composeApp/src/androidDeviceTest/` | See `kmp-instrumented-test-infra` |
| iOS-specific (Keychain, BGTask, NSURL APIs) | `composeApp/src/iosTest/` | `kotlin.test` + Turbine; runtime blocked by Clibsodium link issue today, compile passes |

## What NOT to do

| Anti-pattern | Why |
|---|---|
| Add Mockk / mockito-kotlin to the project | Fakes-over-mocks. Existing test stack doesn't have either; the bar to add is high. |
| Bulk-migrate the 43 existing kotlin.test VM tests to Turbine | Cost > benefit. New tests adopt; existing stays. |
| Use `runBlocking` in tests | `runTest` from `kotlinx-coroutines-test` is the right tool — virtual-time, controllable dispatcher. |
| Assert on string-formatted snackbar messages | Couples tests to copy / translations. Assert on the event class (`UploadFailed`) + the `UiText` reason field. |
| Render `Text("home-screen")` stubs in navigation tests | Per PR #103 review — use real production composables with default state. |
| Inject `DispatcherProvider` into VMs that don't use it | `Dispatchers.setMain` is enough for VMs that only use `viewModelScope`. |
| `expect class` for the type under test | Tests can't substitute a fake (no constructor seam). Use `interface` + commonMain class implementing it. |

## Cross-references

- **kmp-instrumented-test-infra** — `androidDeviceTest` source-set wiring for KMP library modules, GrantPermissionRule, WorkManagerTestInitHelper, manifest overrides for FGS-type Workers.
- **kmp-compose-screenshot** — golden screenshot tests (separate concern from these functional tests).
- **kmp-visual-comparison** — Figma vs running-app audit (Phase 6 designer audit).
- **kmp-background-task** — Flavor B Worker pattern; the test sections in `worker-with-key.md` reference this skill for the fake / Robot patterns.
- **kmp-observe-events** — `ObserveAsEvents` channel pattern; new tests assert on the channel content.
- **kmp-error-handling** — `Result<D, E>` / `UiText` mapping tests typically live in `commonTest`.
- **`android-testing`** (external content) — the user-supplied skill that inspired this Foldio-localized version. Imported patterns: Turbine for one-time events, fakes over mocks, SavedStateHandle direct construction, Robot pattern with `apply { ... }` chaining, `ui-test-manifest` debugImplementation requirement.
