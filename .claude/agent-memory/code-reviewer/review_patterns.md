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
