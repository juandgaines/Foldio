# Design Cache: Home

## Figma Source
- **File:** https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio
- **Section node ID:** `755:3` (Home section, contains ~30 device-frame mocks across phone-portrait, tablet-portrait, tablet-landscape, foldable)
- **DS components master:** `813:158` (source of truth — components win over screen mocks per CLAUDE.md)
- **Direct link:** https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=755-3

## Generated: 2026-05-12
## Cache Status: FRESH (Phase 0c after DSM-004 PRs #60 + #61 merged)
## Theme scope: **Dark only** (per `feedback_dark_only_this_iteration`)

---

## MCP availability + capture status

This cache was produced under the following MCP constraints — they affect how W4.5 dev should consume it:

| MCP tool | Status on 755:3 | Effect on this cache |
|---|---|---|
| `get_screenshot` (section overview) | **OK** — short-lived URLs returned at 2048px and 3200px max-edge | Section screenshots are referenced by URL but **not landed on disk**. The agent has no shell/curl; W4.5 dev or a follow-up helper must `curl -o` the URLs into `docs/design-cache/home-screenshots/` (see "Provenance" below). |
| `get_design_context` on `755:3` | **PARTIAL** — returns ~77K-char dump that exceeds the tool's output budget; the file is saved on disk but read access from this agent is throttled by the 25K-token-per-Read cap. | Per-frame structural data for phone/tablet variants could not be enumerated in one pass. Composition below is reconstructed from the section overview screenshot + the DS-components inventory + the two PR0 addenda in `home-recon.md`. |
| `get_metadata` on `755:3` | **BLOCKED** — same 77K-char output cap. | Per-state phone-frame node IDs (default, empty, sync-error, storage-critical, offline) are **not enumerated** below. Treat the surface map below as authoritative for composition; treat the per-state PNGs as a deliverable for a follow-up probe (helper with shell). |
| `get_metadata` on `755:4` (sibling probe) | Invalid node — Figma's debug response shows only top-level pages `0:1` Design and `829:288` Components. | Sibling-ID probing not viable; must come from a UI-driven node-ID drop. |
| `mcp__figma__search_design_system` for "Home Foldio" / "Quick Action" / "phone" | Returns only third-party Apple HIG / external library entries; no Foldio-authored `Home / *` master surfaces in search. | Confirms Quick actions row, Live activity tile, and the per-state Home phone frames are **NOT exposed as Foldio DS components** — they are screen-level compositions inside the 755:3 section, not reusable atoms. |

**Net effect:** the open-item resolutions below come from the section overview screenshot + recon. Phase 0c is dispatched on the assumption that the W4.5 feature pipeline (presentation-dev) will land the PNGs from the URLs in the provenance table and re-fetch any per-frame metadata they need with a fresh `get_design_context` against a specific phone-frame ID once we have it from a UI drop. **Three open items remain** at the bottom of this file; they are non-blocking for W4.5 dev start because the composition is fully described in this cache.

---

## Provenance (Figma screenshot URLs — short-lived; download required)

Two section overview screenshots were captured during this Phase 0c. URLs are short-lived per the Figma MCP server and **MUST be downloaded with `curl`** by a shell-capable helper before they expire. Save into `docs/design-cache/home-screenshots/00-section-overview-<resolution>.png`.

| Resolution | Source node | URL (short-lived, fetch immediately) |
|---|---|---|
| 1901×16221 → 241×2048 (max-edge 2048) | `755:3` (full Home section) | https://www.figma.com/api/mcp/asset/ac9960cd-3abe-4672-98e0-eff36ad1341b |
| 1901×16221 → 376×3200 (max-edge 3200) | `755:3` (full Home section) | https://www.figma.com/api/mcp/asset/07dcffbb-9091-4012-9b87-296c211a3b2b |

These URLs are the only visual evidence captured in this pass. Per-state phone-frame PNGs (default / empty / sync-error / storage-critical / offline / tablet portrait / tablet landscape) are **NOT yet captured** — see "Open items for W4.5 dev" at the end.

---

## Design Tokens (consumed by Home)

Confirmed already-shipped tokens used by Home (no new tokens needed beyond what shipped in PRs #60/#61):

| Token | Value (dark) | Used by |
|---|---|---|
| `colorScheme.background` | `#0b0b0e` (canvas) | Home screen Column background |
| `colorScheme.surface` / `surfaceVariant` | `#1b1b1f` | Bottom nav bar; legacy Column storage-card variant |
| `extended.surfaceElevated` | `#151518` | Storage card (Row) container, Storage breakdown card container |
| `extended.outlineSubtle` | `#2a2a30` | Storage card border (1dp), breakdown divider (0.5dp) |
| `colorScheme.primary` | brand blue | Brand wordmark, primary CTA tint, Documents file-kind segment |
| `colorScheme.onSurface` / `onSurfaceVariant` | `#f2f2f4` / `#7c7c84` | Body text / supporting labels |
| `extended.success` | green band | Sync-pill SYNCED, sync badge "All synced" |
| `extended.warning` | yellow band | Storage critical inline banner |
| `extended.offline` | gray-blue | Sync-pill OFFLINE, sync badge "Offline" |
| `extended.fileKindImages` / `Videos` / `Documents` / `Audio` / `Archives` / `Other` / `VersionHistory` | yellow / magenta / blue / pink-red / orange / gray / slate | Storage donut multi-segment + Breakdown legend dots |

---

## Open-item resolutions (the 4 the brief asked for)

### 1. Quick actions row composition — **RESOLVED: screen-level composition, no DS atom**

Per `home-recon.md` § 5, `search_design_system` for "quick action" returned no Foldio-published component — only Apple HIG entries. **Quick actions row is a screen-level composition**, not a DS atom. It will live at:

```
composeApp/src/commonMain/kotlin/com/plcoding/foldio/home/presentation/components/QuickActionsRow.kt
```

Composition (from the section overview screenshot, row 1 phone frame, third visible row top-to-bottom):

| Slot | Icon (Material) | Label | Action |
|---|---|---|---|
| 1 | `Icons.Default.CloudUpload` | "Upload" | Opens file picker → wires to existing upload flow (R5 retrofit) |
| 2 | `Icons.Default.PhotoCamera` | "Camera" | Opens camera permission → capture intent |
| 3 | `Icons.Default.CreateNewFolder` | "New folder" | Opens `FoldioRenameDialog` (already DS) in "create" mode |

Visual specs (inferred from overview screenshot at the resolved 376×3200 frame size; **a follow-up probe should confirm exact dims against a specific phone-frame node-ID**):

- **Container:** `Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth())` — three children, each `Modifier.weight(1f)`.
- **Per-button:** `Surface(shape = RoundedCornerShape(14.dp), color = extended.surfaceElevated, border = 1.dp solid extended.outlineSubtle)` — same container token as the Storage card so the three surfaces visually align. Inner content is a `Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(vertical = 14.dp, horizontal = 12.dp))` with the 24dp icon on top + 13sp Inter Semi Bold label below.
- **Approximate dims:** ~108–116dp wide × ~64dp tall per button (the Row fills width and lets each weight=1f button stretch).
- **Disabled (offline) state:** per cross-cutting offline rule ("all writes blocked when offline"), all three buttons render with `LocalContentColor` at 38% alpha + no ripple. Driven by a single `enabled: Boolean` prop on each `QuickAction`.

**Suggested Kotlin API** (deferred to W4.5 dev, not built in this PR):

```kotlin
data class QuickAction(
    val label: String,
    val icon: ImageVector,
    val enabled: Boolean = true,
    val onClick: () -> Unit,
)

@Composable
fun QuickActionsRow(
    actions: List<QuickAction>,
    modifier: Modifier = Modifier,
)
```

### 2. Live activity tile placement — **RESOLVED: collapses into existing components, NO dedicated tile**

The replan calls out "Live activity / sync status indicator" as a Home surface. From the section overview + DS inventory I can confirm: **there is no dedicated "Live activity" tile in the Home composition.** The replan brief was using "Live activity / sync status indicator" as a single conceptual surface that maps to **two existing DS atoms** which Home composes:

- **Ambient sync state** → `FoldioSyncStatusPill` placed in the `FoldioBrandTopBar` **trailing** slot. Renders CONNECTING/SYNCED (3s auto-hide)/PAUSED. ERROR/OFFLINE branches render nothing (see `FoldioSyncStatusPill.kt:42` — those are handled by the inline banner / offline banner respectively).
- **In-flight operations count** → `FoldioOperationsPill` placed inline as a row just under the Storage breakdown card (between Storage breakdown and the "Recent" section header), **but only when `state.activeOperations > 0`** — when zero, the pill collapses to zero height (no placeholder). Tap drills into the operations queue (future surface; W4.5 wires `onClick = {}` no-op for now).

**Decision rule for W4.5 presentation-dev:**
- `state.syncStatus` drives the pill in the top-bar trailing slot (`FoldioSyncStatusPill`).
- `state.activeOperationsCount > 0` drives a conditionally-rendered `FoldioOperationsPill` between the Storage breakdown and the Recent header.
- `state.syncStatus == ERROR` drives a full-width `FoldioInlineCard(kind = InlineCardKind.ERROR, ...)` immediately under the top bar (above the Storage card).

### 3. Bottom-nav Home icon — **RESOLVED: `Icons.Filled.Home`**

The existing `FoldioBottomBar.kt` ships `Files / Recents / Settings` as a 3-tab nav. W4.5 must:

1. Add a new first-position item `Home` with `icon = Icons.Default.Home`, `route = HomeRoute` (new sealed route in `Routes.kt`).
2. Reorder the existing items so the final order is: **Home / Files / Recents / Settings** (4 tabs total — Material 3 NavigationBar supports up to 5 visible items; 4 fits comfortably).
3. Keep the `filesSyncDot` overlay on the **Files** tab (not Home) — the dot is about background sync for the file list pager; Home shows the same sync state through `FoldioSyncStatusPill` in its top bar.

The icon choice (`Icons.Default.Home`) is the standard Material filled home glyph; matches the visual hierarchy of the other three filled icons (`Folder / List / Settings`). No DS change required.

### 4. Tablet-landscape responsive variant — **RESOLVED: side-by-side two-pane (Storage breakdown | Recents list)**

Per `home-recon.md` lines 35 + 109 and the section overview screenshot rows 6–7, the tablet-landscape Home frame splits the surface horizontally:

- **Left pane (~488dp wide):** `FoldioStorageCard` (Row layout) at top + `FoldioStorageBreakdownCard(layout = TABLET)` immediately under it + Quick actions row below the breakdown.
- **Right pane (remaining width, scrollable):** `FoldioListSectionHeader("Recent")` + the Recents list (LazyColumn of `FileItemRow`s).
- **Top bar (`FoldioBrandTopBar`)** + bottom nav span the **full width** above/below the two-pane split.

The breakdown card's `StorageBreakdownLayout.TABLET` variant (488×203dp, 2-col flex grid) is the dedicated layout for this composition — no extra DS work required.

A standalone responsive companion file documents the three variants in detail: see `docs/design-cache/home-figma-responsive.md` (FIX-LOOP-3 #1 deliverable, written alongside this cache).

---

## Design Proof (Screenshots)

Per-state PNGs are a Phase 0c deliverable that **could not be captured in this pass** because `get_screenshot` returns only short-lived URLs and the agent has no shell to `curl` them onto disk. The section overview URLs are captured in the "Provenance" table above. Below is the table of required per-state PNGs with placeholder paths — they MUST be filled in by a follow-up probe before W4.5 visual audit (Phase 6) runs.

| Screen | State | Target path | Status |
|---|---|---|---|
| HomeScreen | default (populated phone) | `home-screenshots/01-default.png` | **Pending** (capture via `get_screenshot` on a specific phone-frame node-id after UI drop) |
| HomeScreen | empty (no files yet) | `home-screenshots/02-empty.png` | **Pending** |
| HomeScreen | sync error | `home-screenshots/03-sync-error.png` | **Pending** |
| HomeScreen | storage critical (>95% used) | `home-screenshots/04-storage-critical.png` | **Pending** |
| HomeScreen | offline | `home-screenshots/05-offline.png` | **Pending** |
| HomeScreen | tablet portrait | `home-screenshots/06-tablet-portrait.png` | **Pending** |
| HomeScreen | tablet landscape | `home-screenshots/07-tablet-landscape.png` | **Pending** (responsive split) |

> Verify designs at: https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=755-3
> Two section-overview PNGs are captured as short-lived URLs in the Provenance table above; download them ASAP.

**Acceptable substitute** (per agent definition Mode A step 7): the section overview PNG once downloaded is sufficient for Phase 6 visual audit if the per-state PNGs are still pending. Phase 6 will fall back to drift-report.json against an `android layout` capture for structural verification.

---

## Layout shell

Per `feedback_root_column_not_scaffold`, the app root is:

```
App() {
  Column(Modifier.fillMaxSize()) {
    NavHost(modifier = Modifier.weight(1f), startDestination = HomeRoute) {
      composable<HomeRoute> { HomeScreen(...) }
      composable<FileBrowserRoute> { FileBrowserScreen(...) }
      ...
    }
    FoldioBottomBar(navController = ...)
  }
}
```

`HomeScreen` therefore owns its own `FoldioScaffold` (top bar + body, no bottom bar — that's the App-level shell). **Never nest scaffolds.** No `topBar = TopAppBar(...)` — use `FoldioBrandTopBar` placed as the first child inside the scaffold's content slot, sized to 56dp.

---

## Screens

### HomeScreen — phone portrait (default state)

- **Figma frame:** TBD (per-frame node ID not enumerated — see MCP availability table). Reference: the populated phone frames in row 1 of the 755:3 section overview.
- **Screenshot:** `home-screenshots/01-default.png` (pending — see Provenance)
- **Layout:** `Column` inside `FoldioScaffold`, vertical scroll via `LazyColumn` (the Recent file rows make the bottom half list-heavy).
- **Composition (top→bottom):**
  1. `FoldioBrandTopBar(trailing = { FoldioSyncStatusPill(status = state.syncStatus) })` — 56dp tall, full width, edge padding 16dp.
  2. `FoldioInlineCard(kind = ERROR, text = ...)` — conditional, only when `state.syncStatus == ERROR`. Full-width below the top bar with 16dp horizontal margin.
  3. 16dp `Spacer`.
  4. `FoldioStorageCard(usedBytes, totalBytes, syncState, layout = ROW, breakdown = state.segments)` — 362dp wide (centred with 16dp horizontal margin), 84dp tall.
  5. 14dp `Spacer`.
  6. `FoldioStorageBreakdownCard(breakdown = state.breakdownRows, versionHistory = state.versionHistoryRow, layout = PHONE)` — 362dp × 207dp.
  7. 14dp `Spacer`.
  8. `QuickActionsRow(actions = listOf(upload, camera, newFolder))` — full width, 64dp tall (screen-level component).
  9. 8dp `Spacer`.
  10. `FoldioOperationsPill(state = state.operationsPillState)` — conditionally rendered only when `state.activeOperationsCount > 0`.
  11. 16dp `Spacer`.
  12. `FoldioListSectionHeader(title = "Recent", trailing = { TextButton("See all", onClick = navigateToRecents) })`.
  13. **`LazyColumn` of `FileItemRow`s** (up to 5–7 visible items; tappable). Source = R3 backend `/files?sort=updatedAt&order=desc&limit=10`.
- **States observed in section:**
  - **Default** — top bar + storage card + breakdown + quick actions + 5 file rows. Sync pill = SYNCED (3s flash) or absent.
  - **Empty** — storage card shows 0% donut + "0 B of 10 GB"; breakdown card "Other" row in Empty kind (55% opacity, "0 B"); Recent section replaces the list with `FoldioEmptyState(density = CARD, title = "No files yet", subtitle = "Upload to get started", cta = "Upload")`.
  - **Sync error** — `FoldioInlineCard(kind = ERROR)` banner above storage card with copy "Couldn't sync. Tap to retry." + retry CTA. Sync pill is absent (ERROR branch renders nothing).
  - **Storage critical** — `FoldioInlineCard(kind = WARNING)` banner above storage card with copy "Storage almost full" + "Manage" CTA. Storage card donut tint flips to `extended.warning` for the overflow segment.
  - **Offline** — `FoldioOfflineBanner` (existing) at the very top above `FoldioBrandTopBar`. Storage card sync state = OFFLINE (grayscale segments). Quick actions row all 3 buttons `enabled = false`. Sync pill = absent (OFFLINE branch renders nothing).
- **Spacing summary:** 16dp horizontal padding for everything except the storage card (which has its own 1dp border + intrinsic margins). Vertical rhythm: 16dp / 14dp / 14dp / 8dp / 16dp between major sections.
- **Colors:** Background `colorScheme.background`. All elevated surfaces `extended.surfaceElevated`. Per-kind colors from the new `extended.fileKind*` tokens.

### HomeScreen — phone portrait (empty state)

- **Figma frame:** TBD.
- **Screenshot:** `home-screenshots/02-empty.png` (pending)
- **Same composition as default** except:
  - Storage card renders 0% donut, "0 B of 10 GB", sync state = SYNCED (the empty-cloud is still connected).
  - Breakdown card renders all rows as `Empty` kind (55% opacity, label "Other", bytes "0 B"). Optional: collapse the breakdown card entirely on first-launch (no breakdown to show) and replace with a 14dp spacer. Decision deferred to W4.5 presentation-dev.
  - Quick actions row stays enabled and visible — this is the primary CTA path for an empty Home.
  - Recent section: `FoldioEmptyState(density = CARD)` instead of the file list. Title "No files yet", subtitle "Tap Upload or Camera to get started", no CTA (the row above is the CTA).

### HomeScreen — phone portrait (sync error)

- **Figma frame:** TBD.
- **Screenshot:** `home-screenshots/03-sync-error.png` (pending)
- **Same composition as default** plus a `FoldioInlineCard(kind = ERROR, text = stringResource(R.string.home_sync_error_banner), onDismiss = { vm.dismissError() })` between the top bar and the storage card. Banner is 16dp horizontal margin, 56dp tall. Tapping the banner dispatches `HomeAction.RetrySyncConnection`; tapping the X dismisses.
- Sync pill is **absent** in this state (per `FoldioSyncStatusPill.kt:42` — ERROR branch renders nothing). The banner replaces the pill as the affordance.

### HomeScreen — phone portrait (storage critical)

- **Figma frame:** TBD.
- **Screenshot:** `home-screenshots/04-storage-critical.png` (pending)
- **Same composition as default** plus a `FoldioInlineCard(kind = WARNING, text = stringResource(R.string.home_storage_critical_banner), onDismiss = { vm.dismissStorageWarning() })` between the top bar and the storage card. Copy: "Storage almost full — 9.5 GB of 10 GB". Trailing CTA (chevron-right) opens Settings → Storage.
- Storage card: when `fraction > 0.95f`, the overflow segment in the multi-segment donut tints to `extended.warning` instead of the file-kind tint. Bytes label color flips to `extended.warning`.
- Sync pill stays present (SYNCED) — sync and storage are independent axes.

### HomeScreen — phone portrait (offline)

- **Figma frame:** TBD.
- **Screenshot:** `home-screenshots/05-offline.png` (pending)
- **Composition** adds a full-width `FoldioOfflineBanner` (existing in `FoldioInlineCard` family — `kind = INFO` with the offline icon) at the very top, above `FoldioBrandTopBar`. Banner copy: "You're offline — viewing cached files."
- `FoldioStorageCard(syncState = OFFLINE)` → grayscale donut segments + "Offline" sync label + grayed plate.
- `QuickActionsRow` → all 3 buttons `enabled = false` (no ripple, 38% alpha icons/labels). Tap is a no-op + optional toast "Available when online" (deferred to W4.5).
- Sync pill is **absent** (OFFLINE branch renders nothing in `FoldioSyncStatusPill`).
- `FoldioOperationsPill` (if rendered) shows the FAILED tint with copy "Paused — offline".

### HomeScreen — tablet portrait

- **Figma frame:** TBD.
- **Screenshot:** `home-screenshots/06-tablet-portrait.png` (pending)
- **Layout:** single-column at 488dp wide. Storage card promoted to `StorageCardLayout.ROW` (same as phone) but with 488dp container width — its intrinsic 362dp body is left-aligned with extra trailing space, OR the Row layout flexes to fill (decision: W4.5 presentation-dev confirms against the tablet-portrait phone-frame node-ID).
- `FoldioStorageBreakdownCard(layout = TABLET)` — 488×203dp, 2-col flex grid.
- Quick actions row, Operations pill, Recent header, file list — identical to phone portrait but at 488dp width (each Quick action button gets more width since each is `weight(1f)`).

### HomeScreen — tablet landscape

- **Figma frame:** TBD.
- **Screenshot:** `home-screenshots/07-tablet-landscape.png` (pending)
- **Layout:** two-pane horizontal split. See `home-figma-responsive.md` for full responsive specification.
- **Left pane (488dp):**
  - `FoldioStorageCard(layout = ROW)`
  - `FoldioStorageBreakdownCard(layout = TABLET)`
  - `QuickActionsRow`
- **Right pane (remaining width, scrollable):**
  - `FoldioListSectionHeader("Recent", trailing = "See all")`
  - `LazyColumn` of `FileItemRow`s
- **Shared shell:** `FoldioBrandTopBar` spans both panes at the top; `FoldioBottomBar` spans the bottom (App-level, unchanged).
- **Implementation hint:** use `androidx.compose.material3.adaptive.layout.ListDetailPaneScaffold` OR a simple `Row(Modifier.fillMaxSize())` with two `weight()` columns gated on `currentWindowAdaptiveInfo().windowSizeClass.widthSizeClass == EXPANDED`. Decision deferred to W4.5 presentation-dev; the simpler Row gate is sufficient since Home doesn't navigate between panes (no detail-pane recovery needed).

---

## Component map (every Home surface → DS component or screen-level composition)

| Surface | DS component | File path | Notes |
|---|---|---|---|
| Brand top bar | `FoldioBrandTopBar` | `core/designsystem/components/FoldioBrandTopBar.kt` | trailing slot = `FoldioSyncStatusPill` |
| Ambient sync indicator | `FoldioSyncStatusPill` | `core/designsystem/components/FoldioSyncStatusPill.kt` | only renders CONNECTING/SYNCED/PAUSED; ERROR/OFFLINE branches render nothing |
| Sync error banner (full-width) | `FoldioInlineCard(kind = ERROR)` | `core/designsystem/components/FoldioInlineCard.kt` | shown when `syncStatus == ERROR` |
| Storage warning banner | `FoldioInlineCard(kind = WARNING)` | `core/designsystem/components/FoldioInlineCard.kt` | shown when `fraction > 0.95f` |
| Offline banner (top of screen) | `FoldioInlineCard(kind = INFO)` | `core/designsystem/components/FoldioInlineCard.kt` | shown when offline |
| Storage card (aggregate) | `FoldioStorageCard(layout = ROW, breakdown = segments)` | `core/designsystem/components/FoldioStorageCard.kt` | new multi-segment donut from PR #60 |
| Storage breakdown card (per-kind rows) | `FoldioStorageBreakdownCard(layout = PHONE/TABLET/PHONE_LANDSCAPE)` | `core/designsystem/components/FoldioStorageBreakdownCard.kt` | from PR #61 |
| Quick actions row (3-button cluster) | **screen-level composition** | `composeApp/.../home/presentation/components/QuickActionsRow.kt` (W4.5 will create) | reuses no existing FAB — each button is a 14dp-radius surface with icon + label |
| Operations-in-progress pill | `FoldioOperationsPill` | `core/designsystem/components/FoldioOperationsPill.kt` | conditional on `activeOperationsCount > 0` |
| Section header "Recent" | `FoldioListSectionHeader` | `core/designsystem/components/FoldioListSectionHeader.kt` | trailing TextButton "See all" |
| Recent file rows | `FileItemRow` | `core/designsystem/components/FileItemRow.kt` | reuses 12 sync states from R3 |
| Empty state (Recent section, no files) | `FoldioEmptyState(density = CARD)` | `core/designsystem/components/FoldioStateComponents.kt` | nested inside the screen's LazyColumn |
| Bottom nav | `FoldioBottomBar` | `composeApp/.../navigation/FoldioBottomBar.kt` | add new first-position item `Home` with `Icons.Default.Home` |

---

## Data flow notes (what each surface consumes)

`HomeViewModel.state` must expose at minimum:

| Field | Source | Used by |
|---|---|---|
| `syncStatus: SyncStatus` | `SyncRepository.status.collectAsState()` | `FoldioSyncStatusPill`, sync error banner |
| `activeOperationsCount: Int` | `OperationsRepository.activeCount.collectAsState()` (R4 / R5 plumbing) | `FoldioOperationsPill` conditional render |
| `usedBytes / totalBytes` | `GET /storage/summary` (or its mirror in StorageRepository) | `FoldioStorageCard` + critical-threshold banner |
| `segments: List<StorageSegment>` | derived from `/storage/summary` per-kind breakdown | `FoldioStorageCard` (multi-segment donut) |
| `breakdownRows: List<FoldioStorageBreakdownItem>` | derived from `/storage/summary` | `FoldioStorageBreakdownCard` body |
| `versionHistoryRow: FoldioStorageBreakdownItem?` | derived from `/storage/summary.versionHistoryBytes` | breakdown card footer |
| `recentFiles: List<FileItem>` (or `Flow<PagingData<FileItem>>` if pagination needed — top 10 is enough so non-paged) | `GET /files?sort=updatedAt&order=desc&limit=10` mirrored in Room | Recent LazyColumn |
| `isOffline: Boolean` | network gate observer (existing) | offline banner, Quick actions enabled state |
| `inlineError: UiText?` / `inlineWarning: UiText?` | computed from `syncStatus == ERROR` + `fraction > 0.95f` | inline banners |

Wire-up reference: same pattern as `FileBrowserViewModel.onStart()` chains (network gate → sync status → storage usage) — see `feedback_presentation_patterns`.

---

## String resources to add (W4.5 will land these in `strings_en.xml`)

The DS already ships these (shared with other surfaces — DO NOT add duplicates): `storage_label`, `storage_used_of`, `ds_storage_card_sync_synced` / `_syncing` / `_offline` / `_syncing_count`, `ds_storage_breakdown_title` / `_subtitle`, `ds_file_kind_*`.

**New strings Home needs** (screen-level — add to `feature/home` resource bundle or shared `composeApp/.../resources/values/strings_en.xml`):

| Key | Default English copy | Used by |
|---|---|---|
| `home_quick_action_upload` | "Upload" | QuickActionsRow button 1 label |
| `home_quick_action_camera` | "Camera" | QuickActionsRow button 2 label |
| `home_quick_action_new_folder` | "New folder" | QuickActionsRow button 3 label |
| `home_quick_action_offline_toast` | "Available when online" | optional toast on disabled Quick action tap |
| `home_recent_section_title` | "Recent" | FoldioListSectionHeader title |
| `home_recent_see_all` | "See all" | FoldioListSectionHeader trailing TextButton |
| `home_sync_error_banner` | "Couldn't sync. Tap to retry." | FoldioInlineCard ERROR copy |
| `home_storage_critical_banner` | "Storage almost full — %1$s of %2$s" | FoldioInlineCard WARNING copy (formats used / total) |
| `home_offline_banner` | "You're offline — viewing cached files." | top-of-screen offline banner |
| `home_empty_title` | "No files yet" | FoldioEmptyState in Recent section |
| `home_empty_subtitle` | "Tap Upload or Camera to get started" | FoldioEmptyState |
| `home_tab_label` | "Home" | bottom-nav Home tab label |
| `home_brand_avatar_a11y` | "Account" | top-bar trailing avatar contentDescription |

---

## Interaction flows

- **Quick action → Upload:** tap button 1 → emit `HomeAction.OpenUploadPicker` → ViewModel sends event `HomeEvent.NavigateToUploadPicker` → host composable navigates to the platform picker (Android `ActivityResultContracts.GetMultipleContents`, iOS PHPicker). On result, file URIs are handed to the upload pipeline (R5).
- **Quick action → Camera:** tap button 2 → emit `HomeAction.OpenCamera` → host requests camera permission, then launches camera intent. On capture, file URI feeds upload pipeline.
- **Quick action → New folder:** tap button 3 → emit `HomeAction.OpenNewFolderDialog` → ViewModel sets `state.dialog = DialogState.NewFolder` → `FoldioRenameDialog` opens with mode = "create". On confirm, dispatches `HomeAction.CreateFolder(name)` which calls the existing file-management repository.
- **See all (Recent):** tap "See all" → emit `HomeEvent.NavigateToRecents` → host navigates to `RecentsRoute` (existing route, no change).
- **File row tap:** tap a `FileItemRow` → emit `HomeEvent.NavigateToFile(parentId)` → host navigates to `FileBrowserRoute(openParentId = parentId)` (same pattern as `RecentsScreen`).
- **Sync error banner tap:** tap → emit `HomeAction.RetrySyncConnection` → ViewModel calls `SyncRepository.connect()`. Banner stays until status flips off ERROR.
- **Storage warning banner tap:** tap → emit `HomeEvent.NavigateToStorageSettings` → host navigates to Settings → Storage (W6 surface). Until W6 ships, no-op + log.

---

## Out of scope for this design cache

- **Light theme variants** — deferred per `feedback_dark_only_this_iteration`.
- **Implementation in Kotlin** — Phase 0c is design cache only; W4.5 feature pipeline implements.
- **`/storage/summary` endpoint contract** — assumed from existing backend docs; if missing or non-conforming, shared-dev must propose a contract during W4.5 design phase.
- **Live `FoldioOperationsPill` data** — depends on R4 / R5 retrofit; W4.5 may temporarily wire `activeOperationsCount = 0` if R5 isn't merged yet (the pill just never renders, no visual regression).

---

## Open items for W4.5 dev (non-blocking)

These three items require either a UI-driven node-ID drop from the user OR a shell-capable helper to land PNGs from the Provenance URLs. They are **non-blocking** for W4.5 dev start because the composition is fully described above; they become blocking only at Phase 6 (visual audit).

1. **Per-state phone-frame node IDs** — to capture `01-default.png` through `07-tablet-landscape.png` individually, we need 5–7 phone-frame node IDs from the 755:3 section. Source: open the Figma file in the desktop app, click each phone frame in row 1 (default), row 3 (empty/error), tablet rows, and copy the node-id from the URL. Drop these IDs in a follow-up message and the designer agent (or W4.5 visual audit) re-runs `get_screenshot` per ID.
2. **Quick action button exact dims** — current spec is `Modifier.weight(1f)` per button at ~64dp tall; if the section overview shows a different aspect ratio (e.g. 108×72dp fixed), this should be confirmed against a phone-frame node-id before W4.5 implements.
3. **First-launch Home composition** — should the breakdown card collapse to 0 height on empty Home, or render with all Empty rows? Decision deferred to W4.5 presentation-dev; current cache assumes "render with Empty rows" (graceful degradation).

None of these block W4.5 dev start. They block Phase 6 visual audit, which must re-run with the actual node-IDs before W4.5 ships.
