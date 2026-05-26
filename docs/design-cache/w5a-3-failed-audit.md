# W5a-3 Failed-Transfers — Visual Audit (Phase 6)

> Date: 2026-05-25
> Auditor: designer agent
> Scope: W5a-3 Failed section only — Failed header (title + count + Retry all / Clear all),
> failed row layout (icon, name, error message, error badge, Retry button), and the stacked
> Transferring-then-Failed body under the ALL chip.
> Out of scope (not flagged): Recent (descoped by maintainer), Conflicts content (W5a-4),
> tablet/adaptive (W5a-4).
>
> **Confidence: REDUCED.** No device/emulator capture this pass — no `android layout` /
> `drift-report.json` structural diff. Comparison is golden-PNG vs cached Figma reference
> (`sync-screenshots/phone-D-failures-needs-action.png`, node `1444:8385`) read visually.
> This is a curated-golden audit, not the full 5-phase structural+pixel pipeline.

## Sources compared

| Side | Artifact |
|---|---|
| Implementation (PRIMARY) | `SyncTransferringAndFailedDarkPreview_*.png` — Transferring + Failed stacked under ALL |
| Implementation | `SyncFailedDarkPreview_*.png` — Failed section in isolation (2 rows) |
| Figma source of truth | `docs/design-cache/sync-screenshots/phone-D-failures-needs-action.png` (node `1444:8385`) |
| Code | `composeApp/.../sync/presentation/SyncScreen.kt` L237–339, `FoldioFilterChips.kt` L31–37 |

---

## Verdict: PASS (with 3 non-blocking fidelity gaps)

No CRITICAL or blocking findings. The Failed section is functionally and structurally faithful:
section header + count, Retry all / Clear all actions, per-row Retry, error message in error
color, and an error badge are all present and correctly wired. The deviations below are
visual-fidelity gaps against the Figma mock, none spec-violating.

---

## Question 1 — Chip row overflow (5 chips: All / Transferring / Queued / Conflicts / Failed)

**PASS — non-blocking.**

The FAILED chip appears cut off at the right edge in the goldens, but the row is horizontally
scrollable: `FoldioFilterChips` (the DS row used by `SyncScopeChipsRow`) wraps its chips in
`Modifier.horizontalScroll(rememberScrollState())` (`FoldioFilterChips.kt:33`). The clipped 5th
chip in the golden is the static **first-frame** render of a scrollable row — FAILED is reachable
by swiping the row left. This is the standard, acceptable handling for >4 chips (horizontal
scroll, not wrap/clip-unreachable). **Not a FAIL.**

> Minor note (non-blocking): the screenshot golden captures the row at scroll offset 0, so FAILED
> always renders half-clipped in the golden. If a reviewer wants a cleaner regression proof, a
> golden that starts scrolled-to-end (or a narrower label set) would show the full FAILED chip —
> cosmetic test-fixture nicety, not a product bug.

---

## Question 2 — Error-message color + badge vs Figma error treatment

**PASS — with a MINOR fidelity gap.**

- Error message renders in `MaterialTheme.colorScheme.error` (red) — matches the Figma error
  color treatment. ✅ (`SyncScreen.kt:324`)
- Error badge is `SyncStatusIndicator(ItemSyncStatus.ERROR)` — red. ✅

**Fidelity gaps (MINOR, non-blocking):**
1. **Badge style.** Figma phone-D shows a **solid red filled circular badge** (the `sync-badge`
   Error dot, `1530:8733`). The implementation renders an **outlined red circle-with-exclamation**
   icon. Same color family + same severity signal, different glyph/fill. Owner: presentation-dev
   (swap to filled `sync-badge` Error treatment) — defer unless W5a-4 normalizes all badges.
2. **Secondary line content.** Figma phone-D's failed row shows file **metadata**
   (`Videos · 3.4 GB · Uploa…`) on the secondary line, NOT the error sentence. The implementation
   shows the **error message** in red instead (`Upload failed integrity check. Please try again.`).
   The implementation choice is arguably *more* actionable (surfaces the failure reason, satisfying
   REL "surface failures with actionable recovery"), and the Figma mock may simply have used a
   truncated metadata line for the mock. **Keep the implementation's error-text line** — it is the
   stronger UX and spec-aligned (AC-W5a-3-003/008 maps the error to a user-facing string). Documented
   as an intentional deviation, not a defect.

---

## Question 3 — "Retry all" / "Clear all" as ghost text buttons vs Figma action chips

**FIDELITY GAP — non-blocking.**

| Aspect | Figma (phone-D) | Implementation |
|---|---|---|
| Treatment | Colored text links inline-right of the header: "Retry all" **blue**, "Clear all" **red** | Two **white** `FoldioGhostButton`s on a **separate row below** the header |
| Placement | Right-aligned on the section-header row | Left-aligned, own row under the count |
| Color | Semantic (blue affirmative / red destructive) | Both neutral white ghost text |

Close enough functionally — both are tap-to-act text affordances and both labels are correct.
Two fidelity deltas worth a follow-up:
- **Color semantics:** Figma colors "Clear all" red (destructive) and "Retry all" blue
  (affirmative). The implementation renders both in neutral ghost white, losing the
  destructive-vs-affirmative cue. Recommend coloring "Clear all" with `colorScheme.error`.
- **Placement:** Figma puts the actions on the header row (right side); the implementation drops
  them to a dedicated row. The dedicated row reads fine and avoids crowding the count, so this is
  layout preference, not a defect.

Owner: presentation-dev. Non-blocking.

---

## Header case (observation, non-blocking)

Figma phone-D renders the section title as sentence-case **"Failed"** prefixed by a small **red
status dot**, with a "Resolve all"/"Retry all" link to the right. The implementation renders
**"FAILED"** all-caps (via `FoldioListSectionHeader`, the shared section-header DS treatment used
by Transferring too) with a trailing **"N items"** count, no leading dot.

This is consistent with how the Transferring section header renders in the same screen (shared DS
`FoldioListSectionHeader`), so the all-caps + count is an intentional in-app convention, not a
W5a-3 regression. The red-dot prefix from Figma is not implemented. Cosmetic; non-blocking. If
DS-header alignment with Figma is desired, raise it as a section-header-wide DSM task, not a
W5a-3 fix.

---

## Sibling Sync goldens re-recorded by the FAILED chip (sanity check)

The new FAILED chip shifts the shared chip row, so all Sync goldens were re-recorded. Spot-checked
`SyncFailedDarkPreview` and `SyncTransferringAndFailedDarkPreview` — both read correctly: chip row
intact (All selected, Transferring/Queued/Conflicts visible, FAILED scrolled-clipped as expected),
section headers and rows render. No double-scaffold, no stacked bars, content clears the status bar.
Other Sync goldens (Active/Paused/Offline/Synced-empty/etc.) exist and were not individually
re-audited this pass — out of W5a-3 scope; their content is unchanged apart from the chip-row shift.

---

## Findings summary

| # | Finding | Severity | Blocking | Owner |
|---|---|---|---|---|
| 1 | Chip row scrolls horizontally; FAILED clipped in golden first-frame but reachable | PASS | No | — |
| 2 | Error message in `colorScheme.error` + red badge present | PASS | No | — |
| 2a | Badge is outlined circle-exclamation vs Figma solid red `sync-badge` Error dot | MINOR | No | presentation-dev |
| 2b | Secondary line shows error text (impl) vs file metadata (Figma) — impl is stronger UX | DEVIATION (keep) | No | — |
| 3 | Retry all / Clear all are neutral ghost buttons on own row vs Figma's blue/red inline links | MINOR | No | presentation-dev |
| 4 | Section header "FAILED" all-caps + count vs Figma "Failed" sentence-case + red dot | MINOR | No | presentation-dev / DSM |

**No CRITICAL or MAJOR findings. W5a-3 Failed section: PASS.**

## Recommended follow-ups (non-blocking, optional polish)
- Color "Clear all" with `colorScheme.error` to restore the destructive cue (finding 3).
- Swap the failed-row badge to the filled `sync-badge` Error treatment (finding 2a) — or batch
  with a screen-wide badge normalization in W5a-4.
- Header sentence-case + leading status dot is a DS-header-wide decision; raise separately if wanted.

## Artifacts / limitations
- No `drift-report.json` (no device capture this pass) → audit is REDUCED CONFIDENCE.
- Comparison basis: rendered Compose goldens vs cached Figma PNG (`phone-D`, node `1444:8385`).
- For a full-confidence re-audit, run the 5-phase `kmp-visual-comparison` pipeline against a live
  device with the Failed state on screen.
