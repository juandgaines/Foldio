# W5a-4 — Read-only Conflicts row + Tablet two-column Sync layout (TAB-001)

> Figma file: https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio
> Section: **Sync Tab v2 — All States** (`1444:8111`)
> Conflict row source: phone-D (`1444:8385`) + section overview (`1444:8111`)
> DS component: `sync-badge` (`1001:472`) — Conflict variant
> Companion caches: `docs/design-cache/sync.md`, `docs/design-cache/sync-rows-spec.md`
> Date: 2026-05-26
> Cache Status: FRESH for W5a-4 scope — see "Figma fetch provenance" below.
>
> **Dark mode only.** Reuse existing `ColorScheme.extended.*` tokens.
> **DS source of truth.** When this cache and a DS component disagree, the DS node wins.
> This cache is what presentation-dev reads — zero Figma MCP calls on the dev side.

---

## Figma fetch provenance (READ THIS FIRST)

The Figma MCP server is **not configured** in `.mcp.json` for this session (only the
`github` channel is wired). I therefore could not call `get_metadata` / `get_screenshot`
/ `get_design_context` live. This cache is authored from:

1. The **2026-05-07 post-revision PNG captures** on disk in `sync-screenshots/` — these
   were taken AFTER the file-wide revision, so they are valid for the current design
   (not pre-revision stale). The conflict row is fully visible in
   `phone-D-failures-needs-action.png` and `sync-section-overview.png`; the tablet
   two-column frame is visible in `sync-section-overview.png` (Row 4, left frame).
2. The **`sync-rows-spec.md`** token tables (authored from the same Figma section,
   audited 2026-05-26), cross-checked against the Compose theme in code.
3. **Code verification** of every token against
   `core/designsystem/theme/FoldioColors.kt` (e.g. `extended.warning == #F5A623`).

**Confidence: HIGH for the conflict row** (exact tokens confirmed in spec + code +
captured pixels). **MEDIUM for the tablet two-column** — the design intent is visible
in the overview thumbnail and the desktop frame, but no dedicated full-resolution
tablet PNG was ever captured. The two-column *mapping ruling* below is a DESIGN
DECISION I am making (the Figma frame predates the actual section set), not a
pixel-traced spec. **Phase 6 audit MUST re-fetch `1444:8111` Row 4 once Figma MCP is
available** to confirm the pill docking + column proportions.

---

## PART 1 — Read-only Conflict row (Row 1.4)

### Scope ruling
- **IN scope (W5a-4):** the Conflicts **section header** + the conflict **row** itself,
  rendered read-only. The row LOOKS tappable (it is a future deep-link to the resolve
  flow) but its tap is a **stubbed no-op** this wave.
- **OUT of scope (deferred to W5'):** the conflict-resolution **dialog** (Row 1.5,
  `dialog` 820:244 ResolveEditEdit). Do NOT spec or build it. Do NOT wire `onResolve`
  to anything that opens a dialog — the per-row "Resolve" pill and the row tap are both
  no-ops / stubs this wave.

### Conflict-row screenshot
![Conflict row — phone D](./sync-screenshots/phone-D-failures-needs-action.png)

The conflict row is the FIRST card under the amber "Conflicts" header
(`banner_final.png`, metadata `Design · 2.1 MB · Deleted elsewhere…`, amber "Resolve"
pill + amber circular badge). The second card in that PNG is a *Failed* row — note the
deliberate amber-vs-red contrast between the two sections.

### CRITICAL token correction vs the team-lead brief

The brief said the conflict badge is **red `extended.errorContainer`**. That is wrong on
two counts, confirmed against both the spec and `FoldioColors.kt`:

1. **There is no `errorContainer` / `warningContainer` token.** `FoldioExtendedColors`
   exposes only flat `success` / `warning` / `offline` (+ M3 `colorScheme.error`). The
   `*Container` tokens the older `sync.md` referenced never existed in code.
2. **The conflict badge is AMBER, not red.** `extended.warning` = `#F5A623`. RED
   (`colorScheme.error` / `#F24D4D`) is the **Failed** row's badge. Amber-conflict
   vs red-failed is an intentional, load-bearing distinction (a conflict needs a
   decision; a failure needs a retry). Shipping a red conflict badge would collapse
   that signal.

### Conflict-row spec (exact tokens)

The conflict row reuses the shared `SyncRowCard` chrome (12dp radius `surfaceContainer`
card, 72dp min height, 16dp h / 12dp v inner padding) — same as the Transferring/Failed
rows already shipped in `SyncScreen.kt`. Trailing affordances differ:

| Element | Value | Token | Notes |
|---|---|---|---|
| File-type icon | 48dp box, 22dp glyph, 10dp radius | `FileTypeIcon` | same `SyncFileTypeIcon` helper |
| Title (filename) | JetBrains Mono 14sp Medium `#F2F2F7` | `onSurface` | single-line ellipsis |
| Metadata line | `{folder} · {size} · {reason}` JetBrains Mono 12sp | **`extended.warning` (`#F5A623`, amber)** | conflict rows tint the metadata amber, UNLIKE transferring/failed which stay neutral `onSurfaceVariant` |
| Reason tail | e.g. `Deleted elsewhere` | — | conflict-kind → copy string; W5a-4 may stub a single generic "Version conflict" string if the feed lacks kind data (see data-flag below) |
| **Resolve pill** (trailing 1) | bg `warning @ 0.10`, 1dp border `warning @ 0.40`, 10dp radius, `px-10 py-6`, text "Resolve" Inter Medium 12sp `#F5A623` | `extended.warning` | **STUB no-op** this wave |
| **Conflict badge** (trailing 2) | 20dp circle, 10dp radius, bg **`extended.warning` (amber)**, `error` Material glyph 12dp, white-ish tint | `extended.warning` / `onWarning` | STATUS indicator, no tap |
| Per-row × clear | **none** | — | conflict rows have no per-row clear (same as Failed) |
| Progress bar | **none** | — | only transferring rows get the 3dp bottom bar |

**Row tappability:** the whole card should read as tappable (ripple / clickable
affordance) because it is a future deep-link, but `onClick` is a **no-op stub** in
W5a-4. Add a `testTag("sync-conflict-row")` so the Phase 6 audit + the future W5'
deep-link can target it.

### Conflicts section header (8b — action header variant)

Matches the Failed section header pattern already in `SyncScreen.kt`, with amber accents:

| Element | Value | Token |
|---|---|---|
| Header height | 28dp, `px-16`, `pt-6 pb-4`, space-between | — |
| Left: attention dot | **7dp** rounded (radius 4) **amber** dot, `gap-8` before title | `extended.warning` (`#F5A623`) |
| Left: title | `Conflicts` Inter Semi Bold 13sp `#F2F2F7` | `onSurface` |
| Right: count | `(N)` or `N items` — match the existing `sync_*_section_count` pattern | `onSurfaceVariant` |
| Right: action link | `Resolve all` Inter Medium 11sp `#4F8EF7` (blue) | `primary` — **STUB no-op** this wave |

> **DEVIATION (flag for Phase 6, mirrors the existing Failed-header deviation):** the
> shipped code uses `FoldioListSectionHeader` (title + count) plus a separate
> action-chips row below, rather than the exact §8b inline-link header. Keeping the
> same composition the Failed section already uses is fine; reconciling to the exact
> §8b inline-link layout is DS-header work, not W5a-4 row work. If `Resolve all` is a
> no-op stub, presentation-dev MAY omit it entirely this wave and just render the
> amber-dot + "Conflicts (N)" header — note which choice was made for the audit.

### Conflicts chip attention dot (already shipped — verify)
`SyncScreen.kt:903-905` already renders the Conflicts chip's amber attention dot from
`state.conflictsCount > 0` using `extended.warning`. **This is correct — do not change
it.** W5a-4 adds the row body; the chip dot is already right.

### Data-flow flag for shared-dev / presentation-dev
`SyncState.conflictsCount` exists but is **always 0 today** (`SyncState.kt:32`,
"Still 0 (W5a-4)"). There is **no conflict-row list** in `SyncState` yet and **no
`SyncConflictRow` model**. W5a-4 must add:
- a `SyncConflictRow` data class (mirror `SyncFailedRow`: `id`, `displayName`,
  `sizeBytes`, `parentId`, `folderName`, plus a conflict-`reason`/kind field), and
- a `conflicts: List<SyncConflictRow>` field on `SyncState` (with `conflictsCount`
  derived from `.size`, mirroring `failedCount`).
- the CONFLICTS chip filter branch in `SyncActivityBody` so selecting Conflicts shows
  only the conflict section (today it falls through to the empty body).
- If the conflict feed source isn't wired yet, the row may render from a stubbed/empty
  source — but the row + header + chip-filter composition must be in place and
  previewable so the visual gate can verify it.

---

## PART 2 — Tablet two-column Sync layout (TAB-001)

### Tablet design reference
![Section overview — Row 4 tablet frames](./sync-screenshots/sync-section-overview.png)

Row 4 (the two large frames mid-page) shows: **left** = tablet actively-transferring
two-column with a NavigationRail on the start edge and a docked pill bottom; **right**
= tablet all-synced empty (rail + large centred `empty-state`). Row 5 (below) is the
desktop drawer variant of the same two-column body.

### THE RULING — what occupies the two columns

The Figma Row 4 frame labels its two content columns "transferring items" (left) and
"recently-synced" (right). **The W5a Sync tab has NO "Recent" section** — it was never
built; the only sections that exist are **Transferring / Queued / Failed / Conflicts**
(`SyncScopeChip` enum). So the literal Figma mapping is impossible. I am ruling on a
concrete substitute that preserves the Figma INTENT (split the active/in-flight work
from the items-needing-attention).

**RULING — two-column mapping for wide screens:**

| Column | Sections | Rationale |
|---|---|---|
| **LEFT pane** (in-flight) | **Transferring** + **Queued** | Maps to the Figma "transferring items" column. This is live, auto-resolving work the user watches but doesn't act on. Queued belongs with Transferring (same lifecycle, same chip-neighbourhood, both are "will-sync-soon"). |
| **RIGHT pane** (needs attention) | **Conflicts** + **Failed** | Replaces the Figma "recently-synced" column (which has no data source). These are the items that require a USER DECISION (resolve) or ACTION (retry/clear). Promoting them to their own column matches the Figma intent of "the second column is the thing you glance at" and gives the new W5a-4 Conflicts section a natural home on wide screens. |

**Justification against Figma intent:** the Figma two-column split is "passive work |
glanceable state". Since "recently-synced" doesn't exist, "needs-attention" (Conflicts
+ Failed) is the closest honest substitute for the right column — it is the
glance-worthy column, and on a phone these are exactly the sections a user scrolls down
to find. Splitting them left/right on a tablet removes that scroll.

**Empty-pane behaviour:** if a pane's sections are all empty, that pane shows a compact
inline empty hint (NOT the full-screen `empty-state` illustration — that is reserved for
the all-synced whole-tab empty, Row 4.2). If BOTH panes are empty → fall back to the
single centred `empty-state` ("Everything is up to date") spanning the full content
width, exactly as Row 4.2 (`phone-E-idle-up-to-date.png` shows the phone analog).

### Layout structure (follow `FileBrowserAdaptiveContainer.kt`)

Build a `SyncAdaptiveContainer` mirroring
`filemanagement/presentation/browser/FileBrowserAdaptiveContainer.kt`:

- Branch on `currentDeviceConfiguration()`. Use **`DeviceConfiguration.isWideScreen`**
  as the two-column predicate — it is `true` for `MOBILE_LANDSCAPE`, `TABLET_PORTRAIT`,
  `TABLET_LANDSCAPE`, `DESKTOP` (see `core/designsystem/util/DeviceConfiguration.kt`).
  - Wide → two-column `Row { leftPane.weight(1f); divider; rightPane.weight(1f) }`.
  - `MOBILE_PORTRAIT` → the existing single-column `SyncScreen` body, unchanged.
- **Do NOT add a second scaffold.** `SyncScreen` already owns its own `FoldioScaffold`
  + top bar; `App.kt`'s root Column owns the bottom nav / rail chrome
  (`feedback_root_column_not_scaffold`). The adaptive container splits only the BODY
  region below the top bar + connectivity banner + chips — those stay full-width and
  span both columns (the banner/chips are tab-global, not per-column).
- **Column divider:** 1dp `outlineVariant` vertical Box, full body height — same as the
  file-browser two-pane divider.
- **Column proportions:** equal `weight(1f)` split is the safe default. (The file
  browser uses a fixed 280dp rail + weighted content because the rail is a nav tree;
  here both columns are peer content lists, so a 50/50 weight is the right call. Phase 6
  to confirm against the re-fetched Figma frame — MEDIUM confidence.)

### Pill placement (docked bottom-right on wide screens)

| Screen class | Pill placement |
|---|---|
| `MOBILE_PORTRAIT` | Full-width docked footer above the nav (current behaviour — `SyncScreen.kt:249-256`, `padding(horizontal 16, vertical 8)`). **Unchanged.** |
| Wide (`isWideScreen`) | **Docked bottom-RIGHT**, NOT full width. The Figma Row 4 frame floats the pill at the bottom-right of the content area. Constrain its width (wrap-content, max ~360dp) and align it `BottomEnd` of the content Box, with 16dp end + 16dp bottom inset. It floats ABOVE the right pane (the needs-attention column), which is thematically apt — the pill summarises in-flight work but anchors near the action column. |

Pill copy + visibility rules are unchanged from `sync-rows-spec.md §9` and
`SyncScreen.kt` (visible when `transferringCount > 0 || transfersFailedCount > 0`;
hidden when idle). The pill is the SAME `FoldioOperationsPill` instance — only its
alignment/width container changes by breakpoint.

### testTag hygiene (blocking for Phase 6)
Add stable testTags so the visual diff can match nodes:
- `sync-two-pane-container`, `sync-left-pane`, `sync-right-pane`
- `sync-conflict-row` (also used by the future W5' deep-link)
- the divider: `sync-pane-divider`
Without these the Phase 6 structural diff cannot resolve the two-column bounds and will
return bounds-MAJOR findings.

### Responsive variants — Phase 6 gate
Per the responsive-variants blocking gate, W5a-4 must ship screenshot goldens for the
two-column body at:
- `TABLET_LANDSCAPE` (e.g. 1280×800 dp) — actively transferring (both panes populated).
- `TABLET_PORTRAIT` (e.g. 840×1120 dp) — two-column still applies (`isWideScreen` true).
- A both-panes-empty case → single centred `empty-state` (all-synced).
Phone-portrait golden already exists; the wide goldens are NEW and required.

---

## Component-to-screen index (dev hand-off)

```
SyncRowCard (existing)        → conflict row reuses it (no new card chrome)
sync-badge (Conflict=amber)   → conflict row trailing badge  [extended.warning]
sync-badge (Error=red)        → failed row trailing badge     [colorScheme.error]   (contrast — do not swap)
Resolve pill (amber outline)  → conflict row trailing 1       [extended.warning, STUB no-op]
FoldioListSectionHeader       → "Conflicts (N)" header (amber dot)
FoldioOperationsPill          → footer pill (bottom-right on wide, full-width on phone)
DeviceConfiguration           → isWideScreen drives two-column split
FileBrowserAdaptiveContainer  → REFERENCE PATTERN for SyncAdaptiveContainer
```

## Cross-spec links
| Area | Spec | AC IDs |
|---|---|---|
| Conflict resolution UI (row only; dialog deferred) | `007-conflict-resolution-spec.md` | AC-007-002..006 |
| Sync state visibility | `006-multi-device-sync-spec.md` | AC-006-100..107 |
| Tablet/desktop adaptivity | `012-device-compatibility-spec.md` | AC-012-tablet/desktop (TAB-001) |
