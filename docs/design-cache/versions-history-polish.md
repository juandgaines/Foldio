# Design Cache: Version History — Polish (8 fixes)

## Figma Source
- **File:** https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio
- **Section node IDs:**
  - Restore-confirm dialog → `1870:12669` ([open](https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=1870-12669))
  - Delete-version-confirm dialog → `1870:12704` ([open](https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=1870-12704))
  - "All versions" list header → `1842:12434` ([open](https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=1842-12434))
  - DS dialog component (source of truth) → `813:158` / `820:244` ([open](https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=820-244))

## Generated: 2026-06-15
## Cache Status: FRESH (Figma re-fetched 2026-06-15)

> No PNGs persisted to `assets/` this pass — the designer agent has no shell/curl to land screenshot bytes on disk. Visual facts are embedded as exact pixel/token specs below; reviewers verify against the node URLs above. Phase 6 audit will re-fetch fresh screenshots via `get_screenshot`.

---

## Restore-version confirmation dialog — `1870:12669`

This is an **instance of `1551:8802` = DS dialog `Kind=Info, Layout=Stacked`**, with the icon glyph + copy overridden.

| Property | Value |
|---|---|
| Surface | `#222228` (= `surfaceVariant` dark), 24dp corner radius, drop shadow `0 8 16 rgba(0,0,0,.5)` |
| Width | 340dp |
| Icon plate | 52dp box, 16dp radius, fill `rgba(79,142,247,.12)` = **primary @ 12% alpha** (blue, NOT destructive) |
| Icon glyph | Material Symbols `logout` (a door-with-arrow / "restore-out" glyph), tint `#4F8EF7` = **primary**, 26dp |
| Title | "Restore v2 as current?" — Inter Bold 17px, `#F2F2F7` (onSurface), **center-aligned** |
| Body | "v5 is created from v2's contents. Your existing versions stay in history — nothing is overwritten." — Inter Regular 13px, `#8E8E9A` (onSurfaceVariant), center, ~20.8px line-height |
| Layout | **STACKED** (column of full-width buttons) |
| Button order (top→bottom) | **Cancel (ghost) on TOP**, **"Restore as v5" (primary blue) on BOTTOM** |
| Cancel | Ghost variant — text-only `Cancel`, `#F2F2F7`, no fill/border, 48dp tall, full width |
| Confirm | Primary blue pill `#4F8EF7`, white text "Restore as v5", 48dp, full width, 12dp radius |

### Copy (with args)
- Title: `Restore {selectedVN} as current?` → e.g. `Restore v2 as current?`
- Body: `{nextVN} is created from {selectedVN}'s contents. Your existing versions stay in history — nothing is overwritten.`
- Confirm: `Restore as {nextVN}` → e.g. `Restore as v5`
- Cancel: `Cancel`

### CRITICAL — button-order note for the existing FoldioDialog STACKED layout
The Figma restore dialog renders **Cancel on top, Confirm (primary) on bottom**. The current `FoldioDialog` STACKED layout (`DialogActions`, `FoldioDialog.kt:267-273`) renders **Confirm on top, Cancel on bottom** — the **reverse**.

This is a real delta the screen mock and the DS component disagree on. **DS node 813:158 / 820:244 `Kind=Info, Layout=Stacked` (`1551:8802`) is the source of truth, and it shows Cancel-on-top.** The same Cancel-on-top order holds for the destructive-stacked (`1551:8770`) and warning-stacked (`1551:8786`) variants in the DS frame. So the *DS component itself is currently wrong vs Figma* for STACKED layout.

Recommendation (defer-but-flag): the plan says re-ordering STACKED globally is out of scope unless flagged — **this audit flags it.** Two options for presentation-dev:
1. **Preferred:** flip the STACKED branch in `DialogActions` to render `CancelButton` first, then `ConfirmButton` (one swap, matches Figma for all three stacked variants). This is a DS-correctness fix, not a per-screen hack. Add/refresh the DS dialog golden after.
2. If a global flip is deemed too risky for this PR, scope the swap behind the new restore usage only and file a follow-up to align the other stacked variants — but note the DS golden will then diverge from Figma for Info/Warning/Destructive stacked.

Either way, do **not** render Confirm-on-top for the restore dialog; that contradicts the DS source of truth.

---

## Delete-version confirmation dialog — `1870:12704`

This is an **instance of `820:209` = DS dialog `Kind=Destructive, Layout=Horizontal`**, copy overridden. It matches the existing DESTRUCTIVE kind exactly — no DS change needed.

| Property | Value |
|---|---|
| Surface | `#222228` (surfaceVariant dark), 24dp radius, drop shadow `0 8 16 rgba(0,0,0,.5)` |
| Width | 340dp |
| Icon plate | 52dp box, 16dp radius, fill `rgba(242,77,77,.12)` = **error @ 12% alpha** (red) |
| Icon glyph | Material Symbols `delete_forever`, tint `#F24D4D` = **error**, 26dp |
| Title | "Delete v2?" — Inter Bold 17px, `#F2F2F7`, **center-aligned** |
| Body | "v2 from Tue, 6:08 PM · MacBook Pro will be permanently deleted. Your current version is unaffected." — Inter Regular 13px, `#8E8E9A`, center |
| Layout | **HORIZONTAL** (Row, two 141dp pills, 10–12dp gap, centered) |
| Button order (left→right) | **Cancel (ghost) on LEFT**, **Delete (red) on RIGHT** |
| Cancel | Ghost — text-only `Cancel`, `#F2F2F7`, 141dp, 48dp tall |
| Confirm | Destructive red pill `#F24D4D`, white text "Delete", 141dp, 48dp, 12dp radius |

### Copy (with args)
- Title: `Delete {selectedVN}?` → e.g. `Delete v2?`
- Body: `{selectedVN} from {timestamp} · {device} will be permanently deleted. Your current version is unaffected.`
- Confirm: `Delete`
- Cancel: `Cancel`

### Icon-plate delta check — PASS (with one nuance)
- The Figma destructive plate uses glyph **`delete_forever`** (a trash can with an X).
- The existing `FoldioDialog` DESTRUCTIVE kind maps to **`Icons.Default.DeleteOutline`** (`kindIconAndTint`, `FoldioDialog.kt:195`) — a plain outlined trash can, **no "X" / "forever" semantic**.
- Tint matches exactly: both are `#F24D4D` (error) on a 12%-alpha red plate. Layout (HORIZONTAL, ghost-cancel-left, red-confirm-right) matches exactly.
- **Verdict: MINOR glyph delta.** `DeleteOutline` vs `delete_forever`. This is the same delta the existing cleanup dialog already ships with (cleanup also uses DESTRUCTIVE → `DeleteOutline`), so the delete-version dialog will be *visually consistent with the rest of the app* even though it's one glyph off Figma. **Do not introduce a one-off glyph for just this dialog** — that would make delete-version inconsistent with cleanup. If we want pixel-fidelity, change the DESTRUCTIVE kind's glyph globally to `Icons.Default.DeleteForever` in a separate DS pass (out of scope here; file as a DS-polish follow-up). For THIS unit of work: reuse `kind = DESTRUCTIVE` as-is. No FoldioDialog change required for the delete dialog.

---

## "All versions" list header — `1842:12434`

| Property | Value |
|---|---|
| Text | literal **`ALL VERSIONS`** — uppercase characters baked into the Figma string (not a styled-uppercase of "All versions") |
| Font | **JetBrains Mono Regular** |
| Size | **11px** |
| Color | `#8E8E9A` = `onSurfaceVariant` (dark) |
| Padding | `pt-[4px] px-[20px]` → 4dp top padding, **20dp horizontal** padding, center-vertical |
| Casing | The Figma layer literally contains `ALL VERSIONS`. Source string can be `All versions` rendered through `.uppercase()`, OR a literal `ALL VERSIONS` — visually identical. Plan uses `versions_all_versions_label = "All versions"`, so uppercase it at render. |

### Style-token decision (resolve a real DS gap)
The exact Figma spec is **JetBrains Mono 11px**. The project has **no JetBrains Mono FontFamily wired into typography yet** — `FoldioTypography.kt:11` explicitly notes "Custom font families will be bundled as compose resources in a follow-up." There is **no existing mono text style** to bind to.

Closest existing token: `MaterialTheme.typography.labelSmall` = Inter Medium 10sp / 14sp line-height / 0 tracking (`FoldioTypography.kt:105`). Closest by usage: the existing **`FoldioListSectionHeader`** DS atom (`1279:7378`) renders `label.uppercase()` in `labelMedium` (Inter Medium 12sp, 0.5sp tracking) + `onSurfaceVariant` at 16dp horizontal padding.

**Decision for presentation-dev (no new font dependency this PR):**
- **Reuse the existing `FoldioListSectionHeader` DS atom** with `label = stringResource(versions_all_versions_label)` (it already uppercases + tints `onSurfaceVariant`). This is the cheapest, most consistent option and matches how Recents/Home group their lists.
- **Accepted deviations vs Figma `1842:12434`** (document in `docs/deviations/`, all MINOR):
  1. Font: Inter Medium (labelMedium) instead of JetBrains Mono — the mono family is not bundled yet; matching the rest of the app's section headers is preferable to a one-off mono.
  2. Size: 12sp (labelMedium) vs 11px Figma.
  3. Horizontal padding: 16dp (DS atom default) vs 20dp Figma. If you want exact, the header sits in `FileVersionsBody`'s `Column` which already pads list content at 16dp — keep 16dp for alignment with the rows below it, NOT 20dp, so the caption left-aligns with the version rows.
- **Do NOT invent a new JetBrains-Mono typography token for this single header.** Bundling the mono font + a `monoCaption` style is a separate DS task (file a follow-up: "bind JetBrains Mono family + mono caption token, retro-fit ALL VERSIONS + any path/code captions"). Flag the mono-font gap in the audit; ship the labelMedium reuse now.

Placement: render the header above the list in `FileVersionsBody`, **only when rows render** — hidden during the skeleton state and the full-screen error state (per plan issue 5). Add a stable `testTag` (e.g. `versions_all_header`) so the Phase 6 structural diff can match it.

---

## Implementation notes for presentation-dev — FoldioDialog param mapping

### Restore dialog (issue 2)
```
FoldioDialog(
    title       = stringResource(versions_restore_dialog_title, selectedVN),
    body        = stringResource(versions_restore_dialog_body, nextVN, selectedVN),
    confirmText = stringResource(versions_restore_dialog_confirm, nextVN),
    cancelText  = stringResource(versions_restore_dialog_cancel),
    kind        = FoldioDialogKind.RESTORE,          // NEW kind — see DS note
    layout      = FoldioDialogLayout.STACKED,
    cancelButtonVariant = FoldioDialogCancelVariant.GHOST,   // Figma cancel is a ghost
    isConfirmLoading = selectedVersion.id in state.pendingRestoreIds,
    onConfirm   = { onAction(ConfirmRestore) },
    onCancel    = { onAction(DismissRestoreConfirm) },
)
```
- `selectedVN` = `versions_label` for `restoreConfirmVersion`; `nextVN` = `nextVersionNumber(rows)` formatted via `versions_label`.
- The current STACKED layout renders confirm-on-top — see the CRITICAL button-order note above; fix the DS STACKED order to Cancel-on-top.

### Restore-dialog glyph — DS DECISION: add `FoldioDialogKind.RESTORE`
The Figma restore dialog uses a **blue (primary) plate with the `logout` Material Symbol** — NOT the INFO `Icons.Default.Info` glyph and NOT a destructive red. Reusing `INFO` gives the right blue tint but the **wrong glyph** (an "i" circle instead of a restore/door-out glyph).

**Decision (state clearly so presentation-dev does not re-fetch Figma):**
- **Add a new enum case `FoldioDialogKind.RESTORE`** to `FoldioDialog.kt`.
- In `kindIconAndTint`: `FoldioDialogKind.RESTORE -> Icons.Default.SettingsBackupRestore to MaterialTheme.colorScheme.primary`.
  - Rationale for `SettingsBackupRestore` over the literal Figma `logout` glyph: `logout` reads as "sign out" in a Compose Material context and there is no 1:1 `logout`-door Material icon that means "restore". `Icons.Default.SettingsBackupRestore` (a clock-with-circular-arrow) is the canonical Material "restore from backup/history" glyph and reads correctly as "restore this version". Tint is `primary` (#4F8EF7) — exact match to the Figma blue plate. The 12%-alpha plate fill is already derived from `tint.copy(alpha = 0.12f)` in `DialogIconPlate`, so it auto-produces `rgba(79,142,247,.12)`.
  - Alternative if a literal match is required: `Icons.AutoMirrored.Filled.Logout` reproduces the door-with-arrow glyph exactly, also `primary` tint. **`SettingsBackupRestore` is the recommendation** for semantic clarity; `Logout` is the pixel-literal fallback. Pick one and record it.
- In `DialogActions.ConfirmButton`: add `FoldioDialogKind.RESTORE` to the **same branch as INFO/WARNING** so it renders `FoldioPrimaryButton` (blue confirm). It is non-destructive.
- Do NOT reuse INFO — INFO's "i" glyph is semantically wrong for restore.

### Delete dialog (issue 7)
```
FoldioDialog(
    title       = stringResource(versions_delete_dialog_title, selectedVN),
    body        = stringResource(versions_delete_dialog_body, selectedVN, timestamp, device),
    confirmText = stringResource(versions_delete_dialog_confirm),
    cancelText  = stringResource(versions_delete_dialog_cancel),
    kind        = FoldioDialogKind.DESTRUCTIVE,       // reuse as-is, no DS change
    layout      = FoldioDialogLayout.HORIZONTAL,
    cancelButtonVariant = FoldioDialogCancelVariant.GHOST,
    isConfirmLoading = selectedVersion.id in state.pendingDeleteIds,
    onConfirm   = { onAction(ConfirmDelete) },
    onCancel    = { onAction(DismissDeleteConfirm) },
)
```
- `timestamp` + `device` from the matching `VersionRowState` (`state.rows.firstOrNull { it.version.id == deleteConfirmVersion.id }`), device falls back to `versions_unknown_device`.
- DESTRUCTIVE already maps to red plate + `DeleteOutline` glyph + red confirm pill. Glyph is one step off Figma (`DeleteOutline` vs `delete_forever`) but consistent with the existing cleanup dialog — accept, do not special-case.

### Cleanup dialog (issue 6) — copy only, no DS change
Already uses `kind = DESTRUCTIVE` (`FileVersionsScreen.kt:189-200`). Swap the title/body strings to the new plural-aware copy and pick `_one` vs `%1$d` by `cleanupDeletableCount`. Same DESTRUCTIVE plate as delete-version — visually consistent.

### "All versions" header (issue 5)
```
FoldioListSectionHeader(
    label = stringResource(versions_all_versions_label),   // "All versions" → renders "ALL VERSIONS"
    modifier = Modifier.testTag("versions_all_header"),
)
```
Render in `FileVersionsBody` above the `VersionsList`, inside the `else ->` (rows-render) branch only.

### Overflow item destructive tint (issue 8) — no DS change
`DropdownMenuItem` in `FileVersionsTopBar` → `colors = MenuDefaults.itemColors(textColor = MaterialTheme.colorScheme.error, leadingIconColor = MaterialTheme.colorScheme.error)`. `error` == `#F24D4D` (verified `FoldioColors.kt:16`). No hardcoded hex.

---

## DS-component-vs-screen-mock disagreements (DS wins)
1. **STACKED button order (CRITICAL-for-restore).** Screen mock `1870:12669` and DS `1551:8802` both show **Cancel-on-top / Confirm-on-bottom**; the current `FoldioDialog` STACKED code renders the reverse. DS wins → fix the code's STACKED order. Affects all three stacked DS variants (Info/Warning/Destructive), so it's a DS-correctness fix, not a screen hack.
2. **Restore glyph (MINOR).** Screen mock uses Material `logout`; no exact Compose match. DS decision: new `RESTORE` kind → `SettingsBackupRestore` (semantic) or `AutoMirrored.Logout` (literal), `primary` tint. Either is DS-source-consistent (blue plate); pick one.
3. **Delete glyph (MINOR, accepted).** Screen mock uses `delete_forever`; DS DESTRUCTIVE kind uses `DeleteOutline`. DS wins for app-consistency (cleanup dialog already uses it). Optional global DS follow-up to switch DESTRUCTIVE → `DeleteForever`.
4. **"All versions" font (MINOR, accepted deviation).** Screen mock specifies JetBrains Mono 11px; no mono family bundled. DS-consistent choice = reuse `FoldioListSectionHeader` (Inter labelMedium). File a follow-up to bundle JetBrains Mono + a mono-caption token.

## Phase 6 audit pointers (goldens block)
```yaml
goldens:
  - state: "Restore confirm dialog"
    figmaNode: "1870:12669"
    figmaScreenshot: "versions-history-polish-screenshots/restore-confirm.png"  # capture in Phase 6
    composeGolden: null  # presentation-dev to record FoldioDialog RESTORE/STACKED golden
  - state: "Delete confirm dialog"
    figmaNode: "1870:12704"
    figmaScreenshot: "versions-history-polish-screenshots/delete-confirm.png"
    composeGolden: null  # record FoldioDialog DESTRUCTIVE/HORIZONTAL golden
  - state: "All versions header + list"
    figmaNode: "1842:12434"
    figmaScreenshot: "versions-history-polish-screenshots/all-versions-header.png"
    composeGolden: null
```
testTags needed for the structural diff: `versions_all_header`, plus the dialogs carry their own surfaces — add testTags on restore/delete dialog roots if the diff can't match by title text.
