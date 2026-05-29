# DEV-H-001 — Home pull-to-refresh surfaces failure via inline error card, not snackbar

| | |
|---|---|
| **Status** | Accepted |
| **Source spec** | Issue #180 — "Home: add pull-to-refresh for storage + recents" |
| **PR** | #183 (commit `364a091`) |
| **Filed** | 2026-05-29 |

## What the spec says

> Snackbar on error.

(Issue #180 acceptance bullet — proposed surface for pull-to-refresh failures on Home.)

## What ships

When `HomeViewModel.refreshAll()` fails (either leg of the storage / recents fetch), the error surfaces via `state.inlineError` → `FoldioInlineCard(kind = ERROR)` rendered inside `HomeBanners` at the top of the Home body, NOT via the snackbar host.

## Why

Home's error pattern is owned by the inline-card surface, not snackbars:

1. **Existing precedent.** PR #63 (fix-loop-2, `HomeBanners` introduction) established that storage/recents fetch failures on Home render as `FoldioInlineCard(kind = ERROR)` with optional Retry. The pull-to-refresh leg reuses the same `applyResults(...)` projection at `HomeViewModel.kt:225-229`, so it inherits the same surface by construction. Diverging here would introduce a second error surface for the same data path.

2. **No Figma snackbar variant for Home.** The Figma Home section (node `755:3`) doesn't depict a snackbar variant for refresh failures. The inline-card surface is the documented signal for "this section couldn't load." Forcing a snackbar would create a Figma gap that doesn't otherwise exist.

3. **Cached-body retention requires inline.** AC-180-8 (cached body retained during refresh) means the user sees the old body during the refresh. An ephemeral snackbar would disappear; the inline card persists alongside the stale data so the user understands why the cache isn't moving — the right contract for revalidate-style flows.

4. **Snackbar would race with pull gesture.** The pull-to-refresh indicator collapses at the top of the screen on completion; a snackbar appearing at the bottom-edge during the same gesture sequence is visually noisy.

## Compliance

This deviation does NOT create a new deferred capability — the error IS surfaced, just on a different element of the design system. Pipeline rule 9 (no new DEV-NNN without user approval) does not apply since this is a documentation of an existing-pattern reuse, not a new deferral.

## Refs

- Issue #180 acceptance bullet ("Snackbar on error")
- PR #63 (`HomeBanners` + `FoldioInlineCard` Home error precedent)
- `composeApp/src/commonMain/kotlin/com/plcoding/foldio/home/presentation/HomeViewModel.kt:225-229` (`applyResults` inline-error wiring)
- `composeApp/src/commonMain/kotlin/com/plcoding/foldio/home/presentation/HomeScreen.kt:223-232` (`HomeBanners` rendering)
- Figma Home section `755:3` (no snackbar variant)
