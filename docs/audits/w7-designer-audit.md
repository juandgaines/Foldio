# W7 Recents — Phase 6 Designer Audit

**Branch:** `feature/w6-w7-search-recents`
**HEAD:** `c7c4389`
**Auditor:** designer agent
**Date:** 2026-05-19
**Figma source:** `1279:7381` (Recents row-set, dark-only iteration)
**Spec:** `docs/specs/W7-recents-acceptance.md` (35 ACs)
**Design cache:** `docs/design-cache/recents.md`

---

## Verdict: REJECTED

Two **BLOCKING** findings prevent merge. Both are in the golden references shipped
with this PR, which means the pipeline's "screenshot tests pass" gate is being
satisfied with goldens that do not actually represent the spec states they claim
to cover. Per the visual-loop three-way gate convention (F1 content-match rule),
a golden that renders a different state than its name advertises is a hard
regression.

Findings 1 + 2 must be fixed before re-running Phase 6. Findings 3 + 4 are MAJOR
and should ship in the same fix loop; they are visually serious but do not lie
about which state is being rendered.

---

## Capture & methodology

**Phase 1 capture status:**
- Figma side: `mcp__figma__get_screenshot` was **not available** in this audit
  session (same constraint flagged in `recents.md` ¶48 — "Screenshot
  materialization status"). Falling back to the **Phase 4b multimodal
  narrative** pattern: the design cache's screen-by-screen layout spec is
  treated as authoritative, and findings are anchored to specific composition
  rules from `recents.md` rather than to pixel deltas vs a fresh Figma capture.
- App side: Compose goldens read directly from
  `androidApp/src/screenshotTestDebug/reference/com/plcoding/foldio/screenshots/FileManagementScreenshotsKt/`.
  No live ADB capture run — the PR ships `liveAdb: deferred` per the Paging 3
  first-frame limitation documented at the top of `FileManagementScreenshots.kt`.
- Structural-diff (Phase 3) and pixel-diff (Phase 4) **skipped** — toolkit
  requires a Figma reference PNG which is not retrievable here. Audit is
  therefore **REDUCED CONFIDENCE** per the visual-comparison skill's
  data-availability matrix; findings below are derived from direct golden
  inspection vs the design cache spec.

**Goldens inspected:**

| State | Golden filename | Verdict |
|---|---|---|
| Empty Dark (Screen 2) | `RecentsEmptyDarkPreview_*.png` | **BLOCKING — renders skeleton, not empty** |
| Empty Light (Screen 2) | `RecentsEmptyLightPreview_*.png` | **BLOCKING — renders skeleton, not empty** |
| Skeleton Dark (Screen 5) | `RecentsSkeletonDarkPreview_*.png` | PASS |
| Skeleton Light (Screen 5) | `RecentsSkeletonLightPreview_*.png` | PASS |
| Error Dark (Screen 3 per brief) | `RecentsErrorDarkPreview_*.png` | **BLOCKING — light theme rendered in dark slot** |
| Error Light | `RecentsErrorLightPreview_*.png` | MAJOR — text content bug |
| Populated Dark | `RecentsPopulatedDarkPreview_*.png` | INFO — see §Populated |

**Artifacts:** no `drift-report.json` generated this round (no Figma reference
PNG available for `diff_pngs.py`). Re-run with fresh Figma captures once MCP
access is restored.

---

## Findings

### F1 — BLOCKING — Empty Dark + Empty Light goldens render the SKELETON, not the empty state

**Severity:** BLOCKING
**Affected ACs:** AC-W7-018, AC-W7-019
**Affected goldens:** `RecentsEmptyDarkPreview`, `RecentsEmptyLightPreview`
**Figma reference:** Screen 2 (node `1282:7531`) — `FoldioEmptyState` with
`Icons.Default.Schedule` icon + "No recent files yet" message, centered.

Both Empty goldens display 6 shimmer rows under a "Recents" top bar — i.e. the
skeleton list. They do not render the `FoldioEmptyState` composable at all.

**Why this happens** (root cause):

```kotlin
// FileManagementScreenshots.kt:461-470
fun RecentsEmptyDarkPreview() {
    FoldioTheme(darkTheme = true) {
        RecentsScreen(
            state = RecentsState(),
            pagedItems = flowOf(emptyPagingData()),   // ← first frame is Loading
            refreshSignal = emptyFlow(),
            onAction = {},
        )
    }
}
```

The branch ordering in `RecentsBody` (`RecentsScreen.kt:156-179`) is:

```kotlin
val isInitialLoading = refresh is LoadState.Loading && items.itemCount == 0
val isInitialError   = refresh is LoadState.Error   && items.itemCount == 0
val isEmptyAfterLoad = refresh is LoadState.NotLoading && items.itemCount == 0
```

`collectAsLazyPagingItems()`'s first composed frame always exposes
`LoadState.Refresh = Loading` regardless of whether the underlying `Flow` has
already emitted an empty `PagingData`. The skeleton branch fires; the empty
branch never wins on the first frame. This is the **exact** Paging 3
first-frame trap documented in the file header — but the mitigation was
applied only to Populated (`RecentsBody` exposed for previews), not to Empty.

The comment block at `FileManagementScreenshots.kt:444-446` claims:

> Empty — Figma Screen 2 NoRecent (renders via `flowOf(emptyPagingData)`
> because the empty branch fires once `NotLoading.Complete` is set on all
> three load-state axes).

This is **incorrect** — the empty branch only fires after the layoutlib
screenshot pipeline advances past frame 0, which it does not. The goldens
prove this: both Empty Dark and Empty Light show the skeleton list.

**Required fix:** render the empty state without going through `RecentsScreen`
+ Paging. Two equivalent options:

1. **Preferred** — expose a public `RecentsEmptyScreenPreviewSurface` composable
   (sibling of `RecentsSkeletonList` and `RecentsErrorState`) that renders
   `FoldioScaffold(topBar=…)` + `RecentsEmptyState()`. Call it directly from
   the Empty previews instead of `RecentsScreen`.
2. Use the same synthetic `LazyPagingItems` factory the populated preview uses,
   forced into `LoadState.NotLoading(endOfPaginationReached = true)` on all
   three axes, with `itemCount = 0`. (Higher coupling to Paging internals; not
   recommended.)

**Owner:** presentation-dev

---

### F2 — BLOCKING — Error Dark golden renders in light theme

**Severity:** BLOCKING
**Affected ACs:** AC-W7-020, AC-W7-021 (visual fidelity of error state)
**Affected golden:** `RecentsErrorDarkPreview`
**Figma reference:** Error state (cloud_off + 160dp Retry on `surface`).

Comparing the two Error goldens:

| Aspect | Light golden | Dark golden | Match? |
|---|---|---|---|
| Background | near-white | near-white | **same** |
| Cloud-off icon | medium-gray | medium-gray | **same** |
| Title "Couldn't load recents" | near-black | near-black | **same** |
| Retry button | blue + black label | blue + black label | **same** |

The Dark golden is visually **identical** to the Light golden. The
`uiMode = UI_MODE_NIGHT_YES` Preview annotation is being ignored because the
preview body does not wrap `RecentsErrorState(onRetry = {})` in any surface or
inset-aware container — there is no `FoldioScaffold`, no `Surface`, no theme
container. Compose Preview's `showBackground = true` paints a default white
background, and `FoldioErrorState` (`FoldioStateComponents.kt:86-169`) renders
its content directly into a `Column` without a backing `Surface(color =
colorScheme.surface)`. The text/icon colors **do** resolve via
`MaterialTheme.colorScheme.*` and thus correctly switch to dark-mode tonals,
but they're being painted on top of a white background — making the dark
golden indistinguishable from the light golden.

This is the same issue we hit on the W4.5 Home full-error and resolved by
wrapping previews in `Surface(color = colorScheme.background)`. The Skeleton
goldens render dark correctly because `FoldioSkeletonRow` already paints a
themed surface tonal; the Error component does not.

**Required fix:** wrap both `RecentsErrorState` Preview bodies in either
`FoldioScaffold` (matching the on-screen Recents composition) or
`Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier
.fillMaxSize())`. Re-record goldens. Re-run `validateDebugScreenshotTest`.

**Owner:** presentation-dev

**Note:** because the rendered pixels are identical between Light and Dark,
this finding also reveals that the Light vs Dark golden pair is currently
providing zero coverage delta for the Error state — both effectively assert
the same image. The fix above restores the Dark coverage; the Light golden is
fine as-is (light background is the correct Light Preview behavior).

---

### F3 — MAJOR — Over-escaped apostrophe in `recents_error_message`

**Severity:** MAJOR
**Affected AC:** AC-W7-020, AC-W7-032 (human-readable copy)
**Resource:** `composeApp/src/commonMain/composeResources/values/strings.xml:285`

```xml
<string name="recents_error_message">Couldn\'t load recents</string>
```

The Error goldens render the literal text `Couldn\'t load recents` (with the
backslash visible), not `Couldn't load recents`. Compose Resources' string
parser is not interpreting `\'` as an apostrophe escape — it's treating the
backslash as a literal character. The same over-escaping exists at three
sibling strings (`home_sync_error_banner` line 446, `home_full_error_title`
line 454, and an additional `recents_error_subtitle` to verify) — those have
NOT been audited here, but if they render in production they will show the
same backslash artifact.

**Required fix:** change to `Couldn't load recents` (drop the backslash).
Compose Resources XML does not require apostrophe escaping the way Android XML
does. Audit and fix the three sibling strings in the same commit; W7 only
gates on `recents_error_message`.

**Owner:** presentation-dev

**Why surfaced as MAJOR not BLOCKING:** the message is still parseable to an
end user (they will understand "Couldn\'t" as "Couldn't"), but it is a
user-visible typo on the error path. Ship the fix in the same loop as F1+F2.

---

### F4 — MAJOR — Empty / Skeleton goldens have no `FoldioScaffold` chrome

**Severity:** MAJOR
**Affected ACs:** AC-W7-003 (title "Recents" must render on the empty path),
AC-W7-005 ordering (skeleton goes BELOW the top bar, not above it)
**Affected goldens:** `RecentsSkeleton{Light,Dark}Preview` (no top bar),
`RecentsEmpty{Light,Dark}Preview` (currently broken — see F1 — but once F1 is
fixed the empty state also needs the top bar)

Per Figma Screen 5 (`1289:7706`), the skeleton state's vertical composition is:

```
Status bar (44h)
└── app-bar / browse — "Recents" title (56h)
    └── Body — 6 × skeleton ListRow (72h each)
        └── nav (78h)
```

The current Skeleton goldens render the 6 shimmer rows starting at y=0 with no
top bar at all. `RecentsSkeletonList` itself is correctly designed to be a
body-only composable (see `RecentsScreen.kt:365-392` — it's `LazyColumn` only,
no `Scaffold`), but the previews call it bare. Per Figma the user sees the
"Recents" title above the skeleton list — this is the AC-W7-003 commitment on
the loading path, and currently the goldens prove the chrome is missing.

Same applies to the Empty previews once F1 is fixed: the empty state has a
"Recents" title above it per Screen 2.

**Required fix:** wrap the Skeleton and Empty preview composables in a
`FoldioScaffold` with the same `CenterAlignedTopAppBar` configuration used by
`RecentsScreen` (lines 111-127). Either extract a shared
`RecentsPreviewScaffold` composable, or copy the topBar block into the four
previews (Empty L/D + Skeleton L/D). Re-record goldens.

**Owner:** presentation-dev

---

### F5 — INFO — Offline banner has no golden coverage

**Severity:** INFO
**Affected ACs:** AC-W7-024, AC-W7-025, AC-W7-027
**Status:** No `RecentsOffline{Light,Dark}Preview` exists.

The teammate brief noted the offline banner check is needed when
`state.isOffline = true`. The comment block in `FileManagementScreenshots.kt:448`
claims an offline-banner preview exists ("Offline banner — `RecentsLoadedBody`
direct call with `isOffline=true`"), but no such Preview function is defined
in the file (only Empty, Skeleton, Error variants).

**Recommendation:** add `RecentsOffline{Light,Dark}Preview` calling
`RecentsLoadedBody(state = RecentsState(isOffline = true), …)` with a synthetic
populated `LazyPagingItems` (the same helper Populated uses). This will lock
the banner's placement above the first section header per Figma Screen 6
(`1289:7787`).

**Owner:** presentation-dev (follow-up — not strictly W7-blocking if covered
by live-ADB Phase 6 capture once the device is connected, but the rest of the
W7 states all have goldens so consistency argues for adding it).

---

### F6 — INFO — Populated Dark golden compresses all items into "EARLIER"

**Severity:** INFO (does not block — `liveAdb: deferred` per Paging 3 limitation)
**Affected ACs:** AC-W7-004 (four-bucket grouping)
**Affected golden:** `RecentsPopulatedDarkPreview` (rendered build/output, not
checked in as reference).

The populated preview successfully renders 7 file rows under a single
"EARLIER" section header. Per the existing `FIXED_NOW` convention noted in
`FileManagementScreenshots.kt:450-451`, all sample items deliberately fall
into the EARLIER bucket so the section header is deterministic across runs —
this is correct for golden stability, not a bug. However, it means **no
golden currently asserts the four-bucket grouping** (TODAY / YESTERDAY /
THIS_WEEK / EARLIER) that AC-W7-004 requires.

**Recommendation:** AC-W7-004 verification must happen on live ADB Phase 6
capture using a fixture that spans all four buckets. Acceptance-verifier
should keep AC-W7-004 marked AMBIGUOUS until that capture is available.

---

## Per-AC visual outcome

Limited to ACs that have direct visual implications. Functional ACs (navigation,
data flow) are out of scope for designer audit and are deferred to
acceptance-verifier in Phase 7.

| AC | Topic | Visual outcome | Notes |
|---|---|---|---|
| AC-W7-001 | Tab navigation → RecentsRoute | OUT OF SCOPE | Phase 7 |
| AC-W7-003 | Title "Recents" in top bar | **FAIL on Empty + Skeleton** | F4 — top bar missing from those previews |
| AC-W7-004 | TODAY/YESTERDAY/THIS_WEEK/EARLIER grouping | DEFERRED | F6 — needs live-ADB fixture |
| AC-W7-005 | Sticky section header typography | DEFERRED | only Populated renders headers; needs live-ADB |
| AC-W7-006 | FileItemRow icon + name + relative time | PASS (Populated Dark) | F6 caveat |
| AC-W7-016 | 6 × 72dp FoldioSkeletonRow | PASS (visual) | But F4 — no top bar |
| AC-W7-016a/b | Append-spinner / end-of-list | DEFERRED | requires live-ADB pagination |
| AC-W7-018 | Empty state message "No recent files yet" | **FAIL** | F1 — golden renders skeleton |
| AC-W7-019 | FoldioEmptyState DS component | **FAIL** | F1 |
| AC-W7-020 | Error state with retry button | **FAIL** | F2 (dark theme broken) + F3 (text bug) |
| AC-W7-021 | Retry button dispatches Refresh | OUT OF SCOPE | Phase 7 |
| AC-W7-022 | Cached list + inline error banner | DEFERRED | requires live-ADB |
| AC-W7-024 | Offline `inline-card` Kind=Info banner | DEFERRED | F5 — no golden |
| AC-W7-025 | Offline banner connectivity-driven | OUT OF SCOPE | Phase 7 |
| AC-W7-029 | stickyHeader stable keys | OUT OF SCOPE | Phase 7 |

---

## Per-pair pixel-diff ratio

**Not produced this round.** No Figma reference PNGs available (Figma MCP
`get_screenshot` unavailable in this session). `drift-report.json schemaVersion:
2` cannot be generated until a fresh Figma capture lands in
`docs/design-cache/recents-screenshots/`.

Once Figma MCP access is restored, the next audit pass should run:

```bash
SKILL=.claude/skills/kmp-visual-comparison

# Per-state three-way diff (Figma ↔ Golden ↔ App)
for STATE in empty skeleton error; do
  python3 $SKILL/scripts/diff_pngs.py \
    docs/design-cache/recents-screenshots/0{2,5,3}-${STATE}.png \
    androidApp/src/screenshotTestDebug/.../Recents${STATE^}DarkPreview_*.png \
    --label-a Figma --label-b Golden \
    -o docs/audits/w7-visual-diff/drift-report.json
done
```

The two BLOCKING findings above will fail any pixel-diff threshold > 0
because the goldens are rendering the wrong states / wrong themes regardless
of pixel tolerance. They must be fixed first.

---

## Required next steps

1. **presentation-dev — fix F1 (Empty preview)**: introduce a public
   preview-surface composable that bypasses Paging or use a synthetic
   `LazyPagingItems` forced to `NotLoading.Complete`. Re-record both Empty
   goldens.
2. **presentation-dev — fix F2 (Error dark theme)**: wrap Error previews in a
   `Surface(color = colorScheme.background)` or `FoldioScaffold`. Re-record
   `RecentsErrorDarkPreview`.
3. **presentation-dev — fix F3 (apostrophe escape)**: edit
   `recents_error_message` (and audit `home_sync_error_banner`,
   `home_full_error_title`, `recents_error_subtitle` in the same commit).
4. **presentation-dev — fix F4 (missing top bar chrome)**: wrap Empty + Skeleton
   previews in `FoldioScaffold` matching `RecentsScreen` config.
5. **presentation-dev — follow-up F5 (offline banner golden)**: add
   `RecentsOffline{Light,Dark}Preview`. Optional but recommended.
6. **Once F1–F4 land**, re-run `./gradlew :androidApp:validateDebugScreenshotTest`
   to record the new reference goldens, then re-dispatch this audit.
7. **Once Figma MCP access is restored**, re-fetch Screens 2/3/5/6 PNGs to
   `docs/design-cache/recents-screenshots/`, then run the structural + pixel
   diff pipeline (Phases 3 + 4 of `kmp-visual-comparison`) for a fully-
   confident verdict.

This audit is REDUCED CONFIDENCE on the Figma-vs-Golden axis (no Figma capture
available) but FULL CONFIDENCE on the Golden-vs-spec axis (F1–F4 are derived
from the goldens vs the design-cache text spec, which is authoritative per
`recents.md` ¶48-51).
