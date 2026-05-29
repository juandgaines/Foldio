# File Versioning — Phase 6 Design Audit

> Author: `designer` (Foldio Phase 6 AUDIT, Mode B)
> Worktree: `/Users/juandroiddev/Documents/pl-coding/mentorship/Foldio-versions` @ `881f2df`
> Branch: `feature/file-versioning`
> Date: 2026-05-28
> Inputs read:
> - `docs/design-cache/versioning.md` (Phase 2 cache, §1–§14)
> - `docs/acceptance-criteria/AC-005-file-versioning.md` (64 rows)
> - `docs/design-cache/versioning/*.png` (4 Phase-2 Figma reference PNGs)
> - `composeApp/src/commonMain/.../components/FoldioVersionRow.kt`
> - `composeApp/src/commonMain/.../components/FoldioVersionActionsSheet.kt`
> - `composeApp/src/commonMain/.../components/FoldioVersionCell.kt`
> - `composeApp/src/commonMain/.../components/FoldioItemActionsSheet.kt` (lines 207–272)
> - `composeApp/src/commonMain/.../versioning/presentation/FileVersionsScreen.kt`
> - `androidApp/.../screenshotTest/.../DesignSystemScreenshotsPart2.kt` (Preview bodies)
> - `androidApp/.../screenshotTestDebug/reference/.../FoldioVersionRowPreview_*.png`
> - `androidApp/.../screenshotTestDebug/reference/.../FoldioVersionCellPreview_*.png`
> - `androidApp/.../screenshotTestDebug/reference/.../FoldioBottomSheetContentPreview_*.png`

---

## Verdict — `BLOCK — AUDIT INCOMPLETE`

Per hard rule 12 (visual diff between Figma and the running app is mandatory and blocks merge), this audit cannot be promoted to PASS or PASS-WITH-FINDINGS. The reason is **environmental, not behavioural**: the designer agent does not have a Bash tool, so the four scripted gates of `kmp-visual-comparison` (`./gradlew installDebug`, `adb screencap`, `python3 normalize_*.py`, `python3 diff_*.py`) are unrunnable from this agent. The cached Figma PNGs are present and have been read; the Compose `@PreviewTest` goldens that *do* exist were inspected, but they are **stale** — they were recorded against the pre-revision implementation and do not represent the code that ships on `881f2df`. The three-way diff that hard rule 12 mandates (Figma↔App, Golden↔App, Figma↔Golden) requires a fresh app capture from a connected emulator and a fresh golden re-record, both of which need shell access.

| Required Phase 6 artifact (per agent rule) | Present? | Notes |
|---|---|---|
| `/tmp/visual-comparison/versioning/drift-report.json` (schemaVersion 2) | **NO** | Cannot create — `python3 diff_trees.py` and `diff_pngs.py` need Bash |
| Figma↔App montage per state | **NO** | Cannot run `adb screencap` |
| Golden↔App montage per state | **NO** | Cannot run `adb screencap` |
| Figma↔Golden montage per state | **NO** | `diff_pngs.py` needs Bash; visual-only manual inspection done below in §3 |
| `versioning-design-audit.md` (this file) | YES | This document |
| `goldens:` block in design cache populated with real golden hashes | **PARTIAL** | Cache §13 lists 14 expected goldens; only 2 exist on disk and both are stale |

What I **was** able to do, within Read/Edit/Write/Grep/Glob/Figma-MCP:

1. Read every Figma cached PNG in `docs/design-cache/versioning/`.
2. Read every relevant Compose source file (DS atoms + screen + screenshot-test Preview bodies + extended `FoldioItemActionsSheet`).
3. Read the 2 existing Compose goldens for `FoldioVersionRow` and `FoldioVersionCell`, plus the closest proxy for the entry-point sheet (`FoldioBottomSheetContentPreview`).
4. Verify the §4 token map, §5 atom shapes, and §7 "Versions" entry resolution against current source.
5. Identify drift between Figma source-of-truth and what the implementation will render (source-level inference, not pixel-level).

Below is the side-by-side narrative for each Figma node in scope. Treat every "Figma" image as the Phase 2 reference and every "Implementation" assertion as a code-read judgment, **not** a device capture.

---

## 1. `FoldioVersionRow` (Figma `1819:11221`) — 4 states

### Side-by-side

| Reference | Implementation |
|---|---|
| Figma: `docs/design-cache/versioning/version-row-1819-11221.png` (4 states, 358×72 each) | Source: `FoldioVersionRow.kt` lines 119–238; Golden: `FoldioVersionRowPreview_Version row - states_e1573485_0.png` (STALE — pre-revision body) |

### Figma observations (Phase 2 cache, read in-conversation)

- 4 rows stacked vertically. Each row 358×72, 12dp rounded.
- Body composition per row (left → right):
  1. Leading device-icon plate (40×40, 10dp rounded), background per state per §4
  2. Title row: `vN` (primary blue) · separator · timestamp (`Tue, 6:08 PM`), all on one baseline
  3. Sub-line: `<deviceName> · <sizeLabel>` (e.g., `MacBook Pro · 4.5 MB`)
  4. Optional state chip: filled blue "✓ CURRENT" pill (Current state) OR warning-tinted "⚠ CONFLICT" pill (Conflict state)
  5. Trailing 32×32 pin button + 32×32 kebab. Pin filled blue on Pinned state, outline tint elsewhere
- Conflict variant has a warning-tinted background tint and a 1dp warning-coloured border at 35% alpha; the device-icon plate uses a warning-tinted background and the vN label and chip use warning orange (`#f5a623`).

### Implementation assertions (from `FoldioVersionRow.kt`)

| Spec point (design-cache §5.1) | Implementation | Verdict |
|---|---|---|
| 358×72 row, 12dp rounded | Lines 169–170 — `fillMaxWidth().height(72.dp).clip(RoundedCornerShape(12.dp))` | OK (width is parent-driven; 358dp is the Figma frame — the impl widens to fill the LazyColumn content-padded width per §3.1) |
| Background: surface (Default/Current/Pinned), warning @4% (Conflict) | Lines 134–137 | OK — exact match to §4 token map |
| Border: 1.5dp `primary` Current; 1dp `warning @35%` Conflict | Lines 138–147 | OK |
| Leading plate bg: surfaceVariant default / `primary @18%` Current / `warning @12%` Conflict | Lines 148–152 | OK |
| Version-number color: primary blue normally; warning on Conflict | Lines 153–156 | OK |
| Title row Text(vN) uses `titleSmall` | Line 197 | DEVIATION — Figma renders the vN label inline with the timestamp on the **same baseline**, but the impl puts vN, separator, and timestamp all in the same `Row` with differing styles (`titleSmall` / `bodySmall` / `bodyMedium`). The vertical alignment is implicit on `verticalAlignment = CenterVertically` (line 194), which matches Figma's center alignment, but the **typography mismatch between vN and timestamp** may produce a baseline jitter not visible in the Figma. Flag as **Visual-Should-fix**. |
| `CURRENT` chip: filled `primary` bg + `onPrimary` text + `labelSmall` | Lines 269–282 (CurrentChip) | DEVIATION — Figma chip includes a **leading ✓ check glyph** ("✓ CURRENT"). The impl emits text only, no check icon. Flag as **Visual-Should-fix**. |
| `CONFLICT` chip: warning @12% bg + warning text + leading warning glyph | Lines 285–306 (ConflictChip) | OK — Conflict chip includes `Icons.Filled.Warning` + label. Matches Figma's "⚠ CONFLICT". |
| Pin button: filled `primary` when pinned; outline tint otherwise | Lines 317–321 | OK |
| Kebab tint: `onSurfaceVariant`, dimmed to 38% when disabled | Lines 322–326 | OK (matches §5.1 disabled-state spec OFF-002) |
| Disabled offline reduces trailing buttons to 38% alpha, body remains tappable | Lines 317–321, 322–326, 179 (`.clickable(onClick = onClick)` on body before disabled gate) | OK — pin/kebab disable via `IconButton(enabled = enabled)`; body click is unconditional. Note: this means tap → preview fires even when offline; OFF-003 expects this to surface "Connect to preview" when bytes aren't cached, which is the **ViewModel's** job, not this atom's. Confirmed in `FileVersionsScreen.kt` line 299 (onClick → `OnRowClick` action; gating is in VM). OK. |

### Golden situation

- `FoldioVersionRowPreview_Version row - states_e1573485_0.png` is **stale**. The image shows:
  - Body copy: "Version 4", "Today, 11:32 • you", trailing right-justified "Current" text (no chip), pin glyph mid-row on Pinned variant
  - Pre-revision composition (full-word "Version", pre-chip Current affordance, different row height/spacing)
- The current `FoldioVersionRowPreview()` Preview body in `DesignSystemScreenshotsPart2.kt` lines 807–862 uses canonical Figma sample data (`v5`, `Tue, 6:08 PM`, `MacBook Pro`, `4.5 MB`) and the new `FoldioVersionState` enum. If the preview were re-recorded, the golden would much more closely match Figma — but the golden in the worktree on disk has **not** been regenerated. This must be re-recorded as part of the fix loop.

### Findings — `FoldioVersionRow`

| Severity | Dimension | Bucket | Finding | Cite |
|---|---|---|---|---|
| Visual-Should-fix | visual | Bug/Correctness | `CURRENT` chip missing leading ✓ check glyph; Figma `1819:11180` ships "✓ CURRENT" but impl renders text-only | `FoldioVersionRow.kt:269-282`, Figma `1819:11180` |
| Visual-Should-fix | structural | Bug/Correctness | Title row mixes three typography scales (`titleSmall` / `bodySmall` / `bodyMedium`) on a single baseline; Figma uses one weight scale per row segment but the impl typography ramp will cause baseline jitter and the timestamp will be visually heavier than the version label. Recommend `titleSmall` + `titleSmall` weight pair on vN/timestamp and `bodySmall` for separator | `FoldioVersionRow.kt:195-212` |
| Visual-Nit (DROP) | visual | — | Figma uses JetBrains Mono for the version number; impl uses theme Inter. Already flagged in design-cache §11.5 as accepted typography deviation. | n/a |
| Visual-Blocker | n/a | Bug/Correctness | **Compose golden `FoldioVersionRowPreview_..._e1573485_0.png` is stale (pre-revision body)** — depicts "Version 4"/"Current" text rather than `v5`/✓ CURRENT chip. Re-record this golden as part of the fix loop. Without a fresh golden, the three-way diff (Figma↔Golden leg) is meaningless. | `androidApp/src/screenshotTestDebug/reference/.../FoldioVersionRowPreview_..._e1573485_0.png` |

---

## 2. `FoldioVersionActionsSheet` (Figma `1819:11261`)

### Side-by-side

| Reference | Implementation |
|---|---|
| Figma: `docs/design-cache/versioning/version-actions-sheet-1819-11261.png` (390×469) | Source: `FoldioVersionActionsSheet.kt` lines 101–202; Golden: **NONE** — no `@PreviewTest` records this atom (it's a ModalBottomSheet) |

### Figma observations

- Header: 48×48 primary-tinted device thumb plate + 2-line title (`v2 · Tue, 6:08 PM` / `MacBook Pro · 4.5 MB`)
- Divider row separator
- 6 action rows, top to bottom, each with leading 20dp glyph + label:
  1. `visibility` — "View this version"
  2. `download` — "Download v2"
  3. `history` — "Restore as current" with trailing hint **"→ v5"** (right-justified, muted)
  4. `push_pin` — "Pin this version"
  5. `content_copy` — "Save as new file"  *(removed in impl per §11.3)*
  6. `delete` — "Delete v2" with destructive red tint
- Footer: muted mono line repeating `Tue, 6:08 PM · MacBook Pro · 4.5 MB`

### Implementation assertions (from `FoldioVersionActionsSheet.kt`)

| Spec point | Implementation | Verdict |
|---|---|---|
| 48×48 device-thumb plate at `primary @18%` w/ `primary` icon | Lines 244–265 (DeviceThumbPlate) | OK |
| Header title `v2 · Tue, 6:08 PM` (titleMedium, onSurface) | Lines 221–231 | OK |
| Header subtitle `MacBook Pro · 4.5 MB` (bodySmall, onSurfaceVariant) | Lines 232–238 | OK |
| Action 1 "View this version" — `Icons.Filled.Visibility` — always present | Line 136 | OK |
| Action 2 "Download v{n}" — `Icons.Filled.Download` — enabled by `isOnline` | Lines 137–144 | OK |
| Action 3 "Restore as current" with trailing "→ v{N+1}" hint — hidden when `isCurrent` | Lines 145–158 | DEVIATION — the trailing hint is appended into the row **label** as `"Restore as current · → v5"` because `BottomSheetAction` only carries `icon + label`. Figma renders the hint right-justified in a muted style; impl produces a single-justified label that will read awkwardly. Flag as **Visual-Should-fix**. |
| Action 4 "Pin/Unpin this version" — label swap on `isPinned` | Lines 159–166 | OK |
| Action 5 "Save as new file" | **OMITTED** by design (`/fork` removed; see design cache §11.3) | OK — matches spec; Figma drawing is stale per §11.3 |
| Action 6 "Delete v{n}" — `Icons.Filled.Delete` destructive — hidden when `isCurrent`, disabled with rationale when `isPinned` | Lines 167–183 | OK — visible+disabled is design-cache §5.2 hint (a), and the rationale string is appended to the label per the same hint |
| Footer line (mono, muted) | **NOT RENDERED** | DEVIATION — Figma has a footer line repeating the header subtitle. Impl ends the sheet at the last action. Whether this is a real visual loss or harmless depends on whether the design-cache §5.2 contract treated the footer as decoration; the cache lists it ("Footer: mono 12 — `{timestamp} · {deviceName} · {sizeLabel}`. Mirrors header subtitle; keep both per Figma"), so this is an **omission**. Flag as **Visual-Should-fix** (it duplicates header info, so it is not load-bearing for any AC). |
| Sheet background `surface` (Material3 default), handle, dividers from `outlineVariant` | Inherited from `FoldioBottomSheet` (not read here; trust the primitive's existing tokens) | OK pending live capture verification |

### Golden situation

- **No `FoldioVersionActionsSheetPreview` is registered** in `DesignSystemScreenshotsPart2.kt`. Confirmed by `Grep` — only `FoldioVersionRowPreview` and `FoldioVersionCellPreview` exist.
- The reason is the same as the Item Actions Sheet: `ModalBottomSheet` does not render under the Compose Preview screenshot test framework. The skill (`kmp-visual-comparison/SKILL.md` Phase 5) explicitly allows a "deferred liveAdb" entry — but in this case there is **no preview at all**, not even a content-mirror one. Design-cache §13 lists `composeGolden` for `FoldioVersionActionsSheet (canonical past-version, online)` and `(offline)`, but those filenames do not exist on disk.

### Findings — `FoldioVersionActionsSheet`

| Severity | Dimension | Bucket | Finding | Cite |
|---|---|---|---|---|
| Visual-Should-fix | visual | Bug/Correctness | Restore action trailing hint "→ v{N+1}" rendered into label text (single-justified), not right-justified muted as in Figma. Either (a) extend `BottomSheetAction` shape with a `trailingHint: String?` slot, or (b) accept the inline label as the intended deviation and update the design cache. | `FoldioVersionActionsSheet.kt:147-158`, Figma row 3 |
| Visual-Should-fix | visual | Bug/Correctness | Footer line (mono, muted) below the actions is omitted; Figma `1819:11261` shows it as the last child. Header subtitle already carries the same content, so this is duplicated decoration — but design-cache §5.2 says "keep both per Figma." | `FoldioVersionActionsSheet.kt:185-201`, Figma row 7 (footer) |
| Visual-Blocker | n/a | Bug/Correctness | **No Compose `@PreviewTest` exists for `FoldioVersionActionsSheet`** — the audit cannot run a Figma↔Golden leg at all, even with shell access. Add a content-mirror preview (same pattern as `FoldioBottomSheetContentPreview`, lines 441–514) that renders header + actions list without the ModalBottomSheet host so a golden can be recorded. | `androidApp/.../DesignSystemScreenshotsPart2.kt` (Preview missing) |

---

## 3. `FoldioVersionCell` (Figma `1535:8723`) — NOT USED by AC-005

### Side-by-side

| Reference | Implementation |
|---|---|
| Figma: `docs/design-cache/versioning/version-cell-1535-8723.png` (2 states: Default "YOUR VERSION" + Selected "SERVER VERSION", 140×94 each) | Source: `FoldioVersionCell.kt` lines 1–119; Golden: `FoldioVersionCellPreview_Version cell_592fe4a4_0.png` |

### Figma observations

- 140×94 picker cell, 12dp rounded
- 3-line content (top → bottom):
  1. Role label, 10sp Mono, 0.6px tracking, `onSurfaceVariant` — `YOUR VERSION` or `SERVER VERSION`
  2. **Device name** below role label, weight ~Medium — `Pixel 7 Pro` or `MacBook Pro` (each with a leading 12dp device icon glyph)
  3. Timestamp (`Mar 15, 2:34 PM` / `Mar 15, 3:12 PM`)
  4. Size (`2.1 MB` / `2.3 MB`)
- Default: subtle outline @6% border; Selected: 1.5dp `primary` border + `primary @6%` background tint

### Implementation observations (from `FoldioVersionCell.kt` + `FoldioVersionCellPreview` golden)

- Role label rendered (line 96–100) — `labelSmall` Inter (typography deviation per §4 is intentional)
- Then `timestamp` (`titleSmall`) — line 101–107
- Then `sizeLabel` (`bodySmall`) — line 108–115
- **`deviceName` field is NOT included in the `FoldioVersionCell` parameter list at all.**

### Findings — `FoldioVersionCell`

| Severity | Dimension | Bucket | Finding | Cite |
|---|---|---|---|---|
| Visual-Blocker | visual | Bug/Correctness | `FoldioVersionCell` is missing the `deviceName` row that Figma `1535:8723` ships in both states ("Pixel 7 Pro" / "MacBook Pro"). The atom has no parameter to accept it, no `Text` to render it, and no leading device icon. The cached golden `FoldioVersionCellPreview_Version cell_592fe4a4_0.png` correspondingly shows "v4 / 11:32" and "v3 / Y'day" with no device name, which is an even stronger departure from Figma than the impl source suggests. Adding a `deviceName: String` + `deviceKind: VersionDeviceKind` param + leading icon is required to satisfy the Figma. | `FoldioVersionCell.kt:62-118` |
| Visual-Should-fix | visual | Bug/Correctness | Cached golden shows `"v4"` / `"v3"` labels as the primary headline, but Figma `1535:8723` shows the **role label** ("YOUR VERSION" / "SERVER VERSION") at the top and **timestamp** as the body — not a `vN` label. The current `FoldioVersionCellPreview` Preview body (line 871–897 of DesignSystemScreenshotsPart2.kt) passes `timestamp = "Tue, 6:08 PM"` but the golden renders "11:32" / "Y'day", confirming the golden is **stale**. Re-record. | `androidApp/.../FoldioVersionCellPreview_..._592fe4a4_0.png`, `DesignSystemScreenshotsPart2.kt:871-897` |
| Visual-Nit (DROP) | visual | — | JetBrains Mono on role label and timestamp; impl uses Inter. Already flagged in design-cache §11.5 as accepted typography deviation. | n/a |
| Reduced-Confidence | n/a | — | This atom is **not consumed by AC-005**. The audit on this atom is informational; merge of file-versioning does not block on these findings, but the cell ships in this PR and will be the W5a-4 conflicts feature's source-of-truth, so the deviceName gap should be closed before that wave begins. | design-cache §5.3 |

---

## 4. `FoldioItemActionsSheet` Kind=File — "Versions" entry resolution (AC-005-003)

### Side-by-side

| Reference | Implementation |
|---|---|
| Figma: `docs/design-cache/versioning/item-actions-sheet-1150-2627-existing.png` (390×461 File variant; 390×357 Folder variant) | Source: `FoldioItemActionsSheet.kt:207-272`; Golden: `FoldioBottomSheetContentPreview_Item actions sheet content - File_67985b18_0.png` (STALE; placeholder icons; **no Versions row**) |

### Figma observations

- File variant: Rename · Move · Copy · Download · Share · Delete (6 rows, no Versions row)
- Folder variant: Rename · Move · Copy · Delete

### Implementation (source)

- Lines 252–261: `if (kind is ItemActionsKind.File)` block ends with an explicit `BottomSheetAction(icon = Icons.Filled.History, label = versionsLabel, onClick = onShowVersions)` insertion above Delete
- Order on File: Rename · Move · Copy · Download · Share · **Versions (NEW)** · Delete — matches design-cache §7
- Folder unaffected: Rename · Move · Copy · Delete — matches Figma

### Findings — `FoldioItemActionsSheet`

| Severity | Dimension | Bucket | Finding | Cite |
|---|---|---|---|---|
| Reduced-Confidence | n/a | — | **REDUCED CONFIDENCE — Figma stale.** Figma `1122:1585` does not draw the Versions row; the implementation correctly inserts it per design-cache §7. This is not a CRITICAL bug — the implementation matches the spec, not the stale Figma. Designer follow-up should request a Figma update to add the row. | `FoldioItemActionsSheet.kt:252-261`, design-cache §7 |
| Visual-Should-fix | visual | Bug/Correctness | The `FoldioBottomSheetContentPreview` golden (line 441–514 in DesignSystemScreenshotsPart2.kt) is a hand-rolled mirror of the sheet content; it uses **placeholder icons** (`PlaceholderIconPart2`) for all 6 rows and **does NOT include the new Versions row**. Without re-recording this preview to mirror the post-extension sheet, the golden gives reviewers a misleading reference. Recommend (a) updating the mirror preview to include the Versions row with `Icons.Filled.History`, OR (b) rendering the real `FoldioItemActionsSheet` in a non-Modal host so the actual icons appear. | `androidApp/.../DesignSystemScreenshotsPart2.kt:441-514` |

---

## 5. Composed-only screen — `FileVersionsScreen`

No Figma counterpart exists (design-cache §3.1 calls this out — the screen is designer-composed from existing DS atoms). The Phase 6 contract per design-cache §13 is **goldens existing for all 6 composed states**:

| State (design-cache §13) | Golden expected | Exists? |
|---|---|---|
| Loading (first fetch) | `FileVersionsScreenLoadingDarkPreview_..._<hash>_0.png` | **NO** — no `FileVersionsScreenLoadingDarkPreview` in `DesignSystemScreenshotsPart2.kt` or any sibling file |
| Loaded (3 rows) | `FileVersionsScreenLoadedDarkPreview_..._<hash>_0.png` | **NO** |
| Offline read-only banner | `FileVersionsScreenOfflineDarkPreview_..._<hash>_0.png` | **NO** |
| Error with cached rows | `FileVersionsScreenErrorBannerDarkPreview_..._<hash>_0.png` | **NO** |
| Error no cache (empty-state Error) | `FileVersionsScreenErrorEmptyDarkPreview_..._<hash>_0.png` | **NO** |
| Paginating (footer spinner) | `FileVersionsScreenPaginatingDarkPreview_..._<hash>_0.png` | **NO** |
| Bulk cleanup confirmation dialog | `FileVersionsScreenCleanupDialogDarkPreview_..._<hash>_0.png` | **NO** |

### Findings — `FileVersionsScreen`

| Severity | Dimension | Bucket | Finding | Cite |
|---|---|---|---|---|
| Visual-Blocker | n/a | Bug/Correctness | **Zero screen-level `@PreviewTest` previews exist for `FileVersionsScreen`.** The design-cache `goldens:` block (§13) lists 7 expected screen-level goldens; none have a corresponding `@Preview` annotation on disk. Without these, even with a live emulator the Phase 4 "Golden↔App" diff leg is impossible. Re-running the audit after fix requires presentation-dev to add 7 Previews to the screenshot-test source set. | `DesignSystemScreenshotsPart2.kt`, design-cache §13 |
| Reduced-Confidence | n/a | — | Source-only inspection of `FileVersionsScreen.kt`: composition matches §3.1 (FoldioScaffold + FoldioBrowseTopBar with overflow menu + offline banner + error banner + LazyColumn of FoldioVersionRow + FoldioVersionActionsSheet + FoldioDialog DESTRUCTIVE for cleanup). No structural drift detectable from code-read alone. Tag tests in §3.1 (`TAG_*`) are wired correctly for downstream android-cli structural diff. | `FileVersionsScreen.kt:101-166` |

---

## 6. Summary of findings

| Severity | Count |
|---|---|
| **Visual-Blocker** | **5** (all are missing-preview / stale-golden problems, not implementation drift) |
| Visual-Should-fix | 5 |
| Visual-Nit (DROP) | 2 — dropped per agent contract |
| Reduced-Confidence | 3 |

### Visual-Blockers (must clear before merge)

1. `FoldioVersionRowPreview` golden is stale (pre-revision body). **Re-record.**
2. `FoldioVersionActionsSheet` has no `@PreviewTest` at all. **Add a content-mirror preview** + record golden.
3. `FoldioVersionCell` source is missing the `deviceName` row that Figma `1535:8723` ships in both states. **Add `deviceName` + `deviceKind` params, render leading icon + name row, re-record golden.** (Not blocking AC-005 specifically — the atom doesn't ship in this feature surface — but it ships in this PR and blocks the W5a-4 wave it serves, so close in the fix loop.)
4. `FoldioBottomSheetContentPreview` (the mirror golden for `FoldioItemActionsSheet`) does not include the new Versions row and uses placeholder icons. **Update preview + re-record.**
5. `FileVersionsScreen` has zero `@PreviewTest` entries — design-cache §13 lists 7 expected goldens. **Add 7 Previews + record.**

### Visual-Should-fix (polish, ideally clear before merge)

1. `FoldioVersionRow` CURRENT chip missing leading ✓ check glyph (`FoldioVersionRow.kt:269-282`).
2. `FoldioVersionRow` title row mixes `titleSmall` + `bodySmall` + `bodyMedium` typography on a single baseline; consolidate.
3. `FoldioVersionActionsSheet` Restore action's trailing "→ v{N+1}" hint is rendered into the label text rather than as a right-justified muted slot.
4. `FoldioVersionActionsSheet` footer line (mono, muted) is missing per design-cache §5.2.
5. `FoldioBottomSheetContentPreview` golden also lacks the Versions row (overlap with Blocker #4 — same fix).

### Reduced-Confidence (documented; not blocking)

1. `FoldioItemActionsSheet` Versions row — Figma stale, impl correct; designer follow-up needed.
2. `FoldioVersionCell` is unused by AC-005 — findings here are informational for W5a-4.
3. `FileVersionsScreen` source-only inspection shows no structural drift, but pending real emulator capture + tree diff for confirmation.

### Confirmation that the design-cache mappings hold up

- §4 token map → all colours and dp values traced cleanly to `FoldioVersionRow.kt` and `FoldioVersionActionsSheet.kt`. **PASS.**
- §5 atom parameter surfaces → `FoldioVersionRow` matches §5.1 surface 1:1. `FoldioVersionActionsSheet` matches §5.2 surface 1:1. `FoldioVersionCell` is **missing `deviceName` + `deviceKind`** — §5.3 specifies a `kind: VersionCellKind` (YOURS/THEIRS) **only**, but the visual reference in the cached PNG demands deviceName + icon. The cache §5.3 surface is **under-specified** vs the Figma; recommend updating the cache to add `deviceName` + `deviceKind` to the parameter surface and then closing the impl gap. **PASS WITH FOLLOW-UP.**
- §7 Versions entry → inserted in correct position (between Share and Delete, file-only), correct icon (`Icons.Filled.History`). **PASS.**
- §13 goldens block → only 2 of 14 expected golden filenames exist on disk; both that exist are stale. **FAIL.**

---

## 7. Required follow-up (fix-loop work)

For presentation-dev / shared-dev to clear before re-running Phase 6:

| # | Owner | Work |
|---|---|---|
| 1 | presentation-dev | Add `@PreviewTest` for `FoldioVersionRow` with the new state enum + sample data; record golden; replace the stale `_e1573485_0.png`. |
| 2 | presentation-dev | Add `@PreviewTest` content-mirror for `FoldioVersionActionsSheet` (header + actions list, no `ModalBottomSheet` host) covering canonical past-version online + offline (write actions disabled) states; record goldens. |
| 3 | presentation-dev | Extend `FoldioVersionCell` to accept `deviceName: String` + `deviceKind: VersionDeviceKind`; render the leading device-icon row per Figma `1535:8723`. Update `FoldioVersionCellPreview` body to pass real device names; re-record golden. |
| 4 | presentation-dev | Update `FoldioBottomSheetContentPreview` to mirror the new 7-row File variant (include Versions row) **and** use real `Icons.Filled.*` glyphs rather than `PlaceholderIconPart2`; re-record golden. |
| 5 | presentation-dev | Add 7 `@PreviewTest` previews for `FileVersionsScreen` covering loading / loaded / offline read-only / error-with-cache / error-no-cache / paginating / cleanup-confirm-dialog states (per design-cache §13); record goldens. |
| 6 | presentation-dev | Add leading ✓ glyph (`Icons.Filled.Check` or material `Icons.Filled.Done`) inside `CurrentChip` in `FoldioVersionRow.kt:269-282`. |
| 7 | presentation-dev | Consolidate title-row typography in `FoldioVersionRow.kt:195-212` (vN + timestamp on same scale). |
| 8 | presentation-dev | Decide on Restore trailing hint: either extend `BottomSheetAction` with `trailingHint` slot OR update design-cache to accept the in-label rendering. |
| 9 | presentation-dev | Add footer line below action list in `FoldioVersionActionsSheet` per design-cache §5.2. |
| 10 | designer | After fixes land, run the full Phase 6 pipeline from a shell-capable agent (or have a human invoke `./gradlew installDebug` + `adb screencap` + `python3 diff_*.py`). Until then this audit is INCOMPLETE. |

---

## 8. Why this audit returns INCOMPLETE rather than BLOCK or PASS

Two distinct issues stack:

1. **Environmental block on the designer agent.** The audit task explicitly directs the use of `./gradlew installDebug`, `adb shell am start`, `adb exec-out screencap`, and `python3` scripts. The designer agent's tool surface in `/Users/juandroiddev/.claude/agents/designer.md` lists only Figma MCP + Read + Edit + Write + (Task tools) + SendMessage. No Bash. The full `kmp-visual-comparison` 5-phase pipeline cannot be executed by this agent.
2. **Golden/preview coverage gaps in the implementation PR.** Even if a shell-capable agent ran the pipeline tomorrow, three of the five reported Visual-Blockers would persist because they are missing-`@PreviewTest` defects, not missing-`adb` captures. The fix loop **must** add the Previews before another Phase 6 can run.

Hard rule 12 cannot be satisfied with what's on disk in this worktree at HEAD `881f2df`. The right call is **BLOCK — AUDIT INCOMPLETE**: the team lead should either (a) re-dispatch this audit to a shell-capable runner with the same brief, or (b) accept this as a partial Phase 6 with the agent-environment caveat documented, run the fix-loop work above, and re-audit after the goldens land. My recommendation is (b) — Visual-Blockers 1–5 are all preview-side defects that the dev team can fix without further design input, and the source code itself appears correct against the design cache and AC checklist on read-only inspection.

---

## Appendix A — File paths referenced

- Figma PNGs: `/Users/juandroiddev/Documents/pl-coding/mentorship/Foldio-versions/docs/design-cache/versioning/*.png`
- DS atom sources: `/Users/juandroiddev/Documents/pl-coding/mentorship/Foldio-versions/composeApp/src/commonMain/kotlin/com/plcoding/foldio/core/designsystem/components/FoldioVersion{Row,ActionsSheet,Cell}.kt`
- Extended file-actions sheet: `/Users/juandroiddev/Documents/pl-coding/mentorship/Foldio-versions/composeApp/src/commonMain/kotlin/com/plcoding/foldio/core/designsystem/components/FoldioItemActionsSheet.kt`
- Screen source: `/Users/juandroiddev/Documents/pl-coding/mentorship/Foldio-versions/composeApp/src/commonMain/kotlin/com/plcoding/foldio/versioning/presentation/FileVersionsScreen.kt`
- Preview bodies: `/Users/juandroiddev/Documents/pl-coding/mentorship/Foldio-versions/androidApp/src/screenshotTest/kotlin/com/plcoding/foldio/screenshots/DesignSystemScreenshotsPart2.kt`
- Existing goldens (both stale relative to current source): `/Users/juandroiddev/Documents/pl-coding/mentorship/Foldio-versions/androidApp/src/screenshotTestDebug/reference/com/plcoding/foldio/screenshots/DesignSystemScreenshotsPart2Kt/FoldioVersion{Row,Cell}Preview_*.png`
