# W6 Search — Designer Audit (Phase 6)

**Date:** 2026-05-19
**Branch:** `feature/w6-w7-search-recents`
**HEAD:** `f4488fe`
**Figma source:** node `1211:6744`, file `p3GmbWG5ZFgHFM4BzXHzCw`
**Cache referenced:** `docs/design-cache/search.md` (W6 refresh 2026-05-19)
**Spec:** `docs/specs/W6-search-acceptance.md` (40 ACs)

---

## Verdict

**APPROVED WITH FINDINGS** — 5 MAJOR, 4 MINOR, 2 INFO.

W6 ships the correct empty-state copy, error-state copy, scope-chips
behaviour (Current/Everywhere + radio + offline disable), inline-card
offline banner, skeleton row count, and Retry CTA. The wiring satisfies
the W6 ACs at the semantic level.

The MAJOR findings are **structural shape mismatches** between the
implementation and Figma `1211:6744`, not feature bugs:

1. The search input is rendered as a **separate row below** the
   TopAppBar instead of **embedded inside** the `app-bar / browse`
   search-variant.
2. Empty-state / error-state icons render as **bare 64dp icons**
   instead of the **72×72 tonal circular plate** drawn in Figma
   Variants B, D, G.
3. Empty-state titles use `bodyLarge` (16sp) instead of `titleSmall`
   (14sp) — the typography hierarchy reads wrong against Figma.
4. The Variant-G Retry button is rendered with `padding(horizontal =
   48.dp)` (near-full-width) instead of the **fixed 160dp** width Figma
   specifies.
5. Scope chips are rendered at M3 FilterChip default ~32dp height
   inside a layout band that is not 44dp tall as Figma specifies.

None of these block AC verification (the screen still presents the
correct states and copy), but they all deviate from the pixel spec the
design cache references. Per the user's prior session note ("current
result is very poor for breadcrumb/dialog — same standard applies
here"), I am flagging them as MAJOR rather than MINOR.

---

## Phase 4b artifact debt (BLOCKING for clean Phase 6 close)

I cannot execute `diff_pngs.py` from this environment (no shell). Per
the agent definition's Phase-4b multimodal fallback I performed a
narrative visual comparison instead. **The numeric three-way
schemaVersion: 2 pixel-diff report is missing.** Required follow-up:

- Run `python3 .claude/skills/kmp-visual-comparison/scripts/diff_pngs.py`
  for each of the 7 in-scope Figma↔golden pairs (B, D, F, G, H, +
  Default-Dark, + Current-chip-Dark). Store outputs under
  `docs/audits/w6-visual-diff/`.
- Append the results to a `drift-report.json` (schemaVersion: 2).
- Same artifact-debt pattern as UPG-016 designer audit.

This audit's verdict is provisional until those diffs land. Findings
below are derived from multimodal comparison of the on-disk Figma
references against the on-disk golden PNGs.

---

## Per-AC visual outcome

| AC | Visual outcome | Evidence |
|---|---|---|
| AC-W6-003 (placeholder "Search files…", leading search icon) | PASS | All golden variants render placeholder + leading icon |
| AC-W6-007 (clear X when query.isNotEmpty()) | PASS | Skeleton-state goldens (`SearchSkeletonDark`, `SearchErrorDark`, `SearchNoResultsDark`) all show the clear-X with query "report" / "xyznotfound" |
| AC-W6-011 (chips strip in all non-error states) | PASS | Chips visible in B, D, F, H goldens |
| AC-W6-012 (radio-group, exactly one selected) | PASS | `SearchCurrentChipSelectedDarkPreview` shows Current selected + Everywhere unselected with proper container colors |
| AC-W6-013 (Current selected by default in folder) | PASS | `SearchCurrentChipSelectedDarkPreview` confirms |
| AC-W6-015 (Everywhere disabled + inline banner offline) | PASS — visual match | `SearchOfflineDarkPreview` banner above chips, INFO kind, correct copy; Everywhere chip in disabled-label state |
| AC-W6-016 (FoldioSearchListItem with parent-path) | NOT VISUALLY VERIFIABLE | Paging-3 limitation — no populated-list golden. Code review only (presentation-dev wired it). |
| AC-W6-019 (24dp centered CircularProgressIndicator on append) | NOT VISUALLY VERIFIABLE | Same Paging-3 limitation |
| AC-W6-024 (search-icon empty state, "Start typing", "Find files…") | PARTIAL — copy correct, shape wrong | `SearchNoInputBodyDarkPreview` — see MAJOR-2, MAJOR-3 |
| AC-W6-025 (5-row skeleton, 72dp each, shimmer) | PASS structurally | `SearchSkeletonBodyDarkPreview` — 5 rows, varied widths. `foldioShimmer` confirmed in-source. |
| AC-W6-026 (search_off + 'No results for "<q>"' + body) | PARTIAL — copy correct, shape wrong | `SearchNoResultsBodyDarkPreview` — see MAJOR-2, MAJOR-3 |
| AC-W6-027 (B and D visually distinct) | PASS | Different icons (`search` vs `search_off`), different titles, different bodies |
| AC-W6-028 (cloud_off, "Can't reach search", body, Retry) | PARTIAL — copy correct, shape wrong | `SearchErrorBodyDarkPreview` — see MAJOR-2, MAJOR-4 |
| AC-W6-030 (Current hidden/disabled at root) | PASS | `SearchDefaultDarkPreview` (no `currentFolderId`) renders Everywhere chip only; `SearchCurrentChipSelectedDarkPreview` (with folder) renders both |
| OFF-003 (inline-card kind=Info, exact copy) | PASS | `SearchOfflineDarkPreview` |

ACs covered by code/wiring (not visually verifiable from goldens): 004,
005, 006, 008, 009, 010, 014, 017, 018, 020, 021, 022, 023, 029,
031..035, all REL/SEC/PERF/DUR/AND/IOS/ERR. Defer to acceptance-verifier
+ code-reviewer; designer audit is silent on those.

---

## Three-way pixel-diff ratios (PLACEHOLDER — Phase 4b artifact debt)

| Pair | Ratio | Severity | Status |
|---|---|---|---|
| Figma B `1211:6816` ↔ `SearchNoInputBodyDarkPreview` | — | MAJOR (multimodal) | diff_pngs.py not executed |
| Figma D `1211:6960` ↔ `SearchNoResultsBodyDarkPreview` | — | MAJOR (multimodal) | diff_pngs.py not executed |
| Figma F `1219:7472` ↔ `SearchSkeletonBodyDarkPreview` | — | MINOR (multimodal) | diff_pngs.py not executed |
| Figma G `1219:7491` ↔ `SearchErrorBodyDarkPreview` | — | MAJOR (multimodal) | diff_pngs.py not executed |
| Figma H `1219:7510` ↔ `SearchOfflineDarkPreview` | — | MINOR (multimodal) | diff_pngs.py not executed |
| Figma B `1211:6816` ↔ `SearchDefaultDarkPreview` | — | MAJOR (multimodal) | diff_pngs.py not executed |
| Figma A `1211:6747` ↔ `SearchCurrentChipSelectedDarkPreview` | — | INFO (A renders recents; golden renders empty body — intentional W6 OOS) | diff_pngs.py not executed |
| Figma C `1211:6866` ↔ populated results | n/a | `liveAdb: deferred` | Paging-3 limitation per `feedback_paging3_screenshot_limitation` |
| Figma E `1219:7452` ↔ populated results | n/a | `liveAdb: deferred` | Paging-3 limitation |

Re-run blocker: spawn the audit in an environment where `python3` is on
PATH; commit the JSON + montages under `docs/audits/w6-visual-diff/`.

---

## Findings

### MAJOR-1: Search input rendered outside the TopAppBar

**Where:** `composeApp/.../search/SearchScreen.kt:94-120`
**Figma:** `app-bar / browse` (search-input variant) — `1123:1636`
embeds the search field **inside** the 56dp TopAppBar. The Figma top
band is a single 56dp row with back-arrow + caret + placeholder
"Search files…" + clear-X all on the same horizontal axis.

**Golden:** TopAppBar is empty (only the back-arrow icon) and the
`SearchField` is rendered as a separate `TextField` row below it via
the Column body. Net top chrome is ~56dp (TopAppBar) + ~56dp (field row)
= **~112dp** instead of Figma's **~56dp**.

**Visible in:** Every Search* golden.

**Why this is MAJOR:** Doubles the vertical chrome and breaks the
"app-bar / browse search variant" contract. Pushes the chip strip
~56dp lower than Figma; pushes the empty-state illustration down by
the same amount; loses ~56dp of usable result-list height.

**Owner:** presentation-dev.
**Fix sketch:** Use the existing `app-bar / browse` `app-bar / browse`
search-input variant — render the TextField as the `title =` slot of
the TopAppBar (or build a single `TopAppBar` with the search field
in-line), drop the separate `SearchField` row. Back-arrow stays in
`navigationIcon`. This matches Files-browsing search entry which the
cache calls out as "Search is derived from file browsing".

---

### MAJOR-2: Missing 72×72 circular icon plate on empty/error states

**Where:** `composeApp/.../search/SearchScreen.kt:209-238`
(`SearchEmptyNoInput`, `SearchNoResultsState`, `SearchErrorState`)
**Figma:** Variants B, D, G all draw a **72×72 circular tonal plate**
behind the leading glyph. Cache § Variant B: "72×72 glyph at (159, 246)
using Material symbol `search`"; § Variant D same with `search_off`;
§ Variant G same with `cloud_off` at (159, 216).

**Golden:** `FoldioEmptyState` and `FoldioErrorState` render the icon
as a bare 64dp tinted glyph with no plate. `FoldioErrorState` already
supports an `iconPlate: ErrorIconPlate?` slot (added for W4.5 Home
per `home.md`); `FoldioEmptyState` does not.

**Visible in:** `SearchNoInputBodyDarkPreview`,
`SearchNoResultsBodyDarkPreview`, `SearchErrorBodyDarkPreview`,
`SearchDefaultDarkPreview` (the body is no-input).

**Why this is MAJOR:** Visible drift from the pixel spec, and the
same finding will appear for Recents and other empty-state-heavy
screens. The `ErrorIconPlate` slot exists; the empty-state needs the
same.

**Owner:** presentation-dev (callers) + a DS follow-up to add
`iconPlate` to `FoldioEmptyState` (mirrors `FoldioErrorState`).
**Fix sketch:**
- Add `iconPlate: ErrorIconPlate?` to `FoldioEmptyState` (parity).
- Caller (`SearchEmptyNoInput`, `SearchNoResultsState`) passes
  `iconPlate = ErrorIconPlate(backgroundColor =
  MaterialTheme.colorScheme.surfaceVariant, iconTint =
  MaterialTheme.colorScheme.onSurfaceVariant, size = 72.dp)`.
- `SearchErrorState` passes the same 72dp plate (currently it passes
  nothing).

---

### MAJOR-3: Empty-state title uses bodyLarge (16sp) — Figma is 14sp

**Where:** `composeApp/.../core/designsystem/components/FoldioStateComponents.kt:201-211`
(`FoldioEmptyState`)
**Figma:** Variants B and D explicitly say "Inter 14 / 18
line-height" for the title.

**Golden:** `FoldioEmptyState` renders the title in
`MaterialTheme.typography.bodyLarge` (16sp / 24sp line-height by M3
defaults). Compare side-by-side: "Start typing to search" in
`SearchNoInputBodyDarkPreview` reads visibly larger than the same
"Can't reach search" title from `FoldioErrorState`, which uses
`titleSmall` (14sp). The error-state title in the golden is the
right size; the empty-state title is too large.

**Why this is MAJOR:** Inconsistent typography across two visually
adjacent state surfaces. Easy to mistake for an intentional emphasis,
but the cache spec is explicit.

**Owner:** presentation-dev (DS change — `FoldioEmptyState`).
**Fix sketch:** Swap `bodyLarge` → `titleSmall` in
`FoldioStateComponents.kt:206` (mirrors what `FoldioErrorState`
already does at line 142).

---

### MAJOR-4: Variant G Retry button is too wide

**Where:** `composeApp/.../core/designsystem/components/FoldioStateComponents.kt:163-167`
(`FoldioErrorState` SCREEN density)
**Figma:** Variant G — button is **160×48 at (115, 358)** centered.
A fixed-width 160dp pill, not a full-width button.

**Golden:** `SearchErrorBodyDarkPreview` Retry button is rendered with
`padding(horizontal = 48.dp)` — on a 360dp-wide preview that yields
~264dp button width, well over Figma's 160dp.

**Why this is MAJOR:** Visible chrome mismatch and changes the
optical centering of the error composition.

**Owner:** presentation-dev (DS change).
**Fix sketch:** In `FoldioStateComponents.kt:165`, replace
`Modifier.padding(horizontal = 48.dp)` with `Modifier.width(160.dp)`
for SCREEN density (or expose a `primaryActionWidth` param so other
error compositions can override). Verify nothing else depends on the
current full-width behaviour (`FileBrowserScreen` error state, Home
error state — both should be checked since this is the shared DS
component).

---

### MAJOR-5: Scope-chips band height (44dp) not enforced

**Where:** `composeApp/.../core/designsystem/components/FoldioScopeChips.kt:44-46`
**Figma:** `scope-chips` strip (`1204:6736`) is "44dp tall band beneath
the `app-bar / browse`".

**Golden:** `FoldioScopeChips` is a `Row` with no explicit height; the
M3 `FilterChip` default is ~32dp, and the row collapses to that
height. The Figma 44dp band — which gives the chips vertical breathing
room above and below — is missing.

**Why this is MAJOR (borderline MINOR):** Vertical rhythm under the
top bar diverges from Figma. With MAJOR-1 also reducing how far the
chips sit from the status bar, the cumulative drift on the top chrome
is substantial.

**Owner:** presentation-dev (DS change).
**Fix sketch:** Add `.height(44.dp)` and `verticalAlignment =
Alignment.CenterVertically` to the `Row` in `FoldioScopeChips.kt:44`.

---

### MINOR-1: Search field focus-border thickness

**Where:** `SearchScreen.kt:357`
**Observation:** Figma focus border reads ~2dp; code uses
`Modifier.border(1.dp, borderColor, shapes.fieldShape)`.

**Fix:** `1.dp → 2.dp` when focused (use a conditional thickness on
`isFocused`), or keep 1dp and accept the drift.

---

### MINOR-2: Inline-card banner background tone

**Where:** `FoldioInlineCard.kt:78`
**Observation:** Figma H banner has a clearly visible navy-ish fill
behind the text; golden uses `accent.copy(alpha = 0.10f)` which is
very faint. Visible in `SearchOfflineDarkPreview`. Acceptable per the
dark-mode tonal pattern but worth a follow-up if designer wants the
exact Figma fill.

**Fix (optional):** Bump alpha to 0.15f or sample the exact Figma
hex into a token. Not blocking.

---

### MINOR-3: Skeleton row height verification

**Where:** `composeApp/.../core/designsystem/components/FoldioSkeletonRow.kt`
**Observation:** Cache says each row is 72dp. Visual reads as ~72dp
but I did not measure pixels. Verify with the deferred `diff_pngs.py`
run.

---

### MINOR-4: Search field surface colour

**Where:** `SearchScreen.kt:356`
**Observation:** Field background is
`MaterialTheme.colorScheme.surfaceVariant`. Figma uses the
`app-bar / browse` surface fill which is a slightly different tone
(`#1A1A1F` vs `#2A2A32` per cache "Token vocabulary"). Subtle but
captured here for the W6.x cleanup pass.

---

### INFO-1: Variant A (recents) intentionally not rendered

**Per W6 spec & cache:** `FoldioRecentSearchesList` is OOS for W6 and
must not be consumer-wired. `SearchCurrentChipSelectedDarkPreview`
substitutes the no-input empty body, which is the correct
W6-compatible substitute. Figma A↔golden visual gap is **by design**;
it does not block W6 ship.

---

### INFO-2: Populated-results variants C & E intentionally not goldened

**Per `feedback_paging3_screenshot_limitation`:**
`collectAsLazyPagingItems()` always renders LoadState.Loading on the
first composed frame in a screenshot test environment. The team's
documented convention is `liveAdb: deferred` for these states. C and
E (populated results) and AC-W6-018 / 019 / 020 will be verified at
the next live-emulator capture pass, not at screenshot-test time.

---

## Recommendations

1. **Land the fix batch in a single follow-up PR.** All five MAJORs
   touch shared DS components (`FoldioEmptyState`,
   `FoldioErrorState`, `FoldioScopeChips`) or the SearchScreen layout.
   Bundling them avoids three separate golden-update PRs.
2. **Add the `iconPlate` parity to `FoldioEmptyState`** before fixing
   per-screen callers — this is a strict additive DS change and the
   Recents empty / Home empty / FileBrowser empty surfaces will all
   need it for parity over the next two waves.
3. **Re-run `diff_pngs.py` after the fix batch lands** to close the
   Phase 4b artifact debt and produce the schemaVersion: 2
   `drift-report.json` referenced above.
4. **Validate `liveAdb` capture** for variants C, E, F, G, H once the
   fix batch is in — the live-emulator pass picks up the status-bar
   inset + bottom-bar interactions that the screenshot-test goldens
   cannot.

---

## Artifacts

- Figma reference PNGs: `docs/design-cache/search-screenshots/*.png`
  (captured 2026-05-07, structurally fresh per cache header).
- Golden PNGs: `androidApp/src/screenshotTestDebug/reference/.../Search*.png`.
- Pixel-diff artifacts: **MISSING** — see Phase 4b artifact debt.
- Audit narrative: this file.
