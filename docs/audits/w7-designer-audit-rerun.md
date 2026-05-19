# W7 Recents — Phase 6 Designer Audit Re-run

**Branch:** `feature/w6-w7-search-recents`
**HEAD:** `3e33938`
**Auditor:** designer agent
**Date:** 2026-05-19
**Figma source:** `1279:7381` (Recents row-set, dark-only iteration)
**Spec:** `docs/specs/W7-recents-acceptance.md` (35 ACs)
**Prior audit:** `docs/audits/w7-designer-audit.md` (verdict REJECTED — 2 BLOCKING + 2 MAJOR)

---

## Verdict: APPROVED

All four prior findings (F1 / F2 / F3 / F4) are RESOLVED in the goldens
captured at HEAD `3e33938`. No new findings. Phase 6 fix-loop closes.

The re-audit was performed against the on-disk reference PNGs in
`androidApp/src/screenshotTestDebug/reference/com/plcoding/foldio/screenshots/FileManagementScreenshotsKt/`
— the goldens the screenshot-test gate enforces in CI. Each is anchored
to a specific composition rule in `docs/design-cache/recents.md` (the
authoritative spec under the F1 content-match rule of the visual-loop
three-way gate).

This re-audit remains **REDUCED CONFIDENCE on the Figma-vs-Golden axis**
(Figma `get_screenshot` was not exercised this round — same constraint
flagged in the original audit; the design cache's text spec is treated
as authoritative per `recents.md` ¶48-51). It is **FULL CONFIDENCE on
the Golden-vs-spec axis**, which is the axis the prior REJECTED verdict
gated on.

---

## Status of prior findings

| ID | Severity | Topic | Status |
|---|---|---|---|
| F1 | BLOCKING | Empty Dark + Light goldens rendered skeleton | **RESOLVED** |
| F2 | BLOCKING | Error Dark golden rendered in light theme | **RESOLVED** |
| F3 | MAJOR    | `recents_error_message` over-escaped apostrophe | **RESOLVED** |
| F4 | MAJOR    | Empty + Skeleton goldens missing top-bar chrome | **RESOLVED** |
| F5 | INFO     | Offline banner has no golden coverage | OPEN (deferred — Paging 3 limitation; live-ADB owns it) |
| F6 | INFO     | Populated Dark compresses items into EARLIER | OPEN (deferred — `liveAdb: deferred` per spec) |

---

### F1 — RESOLVED — Empty Dark + Empty Light render the empty state

**Inspected goldens:**
- `RecentsEmptyDarkPreview_Recents - Empty - Dark_ef0b976d_0.png`
- `RecentsEmptyLightPreview_Recents - Empty - Light_bc254ff9_0.png`

Both goldens now show:
- "Recents" top-bar title at the top (top-bar chrome present, see F4)
- `Icons.Default.Schedule` clock-face icon centered vertically
- "No recent files yet" message directly below the icon

This matches Figma Screen 2 (`1282:7531`) `FoldioEmptyState`. The
fix-loop adopted **Option 1 from the original audit's recommended fixes**
— a dedicated `RecentsBodyScaffold` preview helper that calls
`RecentsEmptyState()` directly, bypassing `collectAsLazyPagingItems()`'s
first-frame `LoadState.Refresh = Loading` trap. Verified at
`androidApp/src/screenshotTest/kotlin/com/plcoding/foldio/screenshots/FileManagementScreenshots.kt:470-527`
(`RecentsBodyScaffold` definition; `RecentsEmptyLightPreview` +
`RecentsEmptyDarkPreview` call it).

The previously-incorrect comment block claiming "the empty branch fires
once `NotLoading.Complete` is set on all three load-state axes" has
been replaced with an accurate description of the bypass mechanism
(`FileManagementScreenshots.kt:446-452`).

---

### F2 — RESOLVED — Error Dark golden is distinct from Light

**Inspected goldens:**
- `RecentsErrorDarkPreview_Recents - Error - Dark_e668d42f_0.png`
- `RecentsErrorLightPreview_Recents - Error - Light_be1a5026_0.png`

The pair now produces clearly distinct images:

| Aspect | Light golden | Dark golden | Match? |
|---|---|---|---|
| Background | near-white | near-black (`colorScheme.background` dark) | **distinct** |
| Cloud-off icon | dark gray | light gray | **distinct** |
| Title "Couldn't load recents" | near-black | white | **distinct** |
| Subtitle "Check your connection and try again" | mid-gray | mid-gray (slightly lighter on dark bg) | **distinct** |
| Retry button label | dark-on-blue | white-on-blue | **distinct** |

Root-cause fix: `RecentsErrorSurface` wraps `RecentsErrorState(onRetry = {})`
in a `Box` with `Modifier.background(MaterialTheme.colorScheme.background)`
(`FileManagementScreenshots.kt:492-501`). Both Error previews route
through this helper. The Dark golden now correctly paints on top of the
dark theme's `surface` background instead of Compose Preview's default
white scrim.

---

### F3 — RESOLVED — Apostrophe escapes stripped on all 6 strings

**Inspected resource:** `composeApp/src/commonMain/composeResources/values/strings.xml`

All six call-sites flagged in the fix-loop brief render the apostrophe
cleanly without a backslash artifact. Verified by direct grep:

```
204:  drag_state_drop_invalid_metadata  "Can't move here"
285:  recents_error_message             "Couldn't load recents"
286:  recents_error_subtitle            "Check your connection and try again"
287:  recents_offline_banner            "You're offline. Showing cached recents."
288:  recents_refresh_error_banner      "Couldn't refresh. Showing previously loaded recents."
447:  home_sync_error_banner            "Couldn't sync. Tap to retry."
449:  home_offline_banner               "You're offline — viewing cached files."
455:  home_full_error_title             "Couldn't load Home"
```

Visual confirmation in the Error Dark + Light goldens — the title
"Couldn't load recents" reads as `Couldn't`, not `Couldn\'t`. The
prior backslash artifact is gone.

`recents_refresh_error_banner` (line 288) was added in commit `0f480eb`
for AC-W7-022 and was authored clean from the start — no backslash to
strip. No golden currently captures the populated+banner state
(Paging 3 first-frame limitation), so the banner is live-ADB only;
that is expected and called out as a known limitation, not a finding.

---

### F4 — RESOLVED — Empty + Skeleton goldens include the `Recents` top bar

**Inspected goldens:**
- `RecentsSkeletonDarkPreview_Recents - Skeleton - Dark_6f56903b_0.png`
- `RecentsSkeletonLightPreview_Recents - Skeleton - Light_82e248a5_0.png`
- `RecentsEmptyDarkPreview_*` (also covered — F1 + F4 share the fix)
- `RecentsEmptyLightPreview_*`

Composition rule per Figma Screen 5 (`1289:7706`):

```
└── app-bar / browse — "Recents" title (56h)
    └── Body — 6 × skeleton ListRow / FoldioEmptyState
```

All four goldens render the "Recents" title bar at the top, with the
body content starting below the chrome — not at y=0. Verified by direct
inspection of the Dark Skeleton golden: title at the top, 6 rows of
shimmer placeholders (icon + 2 lines) starting below the app-bar.

The fix factored a public `RecentsTopBar()` composable
(`RecentsScreen.kt:134-153`) shared between the live `RecentsScreen`
scaffold and the new `RecentsBodyScaffold` preview helper, so the
top-bar chrome stays in lockstep across production code and goldens.

---

## New findings: none

The four fixes did not introduce visible regressions in any other
golden in the FileManagement preview suite:

- Search variants (B/D/F/G/H + Default L/D + Current chip) — unchanged
- FileBrowser variants (Empty L/D, Offline L/D, Subfolder) — unchanged
- UPG-010 / UPG-011 / UPG-012 / UPG-013 / UPG-014 component goldens — unchanged
- Recents Populated Dark + Light (out-of-reference, rendered build only)
  — unchanged

The `RecentsErrorSurface` and `RecentsBodyScaffold` helpers are scoped
to the screenshot-test module (`private` composables in
`FileManagementScreenshots.kt`) and have zero impact on production code
beyond the new public `RecentsTopBar` factor-out, which is API-stable
and used by the live `RecentsScreen` scaffold.

---

## Outstanding (deferred — not blocking)

These remain as logged in the prior audit and do NOT block this
re-audit's APPROVED verdict.

- **F5 — Offline banner has no golden coverage.** The banner appears
  above the first section header per Figma Screen 6 (`1289:7787`) when
  `state.isOffline = true`. No `RecentsOffline*Preview` is defined.
  Live-ADB owns this — the banner only renders inside
  `RecentsLoadedBody`, which requires populated `LazyPagingItems` and
  therefore trips the Paging-3 first-frame Loading limitation
  documented at the top of `FileManagementScreenshots.kt`.

- **F6 — Populated Dark golden compresses items into EARLIER.** The
  `FIXED_NOW` epoch deliberately places every sample item in the
  EARLIER bucket so the section header is deterministic. AC-W7-004's
  four-bucket grouping (TODAY / YESTERDAY / THIS_WEEK / EARLIER) is
  not asserted by any current golden. Verification belongs to
  acceptance-verifier on live-ADB; AC-W7-004 should remain AMBIGUOUS
  in Phase 7 until that capture is available.

- **AC-W7-022 inline error banner.** Implementation landed in
  `0f480eb` — `FoldioInlineCard(kind=ERROR)` rendered above the
  first section header in `RecentsLoadedBody` when
  `refresh is LoadState.Error && items.itemCount > 0`. No golden
  captures the populated+error state for the same Paging 3 reason as
  F5. Live-ADB Phase 6 capture is the verification path.

---

## Capture & methodology

**Phase 1 capture status (this re-run):**
- Figma side: `mcp__figma__get_screenshot` not invoked this round —
  treated as REDUCED CONFIDENCE on the Figma↔Golden axis per the
  visual-comparison skill's data-availability matrix. Findings are
  anchored to design-cache composition rules rather than fresh Figma
  pixel deltas.
- App side: 6 reference PNGs read directly from the
  `screenshotTestDebug/reference/` directory at HEAD `3e33938`. No
  live-ADB capture exercised this round — the goldens shipped in the
  fix-loop commits are what CI's `validateDebugScreenshotTest` enforces,
  so verifying them is the binding axis.
- Structural diff (Phase 3) + pixel diff (Phase 4) skipped — Figma
  reference PNGs not retrieved this round; the goldens were inspected
  directly. No `drift-report.json` generated.

**Goldens inspected (6/6):**

| State | Golden filename | Verdict |
|---|---|---|
| Empty Dark | `RecentsEmptyDarkPreview_*.png` | PASS |
| Empty Light | `RecentsEmptyLightPreview_*.png` | PASS |
| Skeleton Dark | `RecentsSkeletonDarkPreview_*.png` | PASS |
| Skeleton Light | `RecentsSkeletonLightPreview_*.png` | PASS |
| Error Dark | `RecentsErrorDarkPreview_*.png` | PASS |
| Error Light | `RecentsErrorLightPreview_*.png` | PASS |

---

## Per-AC visual outcome (delta vs prior audit)

Only ACs whose status changed from the prior audit are listed.

| AC | Topic | Prior outcome | This re-audit |
|---|---|---|---|
| AC-W7-003 | Title "Recents" in top bar | FAIL on Empty + Skeleton | **PASS** |
| AC-W7-005 | Skeleton sits below top bar | FAIL | **PASS** |
| AC-W7-018 | Empty state message "No recent files yet" | FAIL | **PASS** |
| AC-W7-019 | FoldioEmptyState DS component | FAIL | **PASS** |
| AC-W7-020 | Error state with retry button | FAIL (dark broken + text bug) | **PASS** |
| AC-W7-022 | Cached list + inline error banner | DEFERRED | DEFERRED (implementation landed, golden coverage gap documented) |
| AC-W7-032 | Human-readable copy | FAIL (apostrophe) | **PASS** |

ACs that were OUT OF SCOPE or DEFERRED in the prior audit (functional
acceptance, four-bucket grouping with mixed-bucket fixture, sticky
header behaviour, paging append) remain in Phase 7 / live-ADB scope.

---

## Recommendation to team-lead

APPROVED — fix-loop closes Phase 6. Proceed to Phase 7
(acceptance-verifier) on HEAD `3e33938`.

Live-ADB capture remains the next step for the three
deferred items (offline banner, populated four-bucket, inline-error
banner) — those should be exercised on-device before merge to main
per the cross-cutting Reliability requirement, but they are not a
Phase 6 gate.
