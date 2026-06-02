---
name: Review Patterns
description: Recurring issues and confirmed good patterns found during design system / feature reviews
type: feedback
---

## R5.2b Worker Key Slot Review (2026-05-20) — security patterns to enforce

**Account-switch paths MUST call `clearWorkerKey()` alongside `clear()`**

Any code path that clears a user session (logout, account switch, token reuse, inactivity expiry) MUST call `masterKeyStore.clearWorkerKey()` in lockstep with `masterKeyStore.clear()`. The Worker slot is a parallel secure-storage slot (ADR-011) that is NOT cleared by `clear()`. Missing `clearWorkerKey()` is a security leak: a background upload can continue to decrypt content after the user has signed out.

**Why:** `BiometricUnlockViewModel.OnSignInDifferentAccountClick` shipped without `clearWorkerKey()`. Account switching is semantically equivalent to logout — the Worker slot must follow the foreground slot.

**How to apply:** For every new clear path added to any auth ViewModel or repository, grep for `masterKeyStore.clear()` and verify the immediately-following line is `masterKeyStore.clearWorkerKey()`. If a catch block swallows `clearWorkerKey()` via `runCatching`, verify the Worker slot is still cleared (runCatching still executes it — the swallow is for the result, not the call).

---

**Non-fatal `enrollWorkerKey` pattern — consistent across all call sites**

`masterKeyStore.enrollWorkerKey(masterKey)` is non-fatal at every call site in the codebase (`AuthRepositoryImpl.login`, `AuthRepositoryImpl.unlockWithPassword`, `MainViewModel.resolveEnrolmentAndAutoUnwrap`). The pattern is always: outer `try/catch(CancellationException)` re-throw + `catch (_: Throwable) { /* non-fatal */ }`. Any ViewModel that calls `enrollWorkerKey` inside a larger `try` block covering a biometric/password prompt will accidentally treat a `enrollWorkerKey` hardware failure as a biometric failure — blocking the user from accessing their data even though the unlock succeeded.

**Why:** `BiometricUnlockViewModel.unlockWithBiometric()` called `enrollWorkerKey` inside the same `try` block as `masterKeyStore.unwrap()`. A hardware error on the Worker slot write (e.g., Keystore transient failure) would surface as a biometric failure banner, keeping the user stuck on the lock screen.

**How to apply:** Any suspend call after the critical "unwrap and set vault" success point should have its own isolated try/catch so it cannot shadow the success outcome.

---

## W4.5 Home Review (2026-05-13) — recurrent patterns to enforce

**ViewModels MUST NOT expose a public `onStart()` method**

Anti-pattern: a public `fun onStart()` on the ViewModel that the Screen calls from `LaunchedEffect(Unit) { vm.onStart() }`. The Wave-4.5 HomeViewModel shipped this and was flagged as recurrent by the user (`Add this to the reviewers memory @claude`).

**Why:** The Compose-idiomatic pattern is `_state.onStart { ... }.stateIn(scope, SharingStarted.WhileSubscribed(5_000L), initialValue)`. This auto-triggers initialization the first time the State is collected, eliminates the imperative call site, handles re-subscription naturally, and is cancellation-safe when no collectors are active.

**How to apply:** Flag any ViewModel that exposes `onStart()` as public + is called from `LaunchedEffect(Unit)`. Demand the StateFlow operator pattern instead. Reference implementations: `FileBrowserViewModel.kt:61-72`, `DeviceInfoViewModel.kt:23-29`. Only public method on a ViewModel should be `onAction(action)` for user actions.

---

**Responsive layouts MUST use `DeviceConfiguration` — not manual breakpoint comparisons**

Anti-pattern: composing `BoxWithConstraints { val widthClass = when { maxWidth < 600.dp -> Compact; ... } }` with hardcoded dp values. W4.5 HomeScreen shipped this and was flagged as recurrent by the user.

**Why:** `core/designsystem/util/DeviceConfiguration.kt` already exposes a canonical 5-config enum (`MOBILE_PORTRAIT`, `MOBILE_LANDSCAPE`, `TABLET_PORTRAIT`, `TABLET_LANDSCAPE`, `DESKTOP`) + `currentDeviceConfiguration()` composable + `fromDp(widthDp, heightDp)` factory. Material 3 breakpoints (<600=compact, 600-839=medium, ≥840=expanded) are encoded once. Manual comparisons drift; the enum stays canonical.

**How to apply:** Flag any `BoxWithConstraints` block that derives its own width class. Demand `currentDeviceConfiguration()` (inside `BoxWithConstraints`) or `rememberDeviceConfigurationFor(widthDp, heightDp)`. Reference: `FoldioAuthAdaptiveLayout.kt:30-31`.

---

## Wave 1 Auth Review (2026-04-10) — confirmed patterns and issues

**LogLevel.BODY is a credential-logging risk**
`HttpClientFactory.kt` uses `LogLevel.BODY`, which logs full request bodies. Auth endpoints (`/auth/login`, `/auth/register`) contain plaintext passwords in the request body. Always use `LogLevel.HEADERS` or a filter that excludes `/auth/` paths.

**Dead domain field from DTO mapping**
`AuthInfo.onboardingCompleted` was mapped from `TokenResponseDto` into the domain model but is never consumed by any routing or business logic. The device-local `OnboardingPreferences` is the correct source of truth. Dead fields that look like they might be the authoritative source of truth are a future-developer trap — flag and remove.

**`viewModel { params -> }` pattern for runtime token injection**
`ResetPasswordViewModel` correctly uses `viewModel { params -> ... }` in Koin for a ViewModel that requires a deep-link token at runtime. This is the approved pattern; do not flag.

**Double-refresh prevention pattern**
The correct pattern is: acquire mutex, re-read current token, compare against `oldTokens?.accessToken` — if already refreshed by a prior waiter, return the new token directly without making a network call. Flag any implementation that skips this comparison.

---

## Design System Review (2026-04-09) — confirmed patterns

**TextFieldState contract not yet implemented in FoldioTextFields.kt**
The kmp-design-system skill mandates `TextFieldState` (modern Compose pattern) for all text fields. The current `FoldioTextFields.kt` uses the legacy `value/onValueChange` String API instead. This is a known deviation — every screen that uses these components will need to be updated when the contract is enforced.

**Why:** Skill examples/text-fields.md explicitly requires `TextFieldState` + `snapshotFlow` in ViewModels.

**How to apply:** Flag any new text field components added with `value/onValueChange` as a HIGH issue against the skill contract.

---

**Extended colors pattern: two approaches exist in the codebase**
- The kmp-design-system skill (theming.md) documents `ColorScheme.extended` extension property pattern (accessed via `MaterialTheme.colorScheme.extended`).
- The implementation uses `LocalFoldioExtendedColors` CompositionLocal + `FoldioTheme.extendedColors` accessor instead.
Both are valid M3 patterns. The implementation choice (CompositionLocal) is arguably better because it allows future light/dark variants of extended colors without surface luminance heuristics. This is not a bug but a deliberate deviation from the skill example.

**How to apply:** Do not flag CompositionLocal extended colors as wrong; flag only if the skill pattern is explicitly required by a feature.

---

## Wave 2 File Management Review (2026-04-13) — confirmed patterns and issues

**Side effect in composable body — LoadMore sentinel pattern**
Calling `onAction(LoadMore)` directly in a composable body (inside a lazy list `item` block) fires during composition rather than as a side effect. This triggers repeated action dispatches on each recomposition. Always use `LaunchedEffect(Unit)` for one-shot composition-triggered side effects. Flag any direct `onAction(...)` call outside of event handlers (click lambdas, etc.) at composition time.

**`rememberModalBottomSheetState()` inside DS component breaks stateless contract**
`FoldioBottomSheet` creates its own `SheetState` via `rememberModalBottomSheetState()`, preventing callers from programmatically controlling dismiss. DS components must expose state as parameters with sensible defaults. This pattern will be needed when async confirm actions need to hide the sheet. Fix: expose `sheetState` as a defaulted parameter.

**Cache fallback paths defined but never invoked**
`FileRepository` correctly defines `getCachedItems`, `getCachedRecents`, `searchCached`. But no ViewModel calls them on network failure. The reliability requirement "never show blank screen for previously loaded data" requires calling cached variants either as stale-while-revalidate or as a fallback. Flag in future waves if any screen that loads data from the repository skips the cache-fallback path.

**Raw UUID displayed as location hint in search results**
`SearchScreen` shows `item.parentId` (a UUID) as the folder location text. The domain `Item` only carries the parent ID, not the parent name. Until `Item` includes a resolved `parentFolderName`, the subtitle should be suppressed rather than showing a raw ID to the user.

---

**`FoldioSpacing` missing `@Stable` or `@Immutable`**
`FoldioSpacing` is a `data class` passed via CompositionLocal but lacks `@Stable`/`@Immutable`. In practice `staticCompositionLocalOf` only triggers recomposition when the reference changes (never in practice, since a new instance is provided once at root), so this is LOW severity.

---

**`FoldioTheme.spacing` / `extendedColors` CompositionLocal getters are `@Composable` only**
This is correct — they cannot be called outside a composable scope, which is enforced by the return type. Consistent with M3 MaterialTheme accessor pattern.

---

## Wave 2 Retrofit Review (2026-04-15) — 8-PR feedback sweep

Consolidated checklist of recurring issues across PRs #8–#15 (stacked PRs).
Every new code review should flag these when found.

### Data layer

- **`withContext(dispatchers.io)` wrapping Ktor or Room KMP suspend calls** →
  flag. Ktor manages its own threading; Room KMP suspend DAOs are main-safe.
  Double-wrapping (service + repository) is a context-switch for nothing.
- **General `catch (e: Exception)` without `CancellationException` rethrow** →
  flag. Breaks structured concurrency; a cancelled parse in an API service
  becomes a bogus typed failure downstream.
- **`MediatorResult.Error(IllegalStateException("api: $error"))`** →
  flag. Use `DataErrorException(apiResult.error)` so the UI can distinguish
  NoInternet / Unauthorized / Server on `LoadState.Error`.
- **Room entity missing `@Index` on WHERE / JOIN / ORDER BY columns** →
  flag + require a migration. Common culprits: `parentId`, `updatedAt`,
  FK columns, any field that appears in `pagingSource` queries.
- **`deleteItem`/`moveItem` repository flow not clearing `remote_keys`** →
  flag. The RemoteKeys JOIN is keyed on current parentId; orphaned or moved
  rows bleed cursor history across folders.
- **Feature-specific error type added to core `DataError`** →
  flag. See `feedback_error_layer_boundaries`: core stays transport /
  persistence generic; features declare their own errors in feature/domain.
- **`VersionConflict(val id: String)` parsed with `?: ""` fallback** →
  flag. Empty-string id is indistinguishable from a real id. Use
  `.takeIf { isNotBlank() }` and fall back to generic CONFLICT.
- **Repository does `when (result) { Success -> mutate + rewrap; Failure -> rewrap }`**
  → flag if a `.map` / `.onSuccess` chain would read cleaner (most cases).

### Presentation layer

- **`init { load() }` in a ViewModel** → flag.
  Require `onStart()` + `LaunchedEffect(Unit) { vm.onStart() }` in the route.
- **`savedStateHandle.get()` + `savedStateHandle.remove()` + `vm.onAction()`
  during composition** → flag. Wrap in `LaunchedEffect(savedStateHandle)`.
- **Suspend call inside `MutableStateFlow.update { }`** → flag.
  `update` is a non-suspend CAS loop. Compute outside, copy inside.
- **`while (state.x != null) onAction(...)` in a click lambda** → flag.
  Lambda captures the snapshot; condition never re-reads. Replace with a
  single atomic VM action.
- **`.debounce(300L)` or any raw Long duration** → flag.
  Use `kotlin.time.Duration.Companion.milliseconds` (or `.seconds` etc.).
- **Hardcoded user-facing copy in a screen / VM / DS component** → flag.
  Every label, button text, placeholder, content description must be a
  stringResource. Watch defaults in DS components (`cancelText = "Cancel"`,
  `contentDescription = "Add"`).
- **`contentDescription = someEnum.name`** → flag.
  Raw enum tokens (SYNCED, SYNCING, etc.) leak to screen readers.
- **`" > "` / ASCII glyph as a breadcrumb separator** → flag.
  Use `Icon(... contentDescription = null)` decorative.
- **Composable with early `return` on a guard condition** → flag.
  Wrap body in `if (condition) { ... }`. Early returns in composables hide
  rendering bugs.
- **Raw `FoldioPrimary` / `Color.White` in a DS component** → flag.
  Route through `MaterialTheme.colorScheme.*` (primary/error/tertiary +
  on-counterparts) or `.extended.*` (success/warning/offline + on-). Never
  assume white contrasts on light-theme primary.
- **Screen calls `items.refresh()` AND dispatches `Refresh` action** → flag.
  Pick one. VM-owned refresh is preferred so storage-usage / side data can
  refresh too.

### iOS / SQLCipher

- **`DEVELOPMENT_TEAM = <hardcoded string>` in pbxproj** → flag.
  Must be `"$(TEAM_ID)"`. Xcode + `pod install` can silently write hardcoded
  values back.
- **Mismatched iOS deployment target across Podfile / cocoapods DSL / pbxproj**
  → flag all three.
- **`SqlCipherNativeDriver.open()` without a post-`PRAGMA key` verification
  probe** → flag. Wrong keys only surface at first query otherwise; silent
  corruption risk between.
- **Passphrase ciphertext in `NSDocumentDirectory` without
  `NSURLIsExcludedFromBackupKey = true`** → flag. Keychain unwrap key
  doesn't sync; restore-to-new-hardware without the exclusion = silent
  decrypt failure.
- **`NSData.writeToFile(...)` with return value ignored** on a data-integrity
  write (passphrase, key material) → flag. `check(wrote) { ... }`.

### Deferred / architectural (don't block merge, raise in comments)

- `FileRepositoryImpl` / `FooImpl` naming. Prefer descriptive name that
  communicates the implementation (`RoomFileRepository`, `DefaultFooRepository`).
- `androidx.paging.PagingData` in a domain interface couples domain to a
  framework. Either split into data-layer `FilePagingSources` or keep
  pagination in data with non-paged reads in domain.
- Multiple overlapping dialog-visibility booleans in state → suggest sealed
  `DialogState` hierarchy.

### Cross-refs

- `feedback_error_layer_boundaries` — DataError / FileManagementError split
- `feedback_data_layer_patterns` — main-safety, cancellation, paging errors, Room hygiene
- `feedback_presentation_patterns` — onStart, LaunchedEffect, strings, state snapshots
- `feedback_ios_build_hygiene` — team id, deployment targets, SQLCipher open-time checks

---

## R5.2c UploadWorker + BGTaskScheduler Review (2026-05-20) — confirmed patterns and issues

### Android Foreground Service Type Declaration (targetSdk 36)

**`FOREGROUND_SERVICE_DATA_SYNC` permission + `foregroundServiceType` manifest attribute are both required on Android 14+ (API 34) when `setForeground()` is called with a typed service type.**

WorkManager adds `FOREGROUND_SERVICE` permission via its own manifest, but that is NOT sufficient for typed foreground service types. If `UploadWorker.setForeground()` passes `FOREGROUND_SERVICE_TYPE_DATA_SYNC`, the source manifest must declare `android.permission.FOREGROUND_SERVICE_DATA_SYNC` AND the WorkManager `SystemForegroundService` must declare `android:foregroundServiceType="dataSync"` via a manifest merge override. Missing either causes `ForegroundServiceTypeNotAllowedException` on Android 14+ at runtime.

**Why:** Introduced in Android 14 (API 34). Apps targeting SDK 34+ must be explicit about which foreground service types they use.

**How to apply:** Any Worker that calls `setForeground(ForegroundInfo(..., serviceType))` must trigger a check of both the permission declaration and the service-type attribute. Flag as RF (required fix) if either is missing.

---

### `cancelAllUploads()` ordering in logout — `masterKeyStore.clear()` vs `clearWorkerKey()`

`masterKeyStore.clear()` clears only the DEVICE_CREDENTIAL/BIOMETRIC enrolment slots (iterated from `EnrolmentKind.entries`). The WORKER_ALIAS is a separate slot NOT cleared by `clear()`. Therefore the ordering guarantee "cancel Workers BEFORE clearing the Worker slot" must be evaluated against `clearWorkerKey()`, not `clear()`. A sequence like `clear() → cancelAllUploads() → clearWorkerKey()` is CORRECT per ADR-011: Workers can still read the Worker slot during `cancelAllUploads()`, and the slot is only wiped after cooperative termination.

**How to apply:** When reviewing logout / session-clear sequences, identify which store method clears the Worker slot (`clearWorkerKey()`), not `clear()`. The cancel must come before `clearWorkerKey()`.

---

## UPG-001 ZK Auth Retrofit Review (2026-05-07) — confirmed patterns and issues

### Crypto / security

- **`currentUserEmail()` returning null / placeholder** → flag as CRITICAL. Any stub that
  silently short-circuits a network call with a typed error before hitting the wire must be
  flagged immediately. The test suite not covering `changePassword()` masked this — always
  verify coverage for every public repository method when a method's body is a stub.

- **TokenInterceptor tests covering deleted endpoints** → flag under rule-11. When a commit
  message claims "update auth-layer tests for the ZK contract", verify the old URL strings
  were actually replaced with the new endpoint set. Stale strings in no-Bearer-header tests
  are silent coverage gaps.

- **`clearSession()` clears vault but not biometric store** → flag WARN. Asymmetric clear
  (vault in SessionManager, biometric store at call sites) is an intentional trade-off to
  keep platform types out of SessionManager, but creates a latent trap for SSE / logout-all
  paths. Document the invariant at the SessionManager interface so future callers can't miss it.

- **applicationScope default parameter with hardcoded `Dispatchers.Default`** → flag WARN.
  Test-constructed repositories that use a default scope bypass the test dispatcher. Remove
  default; always require the scope from callers (Koin supplies it via qualifier; tests supply
  `CoroutineScope(UnconfinedTestDispatcher(testScheduler))`).

### Compose / UX

- **CTA label/action mismatch in multi-stage screens** → flag DESIGN-WARN. When a composable
  has multiple stage-specific content sections, verify each CTA's text and action are aligned.
  Classic pattern: `email_verify_back_to_login` used in a non-login stage routing to Settings.
  Spotted on `PasswordChangeScreen.kt:287-288` (Pending-stage CTA).

- **Private icon-plate composable duplicated across screens** → log as DS-NOTE, not blocking.
  76dp box + 22dp corner radius is a DS-promotion candidate (`FoldioIconPlate`).

### Collaboration

- **Designer findings are code-reviewable when they involve a string/action mismatch** —
  MINOR design findings that require a code change should be elevated into the code-review
  report as DESIGN-WARN so they are tracked in the same artifact and addressed before merge.

---

## Wave 3 SSE Sync Review (2026-04-16) — confirmed patterns and issues

### Data layer

- **`sessionRevokedSeen` is an unsynchronized mutable field on `KtorSyncRepository` (line 300)**
  Written in `openAndConsume` (which runs on the `applicationScope` coroutine) and read in `runLoop` (same coroutine), so in practice there's no concurrent access — these are sequential in the same coroutine chain. However because the field is a plain `var` on a shared singleton it is a latent thread-safety risk if the code is ever refactored. Low severity today; document the assumption.

- **`sessionRevokedSeen` not reset on reconnect / `connect()`**
  If `SESSION_REVOKED` is received but the dispatcher later calls `connect()` again (e.g. after a re-login), `sessionRevokedSeen` remains `true` and `runLoop` exits immediately on the first clean-close, preventing any future connection. Should be reset at the top of `runLoop` or inside `connect()`.

- **`handleFullSync` order: `invalidateAll()` then `getStatus()` — not atomic**
  Cache is wiped before the anchor event-id is obtained. If `getStatus()` fails, the pager will REFRESH against a now-empty cache with no cursor — correct behavior per the approved decision (emit failure, let UI retry), but the docstring should clarify this is intentional and not a window for a blank-screen scenario.

- **`SyncApiService.getStatus` leaks `SyncStatusDto` (internal DTO) through the return type**
  `getStatus()` returns `Result<SyncStatusDto, ...>` and the caller (`SyncEventDispatcher`) reads `status.data.latestEventId` directly on the DTO. The function should return a domain type or at minimum a plain `Long`. DTO is `internal` so it doesn't cross the module boundary, but it crosses the data→domain conceptual line within the sync package.

- **`waitForWifiGateClear` polls at 1-second intervals rather than combining flows reactively**
  The comment acknowledges this. It is functionally correct but slightly wasteful and slow to react (up to 1 s lag). The correct pattern is `combine(syncPreferences.syncWifiOnly, networkObserver.isOnWifi) { wifiOnly, onWifi -> !wifiOnly || onWifi }.first { it }` which reacts immediately and has zero CPU cost between transitions.

### Presentation layer

- **`SyncDispatcherEvent.SessionRevoked` produced by the dispatcher but never consumed in any screen/navigation**
  `SyncEventDispatcher.dispatcherEvents` is a `Channel`-backed flow. `FileBrowserViewModel` does not inject `SyncEventDispatcher` at all and `HomeNavGraph` has no listener for `dispatcherEvents`. The `SESSION_REVOKED` path clears auth state (correct) but the navigation-layer pop-to-login never fires. This is a functional gap — users stay on the file browser after session revocation.

- **Hardcoded user-facing strings in `FileBrowserScreen.kt`**
  Multiple hardcoded strings at: line 134 (`"Files"`), line 272 (`"Couldn't load files"` + subtitle), lines 281-289 (empty-state messages), line 389 (offline banner text), line 609 (`"New Folder"` + `"Create"`), line 639 (`"Rename"` + `"Rename"`), line 675 (`"Delete ${item.name}?"` + `"Delete"`). Must be `stringResource`.

- **`contentDescription = "Retry sync"` hardcoded in `FoldioSyncErrorBanner.kt:70`**
  Follows existing pattern of hardcoded accessibility strings; still needs to be a string resource.

- **`contentDescription = "Sync status: $label"` in `FoldioSyncStatusPill.kt:74`**
  Dynamic string concatenation that should use `stringResource(Res.string.sync_status_description, label)` or similar format.

### Architecture

- **`SyncEventDispatcher` is in `sync.data` package but exposes `dispatcherEvents` as a public API consumed by the presentation layer**
  The dispatcher holds domain-level logic (auth teardown, cache invalidation) but lives in the data package. Presentation consuming a data-layer class directly violates the layer boundary. Either move `SyncEventDispatcher` to `sync.domain` or introduce a thin domain interface `SyncDispatcher` with just `dispatcherEvents` exposed.

- **`SyncModule.kt` uses manual `single { KtorSyncRepository(...) }` instead of `singleOf`**
  This is acceptable when `ApplicationScopeQualifier` resolution requires explicit `get(qualifier = ...)`. Not a bug; document why `singleOf` can't be used here.

---

## R5.2d Multi-File Batch Upload Review (2026-05-21) — confirmed patterns and issues

### `uploadBatch` missing `withContext(dispatchers.default)`

`UploadRepositoryImpl.uploadBatch` (line 259) calls `upload()` which internally wraps in `withContext(dispatchers.default)`, so the nested call is fine for main-safety. However `uploadBatch` itself has no outer `withContext` wrapper, unlike every other suspend method on the class. For a batch of 50 files this creates N sequential context-switches rather than one. The fix is to wrap `uploadBatch` in `withContext(dispatchers.default)` at the entry point.

### `rememberModalBottomSheetState` as default parameter in DS component

`BatchUploadProgressSheet` correctly hoists `sheetState: SheetState = rememberModalBottomSheetState(...)` as a parameter rather than creating it inside the body. This is the approved pattern (per `feedback_no_remember_in_ds_components`): state is hoisted via parameters with sensible defaults, callers can override. The pattern passes review.

### Seed-index alignment bug in `enqueueBatchUpload`

`FileBrowserViewModel.enqueueBatchUpload` (line 1557-1560) pairs `result.data[index]` with `openedSources[index]`. But `result.data` contains only the IDs for SUCCESSFULLY enqueued sources (it omits mid-batch failures), while `openedSources` includes ALL successfully-opened sources. When source N fails `/uploads/initiate`, the returned list is shorter than `openedSources`, and subsequent pairing `result.data[k] ↔ openedSources[k]` maps IDs to wrong displayNames for all k > N. Fix: track `(uploadId, displayName)` pairs inside `uploadBatch` rather than re-pairing by index in the VM.

### `encryptAllChunks` long loop missing `ensureActive()`

The chunk encryption loop in `UploadRepositoryImpl.encryptAllChunks` (line 427) does not call `ensureActive()` or `yield()`. For a large file (e.g., 1 GB = ~200 chunks), cancellation of the parent coroutine is only observed at the end of the loop. The loop body calls only pure CPU operations — no suspend points. Fix: add `ensureActive()` at the top of the loop body.

### Cancel-before-clear ordering for batch uploads — CONFIRMED CORRECT

`AuthRepositoryImpl` always calls `cancelAllUploads()` BEFORE `clearWorkerKey()` on all three session-clearing code paths (password confirm, logout, and account-switch). The ordering is verified at lines 361-365 and 388-393. Batch uploads (which use the same `cancelAllUploads()` hook) inherit this guarantee.

---

## R5.2d Manual-Review Follow-ups (2026-05-25) — conventions to enforce going forward

These came out of the maintainer's line-by-line review of PR #110. Add them to the standing checklist:

**No long inline fully-qualified names in DI / boot code.** Flag any `com.plcoding.foldio….ClassName(...)` written inline instead of `import`ed + short name. Seen in `PlatformModule.android.kt` / `PlatformModule.ios.kt` (`single<…DeviceIdProvider> { …AndroidDeviceIdProvider(...) }`), `InitKoin.kt` (`koin.get<…DeviceIdProvider>()`), and `App.kt` (`com.plcoding….GlobalBatchUploadSheetHost()`). Rule: a FQN belongs in an `import`; inline FQNs are only acceptable to disambiguate a genuine name collision.

**No data-layer dependency injected straight into a composable.** A `@Composable` must not `koinInject()` a repository / API service / data collaborator and run side-effecting coroutines in `rememberCoroutineScope()`. Hoist to a ViewModel (`koinViewModel()`) exposing an action surface. Seen in `GlobalBatchUploadSheetHost` (was injecting `UploadRepository` + running cancel/retry directly) → extracted `GlobalBatchUploadSheetViewModel`.

**String resolution stays out of the ViewModel.** A VM resolving copy via `getString(...)` or returning a hardcoded user-facing fallback `String` ("destination") is a layering violation — return `UiText` (`Resource` / `DynamicString`) and let the UI layer resolve it. Seen in `FileBrowserViewModel.resolveMoveTargetName`.

**Prefer `Result.onSuccess`/`map` over `when (result) { Success/Failure }` ladders** when the failure arm just passes the failure through. Reads better and the maintainer asks for it by name.

**Content descriptions belong in `strings.xml`, never hardcoded.** Accessibility copy (`contentDescription = "Show N uploads"`) must be a `stringResource`. Test tags MAY stay as hardcoded constants (test-only identifiers, never surfaced to users) — that distinction is accepted.

**Long-lived collectors should run on the injected `applicationScope` (`ApplicationScopeQualifier`)**, not a freshly-constructed `CoroutineScope(SupervisorJob()+io)` — so tests can substitute a controlled scope. Seen in `BatchUploadAggregatorFeed`.

**Top-level types, not function-local.** A `data class` declared inside a function (e.g. `OpenedSource` in `enqueueBatchUpload`) should be hoisted to file scope so it's nameable/reusable.

**Platform labels: enum, not stringly-typed.** `DeviceIdProvider.platform` moved from `String` to `enum class DevicePlatform(val wireValue)`. Prefer enums for closed value sets headed for the wire.

---

## ADR-023 Per-version DEK Migration Review (2026-06-01) — confirmed patterns

### Crypto migration: test must be updated when crypto contract changes

When a migration changes a crypto primitive from deterministic (HKDF-derived nonces) to random (CSPRNG nonces), any test that previously asserted "same plaintext → same ciphertext" will ALWAYS fail after the migration and must be updated to test the correct invariant (RESUME identity: re-PUT uses the same bytes, not re-encrypt-to-same-result).

**Why:** `UploadRepositoryImplTest` `same plaintext seals to byte-identical ciphertext` was written for the HKDF model and not updated when random nonces were introduced. It will fail in CI forever.

**How to apply:** When reviewing a crypto migration, search for tests that call `contentEquals` or `assertContentEquals` between two independently-encrypted payloads. If both calls went through `upload()` or `seal()` with random nonces, flag as P1 BUG/CORRECTNESS — the test is broken and will fail.

### DEK lifecycle wipe pattern

The standard defensive memory hygiene for DEK bytes post-ADR-023:
1. `encryptAllChunks`: wipe `dek.fill(0)` at end of pass AND in both `CancellationException` and generic `Exception` catch blocks
2. `DefaultFileDecryptor.decrypt`: wipe in `finally` block AND on early-return for empty envelope
3. `masterKeyBytes` copies: always wiped in `finally` after use

Flag any post-DEK upload or decrypt path where `dek.fill(0)` is not present in all early-exit branches.

### `reinitiate` null `wrappedDek` → `SessionExpired` requires a test

The migration-window guard in `UploadRepositoryImpl.reinitiate` (pre-migration rows with `wrappedDek == null` returning `SessionExpired`) is a correctness invariant that must be pinned with an explicit test, not just code inspection. It's the only path a user with an in-flight pre-migration upload can hit.

### `STORAGE_QUOTA_EXCEEDED` 409 mapping must be in `parseConflictError`

The shared `parseConflictError` function in `FilesApiService` is called for ALL 409 responses on copy, rename, move, and delete. Any new 409 error code introduced by a new endpoint (e.g., `STORAGE_QUOTA_EXCEEDED` for copy) must be added to this function's `when` branch. KDoc claims on the endpoint method are not sufficient — verify the implementation.

---

## UPG-R4 SSE Typed Payloads Review (2026-05-12) — confirmed patterns

### Koin binding: concrete class alongside interface when using `createdAtStart`

`single<ConcreteImpl>(createdAtStart = true) { ... } bind Interface::class` registers the
singleton under BOTH types in Koin 4.x. This is not broken when the concrete class is
`internal` and no caller does `get<ConcreteImpl>()`, but it leaves an open door. The correct
form is `single<Interface>(createdAtStart = true) { ConcreteImpl(...) }`.

**Why:** The project's DI convention is "bind to interface, never to impl." The `createdAtStart`
flag does not change this — it only controls when Koin constructs the singleton.
**How to apply:** Flag as WARN-001 whenever `single<ConcreteImpl>(...) bind Interface::class`
appears. Suggest `single<Interface>(...) { ConcreteImpl(...) }` as the fix.

### `CapturingConnection` pattern for commonTest migration SQL verification

When Room's `MigrationTestHelper` is unavailable in commonTest (it requires Android instrumented
tests), a fake `SQLiteConnection` that records `execSQL` calls is a clean alternative. The
approach verifies the exact SQL string the migration issues — giving the same "does the migration
statement match the entity schema?" guarantee without platform-specific test infrastructure.

**How to apply:** Treat this as an approved commonTest pattern for migration verification. Do not
flag for lacking a full Room instrumented test if the CapturingConnection approach is present.

### `runCatching { decodeFromString/decodeFromJsonElement }.getOrNull()` in SSE mapper

Using `runCatching` on individual payload decode operations (not on the entire event) is the
correct granularity — a bad payload for one event should silently discard that event (`Unknown`)
without killing the stream. The absence of a direct `try/catch` in the mapper is not a gap.

**How to apply:** Do not flag missing try/catch in mappers that already use `runCatching { }.getOrNull()`.
