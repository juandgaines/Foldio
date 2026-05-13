# W4.5 Home Fix-loop-1 — Code Review

## Status: PASS WITH ISSUES

Two warnings identified; no critical architecture violations. All three fixes landed correctly in production code. One AC wording update and one DS golden re-record were called out in the triage doc but skipped.

---

## Per-fix findings

### Fix 1 — QuickActionsRow REMOVE

- **PASS** — `QuickActionsRow.kt` is deleted; `components/` directory is gone (verified via glob: no files under `home/presentation/components/`).
- **PASS** — `HomeScreen.kt:202` — `Spacer(modifier = Modifier.height(14.dp))` is present between the breakdown card and the Recents section header, exactly as specified by the designer per-frame correction.
- **PASS** — `HomeAction.kt` contains no `OnUpload`, `OnTakePhoto`, `OnNewFolder`, `OpenCamera`, or `OpenNewFolderDialog` variants. Grep confirms zero orphan action definitions across `composeApp/src`.
- **PASS** — `HomeViewModel.kt:44–58` — `onAction` when-block handles only the 8 remaining actions. No dead branches.
- **PASS** — `strings.xml:383` — the four `home_quick_action_*` keys are absent (grep returns no matches). `home_empty_subtitle` is present with sensible copy: `"Your recent files will appear here."`.
- **PASS** — `HomeViewModelTest.kt` — no test references any removed action. The single dropped test case (`OnUploadClick is suppressed when offline`) is not present. The 5 remaining tests cover loading, error, offline network state, navigation event, and storage-critical flag — all valid for the surviving contract.
- **Rule 11 note:** The removed test tested `QuickActionsRow` enabled/offline state — an intentionally deleted contract. Its removal is acceptable per Rule 11 because the contract itself was deleted, not just refactored. No other tests were modified.

**Inline comment at `HomeScreen.kt:199–202`:** The dev left a three-line comment explaining the Spacer replaces QuickActionsRow with a designer verdict reference. Per project guidelines, comments about the "fix" or "caller" context belong in the PR description and rot as the codebase evolves. The comment should be trimmed to zero (the Spacer is self-explanatory) — flagged as a Warning below.

---

### Fix 2 — Top-bar inset (BUG-W45-002, Option A)

- **PASS** — `FoldioBrandTopBar.kt:47` — `Modifier.windowInsetsPadding(WindowInsets.statusBars)` is present, applied BEFORE `height(56.dp)`. Modifier chain: `fillMaxWidth()` → `windowInsetsPadding(WindowInsets.statusBars)` → `height(56.dp)` → `padding(horizontal = 16.dp)`. This is structurally correct.
- **PASS** — Consumer grep (`FoldioBrandTopBar(` in `composeApp/src`) returns exactly 2 files:
  - `home/presentation/HomeScreen.kt`
  - `core/designsystem/components/FoldioBrandTopBar.kt` (the definition itself, not a consumer)
  The standalone DS preview at `DesignSystemScreenshots.kt:676` is the only true consumer outside `HomeScreen`. Dev claim: 2 consumers (HomeScreen + DS preview) — confirmed.
- **PASS** — No double-inset risk. `HomeScreen.kt:77–105` passes `FoldioBrandTopBar` as the `topBar` slot of `FoldioScaffold`. `FoldioScaffold` does not wrap `topBar` in an additional `statusBars` inset. No nesting issue.
- **PASS** — DS preview golden (`FoldioBrandTopBarPreview_Brand top bar_bdca23ee_0.png`) is NOT in the diff. The golden shows no top gutter (correct for preview canvas which has no system status bar — inset collapses to 0dp). Hash remains `bdca23ee`. Visual inspection confirms this is expected and the golden does not need re-recording for this fix.

---

### Fix 3 — Offline banner kind (BUG-W45-003)

- **PASS** — `HomeScreen.kt:150` — offline banner uses `kind = InlineCardKind.WARNING`. Code matches the task brief specification.
- **PASS** — `FoldioInlineCard.kt:43–48` — `InlineCardKind` enum has 4 variants (WARNING, INFO, ERROR, SUCCESS). No `OFFLINE` variant was added — consistent with the implementation choosing `WARNING` instead of adding a new kind.
- **NOTE (cross-track):** The designer's per-frame correction (`home.md:459`) recommended **Option A: use `InlineCardKind.INFO`** (Figma's actual blue Info variant). The implementation uses `WARNING` (orange). This is a deliberate team-lead override of the designer's recommendation. The decision is coherent (offline = warning state deserves orange, not info blue) but it diverges from what Figma shows. The acceptance-verifier should confirm whether AC-W45-home-027 is updated to reflect `kind = WARNING` before marking this closed.

**WARNING (SHOULD FIX — see below):** AC-W45-home-027 was NOT updated. It still reads `kind = INFO` and still references `QuickActionsRow buttons are all enabled = false`. Both are now incorrect. The triage doc (`BUG-W45-home-visual-fixes.md:240`) explicitly required this update.

---

## Goldens

- **PASS — count:** Exactly 7 Home goldens in `HomeScreenshotsKt/`:
  1. `HomePhonePortraitDefaultDarkPreview_...d5363174_0.png`
  2. `HomePhonePortraitEmptyDarkPreview_...b1a5b62d_0.png`
  3. `HomePhonePortraitSyncErrorDarkPreview_...02867bd0_0.png`
  4. `HomePhonePortraitStorageCriticalDarkPreview_...2b31eeff_0.png`
  5. `HomePhonePortraitOfflineDarkPreview_...581c0bf5_0.png`
  6. `HomeTabletPortraitDefaultDarkPreview_...5647243b_0.png`
  7. `HomeTabletLandscapeDefaultDarkPreview_...48c46591_0.png`

- **PASS — no DSM-004 goldens in diff:** `FoldioBrandTopBarPreview` (`bdca23ee`), `FoldioInlineCardPreview` (`e2e4cebd`), `FoldioStorageCard`, `FoldioStorageBreakdownCard`, `StorageIndicator` goldens are all unchanged.

- **PASS — visual: no QuickActionsRow:** Default phone-portrait golden (`d5363174`) shows storage card → breakdown card → "RECENT" header directly, with no 3-button cluster. Two-pane tablet-landscape golden (`48c46591`) also shows no buttons in the left pane.

- **PASS — visual: offline banner is orange (WARNING):** Offline golden (`581c0bf5`) shows an orange banner with warning icon reading "You\'re offline — viewing cached files." Color matches `extended.warning` (not brand blue INFO, not gray-blue OFFLINE token).

- **PASS — visual: no status-bar gutter visible in goldens** — expected; preview renderer has no system status bar, so `windowInsetsPadding(WindowInsets.statusBars)` collapses to 0dp. The inset fix is verified at the code level only (Fix 2 above), not visually in these goldens.

- **WARNING:** The DS `FoldioInlineCardPreview` golden still shows only 4 kinds (WARNING INFO ERROR SUCCESS) with hash `e2e4cebd`. The triage doc (`BUG-W45-003` regression test plan) originally required adding an OFFLINE preview variant and re-recording. Since the fix chose `WARNING` instead of adding an OFFLINE kind, the DS golden does NOT need updating for the kinds enum. However, the golden itself references 4 kinds in its name — this is acceptable and consistent with the current enum. No action required for this specific golden.

---

## Hard rules

- **Rule 9 (no new DEV-NNN):** PASS. `docs/deviations/` contains only the pre-existing entries (`README.md`, `wave-1-auth-deviations.md`, `DEV-R3-001-delete-no-occ.md`). No new deviation file was added for W4.5 fix-loop-1.

- **Rule 11 (existing tests locked):** PASS. Only the test for the removed `OnUploadClick`/offline contract was dropped, and that was intentional (contract deleted). Zero other test modifications. All 5 remaining `HomeViewModelTest` tests are structurally valid.

---

## Critical issues (MUST FIX)

None.

---

## Warnings (SHOULD FIX)

- **[WARN-001]** `docs/acceptance-criteria/AC-W45-home.md:113` — AC-W45-home-027 was not updated. It still says `kind = INFO` and references `QuickActionsRow buttons are all enabled = false`. Both are now incorrect: the banner uses `WARNING`, and QuickActionsRow no longer exists. The triage doc (`BUG-W45-home-visual-fixes.md:240`) explicitly flagged this update as required before Phase 7. Fix: update AC-W45-home-027 to read `kind = InlineCardKind.WARNING`; remove the QuickActionsRow disabled-state clause; replace with note that Home is a read-only dashboard and QuickActionsRow was removed.

- **[WARN-002]** `HomeScreen.kt:199–202` — 3-line comment explaining the Spacer as a replacement for QuickActionsRow with designer-verdict reference. Per project conventions, comments referencing the fix context ("The previous QuickActionsRow occupied this slot — designer verified it is absent...") rot as the codebase evolves and belong in the PR description. The Spacer with an explicit `14.dp` argument is self-documenting. Fix: remove the comment block.

---

## Notes

- **[NOTE-001]** The designer per-frame correction (`home.md:459`) recommended `InlineCardKind.INFO` (Figma's blue) for the offline banner. The implementation chose `WARNING` (orange). This is the team lead's call, not an architecture issue. The acceptance-verifier should be briefed that the orange banner is the intended final state, not a regression from the designer's option.

- **[NOTE-002]** `FoldioInlineCard` still has no OFFLINE kind. The `extended.offline` token is code-only with no Figma backing per the designer's per-frame analysis. A follow-up DSM ticket should either remove `extended.offline` or remap it to a Figma-verified hex. This is out of scope for fix-loop-1 but should be tracked.

---

## Commendations

- Clean removal of QuickActionsRow: all three removal sites (component file, call site, strings) were pruned correctly with zero orphan references.
- Modifier order on `FoldioBrandTopBar` is architecturally correct: inset before height so the 56dp is content height and the status-bar safe area adds above it.
- Parallel `async` load in `HomeViewModel.loadAll()` is preserved correctly through the fix loop.
- 7 goldens re-recorded matching the specified set; no DSM-004 goldens accidentally re-recorded.
