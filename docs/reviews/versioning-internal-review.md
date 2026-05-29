# Code Review: File Versioning (feature/file-versioning)

**Verdict: PASS-WITH-FINDINGS**

Architecture is sound. Clean boundary separation holds throughout. Two Should-fix items and one Want-to-fix-eventually; no Blockers.

---

## Findings

| # | Bucket | Severity | File:Lines | Description | Risk Scenario | Recommended Fix |
|---|--------|----------|-----------|-------------|---------------|-----------------|
| F-1 | Architecture | Should-fix | `FoldioVersionActionsSheet.kt:119` | DS component holds `rememberModalBottomSheetState()` internally as a default parameter. This is the exact Wave-2 `FoldioBottomSheet` pattern that the checklist (`feedback_no_remember_in_ds_components`) calls a FAIL. | Caller cannot observe or control sheet animation state (e.g. programmatic `hide()` before navigating), and it re-creates a new state object on each recomposition if the default is taken. | Hoist `sheetState` with no default; require the caller (currently `FileVersionsScreen.kt:132` which already passes no explicit `sheetState`) to own `rememberModalBottomSheetState()` in the composable body where it lives. The same fix applies to the underlying `FoldioBottomSheet.kt:38` which this component delegates to — both need the parameter promoted to required or given a stateless sentinel. |
| F-2 | Bug/Correctness | Should-fix | `FileVersionsViewModel.kt:377` | `UNKNOWN_DEVICE = "Unknown device"` is a hardcoded English string literal used as the device-name fallback (AC-005-005 / ERR-001). The ViewModel is `@Composable`-free and runs outside a Compose context, so `stringResource(...)` cannot be called directly here. | Non-English users always see "Unknown device" regardless of device locale. Breaks the spec requirement that the fallback renders correctly. | Resolve the string at the composition boundary instead: pass `null` from the ViewModel into `VersionRowState.deviceName` when blank/null, and let the composable layer call `stringResource(Res.string.versions_row_device_unknown)` when the field is `null`. This keeps the ViewModel locale-agnostic and moves string resolution to where Compose context is available. |
| F-3 | Bug/Correctness | Want-to-fix-eventually | `SyncEventDispatcher.kt:127-130` | `logReceipt` acquires `countMutex` twice in the same suspend function: once to increment the count, and again immediately to take a snapshot for the log line. Because `Mutex` is not reentrant in coroutines, both acquisitions are separate — a concurrent event arriving between the two lock windows will see an incremented count that doesn't match the snapshot logged for the current event. | Under burst SSE traffic (e.g. a full-sync sequence) the "totals=" log entry may show a count one-ahead for the event type just incremented. This is a diagnostic-accuracy issue, not a data-integrity issue. | Merge both operations into a single `countMutex.withLock { ... }` block: increment, then capture `receivedCounts.toMap()` inside the same lock, then log outside it. |

---

## Checklist Results

### 1. Clean Architecture Boundaries
- [x] Domain layer has no platform imports — `Version.kt`, `VersionError.kt`, `VersionRepository.kt` are pure `kotlin.*` + project core types
- [x] DTOs never escape the data layer — `FileVersionDto`, `VersionDownloadUrlDto`, `RestoreVersionDto`, `BulkCleanupDto`, `PinPatchBody` are all `internal`; mappers live at the DTO file boundary
- [x] Presentation layer depends on `VersionRepository` interface, not `VersionRepositoryImpl`
- [x] No cross-feature imports except through `core/` or `domain` interfaces — `VersionRepositoryImpl` imports `FileRepository` (domain interface), which is correct

### 2. MVVM Pattern Compliance
- [x] All 5 files present: `FileVersionsState`, `FileVersionsAction`, `FileVersionsEvent`, `FileVersionsViewModel`, `FileVersionsScreen`
- [x] ViewModel uses `StateFlow<FileVersionsState>` via `_state.onStart{}.stateIn(WhileSubscribed)` — matches `feedback_vm_onstart_pattern`
- [x] One-time events use `Channel(BUFFERED) + receiveAsFlow()` — correct
- [x] Actions are a `sealed interface` with `data object` / `data class` variants
- [x] `FileVersionsScreen` is stateless; receives `FileVersionsState` + dispatches `FileVersionsAction`

### 3. Error Handling
- [x] Uses project `Result<D, E>`, not `kotlin.Result`
- [x] Network calls wrapped in `safeCall` / `deleteEmpty` / `get` / `patch` helpers
- [x] Errors mapped to `DataError` sealed types; `VersionError` extends `DataError`
- [x] UI converts errors via `UiText` — `result.error.toUiText()` at every failure branch
- [x] All `Result` branches handled — no ignored failures found

### 4. Concurrency & Coroutines
- [x] No hardcoded `Dispatchers.*` in versioning production code
- [x] No `runBlocking` in production code
- [x] `viewModelScope` used for all ViewModel coroutines
- [x] Ktor + Room are main-safe — no `withContext(io)` wrapping in the repository (correct per `feedback_data_layer_patterns`)
- [x] `SyncEventDispatcher` wraps `versionRepository.onItemUpdated` in `withContext(dispatchers.io)` — note this is technically unnecessary since `onItemUpdated` calls Ktor/Room which are main-safe; however it is not harmful and is consistent with the dispatcher's existing pattern for all handlers
- [x] `CancellationException` rethrown in every catch block in `VersionRepositoryImpl.restoreVersion`, `SyncEventDispatcher.handle`
- [x] `applicationScope.launch` used for the fire-and-forget background refresh — survives ViewModel teardown
- [x] No `GlobalScope` or unstructured concurrency
- [ ] **(F-3)** `SyncEventDispatcher.logReceipt` acquires `countMutex` twice — minor race in diagnostic data (logged above)

### 5. Security
- [x] No credentials or API keys in source
- [x] No sensitive data logged — `itemId` is truncated to 8 chars in log lines
- [x] `VersionEntity` is stored in `FoldioDatabase` which is SQLCipher-encrypted — confirmed by `MIGRATION_6_7.kt` adding the table and the DB-level encryption wired in `DatabaseFactory.android.kt` / `DatabaseFactory.ios.kt`
- [x] Session tokens never sent off-host from versioning code

### 6. Reliability
- [x] Cache-first offline loading: `observeVersions` emits Room cache on first frame before network refresh
- [x] Previously loaded data never shows blank: `isLoading` only stays true until the first emission; cache present → `errorBanner` path not `errorFullScreen`
- [x] `FileVersionsEvent.ShowSnackbar` is consumed in `ObserveAsEvents` in `FileVersionsScreenRoot` — no dropped events
- [x] `onItemUpdated` gate (ERR-008): SSE refresh only fires when a subscriber is active

### 7. Performance
- [x] `LazyColumn` with stable `key = { it.version.id }` at `FileVersionsScreen.kt:289`
- [x] `setPinned` returns the server's canonical row and upserts it — avoids a full list refetch on pin toggle (PERF-002)
- [x] No blocking main-thread operations

### 8. Platform Code (expect/actual)
- No new `expect/actual` declarations in this feature — not applicable

### 9. Compose Best Practices
- [x] State hoisting: `FileVersionsScreen` receives `FileVersionsState` as parameter — stateless
- [ ] **(F-1)** `FoldioVersionActionsSheet.kt:119` holds `rememberModalBottomSheetState()` as internal default — violates DS stateless rule
- [x] `FoldioVersionRow` is fully stateless — no `remember*` inside
- [x] No side effects in composition body
- [x] `LaunchedEffect(rows.size)` is a no-op placeholder with comment — not a misuse; no side effect runs
- [x] `ObserveAsEvents` pattern used correctly for one-time events

### 10. Scaffold / Inset Architecture (ADR-003)
- [x] `FileVersionsScreen` uses `FoldioScaffold` — no raw `Scaffold`
- [x] No nested Scaffolds
- [x] No `windowInsets = WindowInsets(0)` anti-pattern

### 11. Navigation Typed Routes
- [x] `FileVersionsRoute` is `@Serializable` data class with primitive fields only
- [x] Route extracted at composable layer: `backStackEntry.toRoute<FileVersionsRoute>()` in `HomeNavGraph.kt:681`
- [x] Route primitives injected into ViewModel via `parametersOf(route.fileId, route.fileName)` — ViewModel never imports `FileVersionsRoute`
- [x] No `savedStateHandle.get<String>` fallbacks

### DI
- [x] `singleOf` / `viewModelOf` pattern used — `VersioningModule.kt` uses `single<VersionRepository> { VersionRepositoryImpl(...) }` with interface binding
- [x] `viewModel { (fileId, fileName) -> ... }` factory matches Koin KMP convention
- [x] `ApplicationScopeQualifier` used for the long-lived scope — not a naked `GlobalScope`

### Room Migration
- [x] `MIGRATION_6_7` is purely additive (`CREATE TABLE IF NOT EXISTS` + `CREATE INDEX IF NOT EXISTS`) — no destructive DDL on existing tables
- [x] Schema JSON `7.json` present in `composeApp/schemas/` — KSP-generated schema export confirmed
- [x] Column DDL in migration matches `VersionEntity` field definitions exactly (non-null Kotlin → `NOT NULL`, nullable `deviceName` → no constraint)
- [x] Migration is idempotent via `IF NOT EXISTS`

### Strings
- [x] All user-facing copy in `strings.xml` — snackbar messages, chip labels, banner text, dialog strings all use `Res.string.*`
- [ ] **(F-2)** `UNKNOWN_DEVICE = "Unknown device"` hardcoded in ViewModel — inline string not accessible for localization

### Tests
- [x] `runTest` + `StandardTestDispatcher` used — no `runBlocking`
- [x] Fake repositories (no MockK) — `FakeVersionRepository`, `FakeVersionDao`, `RecordingFileRepository`
- [x] AC predicates covered: initial state, pin debounce (ERR-007), pre-flight delete guards (AC-005-023/024), defensive 409 mapping (AC-005-025), restore/cleanup paths, offline gating (OFF-002), preview routing
- [x] Repository tests cover: cache-first first-frame (REL-001), subscriber-gated SSE refresh (ERR-008), `CancellationException` propagation, `setPinned` canonical-row upsert, `deleteVersion` precedence (ERR-009), cleanup refetch
- [x] `VersionMappersTest` covers round-trip losslessness, ISO-8601 parsing, null deviceName forwarding

---

## Summary

The implementation is architecturally clean. Domain is pure, DTOs are internal, the repository boundary is correct, MVVM wiring matches `HomeViewModel` as the reference, and test coverage maps directly to AC predicates without MockK. The Room migration is safe and the schema JSON was exported.

**F-1** (DS stateless rule) and **F-2** (hardcoded locale string) are Should-fix items that do not break existing behavior but violate established project conventions. **F-3** is a minor diagnostic accuracy issue in a non-production log path. None of the three are correctness bugs or security issues.
