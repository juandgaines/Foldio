# Code Review: Settings Screen (PR #125)

## Summary

One BLOCKER (biometric enable race condition in the NavGraph) and three SHOULD-FIX
items (stale toggle on `RequestBiometricEnrolment`, `themeOptions`/`autoLockOptions`
list allocation, and `FoldioDialogLayout` FQN import leak). Architecture is
otherwise sound: all five MVVM files are present, clean architecture boundaries hold,
no DTO leaks into the presentation layer, `CacheManager` correctly targets
`cacheDir/decrypt_cache` only, `StorageRepository` delegates to the existing
`FileRepository.getStorageUsage()` rather than duplicating the service, account is
read-only, theme wiring in `App.kt` is correct, and strings use bare apostrophes.

---

## Issues Found

### Critical (Must Fix)

**[ARCH-001]** `HomeNavGraph.kt:470-475` — `RequestBiometricEnrolment` handler calls
`viewModel.refreshBiometricState()` *synchronously* immediately after `requestOffer()`.
`requestOffer()` only flips `BiometricEnrolmentSignal.pending` to `true` — the root
`BiometricEnrolmentDialog` has not yet shown, let alone been accepted by the user.
`refreshBiometricState()` therefore always reads the *pre-enrolment* kind (still
`DEVICE_CREDENTIAL`), and the toggle snaps back to OFF while the dialog is still on
screen. The fix: remove the `refreshBiometricState()` call from the enable arm here;
the host should call it inside `BiometricEnrolmentDialog.onEnable` (after `confirm()`
returns) or inside a `LaunchedEffect` that watches `biometricEnrolmentSignal.pending`
flipping back to `false`.

```
// WRONG — refreshes before the user has accepted the dialog
SettingsEvent.RequestBiometricEnrolment -> {
    biometricEnrolmentSignal.requestOffer()
    viewModel.refreshBiometricState()   // <-- remove this line
}
```

The disable arm (`RequestBiometricDisable`, lines 476-482) is correct: it awaits
`masterKeyStore.enroll(...)` before calling `refreshBiometricState()`.

---

### Warning (Should Fix)

**[WARN-001]** `SettingsScreen.kt:488-509` — `themeOptions()` and `autoLockOptions()`
are `@Composable` functions that allocate a new `List<FoldioRadioOption<T>>` on every
recomposition. They are called inside `if (state.showThemePicker)` / `if
(state.showAutoLockPicker)` blocks, so recomposition cost is limited to when the
dialogs are visible, but the list is still re-created on every frame while a picker is
open. Wrap the body with `remember` (or use `remember` inside `FoldioRadioOptions` for
the stable case) so the list is only re-allocated when the locale changes:

```kotlin
@Composable
private fun themeOptions(): List<FoldioRadioOption<ThemeMode>> = remember {
    listOf(
        FoldioRadioOption(ThemeMode.SYSTEM, stringResource(Res.string.settings_theme_system)),
        ...
    )
}
```

Note: `stringResource` resolves at composition time and the result is stable for a
given locale/config, so `remember` with no keys is safe here (locale changes cause a
full recomposition anyway). Using `toImmutableList()` is an improvement if you want
`@Stable`-safe collections, but `remember` alone eliminates the allocation churn.

**[WARN-002]** `SettingsScreen.kt:195, 214` — `FoldioDialogLayout.STACKED` is
referenced via its fully-qualified name
(`com.plcoding.foldio.core.designsystem.components.FoldioDialogLayout.STACKED`)
instead of a top-level import. This pattern was flagged in a prior review cycle
(R5.2d): use a regular import so the call site reads cleanly and does not break if the
class is moved. The same file already imports `FoldioDialogKind` and
`FoldioDialogCancelVariant` at the top — `FoldioDialogLayout` should be there too.

**[WARN-003]** `HomeNavGraph.kt:447-500` — The `SettingsRoute` composable block injects
`masterKeyVault` but uses it only on the `RequestBiometricDisable` path. If
`MasterKeyVault.get()` returns `null` (vault not populated — e.g., session just
cleared, or called during a config-change between biometric steps) the disable silently
does nothing: the `let` block is skipped, `refreshBiometricState()` still runs, and
the toggle reads `DEVICE_CREDENTIAL` (because nothing changed), so it may show as
enabled when the user expected it to be disabled. Consider a defensive fallback:

```kotlin
val key = masterKeyVault.get()
if (key != null) {
    masterKeyStore.enroll(key, EnrolmentKind.DEVICE_CREDENTIAL)
} else {
    // Vault empty — likely a mid-session edge case. Re-read state
    // without re-enrolling; the old enrolment kind remains.
}
viewModel.refreshBiometricState()
```

This is a WARN rather than CRITICAL because the empty-vault case is unlikely in
practice while the screen is reachable (the session gate routes to Login first), but
the silent no-op is confusing to diagnose.

---

### Note (Consider)

**[NOTE-001]** `SettingsViewModel.kt:73-89` — The `stateIn` receives
`initialValue = _state.value`, which is the zero-arg default. On first subscription
the `onStart {}` block triggers `loadAccount()`, which sets `isAccountLoading = true`
before the network call. The `initialValue` therefore briefly shows
`isAccountLoading = false` (the default) before the first upstream emission arrives.
The screen handles this correctly — the `AccountSection` when-branch checks both
`isAccountLoading` and `accountError`, so the brief false state just means the email
row renders before the skeleton, then instantly switches to the skeleton. This is
effectively a single-frame inconsistency; no user-visible flicker is expected because
`WhileSubscribed(5_000)` keeps the hot state alive. No code change required, just
worth knowing.

**[NOTE-002]** `SettingsScreen.kt:106-122` — `SettingsScreen` accepts a nullable
`snackbarHostState: SnackbarHostState? = null`. The only caller (`HomeNavGraph.kt:496-500`)
always passes a non-null instance. Keeping it nullable means a preview that omits the
parameter loses snackbar rendering. Consider making it non-nullable with a default of
`remember { SnackbarHostState() }` inside the composable (acceptable for a root
composable that owns the snackbar) so previews work correctly out of the box. This is
a style note, not a bug.

---

## Checklist Results

### 1. Clean Architecture Boundaries
- [x] Domain layer has no platform imports — `SettingsPreferences`, `AccountRepository`, `StorageRepository`, `CacheManager` all clean
- [x] Data layer does not leak DTOs — `AccountDto` stays in `settings/data`, `Account` domain model exposed to VM
- [x] Presentation depends on domain interfaces, not data implementations — confirmed
- [x] `StorageRepositoryImpl` delegates to `FileRepository.getStorageUsage()` — no duplicate `/storage/usage` service
- [x] DI wiring uses `singleOf(::Impl) bind Interface::class` — confirmed in `SettingsModule.kt`

### 2. MVVM Pattern Compliance
- [x] All 5 files present: `SettingsState`, `SettingsAction`, `SettingsEvent`, `SettingsViewModel`, `SettingsScreen`
- [x] ViewModel uses `StateFlow<SettingsState>` via `stateIn`
- [x] One-time events use `Channel` + `receiveAsFlow()`
- [x] Actions are `sealed interface` with `data object`/`data class`
- [x] Screen composable is stateless — receives `SettingsState`, dispatches `SettingsAction`

### 3. Error Handling
- [x] Uses project's `Result<D, E>` (not `kotlin.Result`)
- [x] Cache clear error mapped to `DataError.Local.UNKNOWN` + `UiText.Resource`
- [x] UI converts errors via `UiText` — no raw exception messages
- [x] All Result branches handled — `loadAccount()` handles both `onSuccess` / `onFailure`; `loadStorage()` only handles `onSuccess` (storage failure is a silent no-op — acceptable since it shows 0/0 bytes rather than an error state, consistent with the Home screen's pattern)

### 4. Concurrency & Coroutines
- [x] `DispatcherProvider` injected into `AndroidCacheManager` and `IosCacheManager` — no hardcoded `Dispatchers.*`
- [x] `clearCache()` uses `withContext(dispatchers.io + NonCancellable)` correctly
- [x] `CancellationException` rethrown explicitly in both platform `CacheManager`s
- [x] `viewModelScope` used for all VM coroutines
- [x] No `GlobalScope`, no `runBlocking`
- [x] `observeSyncWifiOnly` / `observeSettingsPreferences` use `launchIn(viewModelScope)` — no unstructured scope

### 5. Security
- [x] No credentials, API keys, or secrets in source code
- [x] Biometric toggle derived from `MasterKeyStore.enrolledKind() == BIOMETRIC` — not a pref
- [x] `biometricUnlockEnabled` never logged or stored in plaintext state beyond the boolean flag
- [x] `RequestBiometricDisable` re-enrolls under `DEVICE_CREDENTIAL` (not `clear()`) — master key stays protected
- [x] `AccountApiService` is GET-only — no PATCH wired

### 6. Reliability
- [x] Account error arm shows retry row — no blank screen
- [x] Cache size failure caught and swallowed (per `observeCacheSize` `.catch {}`) — screen stays up
- [x] `showClearCacheDialog` / `showSignOutDialog` gates destructive actions

### 7. Performance
- [x] Settings list uses `Column` + `verticalScroll` (not `LazyColumn`) — appropriate for a fixed short list
- [ ] **[WARN-001]** `themeOptions()` / `autoLockOptions()` create new lists each recomposition — see above

### 8. Platform Code (expect/actual)
- [x] `AndroidCacheManager` and `IosCacheManager` both present
- [x] Both operate on the correct platform cache directories (`context.cacheDir` / `NSCachesDirectory`)
- [x] `DIR_NAME = "decrypt_cache"` is consistent across both — correct target

### 9. Compose Best Practices
- [x] State hoisting — `SettingsScreen` is stateless, receives state + `onAction`
- [x] `FoldioRadioOptions` is stateless — no internal `remember` / `mutableStateOf`
- [x] UDF — state flows down, actions flow up
- [ ] **[WARN-001]** `themeOptions()` / `autoLockOptions()` allocate per recomposition
- [x] Events via `ObserveAsEvents` pattern (`Channel` + `receiveAsFlow`)
- [x] No side effects in composable body — dialogs gated by state flags
- [ ] **[WARN-002]** `FoldioDialogLayout.STACKED` referenced by FQN instead of import

### 10. Scaffold / inset architecture (ADR-003)
- [x] `SettingsScreen` uses `FoldioScaffold`, not raw `Scaffold`
- [x] No `windowInsets = WindowInsets(0)` on `TopAppBar`
- [x] Screen does NOT accept a `bottomBar` parameter
- [x] `App.kt` root is a `Column` (not a `Scaffold`) with `NavHost(weight=1f)` + `FoldioBottomBar` as sibling

### 11. Navigation typed routes
- [x] `SettingsRoute` is `@Serializable` and passed to `composable<SettingsRoute>`
- [x] `SettingsViewModel` has no import from `navigation.*` — nav concern stays in the NavGraph
- [x] No `savedStateHandle.get<String>("key") ?: ""` — Settings has no route args
- [x] Route extracted at composable layer

### Theme wiring
- [x] `App.kt` collects `settingsPreferences.themeMode` above `FoldioTheme` via `collectAsStateWithLifecycle(initialValue = ThemeMode.SYSTEM)`
- [x] `SYSTEM` / `LIGHT` / `DARK` mapped correctly to `darkTheme: Boolean`
- [x] `initialValue = ThemeMode.SYSTEM` prevents theme flash on cold start — the DataStore read is async; the `initialValue` means the app starts in SYSTEM (follows OS) and snaps to the persisted value once DataStore emits. No LIGHT→DARK flash.

### Strings
- [x] All apostrophes are bare `'` — no aapt2 `\'` escapes found in settings strings
- [x] All user-facing copy uses `stringResource` — no hardcoded English strings in Compose

### Account read-only
- [x] `AccountApiService` exposes only `getAccount()` — no `patchAccount()` or `deleteAccount()`
- [x] `AccountRepository` interface declares only `getAccount()`
