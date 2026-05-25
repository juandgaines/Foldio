# W5a-2 Active Transfers Feed — Visual Audit

> Phase 6 visual gate. Date: 2026-05-25.
> Figma source: `docs/design-cache/sync.md` Row 1.3 (Syncing — active transfer), cached
> `docs/design-cache/sync-screenshots/phone-A-active-sync.png` (node `1444:8115`, parent
> section `1444:8111`, confirmed fresh).
> Drift report: `/tmp/visual-comparison/w5a-2-transfers/drift-report.json` (`schemaVersion: 2`).

## Verdict: PASS (no blocking findings)

The W5a-2 Transferring feed matches the Figma source on every in-scope element. Two
documented deviations and two cosmetic MINORs, none blocking.

## Capture context — REDUCED CONFIDENCE

- **No live device connected.** Structural diff (`diff_trees.py` on `android layout` JSON)
  could not run. This audit is a multimodal Figma↔Golden visual comparison.
- **Pixel diff (`diff_pngs.py`) intentionally skipped.** The cached Figma screenshot is a
  full device frame (status bar, bottom nav present); the isolated Compose `@PreviewTest`
  golden renders only the screen body. A luma diff would be dominated by chrome divergence,
  not the feed. Visual inspection of golden vs Figma is the appropriate instrument here.
- Goldens read:
  `androidApp/src/screenshotTestDebug/reference/com/plcoding/foldio/screenshots/SyncScreenshotsKt/`
  - `SyncActiveTransfersDarkPreview_*.png` (PRIMARY)
  - `SyncOfflineDarkPreview_*.png`, `SyncPausedWifiOnlyDarkPreview_*.png`, `SyncErrorDarkPreview_*.png`

> A live-device three-way (Figma↔App, Golden↔App, Figma↔Golden) should run before final
> merge to close the structural-diff gap. Recommended, not blocking for this PR — the
> component composition is straightforward and the golden coverage is solid.

## In-scope elements — all PASS

| Element | Figma (phone-A) | Golden | Result |
|---|---|---|---|
| Section header "Transferring" + "N items" count | yes | "TRANSFERRING" + "2 items" | PASS (caps = DS section-header style) |
| Per-row icon + filename | image/video icon + name | yes (FileTypeIcon by extension) | PASS |
| Per-row metadata line | category · size · % | "This device · 49%" / "Another device · 22%" | PASS (see DEVIATION W5A2-002) |
| Per-row progress bar | determinate | determinate full-width | PASS (see MINOR W5A2-003) |
| Docked ongoing-operations pill | present, primary tint | present, primary tint + Sync icon + chevron | PASS (see DEVIATION W5A2-001) |
| Scope chips w/ count | All / Transferring N / Queued / Conflicts | same | PASS |
| Connectivity-aware empty body | n/a in A | "Nothing to sync right now" + resume subtitle | PASS |

## Dev-flagged item — RESOLVED: acceptable DS-as-is

**Pill copy: "N in progress" (DS ACTIVE) vs Figma "Syncing N of M items".**

Verdict: **acceptable DS-as-is consumption, NOT a blocking fidelity FAIL.** Rationale:
- `FoldioOperationsPill` is flagged `drift=yes` in `design-cache/sync.md` — the copy
  reconciliation is a known DS-level gap, not a Sync-screen bug.
- Both labels convey the active-transfer count; tint, leading Sync icon, and trailing
  chevron all match Figma.
- Forking the copy inside `SyncTransfersPill` would diverge from the shared DS component
  and every other consumer (Wave 4 batch upload). The dev correctly consumed as-is.

**Non-blocking follow-up (owner: presentation-dev, separate DS PR):** update
`ds_operations_pill_in_progress` to `"Syncing %1$d of %2$d items"` (threading `totalCount`
through the ACTIVE branch) so all consumers gain the Figma copy at once.

## Findings by severity

### CRITICAL — none
### MAJOR — none

### MINOR (document, do not block)
- **W5A2-003** — per-row progress bar is full-width track+fill vs Figma's thinner
  underline style. Both determinate, correct fractions. Optional polish — presentation-dev.
- **W5A2-004** — active-transfers golden seeds CONNECTING status ("Connecting…" amber pin)
  where Figma phone-A shows the chip-count cluster. Preview-data choice, correct DS slot.
  No action.

### DEVIATION (documented, expected)
- **W5A2-001** — pill copy (see dev-flagged section above).
- **W5A2-002** — metadata line `origin · %` vs Figma `category · size · %`. The W5a-2 brief
  specifies the origin format; `SyncTransferRow` carries no file-size/category field. Origin
  (this/another device) is the spec-relevant axis for a multi-device feed. Matches brief.

## Regenerated empty bodies — confirmed reading correctly

The connectivity-aware empty body ("Nothing to sync right now" / "Sync will resume when
your connection is back.") renders correctly across Offline (red pin + error banner) and
Paused-Wi-Fi (amber pin + warning banner) goldens, with a neutral cloud illustration. The
copy and degraded-state colour cues are appropriate — we correctly avoid claiming
"Everything's synced" while the connection is degraded.

## Out of scope (not flagged)
Per-row cancel/upload-arrow controls (OOS-005), failed/recent lists, conflicts content,
batch sheet. Their absence in the golden is expected for W5a-2.
