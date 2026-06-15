# Home — Reconnaissance (Phase 0a)

**Date:** 2026-05-12
**Figma file:** `p3GmbWG5ZFgHFM4BzXHzCw`
**Section node:** `755:3` — https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=755-3
**Designer:** No design cache for Home exists yet — this is reconnaissance only. Full per-state cache + screenshots will be Phase 0c after net-new DS atoms (item #1 below) ship.
**Scope:** Dark-mode only (per `feedback_dark_only_this_iteration`).

> **Currency note (2026-06-15):** point-in-time W4.5 recon — several "net-new / No"
> rows below have since shipped. The **storage-breakdown card** is implemented as
> `FoldioStorageBreakdownCard` (Option B sibling component) with per-`FileKind`
> rows + a **Version history** footer and, as of #307, an amber **Reserved** footer
> row (`reservedBytes`); the storage donut now animates. Light-mode legibility of
> these cards was fixed in #307. Active pending work lives in
> `home-figma-pending-tasks.md`.

---

## Verification

- **Figma node 755:3 resolves:** **YES.** Section returns metadata + screenshot, native canvas 1901×16221 px (a single very tall canvas containing ~30 device-frame mocks across phone-portrait, tablet-portrait, tablet-landscape, foldable). Confirmed live as of 2026-05-12.
- **Section matches replan description:** **YES, with one extra surface.** The replan (W4.5, `replan-2026-05-07.md:85–98`) lists four Home sections — Recents strip, Storage card, Quick actions, Live activity / sync status. The Figma adds a **fifth implicit surface: an expanded Storage **Breakdown** card** showing per-`FileKind` rows (Images / Videos / Documents / Audio / Archive / Code / Other) with bytes per kind. This appears on phone frames in rows 4–5 of the overview screenshot and on every tablet-landscape variant. The breakdown is distinct from the `storage-card` (828:294) DS component, which only renders the aggregate donut.
- **Metadata size:** `get_metadata` on 755:3 returns ~77K chars, exceeds the tool's output limit (same blocker memo'd in `feedback_section_metadata_too_large`). Could not enumerate every frame ID without shell. **Recon is built from the contents-only overview screenshot** + cross-reference against the DS components inventory. Phase 0c must drill per-frame once we know which Home variants ship.

## Composition inventory (phone portrait — canonical Home frame)

The composition is identical across the populated phone frames in row 1 of the overview screenshot. Reading top-to-bottom:

| Element (top→bottom) | Figma node | DS component? | Exists in code? | States observed in section |
|---|---|---|---|---|
| Brand top bar (Foldio wordmark left + sync-status pill right) | `925:203` (app-bar/brand) | Yes — `app-bar / brand` | Yes — `FoldioBrandTopBar.kt` | Single layout; trailing slot varies (sync pill / avatar) |
| Sync status pill (in top-bar trailing slot, several frames) | `1353:8081` (connection-pin) ? / `FoldioSyncStatusPill` | Yes — `connection-pin` (3 states) | Yes — `FoldioSyncStatusPill.kt` + `FoldioConnectionPin.kt` | Connected, syncing, offline |
| Inline error banner (storage critical, sync error frames) | `813:293` (inline-card) | Yes — `inline-card` | Yes — `FoldioInlineCard.kt` + `FoldioInlineErrorBanner.kt` | Error, warning |
| **Storage card** (aggregate donut + bytes + sync pill) — Row layout | `828:294` (storage-card · Layout=Row) | Yes — `storage-card` | **Yes — `FoldioStorageCard.kt`** (ROW + COLUMN, 3 sync states) | Synced / Syncing / Offline / Warning (overflow) |
| **Storage breakdown card** (per-FileKind rows under the donut) | NOT in DS inventory — composition of donut + N file-kind rows | **No** | **No — net-new** | Default, with per-kind bytes + counts |
| **Quick actions row** (3 chip-style buttons: Upload / Take photo / New folder) | not in DS inventory | **No** | **No — net-new** (existing `FoldioFab` covers a single FAB, not a 3-action chip row) | Default, possibly disabled-while-offline |
| Section header "Recent" (uppercase label + optional "See all" trailing) | `1279:7378` (list-section-header) | Yes — `list-section-header` | Yes — `FoldioListSectionHeader.kt` | Single state |
| Recent file rows (5 rows visible per phone frame) | `1375:8169` (file-list-item · v2) — 75 variants | Yes — `file-list-item · v2` | Yes — `FileItemRow.kt` | Synced / Syncing / Offline / Failed / Conflict / etc. (existing 12 sync states) |
| Empty state (frames in row 3 — "Drop files here" / "Take your first photo") | `813:324` (empty-state) | Yes — `empty-state` | Yes — `FoldioStateComponents.kt` | SCREEN density, with CTA buttons |
| Error state (frames in row 3 — "Can't reach your files") | `813:324` (empty-state used as error) | Yes — `empty-state` | Yes — `FoldioStateComponents.kt` (FoldioErrorState) | SCREEN density with Retry |
| Bottom nav (4 tabs, Home tab active) | `971:399` / `1052:763` (nav) | Yes — `nav` | Yes — `FoldioBottomBar` (in `App.kt`) | Home / Files / Sync / Settings — Home tab is NEW first-position tab per replan |

Tablet-portrait + tablet-landscape variants observed in rows 2, 6, 7+ of the overview screenshot. Landscape variants compose two surfaces side-by-side (Storage breakdown on the left, Recents list on the right). These are FIX-LOOP-3 #1 blocking deliverables (`feedback_dark_only_this_iteration` confirms theme, but responsive variants are still required per agent definition).

## Net-new DS components to build

### 1. Quick actions row (the only true new DS atom)

- **Figma node:** unknown precise ID — must be probed in Phase 0c (`get_metadata` per phone frame). The cluster sits between the Storage card and the Recent section on every populated phone Home frame.
- **Visible composition:** 3 equal-width pill buttons, each ~108×64 dp, with a centered icon (24dp) above a single-line label. Icons observed: cloud-upload, camera, folder-plus.
- **Props the consumer needs:**
  - `actions: List<QuickAction>` (label + icon + enabled + onClick)
  - `modifier: Modifier = Modifier`
- **States:**
  - **Default** — all enabled
  - **Disabled** (offline, per cross-cutting "all writes blocked when offline") — reduced-emphasis fill, no ripple
  - (Pressed/hovered ripple handled by Material 3 surface)
- **Reuse vs. extend:** Cannot be expressed by `FoldioFab` (single FAB), `FoldioExpandableFab` (FAB + menu), or `FoldioFilterChips` (single-line chip strip — different sizing/iconography). Needs its own composable.
- **Suggested name:** `FoldioQuickActionsRow` + `FoldioQuickAction` data class.
- **Estimated size:** ~120 LOC + golden + preview test.

### 2. Storage breakdown card (extension of existing storage-card)

- **Figma node:** unknown precise ID — must be probed in Phase 0c. Visible on rows 4–5 of the overview screenshot and on every tablet-landscape Home frame.
- **Visible composition:** Same 16dp container + 16dp padding as `FoldioStorageCard` (Column layout) but with **extra body section** below the donut: N rows of `[file-type-icon 24dp][kind label][bytes][trailing fraction-bar?]`. The donut is the existing 140dp Column variant; the per-kind rows are new.
- **Props the consumer needs:**
  - All current `FoldioStorageCard` Column inputs (used / total / sync state)
  - `breakdown: List<FoldioStorageBreakdownRow>` where each row = `(kind: FileKind, usedBytes: Long, color: Color?)`
- **States:**
  - **Default** (synced) — donut + 6 kind rows
  - **Empty** (no files yet) — donut at 0% + "No files yet" hint instead of kind rows
  - **Warning** (>80% used) — donut tint flips to warning; banner row above the donut
  - **Critical / overflow** (>95%) — donut tint flips to error; same banner pattern
  - **Offline** — donut OFFLINE state + kind rows shown as static (no live update)
- **Reuse vs. extend:** Two viable approaches —
  - **Option A (preferred):** Add a `breakdown: List<...>? = null` slot to existing `FoldioStorageCard` (Column variant only); when non-null, render the kind rows under the donut. Single component, two layouts (ROW = current, COLUMN-with-breakdown = new). Low diff vs status quo.
  - **Option B:** New sibling component `FoldioStorageBreakdownCard` that composes `FoldioStorageCard` + a `StorageBreakdownList` body.
  - Pick during PR1 (see build order below). Option A is cheaper but slightly muddies the DS API; option B is cleaner but doubles maintenance.
- **Estimated size:** ~150 LOC (rows + maybe a tiny per-kind progress bar) + golden + preview test.

### Components observed but already covered (no new work)

| Surface in Figma | Existing code |
|---|---|
| Storage card (aggregate, no breakdown) | `FoldioStorageCard.kt` (ROW + COLUMN, 3 sync states) — **complete** |
| Recent file rows | `FileItemRow.kt` (file-list-item · v2, 12 sync states) — **complete** |
| Section header "Recent" | `FoldioListSectionHeader.kt` — **complete** |
| Brand top bar | `FoldioBrandTopBar.kt` — **complete** |
| Sync status pill (top-bar trailing slot) | `FoldioSyncStatusPill.kt` / `FoldioConnectionPin.kt` — **complete** |
| Inline error/warning banner (storage critical / sync error) | `FoldioInlineCard.kt` / `FoldioInlineErrorBanner.kt` — **complete** |
| Operations-in-progress pill (if it surfaces on Home — TBC) | `FoldioOperationsPill.kt` — **complete** |
| Empty / error states | `FoldioStateComponents.kt` (FoldioEmptyState + FoldioErrorState) — **complete** |
| Bottom nav | `FoldioBottomBar` in `App.kt` — **complete** (new Home tab is a route change, not a DS change) |

**Net total of new DS atoms:** 1 definite (`FoldioQuickActionsRow`) + 1 extension-or-new (`FoldioStorageCard` breakdown variant OR `FoldioStorageBreakdownCard`).

## Recommended build order

The two net-new pieces are independent — no API surface between them. Can be parallel PRs after a tiny scoping decision.

1. **PR0 — design probe (designer, 0.5d).** Phase 0b: with Phase 0a approved, probe the per-frame metadata for the two phone frames carrying (a) the Quick actions row and (b) the Storage breakdown card. Record exact Figma node IDs, pixel dims, paddings, type/icon tokens. Decide Option A vs B for the breakdown card. Output: short addendum to this file naming the two node IDs.
2. **PR1 — `FoldioQuickActionsRow` (presentation-dev, parallel).** New DS composable + `QuickAction` data holder + `@PreviewTest` + golden. Per `feedback_ds_component_previews_mandatory` the golden ships in the same PR. No consumers yet.
3. **PR2 — Storage breakdown variant (presentation-dev, parallel).** Either:
   - 2A: extend `FoldioStorageCard` with optional `breakdown` slot + new preview/golden for the breakdown case; OR
   - 2B: new `FoldioStorageBreakdownCard` composable + preview/golden.
   Decided in PR0 addendum.
4. **PR3 — Phase 0c: full Home design cache (designer).** Now that DS atoms exist, capture per-state screenshots, write `docs/design-cache/home.md` + `docs/design-cache/home-figma-responsive.md`, set up the home/<state>.png screenshot directory. Blocking input for W4.5 dev work.
5. **PR4+ — W4.5 feature module (shared-dev + presentation-dev).** Consumes the DS atoms; no more DS changes expected.

Steps 2 and 3 can run on the same branch base (main) as parallel stacked PRs. Step 4 stacks on top of whichever lands second.

## Notes / risks

- **`get_metadata` blockage.** Section is too large to enumerate in one call. PR0 will fan out per-frame `get_metadata` against specific node IDs once we have them from a `get_design_context` call against an individual phone frame (NOT the section). Use the IDE / Figma file UI to grab two phone-frame node IDs and hand them to PR0 — same workaround documented in `feedback_section_metadata_too_large`.
- **Live activity tile — unresolved.** Replan mentions "Live activity / sync status indicator (subscribes to R4 `SyncEvent` flow)" as a Home surface. From the overview screenshot I cannot confirm whether this is a dedicated tile or whether it collapses into (a) the sync pill in the top-bar trailing slot, or (b) the existing `FoldioOperationsPill`. Either way, no new DS atom is needed — but the placement must be confirmed in PR0.
- **Storage breakdown rows — per-kind color tokens.** If the breakdown rows use per-`FileKind` accent colors (similar to `FileTypeIcon.kt`), confirm those colors are already in `FoldioColors`/`extended`. Don't invent new tokens — extend `FileTypeStyle.kt` only if needed.
- **Tablet-landscape responsive split.** Per the agent definition (FIX-LOOP-3 #1), responsive variants are a blocking deliverable. The Home tablet-landscape variant pairs the breakdown card with the Recents list side-by-side; this is a Phase 0c documentation task, NOT a DS atom task. No new components needed — the two existing slots are arranged in a Row by the screen-level composable.
- **Bottom-nav Home tab is a route change.** Adding Home as the new first tab does not need a DS change; `FoldioBottomBar` already supports N items. Confirm the icon (likely `Icons.Filled.Home`) in PR0.
- **Quick actions iconography.** The three icons observed are upload-cloud, camera, folder-plus. Confirm via `get_variable_defs` whether they bind to `Icons.Filled.*` already used elsewhere; reuse rather than swap.
- **No new tokens.** Token vocabulary from `ds-components-inventory.md` (lines 36–75) covers everything visible on Home. The breakdown row's mini fraction-bar (if present) reuses the existing `progress-bar` component (`FoldioProgressBar.kt`).

---

## Summary

- **2 net-new DS components** to build before Home screen work: `FoldioQuickActionsRow` (definite) and a Storage-breakdown surface (definite — Option A extension or Option B sibling, decided in PR0).
- **Everything else on Home reuses existing DS components** — Storage card, file rows, section header, brand top bar, sync pill, inline cards, empty/error states, bottom nav are all already in code.
- **Build order:** PR0 design probe (0.5d) → PR1 + PR2 parallel DS atoms → PR3 full Home design cache → PR4+ W4.5 feature module.
- **Surprise:** The Storage **Breakdown** card (per-FileKind rows under the donut) is in Figma but not in the W4.5 replan write-up. It's a meaningful surface — flagged for inclusion before W4.5 dev starts.
- **Blockers carried over:** `get_metadata` on the full section is too large; PR0 must drill per-frame.

---

## PR0 probe addendum (2026-05-12)

User-provided correction: both surfaces ARE in the DS section. The DS inventory at `docs/design-cache/ds-components-inventory.md` predates this redesign — its `storage-card` (828:294) entry is the OLD frame and the Storage breakdown card is missing entirely. User supplied the canonical node IDs: **storage-card = `933:224`** (updated DS master), **storage-breakdown-card = `2219:13482`** (new DS sibling).

### 1. Option A vs B — RESOLVED

**Figma mandates Option B (sibling component).** `2219:13482` is a self-contained DS frame at the same nesting level as `933:224`; the breakdown does NOT live under the storage-card master. Code must mirror Figma → `FoldioStorageBreakdownCard` ships as a sibling to `FoldioStorageCard`, not as a slot extension. Discussion closed.

### 2. Updated storage-card master `933:224` — delta vs current `FoldioStorageCard.kt`

- **Figma node:** `933:224` — https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=933-224
- **Inner variant frames:** `932:263` (Row/Synced), `932:281` (Row/Syncing), `932:300` (Row/Offline). Component variants exposed on the master = `Layout=Row` × `Sync=Synced|Syncing|Offline` = **3 variants**.
- **Dims:** master 362×105 dp (8dp top spacer + 84dp card body + 13dp bottom spacer/breathing room). Card body has explicit dims `padding 14px 16px`, `gap 14px`, `rounded 14px`, `border 1px #2a2a30`. Existing code uses `padding 16dp`, `RoundedCornerShape(16dp)`, no border.
- **`get_variable_defs` on the master:** `{}` — Figma file does not publish variables for this node; all colors and metrics are raw values on the frame (consistent with the existing DS inventory caveat).

**Delta table — Figma `933:224` vs `FoldioStorageCard.kt`:**

| Property | Current code (`FoldioStorageCard.kt`) | New Figma (`933:224`) | Δ |
|---|---|---|---|
| Available layouts | `ROW` + `COLUMN` enum | **`Row` only** — Column variants are deprecated (see point 3 below) | **REMOVE `StorageCardLayout.COLUMN` (or mark @Deprecated)** |
| Container background | `MaterialTheme.colorScheme.surfaceVariant` (`extended` dark = `#222228`) | `#151518` | **Token reassignment** — `#151518` is darker than `surfaceVariant`; closest existing token is `colorScheme.background` (or a new `extended.surfaceElevated`). DSM call. |
| Border | none | `1dp solid #2a2a30` | **ADD border** — `#2a2a30` matches the existing `extended` outline / divider token band; reuse `colorScheme.outline` or `outlineVariant`. |
| Outer padding | `16dp` | `14dp horizontal × 14dp vertical` (`px-[16px] py-[14px]` on inner body — inner = 16dp horizontal padding, 14dp vertical) | **Reduce vertical to 14dp**; horizontal stays 16dp. |
| Internal gap | `HorizontalSpacer(width=16dp)` + `HorizontalSpacer(width=12dp)` | uniform `gap 14dp` (Tailwind `gap-[14px]`) + `Spacer(weight=1f)` + `divider 1dp width × 40dp height` + `gap 10dp` to sync block | **Restructure**: switch to uniform 14dp gap, add a 1dp × 40dp vertical divider before the sync block. |
| Corner radius | `RoundedCornerShape(16dp)` | `rounded 14dp` | **Reduce to 14dp.** |
| Donut diameter | `72dp` | `56dp` | **Reduce to 56dp.** |
| Donut stroke | `8dp` | (asset-baked, no exposed value, but visually ~6dp) | Match visually — likely `6dp`. |
| Donut color | single-tint via `extended.success` / `primary` / `extended.offline` (chosen by sync state) | **multi-segment by FileKind** (green `#23c55e` + blue `#4f8ef7` + magenta `#f97316`/`#ec4899` + orange `#facc15` — segments correspond to Images/Videos/Documents/etc. proportions) | **Major change.** Donut now visualises file-kind breakdown directly (not just used-vs-total). Needs new `breakdown: List<StorageSegment>` input + multi-arc canvas. **In Offline sync state, segments collapse to grayscale.** |
| Donut centre text | `${(fraction*100).roundToInt()}%` (Column layout only) | `60%` percentage now shown in Row layout too (centre of 56dp donut, Inter Semi Bold 11sp, `#f2f2f4` in Synced/Syncing, `#7c7c84` in Offline) | **ADD percent label inside Row donut** with state-dependent tint. |
| Storage label typography | `labelMedium` for "Storage" + `titleSmall` for bytes | Inter Regular 11sp `#7c7c84` for "Storage" + Inter Semi Bold 13sp `#f2f2f4` for bytes | **Adjust to labelSmall (~11sp) + titleSmall (~13sp)**; use existing tokens. |
| Sync block layout | trailing icon-over-label column | trailing has its own Text col ("Sync status" label + state text) + 1dp vertical divider before it + 28dp badge with **rounded-14px square** background-tinted icon plate | **Restructure entire sync block.** Add 28dp rounded plate with tinted bg + 16dp icon inside. |
| Sync badge backgrounds | none — icon directly tinted | **Synced:** `#0f2a1f` plate + `#23c55e` check; **Syncing:** `#1c2c4a` plate + `#4b8bf5` sync icon; **Offline:** `#25252b` plate + grayed `cloud_off` | **ADD plated badges with per-state plate color.** |
| Sync label color | tint comes from icon tint | **Synced:** `#3dd68c` (brighter than `#23c55e` success); **Syncing:** `#4b8bf5`; **Offline:** `#f2f2f4` (white, not grayed) | **Color values shift** — map to existing tokens where possible; `#3dd68c` likely needs a `successBright` extended token or accept slight drift. |
| Sync label string | `ds_storage_card_sync_synced` / `_syncing` / `_offline` ("Synced" / "Syncing" / "Offline") | **"All synced"** / **"Syncing…"** / **"Offline"** | **Update string resource for SYNCED → "All synced".** Add ellipsis to SYNCING. |
| Storage bytes string | `storage_used_of` ("X used of Y") | "6.0 GB of 10 GB" — drops the word "used" | **Update string resource** to match terser copy. |

**Verdict:** This is a non-trivial DSM update. It's larger than a "cosmetic patch" because: (a) the donut needs to switch from single-tint to multi-segment (canvas API change + new `breakdown: List<StorageSegment>` prop), and (b) the Column layout is fully deprecated. Estimate: **~200–250 LOC delta** in `FoldioStorageCard.kt` + golden re-record + Figma node-id update in KDoc.

### 3. Column layout — DEPRECATED in DS

The earlier `get_design_context` on `828:294` (old DS master) showed three internal variants tagged `[z-deprecated 2026-04-23] Storage card / Column / synced|syncing|offline` (node IDs `2232:13967 / 13990 / 14013`). The updated DS master `933:224` exposes only Row variants. **Implication for code:** mark `StorageCardLayout.COLUMN` as `@Deprecated("Deprecated in Figma 2026-04-23; use Row + breakdown card composition instead.")` — do not delete until any caller is migrated (none today, since Home is the only proposed consumer).

### 4. Storage breakdown card `2219:13482` — full DS spec

- **Figma node:** `2219:13482` — https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=2219-13482
- **Internal frame:** `2206:13392` (the actual rendered card body — `2219:13482` is the master wrapper)
- **Component variants:** the master exposes a `Layout` property with one current variant **`Phone`** (the iPad/foldable variants likely live as further variants but the master exposes only Phone today — flag to designer for tablet variant before Phase 0c).
- **Dims:** 362dp wide × 207dp tall on Phone. `padding 14dp` (all sides), `gap 14dp` between sections, `rounded 14dp`, container fill `#151518` (matches new storage-card container — same token).
- **No `get_variable_defs` exposure** — `{}`. All colors raw on the frame.
- **Structural composition** (from get_design_context on `2219:13482`):
  1. **Header** (`2206:13393`, 36dp tall): left col with two stacked labels — title `"Storage breakdown"` (Inter Semi Bold 13sp `#f2f2f4`) and subtitle `"By file type"` (Inter Regular 11sp `#7c7c84`). No trailing slot in Phone variant.
  2. **Legend grid** (`2206:13408`): 3 rows of 2 columns, 14dp horizontal gap between cols, 10dp vertical gap between rows. Each cell = a `LegendRow` (`2205:13402` component instance, 20dp tall, 158–170dp wide, 6dp internal gap).
  3. **Divider** (`2206:13442`): 0.5dp height `#2a2a30`.
  4. **Footer LegendRow** (`kind="VersionHistory"`): full-width 20dp tall row, dot replaced by a 8×8 grayscale `#64748b` rounded-2dp square (intentional contrast with file-kind dots).
- **Legend row variants** (`LegendRow` is itself a sub-component with `kind` property): **3 kinds — `Default`, `Empty`, `VersionHistory`.**
  - **Default:** 8dp colored dot (per-FileKind tint) + 16dp Material Symbol icon `#9ca3af` + label "Images" Inter Regular 13sp `#f2f2f4` + right-aligned bytes Inter Semi Bold 13sp `#f2f2f4`.
  - **Empty:** 55% opacity overlay on the whole row, dot still colored (grayscale), icon = `more_horiz`, label = "Other", bytes = "0 B". This is a state for the "Other" cell when no files of unclassified kinds exist.
  - **VersionHistory:** dot replaced by a `#64748b` rounded-2dp square, icon = `history`, label = "Version history", bytes = "1.0 GB". Renders as the footer below the divider.
- **Six file-kind rows observed in the master sample:**

| Kind | Material icon | Per-kind color (raw) | Closest existing token (best-guess mapping) |
|---|---|---|---|
| Images | `image` | yellow `#facc15` (asset `imgDot`) | New token needed — closest existing is `extended.warning`; better to add `extended.fileKindImages` |
| Videos | `videocam` | magenta `#ec4899` (asset `imgDot2`) | New token — `extended.fileKindVideos` |
| Documents | `description` | blue `#4f8ef7` (asset `imgDot3`) | Existing — `colorScheme.primary` |
| Audio | `music_note` | pink/red `#f87171` (asset `imgDot4`) | New token — `extended.fileKindAudio` (close to but not identical to `colorScheme.error`) |
| Archives | `archive` | orange `#f97316` (asset `imgDot5`) | New token — `extended.fileKindArchives` (`extended.warning` is too desaturated) |
| Other | `more_horiz` | grayed `#9ca3af` (Empty variant) | `colorScheme.onSurfaceVariant` |
| Version history (footer) | `history` | `#64748b` rounded square | `extended.offline` (closest) or new `extended.fileKindVersionHistory` |

  - **WARNING — new tokens needed.** The user's brief said "confirm they bind to existing tokens, no new tokens" — but **the Figma colors do NOT cleanly map to existing tokens.** `FileTypeStyle.kt:50-95` uses `colorScheme.primary` for images (wrong — should be yellow), `colorScheme.error` for PDFs (close to audio pink), `colorScheme.tertiary` for videos (wrong color family vs magenta), `extended.success` for xlsx, etc. **The existing `FileTypeStyle` palette and the new breakdown palette disagree.** This is a flagged risk — see "Risks" below.

- **Consumer API (recommended Kotlin shape):**
  ```kotlin
  @Composable
  fun FoldioStorageBreakdownCard(
      breakdown: List<FoldioStorageBreakdownItem>,        // Default rows
      versionHistory: FoldioStorageBreakdownItem? = null, // Footer row (nullable)
      modifier: Modifier = Modifier,
  )

  data class FoldioStorageBreakdownItem(
      val kind: FileKind,    // drives icon + dot color via a lookup
      val bytes: Long,
      val isEmpty: Boolean = false, // forces "Empty" variant on this row
  )
  ```
  The card is fully self-contained — caller passes data + nothing else.
- **States/variants for code:**
  - **Default** (3 rows × 2 cols filled + version-history footer)
  - **With Empty cells** (any row marked `isEmpty` flips to 55% opacity + "Other" + 0 B)
  - **Without version history** (`versionHistory = null` — hides the divider + footer; card collapses to ~140dp tall)
  - **Tablet/Foldable** — flag for designer; not in master today.
- **Estimated size:** ~180 LOC + golden + preview test.

### 5. Quick actions row — NOT in DS

- **Search outcome:** `search_design_system` on "quick action" returned only Apple HIG / external-library results. **No published Foldio component named "quick action" or "quick-actions" exists in the file.**
- **Conclusion:** Quick actions row is a **screen-level composition**, not a DS atom. It will be implemented inside `feature/home/presentation/components/QuickActionsRow.kt` (feature module), NOT in `core/designsystem/`. Each individual action button can reuse existing DS — `FoldioButton` (size=XS or M, kind=Ghost or Secondary) with an icon slot — to maintain visual consistency without inventing a new DS atom.
- **What this changes:** **PR1 in the build order is no longer a DS PR.** It moves into the feature module work (PR4+). The Phase 0c full design cache will document the cluster as a screen-level composition with concrete dims + per-button props once we drill the populated Home phone frame.
- **Open Q for Phase 0c:** still need the phone-frame node ID to capture the row's exact composition (button labels, icons, spacing). PR0 cannot resolve this without an additional drill; user can either drop the node ID directly (same pattern as `933:224` / `2219:13482`) or we accept that Phase 0c does it.

### 6. Live activity tile

Not surfaced in either of the new DS components. From the overview screenshot I cannot rule out a separate tile vs collapse-into-pill behaviour. Recommend treating it as **screen-level composition that consumes the existing `FoldioSyncStatusPill` + `FoldioOperationsPill`** until the design says otherwise. Phase 0c probes this on the populated phone frame.

### 7. Bottom-nav Home icon

Still unconfirmed. The new first-tab nav slot is a screen-level change in `App.kt`, not a DS change. Reuse `Icons.Filled.Home` unless designer specifies otherwise. Phase 0c probes this on the populated phone frame.

### 8. Risks (revised)

- **New `extended` color tokens required for FileKind palette.** 4–5 new tokens (`fileKindImages`, `fileKindVideos`, `fileKindAudio`, `fileKindArchives`, `fileKindVersionHistory`) — collides with the previous "no new tokens" guidance. Either: (a) accept new tokens and extend `FoldioColors.kt` `extended` data class — this is the cleanest path, OR (b) reuse the closest existing tokens with documented drift. Recommend **(a)** because the breakdown card relies on color-as-data; mapping wrong-hue tokens defeats the purpose.
- **`FileTypeStyle.kt` palette vs breakdown palette diverge.** The existing per-extension palette (used by `FileItemRow`, recents, etc.) does not match the breakdown palette (used by the new card). Treat them as **two separate token families for now**; reconcile in a follow-up DSM if/when the designer aligns them. Don't block W4.5 on it.
- **Container token `#151518`.** Both new components use the same darker container than `surfaceVariant` (`#222228`). Either add an `extended.surfaceElevated` token OR remap `surfaceVariant` to `#151518` (cascading impact across DS — out of scope). Recommend **add new token** as the contained change.
- **Column layout deprecation.** No current callers, so the deprecation is risk-free, but the W4.5 design cache will explicitly NOT use COLUMN.
- **Quick actions row drift.** Still need the phone-frame node ID to drill it. If we proceed to Phase 0c without it, we'll need a second ad-hoc probe.

### 9. Revised build order (replaces step list in summary above)

1. **PR0 — (this addendum).** Probe complete. No more design probes blocking PR1/PR2.
2. **PR1 (stacked, DSM patch) — `FoldioStorageCard` update.** Mark COLUMN `@Deprecated`. Rewrite Row variant per delta table: new container token, border, padded 14dp, multi-segment donut with `breakdown: List<StorageSegment>` input, plated badges, updated strings, all 3 sync states re-tinted, golden re-record. **~200–250 LOC.** New `FoldioColors.kt` extended tokens added in same PR (container + 5 fileKind colors) — required by PR2 anyway. Consumer-callers in code: none today, so no cascade.
3. **PR2 (stacked on PR1, new DS atom) — `FoldioStorageBreakdownCard`.** New file. Three internal kinds (Default / Empty / VersionHistory) + nullable footer + breakdown list. Uses the new extended tokens from PR1. Golden + preview test. **~180 LOC.**
4. **PR3 — Phase 0c full Home design cache (designer).** Now that DS atoms are stable, capture per-state screenshots; write `docs/design-cache/home.md` + `home-figma-responsive.md`; also drill the Quick actions row + Live activity tile + bottom-nav icon. Output: design cache + new node ID list.
5. **PR4+ — W4.5 feature module (shared-dev + presentation-dev).** Consumes the DS atoms. Quick actions row implemented as a screen-level composition inside `feature/home/presentation/components/`, not in `core/designsystem/`.

**Net change vs original recon:** Old PR1 (= QuickActionsRow as DS) becomes feature-module work. New PR1 = DSM patch to `FoldioStorageCard`. PR2 = new `FoldioStorageBreakdownCard` (was Option A in original recon — now confirmed Option B). The two DS PRs **must stack** (PR2 depends on the new tokens introduced in PR1).

---

## PR0 probe addendum — variant matrix correction (2026-05-12)

User directive: **both DS cards must expose the full variant matrix.** Re-fetched both masters with the canonical URLs the user provided:

- **`storage-card` = `828:294`** (canonical DS master per CLAUDE.md DS-components table — supersedes my earlier `933:224` reading. `933:224` is a sibling instance frame, not the master).
- **`storage-breakdown-card` = `2235:13979`** (canonical DS master — supersedes my earlier `2219:13482`. `2219:13482` is a sibling instance frame, not the master).

### Corrected matrix — `FoldioStorageCard` (mirror of `828:294`)

`828:294` declares **`Layout = Row | Column` × `Sync = Synced | Syncing | Offline` = 6 variants** as the public API. Column variants are tagged `[z-deprecated 2026-04-23]` in the variant frame names — this is a **designer note**, not a property-level removal. They remain callable through the master's `layout="Column"` prop and the master's screenshot still renders all 6. **Do NOT drop Column from the Kotlin API.** Keep both layouts as documented public variants.

| # | layout | sync | Figma variant frame | Width × Height (dp) | Donut | Container | Strings |
|---|---|---|---|---|---|---|---|
| 1 | Row | Synced | `828:193` (Row body `932:263`) | 362 × 84 (105 incl. spacers) | 56dp Ø, multi-segment by FileKind | `#151518` bg, `#2a2a30` 1dp border, 14dp radius | "Storage" / "6.0 GB of 10 GB" / "Sync status" / "**All synced**" |
| 2 | Row | Syncing | `828:214` (Row body `932:281`) | 362 × 84 | 56dp Ø, multi-segment | same | "Sync status" / "**Syncing…**" |
| 3 | Row | Offline | `828:234` (Row body `932:300`) | 362 × 84 | 56dp Ø, multi-segment, segments grayscaled | same | "Sync status" / "**Offline**" |
| 4 | Column | Synced | `828:254` (deprecated frame `2232:13967/8`) | 260 × 241 (262 incl. spacers) | 96dp Ø, single-tint (NOT multi-segment in Column variant) | `#1b1b1f` bg, `#2a2a32` 1dp border, **16dp radius**, 20dp padding | "Storage" / "6.0 GB of 10 GB" / "Sync status" / "**All synced**" |
| 5 | Column | Syncing | `828:274` (deprecated frame `2232:13990/1`) | 260 × 241 | 96dp Ø, single-tint | same | "Sync status" / "**Syncing 3 items**" (different copy than Row!) |
| 6 | Column | Offline | `828:294` master / variant frame `2232:14013/4` | 260 × 241 | 96dp Ø, single-tint, all grayed | same | "Sync status" / "**Offline**" |

**Important visual deltas inside the matrix that the Kotlin code must reflect:**
- Row variants use the new multi-segment donut + `#151518` container + 14dp radius. Column variants keep the old design (`#1b1b1f` container + 16dp radius + single-tint donut + 96dp Ø ring with center percent).
- Column Syncing string is **"Syncing 3 items"** (count-bearing), while Row Syncing is **"Syncing…"** (ellipsis only). Different string resources required.
- Column variants use the `SyncStatusBadge` icon-only chip (20dp, see `794:966/975/1002`), Row variants use a custom 28dp rounded-14dp plate. Two distinct badge atoms.

**Kotlin API to ship:** keep `StorageCardLayout = ROW | COLUMN` enum (do NOT mark COLUMN deprecated in code — the master keeps it public). Mark only with a `// Note: Figma frame tagged "[z-deprecated 2026-04-23]"; kept for parity until designer removes.` KDoc comment so the next migration is discoverable.

### Corrected matrix — `FoldioStorageBreakdownCard` (mirror of `2235:13979`)

`2235:13979` declares **`Layout = Phone | Tablet | PhoneLandscape` = 3 variants**. Notably **no `Sync` dimension** on the breakdown card — the breakdown is purely a layout-driven component because the visual donut (which carries sync state) lives on the sibling `FoldioStorageCard`. The two compose side-by-side at the screen level.

| # | layout | Figma variant frame | Width × Height (dp) | Header layout | Body layout | Notes |
|---|---|---|---|---|---|---|
| 1 | Phone | `2206:13392` | 362 × 207 | left-col stack (title 13sp + subtitle 11sp), 36dp tall, full row | 2-col legend grid (158dp + flex), 3 rows × 2 cols (6 cells incl. one Empty) | Phone portrait default |
| 2 | Tablet | `2225:13647` | 488 × 203 | same left-col stack, full row | 2-col legend grid (each col `flex 1`, equal width) | wider, denser; same 3-row layout |
| 3 | PhoneLandscape | `2235:13938` | 260 × 277 | **inline column** — title above subtitle, no flex left-col wrapper | **single-column list** — 5 vertical rows (Images, Videos, Documents, Audio, Archives) + 1 Empty + version-history footer | Narrower width forces vertical stack; taller card |

All three layouts share:
- Container `#151518` (no border on master — only the storage-card has the 1dp border)
- 14dp padding all sides, 14dp radius
- Header row: "Storage breakdown" (Inter Semi Bold 13sp `#f2f2f4`) + "By file type" (Inter Regular 11sp `#7c7c84`)
- 0.5dp divider `#2a2a30` between body and version-history footer row
- `LegendRow` sub-component with `kind = Default | Empty | VersionHistory` (3 sub-variants) — see Section 4 above for `LegendRow` details

**Kotlin API to ship — mirroring the matrix:**

```kotlin
enum class StorageBreakdownLayout {
    PHONE,             // default — 362dp wide, 2-col grid
    TABLET,            // 488dp wide, 2-col flex grid
    PHONE_LANDSCAPE,   // 260dp wide, single-column list
}

@Composable
fun FoldioStorageBreakdownCard(
    breakdown: List<FoldioStorageBreakdownItem>,
    versionHistory: FoldioStorageBreakdownItem? = null,
    modifier: Modifier = Modifier,
    layout: StorageBreakdownLayout = StorageBreakdownLayout.PHONE,
)

data class FoldioStorageBreakdownItem(
    val kind: FileKind,           // Images, Videos, Documents, Audio, Archives, Other, VersionHistory
    val bytes: Long,
    val isEmpty: Boolean = false, // 55% opacity + "Other" label override (when caller passes the kind=Other empty slot)
)
```

Add a top-level `enum class FileKind { IMAGES, VIDEOS, DOCUMENTS, AUDIO, ARCHIVES, OTHER, VERSION_HISTORY }` in `core/designsystem/` so both the storage-card multi-segment donut and the breakdown-card rows consume the same kind enum + token palette.

### Token / palette consequence

Mirroring the full storage-card matrix means PR1 must:
- Add `extended.surfaceElevatedDark = #151518` (Row variants + breakdown card).
- Keep `surfaceVariant` (`#1b1b1f`) wired to Column variants — already close enough; no change needed.
- Add `extended.outlineSubtle = #2a2a30` (Row border + breakdown divider). Alternatively reuse `colorScheme.outlineVariant` if hex matches within tolerance.
- Add 5 `extended.fileKind*` tokens (Images / Videos / Documents / Audio / Archives) + `extended.fileKindVersionHistory` + `extended.fileKindOther`. All 7 file-kind tokens are consumed by both the Row donut segments AND the breakdown row dots — keep them in one place.
- New string resources for the count-bearing Column variant: `ds_storage_card_sync_syncing_count` ("Syncing %d items") used only by Column/Syncing.

### Revised PR1 / PR2 scope estimates

- **PR1 — `FoldioStorageCard` full matrix update.** All 6 variants must render correctly. Estimate revised upward: **~320–380 LOC** (was 200–250) because Column variants stay public and need to keep the old single-tint donut + 96dp ring + center-text rendering, while Row variants switch to multi-segment + plated badges. Two distinct render paths sharing the same enum-driven public API. Goldens: 6 PNGs (one per variant).
- **PR2 — `FoldioStorageBreakdownCard` full matrix.** **3 layout variants** instead of just Phone. Estimate revised upward: **~260–300 LOC** (was 180). Three render paths (2-col grid / 2-col flex grid / 1-col list). Goldens: 3 PNGs (one per layout) × maybe 2 data states (with vs without version-history footer) = 3–6 PNGs total.

### Open items (unchanged)

- Quick actions row exact composition (Phase 0c probe).
- Live activity tile placement (Phase 0c probe).
- Bottom-nav Home icon (Phase 0c probe).
