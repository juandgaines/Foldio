---
name: Review Patterns
description: Recurring issues and confirmed good patterns found during design system / feature reviews
type: feedback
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
