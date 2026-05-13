---
id: BUG-W45-home-visual-fixes
slug: w45-home-visual-fixes
severity: P2
classification: MIXED (see per-bug sections)
reported_by: user (manual review of running app on emulator)
reported_at: 2026-05-13
branch: feature/w4.5-home
head_sha: caac7b8
---

# BUG-W45-home-visual-fixes: Home dashboard — 3 visual bugs (fix-loop-1)

## Fix-loop-1 context

- **Run type:** Fix-loop on UNMERGED code (`feature/w4.5-home`). No PR is open yet; these bugs were caught in the pre-Phase-6 user review. The branch will not be opened for PR until all three bugs are resolved and Phase 6 + 7 both pass on the post-fix state (per `feedback_pipeline_phase_discipline`).
- **Phase 2 (designer audit) WILL run** — all three bugs are visual. Per `tracks.md` § Track A Phase 2 rules, designer participation in Phase 6 is mandatory when Phase 2 ran or when a visual bug has been fixed. All three fixes touch composable output.
- **Phase 3 — single-agent fix.** `presentation-dev` solo for all three bugs. No TeamCreate dispatch is warranted: bug 001 is a composition question (pending designer verdict), bugs 002 and 003 are localized to two DS component files and one call site. No cross-layer (data / domain) changes are required.
- **Phase 5 regression "tests" are golden re-records.** Per Bugfix Rule 10 (visual bugs), the regression test for each bug is a freshly re-recorded screenshot golden that captures the corrected visual. The golden filenames are specified in each bug's regression test plan below.
- **Phase 6 spawns both code-reviewer AND designer.** Code-reviewer runs standard architecture compliance; designer re-fetches the per-frame Figma screenshots via MCP `get_screenshot` and compares against the updated goldens. Designer participation is mandatory because Phase 2 ran for this feature.
- **Phase 7 acceptance shape.** The acceptance-verifier reports "BUG CLOSED" for all three bugs and confirms zero AC regression across the 50 `AC-W45-home-*` baseline items (read CURRENT HEAD, not any prior report — per `feedback_acceptance_verifier_must_read_current_state`).

---

## Bug 001 — BUG-W45-001: QuickActionsRow composition unverified against phone frame

### Reproduction

1. Install `feature/w4.5-home` HEAD (`caac7b8`) on an Android emulator.
2. Navigate to the Home tab.
3. Observe the three-button cluster rendered by `QuickActionsRow`: Upload / Camera / New folder.
4. Open Figma `755:3` in a browser and inspect an individual phone-portrait frame (not the section overview).
5. Observed: The composition (Upload / Camera / New folder) was derived from the section-overview screenshot at 376×3200px; no individual phone-frame was ever drilled to confirm exact button labels, icons, or whether the row exists at all in the phone-frame nodes.
6. Expected: The QuickActionsRow composition must match whatever an individual phone-frame node in `755:3` specifies, verified by `get_screenshot` against a specific node ID.

### Environment

- Platform: Android (emulator)
- Build: `caac7b8` (`feature/w4.5-home`)
- State: logged-in, online, populated storage + recents
- User segment: all users who see the Home screen

### Root-cause hypothesis

The Phase 0c design cache (`docs/design-cache/home.md`) was produced under MCP constraints that prevented drilling individual phone-frame node IDs from the `755:3` section. The section's `get_metadata` exceeded the MCP output cap (`home.md:23` — "BLOCKED — same 77K-char output cap"), so per-frame node IDs were never enumerated. The Quick actions row composition (Upload / Camera / New folder) was inferred from a 376×3200px section-overview screenshot.

The cache itself flags this explicitly at `home.md:81–86`:

> "Visual specs (inferred from overview screenshot at the resolved 376×3200 frame size; **a follow-up probe should confirm exact dims against a specific phone-frame node-ID**)"

The cache also lists the three buttons at `home.md:73–79`. Presentation-dev implemented exactly what the cache said, so the implementation correctly followed the cache. The cache was incomplete, not the implementation.

`HomeScreen.kt:308–335` wires the three buttons. `QuickActionsRow.kt` renders them. The code is internally consistent; the question is whether the Figma phone frame agrees.

### Classification: AMBIGUOUS

- **Spec source:** `docs/design-cache/home.md` § 1 "Quick actions row composition — RESOLVED" (line 65). The cache says "RESOLVED: screen-level composition, no DS atom" and lists Upload / Camera / New folder, but explicitly notes the dims and composition are inferred from a section overview, not a per-frame drill.
- **Current implementation:** `HomeScreen.kt:308–335` — three-button `QuickActionsRow` with Upload, Camera, New folder, each driven by a `QuickAction` data object.
- **Why AMBIGUOUS:** The design cache is not definitive here — it itself acknowledges the composition must be confirmed against a phone-frame node-ID. There are three possible verdicts from the designer per-frame drill:
  1. Frame agrees with implementation — INTENDED, close as NOT A BUG.
  2. Frame disagrees (different buttons, labels, or layout) — SPEC_VIOLATION, fix the composition.
  3. Frame has no action row in that location — SPEC_VIOLATION, remove QuickActionsRow entirely.

**Phase 3 is BLOCKED on the designer verdict (sub-task 1 in the plan file).** The presentation-dev agent must not touch `QuickActionsRow.kt` or its call site until the designer completes the per-frame re-cache and issues a verdict.

### Escalation

- **GAP-BUG-W45-001** — Per-frame Figma phone-frame node IDs for section `755:3` were never captured. The designer agent must drill them (via `get_metadata` on individual children of `755:3` or via a UI-driven node-ID drop) and capture `get_screenshot` on at least: Default, Empty, and Offline phone frames. Only after this can the QuickActionsRow composition be confirmed or corrected.
- **What's blocked:** Phase 3 sub-task 2 (reconcile QuickActionsRow) cannot dispatch until the designer issues a verdict.

### Related deviations

- No existing `DEV-NNN` entry covers QuickActionsRow composition. No adjacent deviations from `docs/deviations/` touch this file or path.

### Affected ACs

| AC ID | Spec source | Relationship |
|---|---|---|
| AC-W45-home-020 | `docs/acceptance-criteria/AC-W45-home.md` | This AC is under question — its spec for Upload/Camera/New folder may need updating after designer verdict |
| AC-W45-home-027 | `docs/acceptance-criteria/AC-W45-home.md` | QuickActionsRow disabled state (offline) — must re-verify against the corrected composition |
| AC-W45-home-042 | `docs/acceptance-criteria/AC-W45-home.md` | ViewModel offline state → QuickActionsRow `enabled = false` — still valid regardless of composition |

### Proposed fix scope

- **Root-cause layer:** design-system (cache quality) then presentation (consequential)
- **Owning agent:** `designer` (sub-task 1 — per-frame re-cache) then `presentation-dev` (sub-task 2 — reconcile composition)
- **Strategy:** Designer drills `755:3` per-frame node IDs and captures screenshots for Default / Empty / Offline states, then issues a verdict on what (if anything) should replace the current QuickActionsRow composition. Presentation-dev then modifies, replaces, or removes `QuickActionsRow.kt` and its call site at `HomeScreen.kt:308–335` per that verdict. If the row is removed, strings `home_quick_action_*` and unused `HomeAction` variants are pruned.
- **Multi-agent needed?** YES — designer must precede presentation-dev. Cannot parallelize.

### Regression test plan

- **Golden files to re-record (after fix):**
  - `androidApp/src/screenshotTestDebug/reference/com/plcoding/foldio/screenshots/HomeScreenshotsKt/HomePhonePortraitDefaultDarkPreview_Home - Phone - Default - Dark_<hash>_0.png`
  - `androidApp/src/screenshotTestDebug/reference/com/plcoding/foldio/screenshots/HomeScreenshotsKt/HomePhonePortraitEmptyDarkPreview_Home - Phone - Empty - Dark_<hash>_0.png`
  - `androidApp/src/screenshotTestDebug/reference/com/plcoding/foldio/screenshots/HomeScreenshotsKt/HomePhonePortraitOfflineDarkPreview_Home - Phone - Offline - Dark_<hash>_0.png`
  - `androidApp/src/screenshotTestDebug/reference/com/plcoding/foldio/screenshots/HomeScreenshotsKt/HomeTabletPortraitDefaultDarkPreview_Home - TabletPortrait - Default - Dark_<hash>_0.png`
  - `androidApp/src/screenshotTestDebug/reference/com/plcoding/foldio/screenshots/HomeScreenshotsKt/HomeTabletLandscapeDefaultDarkPreview_Home - TabletLandscape - Default - Dark_<hash>_0.png`
- **Expected visual change:** The QuickActionsRow region of every affected golden reflects the designer-verified composition (may be identical to current, modified, or absent depending on verdict). All other regions of the golden are byte-identical to the post-BUG-002 and post-BUG-003 state.
- **Pre-fix failing condition:** No Home goldens exist yet in the `HomeScreenshotsKt/` reference directory; `validateDebugScreenshotTest` would capture against a wrong baseline if run now.
- **Post-fix passing condition:** `./gradlew :androidApp:validateDebugScreenshotTest` passes; goldens reflect the designer-confirmed composition.

---

## Bug 002 — BUG-W45-002: Top bar overlaps system status bar

### Reproduction

1. Install `feature/w4.5-home` HEAD (`caac7b8`) on an Android emulator (API 34+, any nav mode).
2. Navigate to the Home tab.
3. Observe the `FoldioBrandTopBar` (brand wordmark + folder icon + sync pill / avatar).
4. Observed: The top bar paints under the system status bar. The Foldio wordmark and folder icon are partially obscured by the time indicator, battery, and signal icons.
5. Expected: The brand top bar sits below the system status bar with a clear gutter (status-bar height, typically 24–28dp on device).

### Environment

- Platform: Android (emulator, confirmed in physical review)
- Build: `caac7b8`
- State: any — the overlap is structural, not state-dependent
- User segment: ALL users on ALL screens that use `FoldioBrandTopBar`

### Root-cause hypothesis

`FoldioBrandTopBar.kt:41–66` defines its root composable as a `Row` with a fixed `height(56.dp)` modifier and `padding(horizontal = 16.dp)`. There is no `windowInsetsPadding(WindowInsets.statusBars)` or equivalent applied.

Material 3's `Scaffold` receives `contentWindowInsets` (set by `FoldioScaffold` via `safeDrawing`) and passes those insets to its `content` slot. However, the `topBar` slot of a `Scaffold` is rendered outside the content area and is NOT automatically inset-padded — it is the topBar composable's own responsibility to consume the status-bar inset. Material 3's own `TopAppBar` handles this internally; `FoldioBrandTopBar` is a custom composable that does not.

`HomeScreen.kt:88–96` passes `FoldioBrandTopBar(...)` as the `topBar` argument to `FoldioScaffold`. The scaffold does not wrap the topBar in an inset-aware container (standard pattern — scaffold contracts expect topBar to self-inset).

Reference contrast: `RecentsScreen.kt:38–50` uses Material 3's `CenterAlignedTopAppBar`, which internally applies status-bar insets. Screens using `CenterAlignedTopAppBar` do not exhibit this issue.

Scope: `FoldioBrandTopBar` is currently used as the `topBar` slot only in `HomeScreen.kt`. A DS standalone preview also exists in `DesignSystemScreenshots.kt:676`, but that preview renders without system chrome so no overlap is visible there. The fix must be applied at the DS component level to prevent recurrence on any future screen adopting `FoldioBrandTopBar`.

### Classification: SPEC_VIOLATION

- **Spec source:** `docs/spec-sections/012-device-compatibility-spec.md` (safe area / insets baseline contract). `docs/acceptance-criteria/AC-W45-home.md` AC-W45-home-019: "HomeScreen uses FoldioScaffold as its root... The top bar is FoldioBrandTopBar." Implicit requirement: a top bar must not paint under the system status bar.
- **Current implementation:** `FoldioBrandTopBar.kt:41` — `Row(modifier = modifier.fillMaxWidth().height(56.dp).padding(horizontal = 16.dp))` — no `windowInsetsPadding` applied.
- **Why SPEC_VIOLATION (not REGRESSION):** `FoldioBrandTopBar` shipped in DSM-003/DSM-004 work without a call-site that placed it as a `Scaffold.topBar`. The inset omission was latent — it became observable only when `HomeScreen` placed it as a top-bar slot. The component never matched the platform inset contract; it was not broken by a subsequent change.

### Related deviations

- No existing `DEV-NNN` entry covers `FoldioBrandTopBar` inset handling.

### Affected ACs

| AC ID | Spec source | Relationship |
|---|---|---|
| AC-W45-home-019 | `docs/acceptance-criteria/AC-W45-home.md` | Bug is this AC failing today — top bar renders incorrectly |
| AC-W45-home-037 | `docs/acceptance-criteria/AC-W45-home.md` | Golden re-record required — top bar height grows by status-bar inset after fix |
| AC-W45-home-038 | `docs/acceptance-criteria/AC-W45-home.md` | Tablet goldens also re-record — same inset applies |

### Proposed fix scope

- **Root-cause layer:** design-system (`FoldioBrandTopBar.kt`)
- **Owning agent:** `presentation-dev`
- **Strategy:** Add `Modifier.windowInsetsPadding(WindowInsets.statusBars)` to the root `Row` in `FoldioBrandTopBar.kt` before the `height(56.dp)` modifier so the 56dp becomes the content height and the status-bar inset adds top padding above it — net visual: status-bar gutter + 56dp brand bar. Verify all call sites compile and render correctly (currently only `HomeScreen.kt` and a DS preview).
- **Multi-agent needed?** NO.

### Regression test plan

- **DS standalone golden (will become stale after fix):**
  - `androidApp/src/screenshotTestDebug/reference/com/plcoding/foldio/screenshots/DesignSystemScreenshotsKt/FoldioBrandTopBarPreview_Brand top bar_bdca23ee_0.png`
  - Re-record this golden as part of the fix; the component's total height increases by the status-bar inset in the preview canvas.
- **Home screen goldens:** All 7 `HomeScreenshotsKt/` goldens re-recorded (same list as BUG-W45-001 regression plan).
- **Expected visual change:** Top bar renders with a visible gutter above the wordmark equal to the status-bar height. All other regions byte-identical.
- **Pre-fix failing condition:** Wordmark is visually occluded by the system status bar in the running app.
- **Post-fix passing condition:** `./gradlew :androidApp:validateDebugScreenshotTest` passes. No other pre-existing goldens change (file management, auth, recents, search) because `FoldioBrandTopBar` is not used in those screens.

---

## Bug 003 — BUG-W45-003: Offline banner uses brand blue instead of `extended.offline` gray-blue

### Reproduction

1. Install `feature/w4.5-home` HEAD (`caac7b8`) on an Android emulator.
2. Navigate to the Home tab while online.
3. Toggle device offline (Airplane mode or emulator network disconnect).
4. Observe the inline banner that appears at the top of the screen body.
5. Observed: The banner renders in brand blue — accent container, border, icon, and text all tinted to `colorScheme.primary`. This is the `InlineCardKind.INFO` tint.
6. Expected: The offline banner must use `extended.offline` (gray-blue, `#6B7280`) for its accent. This is the established semantic for offline state across all Foldio surfaces (sync pill OFFLINE branch, storage card OFFLINE branch).

### Environment

- Platform: Android
- Build: `caac7b8`
- State: logged-in, device offline
- User segment: all users who lose network connectivity while on the Home screen

### Root-cause hypothesis

`HomeScreen.kt:157–164` (within `HomeBanners`):

```kotlin
if (state.isOffline) {
    FoldioInlineCard(
        text = stringResource(Res.string.home_offline_banner),
        kind = InlineCardKind.INFO,   // incorrect kind
        ...
    )
}
```

`FoldioInlineCard.kt:57–62` maps `InlineCardKind.INFO` to `MaterialTheme.colorScheme.primary` (brand blue):

```kotlin
InlineCardKind.INFO -> MaterialTheme.colorScheme.primary
```

The design cache `home.md:58` explicitly specifies `extended.offline` (gray-blue) for the offline semantic. However, `InlineCardKind.OFFLINE` does not exist in the `FoldioInlineCard.kt:43–48` enum:

```kotlin
enum class InlineCardKind {
    WARNING,
    INFO,
    ERROR,
    SUCCESS,
}
```

There is no `OFFLINE` entry. Presentation-dev used `INFO` as the closest available kind, but that resolves to the wrong semantic color. The needed enum variant is missing from the DS component.

`FoldioColors.kt` already defines `extended.offline` and `extended.onOffline` (confirmed by `home.md:58` token table entry — established in DSM-004). The token is available; it is simply not wired into `FoldioInlineCard`.

### Classification: SPEC_VIOLATION

- **Spec source:** `docs/design-cache/home.md:58` — token table row: `extended.offline | gray-blue | Sync-pill OFFLINE, sync badge "Offline"`. Design intent is consistent with how every other offline-state surface in Foldio uses `extended.offline`.
- **Current implementation:** `HomeScreen.kt:159` — `kind = InlineCardKind.INFO` → resolves to `colorScheme.primary` (brand blue).
- **Why SPEC_VIOLATION:** `FoldioInlineCard` was never updated to include an `OFFLINE` kind. Presentation-dev had no correct kind to choose — the DS component is incomplete relative to the offline-semantic contract. The code chose the nearest available kind (`INFO`) rather than leaving the component non-functional, which is a reasonable workaround but produces the wrong color. The root cause is a missing DS enum entry, not a call-site mistake.

**[AMBIGUOUS] Note on cache wording:** `home.md:209` says `"kind = INFO with the offline icon"`. If taken literally this would mean `InlineCardKind.INFO` was always the intended kind. However, the design token table at `home.md:58` assigns `extended.offline` to the offline semantic, and every other offline surface uses that token. The token table is the authoritative signal; line 209 is prose referring to the component family, not specifying the exact kind. The fix should add `InlineCardKind.OFFLINE` as the definitive resolution.

### Related deviations

- No existing `DEV-NNN` entry covers `FoldioInlineCard` kind completeness.
- **Adjacent:** `DEV-005` (Login offline indicator uses bare red Text instead of `FoldioInlineErrorBanner`). Different component, different screen. Not related — fixing BUG-W45-003 must not alter DEV-005's cost/value calculus.

### Affected ACs

| AC ID | Spec source | Relationship |
|---|---|---|
| AC-W45-home-027 | `docs/acceptance-criteria/AC-W45-home.md` | Bug is this AC failing today — offline banner color is wrong. **The AC text currently says `kind = INFO` which is itself incorrect and must be updated to `kind = InlineCardKind.OFFLINE` when the fix lands.** |
| AC-W45-home-037 | `docs/acceptance-criteria/AC-W45-home.md` | Offline golden re-record required |
| AC-W45-home-042 | `docs/acceptance-criteria/AC-W45-home.md` | Offline ViewModel unit test — not directly affected by color change, but must still pass |

### Proposed fix scope

- **Root-cause layer:** design-system (`FoldioInlineCard.kt`) and presentation (`HomeScreen.kt`)
- **Owning agent:** `presentation-dev`
- **Strategy:** Add `InlineCardKind.OFFLINE` to the `FoldioInlineCard.kt:43–48` enum. Wire it in the `when(kind)` accent block: `OFFLINE -> MaterialTheme.colorScheme.extended.offline`. Use `Icons.Default.WifiOff` (or `Icons.Default.CloudOff`) for the leading icon. Update `HomeScreen.kt:159` to use `InlineCardKind.OFFLINE`. Update AC-W45-home-027 wording in `docs/acceptance-criteria/AC-W45-home.md` to reflect the correct kind. Re-record the DS `FoldioInlineCard` preview golden and the offline-state Home goldens.
- **Multi-agent needed?** NO.

### Regression test plan

- **DS `FoldioInlineCard` golden (will become stale after fix):**
  - `androidApp/src/screenshotTestDebug/reference/com/plcoding/foldio/screenshots/DesignSystemScreenshotsKt/FoldioInlineCardPreview_Inline card - WARNING INFO ERROR SUCCESS_e2e4cebd_0.png`
  - Update the DS preview to include the OFFLINE variant (rename preview label to "WARNING INFO ERROR SUCCESS OFFLINE" or add a sibling preview). Re-record the golden with the new variant included.
- **Home offline golden:**
  - `androidApp/src/screenshotTestDebug/reference/com/plcoding/foldio/screenshots/HomeScreenshotsKt/HomePhonePortraitOfflineDarkPreview_Home - Phone - Offline - Dark_<hash>_0.png`
  - Expected visual change: offline banner renders in `extended.offline` gray-blue accent rather than brand blue. All other Home regions byte-identical.
- **Pre-fix failing condition:** Offline banner accent color is `colorScheme.primary` (brand blue).
- **Post-fix passing condition:** `./gradlew :androidApp:validateDebugScreenshotTest` passes. DS `FoldioInlineCard` golden captures all five kinds including OFFLINE. Home offline golden shows gray-blue banner.

---

## Backend endpoint notes (not bugs — AC wording accuracy)

User confirmed the following during fix-loop-1 review. No code changes are required; these are AC wording corrections only.

| AC | Current wording | Correct wording | Action |
|---|---|---|---|
| AC-W45-home-007 | Calls `GET /files?sort=date&order=desc&limit=10` | `HomeRepositoryImpl` actually calls `GET /files/recents` (confirmed wired by shared-dev) | Update AC-W45-home-007 text to cite `/files/recents` |
| AC-W45-home-008 | Calls `GET /storage/usage` | Confirmed correct — `StorageApiService.kt:14` already wires `/storage/usage` | No change needed; AC wording is accurate |

These corrections do not affect Phase 3 scope. The AC document (`docs/acceptance-criteria/AC-W45-home.md`) should be updated for AC-W45-home-007 as a housekeeping commit alongside the BUG-003 fix, or as a standalone documentation commit — whichever is more convenient for the presentation-dev agent.

---

## Overall risk table

| Risk | Description | Mitigation |
|---|---|---|
| BUG-001 designer verdict removes the row | If the Figma frame shows no action row at all, QuickActionsRow code, strings, and HomeAction variants are pruned — larger than expected change surface | Scope clearly bounded: all affected files listed in plan file. Goldens re-record automatically. |
| BUG-002 DS golden hash change | `FoldioBrandTopBarPreview` golden (`bdca23ee`) becomes stale after inset fix | Present re-record instruction to presentation-dev explicitly; do not skip DS golden update |
| BUG-003 `FoldioInlineCard` DS golden expansion | Adding OFFLINE kind changes the DS preview golden (`e2e4cebd` becomes stale) | Same — present re-record instruction; confirm the preview composable includes the OFFLINE variant |
| AC-W45-home-027 wording mismatch | The AC currently says `kind = INFO`; after fix it must say `kind = OFFLINE` | Update AC text in `docs/acceptance-criteria/AC-W45-home.md` as part of the fix commit; brief acceptance-verifier that this update is intentional, not a regression |
| Phase 2 gate uses stale section-overview PNGs | Designer may compare against section overview instead of per-frame captures from sub-task 1 | Plan file § Sub-task 5 is explicit: designer MUST re-fetch Figma via MCP using the newly-discovered per-frame node IDs, not the cached overview PNGs |
| No new DEV-NNN entries | All three bugs resolve within the unmerged branch; no spec deviation is being deferred | Confirmed — no `docs/deviations/` entries added by this triage run |
