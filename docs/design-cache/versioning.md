# File Versioning — Design Cache

> Figma file: https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio
> Spec: `docs/spec-sections/005-file-versioning-spec.md`
> Backend API: `docs/backend-api/06-versions.md`
> AC checklist: `docs/acceptance-criteria/AC-005-file-versioning.md` (64 rows)
> Plan: `docs/plans/file-versioning.md`
> Date generated: 2026-05-28
> Cache Status: **FRESH — captured from revised Figma section frames (post-2026-05-07 revision)**
>
> **Dark mode only.** Light variants are descoped for this iteration per project memory
> `feedback_dark_only_this_iteration`. Light tokens are not part of this design pass.
>
> **DS source of truth.** All atom and token decisions trace to the DS section (`813:158`); when
> the three NEW atoms disagree with a DS-section token, the DS section wins (CLAUDE.md rule).
> See `docs/design-cache/ds-components-inventory.md` and `ds-components-summary.md`.

---

## 1. Overview

File Versioning ships **one new screen** (the per-file Version History list) plus **two new
interactive surfaces** that overlay it (a per-row actions bottom sheet, and a destructive
confirmation dialog for bulk cleanup). The flow is:

1. **Entry** — from the Files browser, the user long-presses a file row → existing
   `item-actions-sheet` opens. We append a NEW **"Versions"** action to that sheet (NOT drawn
   in Figma — see §7 AC-005-003 resolution). Tapping it navigates to `FileVersionsRoute`.
2. **Version History screen** — full-screen scaffolded screen. A `LazyColumn` of
   `version-row` (1819:11221) instances, newest-first; row at position 0 is `State=Current`.
   The screen has its own top-bar (back + filename title + overflow), a top-of-list error
   banner when applicable, a destination-snackbar slot for post-action toasts.
3. **Per-row actions** — tap the kebab (more_vert) on any version-row → `version-actions-sheet`
   (1819:11261) opens with version-scoped actions: View this version · Download · Restore as
   current · Pin/Unpin · Delete. (The Figma sheet additionally draws "Save as new file" — that
   action maps to the removed `/fork` endpoint and is OUT OF SCOPE per spec §5.4. See §5
   atom-drift table.)
4. **Bulk cleanup** — the screen-level overflow menu has a "Delete old versions" entry. Tap it
   → destructive `dialog` (820:244) confirmation → on confirm, calls
   `POST /content-items/{id}/versions/cleanup` → snackbar reports `deletedCount`.

Figma ships the **3 atoms only** — no full Version History screen frame exists in the file.
The screen scaffold below is composed entirely from existing DS atoms; the only NEW atoms
shipped this wave are the 3 listed in §5.

**Out-of-scope guards** (mirrored from spec §5.1 — confirmed absent from Figma): no diff view
between two versions, no automatic merge of conflicting contents, no side-by-side comparison
UI. The `version-cell` (1535:8723) has `State=Default / Selected` labelled "YOUR VERSION" /
"SERVER VERSION" — that is a **conflict-resolution** atom (spec §7), not a version-history
atom; we document its tokens here for completeness but it is NOT used by the Versioning
screen. See §5 atom note.

---

## 2. Screen map

| # | Surface | Figma node | Role | Local screenshot |
|---|---|---|---|---|
| 1 | **Version History screen** | _(not drawn in Figma — composed from DS atoms)_ | Scrollable list of versions for one file; top-bar with back + filename + overflow; LazyColumn of `version-row`; FAB-free | `1-version-history-screen.png` (composed reference — see §3) |
| 2 | **Version row** (DS atom) — 4 states | `1819:11221` | Single list row — Default / Current / Pinned / Conflict | `version-row-1819-11221.png` |
| 3 | **Per-version actions sheet** (DS atom) | `1819:11261` | Bottom sheet opened from row kebab; scoped to one version | `version-actions-sheet-1819-11261.png` |
| 4 | **Version cell** (DS atom) — 2 states (CONFLICT-RES only, NOT used by browse screen) | `1535:8723` | Compact 140×94 picker cell — Default / Selected; labelled "YOUR VERSION" / "SERVER VERSION" | `version-cell-1535-8723.png` |
| 5 | **Bulk cleanup confirmation** | _(not drawn in Figma — composed from `dialog` 820:244 destructive variant — see Settings cache row 2 patterns)_ | Modal `dialog` (820:244) destructive confirmation invoked from the screen overflow menu | `5-cleanup-confirm-dialog.png` (composed reference — see §3) |
| 6 | **Entry point — file actions sheet with "Versions" entry** | `1150:2627` (parent) / `1122:1585` (Kind=File) **— MUST BE EXTENDED** | Existing `item-actions-sheet` with a NEW "Versions" row appended. Figma does NOT currently draw this row. Designer-invented; flagged in §7. | `item-actions-sheet-1122-1585-existing.png` (current state) |

> **Provenance:** Figma node screenshots are listed in §10 as short-lived MCP URLs. The
> agent that landed this cache **could not write PNG bytes to disk** (no shell access — see
> project memory `feedback_no_shell_curl_blocker`). A shell-capable follow-up step must run
> the `curl` commands in §10 to materialize the actual PNG files under
> `docs/design-cache/versioning/`. Until those exist, Phase 3 (CODE) agents should read this
> document and follow the Figma deep-links inline.

---

## 3. Composed reference screens (not drawn in Figma)

### 3.1 Version History screen — composed layout

Phone portrait. Top-down composition:

```
┌─────────────────────────────────────────────────────────────┐
│  Status bar                                                  │  ← system inset
├─────────────────────────────────────────────────────────────┤
│  ← contract_v3.pdf · Versions                       ⋮       │  ← FoldioBrowseTopBar (1123:1636 Variant=Detail)
│     (back arrow + title + overflow with "Delete old versions")
├─────────────────────────────────────────────────────────────┤
│  [Offline banner — only when offline]                       │  ← FoldioInlineErrorBanner (NEW patterns not duplicated)
│  "Read-only — connect to restore, pin, or delete versions"  │     reuses existing offline messaging
├─────────────────────────────────────────────────────────────┤
│  ┌─────────────────────────────────────────────────────┐    │
│  │ [🖥] v5 · Tue 6:08 PM             ✓ CURRENT  📌  ⋮   │    │  ← FoldioVersionRow State=Current
│  │     MacBook Pro · 4.5 MB                              │    │
│  └─────────────────────────────────────────────────────┘    │
│  ┌─────────────────────────────────────────────────────┐    │
│  │ [📱] v4 · Tue 5:42 PM                         📌  ⋮  │    │  ← FoldioVersionRow State=Pinned
│  │     Pixel 7 Pro · 4.4 MB                              │    │
│  └─────────────────────────────────────────────────────┘    │
│  ┌─────────────────────────────────────────────────────┐    │
│  │ [💻] v3 · Tue 4:18 PM                         📌  ⋮  │    │  ← FoldioVersionRow State=Default
│  │     MacBook Pro · 4.3 MB                              │    │
│  └─────────────────────────────────────────────────────┘    │
│  ... (LazyColumn, keyed on versionId) ...                   │
├─────────────────────────────────────────────────────────────┤
│  [Pagination footer / loading indicator when hasMore=true]  │  ← FoldioPaginationFooter (1154:2592)
├─────────────────────────────────────────────────────────────┤
│  [Snackbar host — post-action toasts]                       │  ← FoldioSnackbar (820:192)
└─────────────────────────────────────────────────────────────┘
```

**Scaffold:** `FoldioScaffold` (no `nav/BottomBar` — this is a pushed sub-screen, not a top-level
tab; matches the same scaffold-without-tabs pattern as Settings sub-screens — see
`docs/design-cache/settings.md` row 1.2/1.3/1.4).

**Top-bar:** `app-bar/browse` (1123:1636) **Variant=Detail** — back arrow + title + overflow.
Title is the filename (`vmState.fileName`, passed via the `FileVersionsRoute` arg). Overflow
menu items:
- "Delete old versions" — only enabled when `versions.size > 1` and online. Disabled when
  offline.

**Row composition:** Each row is `FoldioVersionRow` (Figma `version-row` 1819:11221) — 358×72,
12dp rounded, keyed on `versionId` (per PERF-001).

**States:**
- `State=Default` — past version, not pinned, not the current.
- `State=Current` — `isCurrent = true`. Filled blue "CURRENT" chip + 1.5dp blue border.
- `State=Pinned` — `isPinned = true`. Pin icon highlighted in trailing button.
- `State=Conflict` — multi-device unresolved conflict marker. Per Figma, this state exists in
  the atom. **For File Versioning (AC-005) we do not currently surface conflicts here** — that
  surfaces via the Conflicts tab (W5a-4). Reserved.

**Loading state:** first-fetch / page-fetch — render 3× `FoldioSkeleton` (1165:3766) rows in
the same 358×72 shape. Cached rows render immediately on screen entry (REL-001), revalidation
happens behind. **No blank screen** ever.

**Empty state:** A file that has only 1 version (the current one) shows just that one row — no
"empty" copy needed. A brand-new file viewed before any subsequent upload still shows v1 as
the current. The screen is never truly empty (history can never be 0 versions). No dedicated
`empty-state` (813:324) variant is used here.

**Error state:** when `GET /versions` fails AND no cached rows exist (REL-003 fallback path) →
render the `empty-state` (813:324) `Scenario=Error` variant in the body with a "Retry" CTA.
When `GET /versions` fails but cached rows exist → keep the rows visible + slim
`FoldioInlineErrorBanner` (already-shipped) at the top with a "Retry" trailing CTA.

> **Composed-only — no Figma frame.** This screen is not drawn in Figma; the layout above is
> derived from the spec + AC checklist + reuse of already-shipped scaffold patterns. If product
> wants a screen-level mock, file a follow-up Figma task — see §11.

### 3.2 Bulk cleanup confirmation dialog — composed

Modal `dialog` (820:244) **Variant=Destructive** (the same variant used for sign-out and
clear-cache — see `docs/design-cache/settings.md` Row 2.1/2.2). Specifically:

- **Title:** "Delete old versions of this file?"
- **Body:** "All versions except the current one and any pinned versions will be permanently
  removed from your account. **This cannot be undone.**" (DUR-004 — irreversibility must be
  spelled out.)
- **Primary CTA:** "Delete" — destructive tint (`colorScheme.error`).
- **Secondary CTA:** "Cancel" — text button.

On confirm → POST /cleanup → on 200 OK → success `FoldioSnackbar` (820:192)
`Kind=Success` with text e.g. `"5 versions deleted"` (count from `BulkCleanupDto.deletedCount`).
On error → error snackbar; list is not modified (ERR-005).

> **Composed-only — no Figma frame.** Settings cleanup-dialog pattern (`settings.md` Row 2.2)
> is reused verbatim — only copy differs.

---

## 4. Variable bindings

`get_variable_defs` returns `{}` on all three NEW DS atoms — every token comes from inline
hex literals on Figma instances, not variable references. The hex values surfaced by the
design context generator map to existing `ColorScheme` / `ColorScheme.extended` tokens as
follows:

| Where used | Hex in Figma | Mapped Compose token |
|---|---|---|
| Row background — Default/Pinned/Current | `#1a1a1f` | `colorScheme.surface` |
| Row background — Conflict | `rgba(245,166,35,0.04)` | `colorScheme.extended.warningContainer.copy(alpha=0.04f)` (per `feedback_extended_colors_pattern`) |
| Row border — Current | `#4f8ef7` 1.5dp | `colorScheme.primary`, 1.5dp |
| Row border — Conflict | `rgba(245,166,35,0.35)` 1dp | `colorScheme.extended.warning.copy(alpha=0.35f)`, 1dp |
| Leading plate bg — Default | `#222228` | `colorScheme.surfaceVariant` |
| Leading plate bg — Current | `rgba(79,142,247,0.18)` | `colorScheme.primary.copy(alpha=0.18f)` |
| Leading plate bg — Conflict | `rgba(245,166,35,0.12)` | `colorScheme.extended.warning.copy(alpha=0.12f)` |
| Version-number text (vNum) — Default/Current/Pinned | `#4f8ef7` | `colorScheme.primary` |
| Version-number text (vNum) — Conflict | `#f5a623` | `colorScheme.extended.warning` |
| Title row separator " · " | `#5c5c66` | `colorScheme.onSurfaceVariant.copy(alpha=~0.5f)` (use `outline`) |
| Title row timestamp (vWhen) | `#f2f2f7` | `colorScheme.onSurface` |
| Meta-line (device · size) | `#8e8e9a` | `colorScheme.onSurfaceVariant` |
| CURRENT chip background | `#4f8ef7` | `colorScheme.primary` |
| CURRENT chip text | `#07132a` | `colorScheme.onPrimary` |
| CONFLICT chip background | `rgba(245,166,35,0.12)` | `colorScheme.extended.warning.copy(alpha=0.12f)` |
| CONFLICT chip text | `#f5a623` | `colorScheme.extended.warning` |
| Destructive action ("Delete v2") | `#f24d4d` | `colorScheme.error` |
| Sheet background | `#222228` | `colorScheme.surface` (Material3 modal sheet default) |
| Sheet divider | `#2a2a32` | `colorScheme.outlineVariant` |
| Sheet handle | `#2a2a32` | `colorScheme.outlineVariant` |
| version-cell bg — Default | `#0a0a0e` | `colorScheme.surface` (lower-elevated surface) |
| version-cell bg — Selected | `rgba(79,142,247,0.06)` | `colorScheme.primary.copy(alpha=0.06f)` |
| version-cell border — Default | `rgba(255,255,255,0.06)` | `colorScheme.outline.copy(alpha=0.06f)` |
| version-cell border — Selected | `#4f8ef7` | `colorScheme.primary` |
| version-cell role-label ("YOUR VERSION" / "SERVER VERSION") | `#5c5c66` 0.6px tracking, 10sp mono | `colorScheme.onSurfaceVariant` + JetBrains Mono Regular 10 |

**Typography:** the Figma instances use **JetBrains Mono** for version numbers, timestamps,
and meta lines, and **Inter Semi Bold / Medium** for headings and body. The project theme's
`Typography` is **Inter** (per existing DS audits). JetBrains Mono is **not** part of the
shipped theme. **Decision:** keep Inter for now; the mono aesthetic is a Figma stylistic
choice that does not warrant adding a second font family. Flag as `DEVIATION:typography` in
the design audit (Phase 6). If product insists on mono, that becomes a follow-up.

---

## 5. DS atoms required (3 NEW)

The 3 atoms below are flagged NEW in `ds-components-summary.md`. **All three have stub Compose
implementations already on `main`** (`FoldioVersionComponents.kt`, `FoldioVersionActionsSheet.kt`)
that were landed pre-revision and do **not match the revised Figma**. Phase 3 (CODE) must
re-implement them to the spec in this cache.

### 5.1 `FoldioVersionRow` — Figma `version-row` (1819:11221)

| | |
|---|---|
| Figma node | `1819:11221` (parent), variants `1819:11158` Default, `1819:11180` Current, `1819:11198` Pinned, `1819:11220` Conflict |
| Local screenshot | `versioning/version-row-1819-11221.png` (capture URL §10) |
| Dimensions | 358×72 (per state), 12dp rounded |
| Layout | `Row` — 40dp leading device-icon plate · `Column(weight=1f)` text · trailing 32+32 buttons (pin · kebab) |
| Stateless? | Yes — pure inputs. State held in the parent ViewModel per `feedback_no_remember_in_ds_components`. |

**Slot / parameter surface** (proposed Compose API):

```kotlin
@Composable
fun FoldioVersionRow(
    versionLabel: String,         // "v5"
    timestamp: String,            // "Tue, 6:08 PM"
    deviceName: String,           // "MacBook Pro" — AC-005-005 fallback "Unknown device" handled by VM
    sizeLabel: String,            // "4.5 MB"
    deviceKind: VersionDeviceKind,// Laptop | Phone | Tablet — drives leading icon
    state: FoldioVersionState,    // DEFAULT | CURRENT | PINNED | CONFLICT
    onClick: () -> Unit,          // tap row → open preview (decrypt-on-access)
    onTogglePin: () -> Unit,      // tap leading pin button → optimistic flip (PERF-002)
    onOpenActions: () -> Unit,    // tap trailing kebab → open FoldioVersionActionsSheet
    modifier: Modifier = Modifier,
    enabled: Boolean = true,      // OFF-002: disabled-state for offline (greys out + suppresses callbacks)
)
```

**Interaction states (visual):**

| State | Background | Border | Leading icon | Title chip | Pin button |
|---|---|---|---|---|---|
| `DEFAULT` | `surface` | none | laptop / phone / tablet (per kind) on `surfaceVariant` plate | none | outline tint (unpinned) |
| `CURRENT` | `surface` | 1.5dp `primary` | device icon on `primary @ 0.18α` plate | filled `primary` "CURRENT" + ✓ | outline tint (unpinned) |
| `PINNED` | `surface` | none | device icon on `surfaceVariant` plate | none | **filled `primary` tint (pinned)** |
| `CONFLICT` | `warningContainer @ 0.04α` | 1dp `warning @ 0.35α` | device icon on `warning @ 0.12α` plate | tinted "CONFLICT" + ⚠ | outline tint |

> **`PINNED + CURRENT` overlap (edge case AC-005-027 / ERR-009):** when both `isCurrent` and
> `isPinned` are true, render `State=Current` (border + chip) AND highlight the pin button.
> The chip wins for the "current" affordance; the pin button wins for the pin affordance. The
> delete-action constraint is "current takes precedence" per spec — the actions sheet for this
> row hides Delete entirely.

**Disabled state (OFF-002):** when `enabled=false` (offline), reduce opacity of trailing
buttons to 0.38α and suppress their click callbacks. Row body remains tappable (preview is
the read-only entry point) ONLY if the version is locally cached (OFF-003); otherwise tap →
inline snackbar "Connect to preview this version".

### 5.2 `FoldioVersionActionsSheet` — Figma `version-actions-sheet` (1819:11261)

| | |
|---|---|
| Figma node | `1819:11261` (single symbol, 390×469) |
| Local screenshot | `versioning/version-actions-sheet-1819-11261.png` (capture URL §10) |
| Built on | `FoldioBottomSheet` (already shipped; same primitive used by `FoldioItemActionsSheet`) |
| Stateless? | Yes — sheet state hoisted via `SheetState` |

**Header layout** (per Figma):
- 48dp `device-thumb` plate (`primary @ 0.18α`) with device icon (laptop / phone / tablet)
- Title (Inter Semi Bold 16): `"{versionLabel} · {timestamp}"` (e.g., `"v2 · Tue, 6:08 PM"`)
- Subtitle (mono 12 in Figma → Inter 12 per §4 typography decision): `"{deviceName} · {sizeLabel}"`

**Action list** (per Figma — top to bottom):

| # | Figma label | Icon | Compose mapping | Notes |
|---|---|---|---|---|
| 1 | "View this version" | `visibility` | `Icons.Filled.Visibility` | Maps to GET `/download-url` + decrypt + open in viewer (AC-005-010/011) |
| 2 | "Download v{n}" | `download` | `Icons.Filled.Download` | Reserved — file-versioning AC checklist does NOT specify a download-version action (preview-and-restore is the use case). Shipping per Figma; backend reuses the same `/download-url` endpoint. **Open question — see §11 §3.** |
| 3 | "Restore as current" | `history` / `history_off` | `Icons.Filled.History` | AC-005-014. Trailing hint label "→ v{N+1}" (next-version number — the result of restore). |
| 4 | "Pin this version" / "Unpin this version" | `push_pin` | `Icons.Filled.PushPin` | AC-005-018/019 — label swaps based on `isPinned` |
| 5 | ~~"Save as new file"~~ | `content_copy` | **NOT SHIPPED — DEVIATION from Figma** | Maps to removed `/fork` endpoint (spec §5.4 §"What happened to /fork?"). DO NOT include this action. See §6. |
| 6 | "Delete v{n}" | `delete` | `Icons.Filled.Delete` (destructive — `colorScheme.error` tint) | AC-005-022. **HIDDEN entirely when `isCurrent || isPinned`** per AC-005-023/024 (UI must block before any network call). |

**Footer:** mono 12 — `"{timestamp} · {deviceName} · {sizeLabel}"`. Mirrors header subtitle;
keep both per Figma.

**Slot / parameter surface** (proposed Compose API):

```kotlin
@Composable
fun FoldioVersionActionsSheet(
    versionLabel: String,         // "v2"
    nextVersionLabel: String,     // "v6" — shown as trailing hint on Restore
    timestamp: String,
    deviceName: String,
    sizeLabel: String,
    deviceKind: VersionDeviceKind,
    isPinned: Boolean,            // drives Pin/Unpin label + icon state
    isCurrent: Boolean,           // suppresses Delete + Restore rows
    isOnline: Boolean,            // OFF-002: when offline, all write actions disabled
    onView: () -> Unit,
    onDownload: () -> Unit,
    onRestore: () -> Unit,
    onTogglePin: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    sheetState: SheetState = rememberModalBottomSheetState(),
)
```

**Interaction state matrix:**

| `isCurrent` | `isPinned` | `isOnline` | Visible actions |
|---|---|---|---|
| false | false | true | View · Download · Restore · Pin · Delete |
| false | true | true | View · Download · Restore · **Unpin** · Delete-disabled-with-rationale |
| false | true | true | (same as above; Delete row visible but disabled + "Unpin first" inline copy per AC-005-024) |
| true | false | true | View · Download (Restore + Delete hidden — current can't be restored to itself; current can't be deleted) · Pin |
| true | true | true | View · Download · Unpin (Restore + Delete hidden) |
| any | any | false | View only if cached (OFF-003); all write actions disabled with "Connect to ..." rationale (OFF-002) |

> **AC-005-024 implementation hint:** the spec wants the delete-blocked message to be a clear
> rationale, not just a disabled row. Two acceptable UIs: (a) Delete row visible but disabled
> with grey text "Unpin first to delete"; (b) Delete row hidden, and tapping the pin row first
> reveals the action. **Recommendation:** (a) — visible+disabled with rationale, so users
> learn the rule. Confirm with product.

### 5.3 `FoldioVersionCell` — Figma `version-cell` (1535:8723) — **NOT USED by AC-005**

| | |
|---|---|
| Figma node | `1535:8723` (parent), `1535:8709` Default, `1535:8716` Selected |
| Local screenshot | `versioning/version-cell-1535-8723.png` (capture URL §10) |
| Dimensions | 140×94, 12dp rounded |
| Stateless? | Yes |

**Critical re-classification:** the Figma states are labelled **"YOUR VERSION"** (Default) and
**"SERVER VERSION"** (Selected). This is **NOT a browse-history cell** — it is a
**conflict-resolution side-by-side comparison cell**, used in the future Conflict Resolution
flow (spec §7) where the user picks between "your" pending upload and "server" current
version. The body text + tracking + colour confirms this read.

**Decision for AC-005:** `FoldioVersionCell` is documented in this cache because it appears in
the wave's atom list, **but it is not used by the Version History screen**. The existing
Compose stub (`FoldioVersionComponents.kt` lines 124-165) renders generic `label`/`timestamp`/
`isSelected` — that's compatible with the conflict use case. Phase 3 should:

1. Re-skin the existing stub to match Figma role-labels ("YOUR VERSION" / "SERVER VERSION") +
   border/background tokens from §4.
2. Add a `kind: VersionCellKind` enum (`YOURS / THEIRS`) instead of generic `label` so the
   semantic is encoded, not stringly-typed.
3. Add `deviceName: String` + `deviceKind: VersionDeviceKind` params (added Phase 6b — Figma
   `1535:8723` ships a leading device-glyph + device-name row between the role label and the
   timestamp; the under-specified atom surface that omitted these is the original gap the
   visual audit caught).
4. Add `@PreviewTest` golden — see `feedback_ds_component_previews_mandatory`.

**Parameter surface (post Phase 6b fix loop):**

```kotlin
fun FoldioVersionCell(
    kind: VersionCellKind,                // YOURS / THEIRS — drives role label
    deviceName: String,                   // pre-resolved (caller handles fallback)
    deviceKind: VersionDeviceKind,        // drives leading 12dp glyph
    timestamp: String,
    sizeLabel: String,
    isSelected: Boolean,                  // 1.5dp primary border + tint when true
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
)
```

**This atom does not consume any AC-005 acceptance row.** It is shipped here as a DS atom for
the upcoming conflict-resolution feature (W5a-4 conflicts / spec §7).

---

## 6. Existing DS components reused

Every other surface in this feature reuses already-shipped DS atoms. None of these need
modification.

| DS component | Figma node | File path | Usage |
|---|---|---|---|
| `FoldioScaffold` | n/a | `composeApp/.../components/FoldioScaffold.kt` | Outer container for the Version History screen |
| `FoldioBrowseTopBar` (`app-bar/browse` Variant=Detail) | `1123:1636` | `composeApp/.../components/FoldioBrowseTopBar.kt` | Back arrow + filename title + overflow with "Delete old versions" |
| `FoldioBottomSheet` | (primitive — see `820:244`) | `composeApp/.../components/FoldioBottomSheet.kt` | Primitive that `FoldioVersionActionsSheet` composes on top of |
| `FoldioDialog` (destructive variant) | `820:244` | `composeApp/.../components/FoldioDialog.kt` | Bulk cleanup confirmation dialog (§3.2) |
| `FoldioSnackbar` | `820:192` | `composeApp/.../components/FoldioSnackbar.kt` | Post-action toasts (cleanup count, restore done, pin updated, delete done, errors) |
| `FoldioPaginationFooter` | `1154:2592` | `composeApp/.../components/FoldioPaginationFooter.kt` | AC-005-009 — "Loading more…" footer when `hasMore=true` |
| `FoldioSkeleton` | `1165:3766` | `composeApp/.../components/FoldioSkeleton.kt` | First-fetch loading state (3 placeholder rows) |
| `FoldioInlineErrorBanner` | n/a (composed) | `composeApp/.../components/FoldioInlineErrorBanner.kt` | Top-of-list error banner when revalidation fails but cache exists (REL-003) |
| `FoldioStateComponents` (`empty-state`) | `813:324` | `composeApp/.../components/FoldioStateComponents.kt` | Scenario=Error full-body when no cache + network fails (REL-003 fallback) |
| `FoldioItemActionsSheet` (extended) | `1150:2627` / `1122:1585` | `composeApp/.../components/FoldioItemActionsSheet.kt` | **Extended this wave** — append a new "Versions" action row to Kind=File. See §7. |

---

## 7. AC-005-003 resolution — "Versions" entry in the file actions sheet

**The Ambiguity** (from AC-005-003 row, AC-005 checklist line 35 + 243):
> "The version history screen for a file is reachable from the file actions sheet via a
> 'Versions' entry; tapping it navigates to `FileVersionsRoute(fileId, fileName)`."
>
> Ambiguity: "Versions" entry position in the file actions sheet may clash with planned
> conflict-resolution "Version history" entry in spec §7.

**What Figma shows** (`item-actions-sheet` 1150:2627):
- `Kind=File` (`1122:1585`, 390×461) — actions list in order: **Rename · Move · Copy ·
  Download · Share · Delete**. **No "Versions" entry exists in the current Figma frame.**
- `Kind=Folder` (`1150:2587`, 390×357) — actions: Rename · Move · Copy · Delete. (Folders
  have no versions; no entry needed.)

**What `FoldioItemActionsSheet.kt` currently ships** (line 207-251 — `actionsForKind`):
- Identical to Figma — Rename · Move · Copy · Download · Share · Delete. No "Versions" row.

**Decision (designer):** **APPEND a new "Versions" row to `Kind=File` between "Share" and
"Delete"**. Position rationale:

- It is **NOT destructive**, so it must sit **above** Delete (the destructive trailing row).
- It is **NOT a sharing/exporting action** — it's an information/history action.
- Spec §7 conflict-resolution mentions a planned "Version history" entry — we use the **same
  slot** (between Share and Delete) for both names. **There is only one entry; "Versions"
  is the canonical label this wave ships.** When spec §7 lands, conflict-resolution can either
  reuse this same row (no change) or repurpose it. No clash.

**Proposed Figma label + icon:** `"Versions"` with `Icons.Filled.History` (matching the
`history` glyph used inside `version-actions-sheet` Restore action).

**Sheet final order for `Kind=File`:** Rename · Move · Copy · Download · Share · **Versions
(NEW)** · Delete.

**Sheet order for `Kind=Folder`:** unchanged — folders have no versions.

**Code change required:** `FoldioItemActionsSheet.actionsForKind()` (line 207) — insert a
`Versions` action above `Delete` when `kind is ItemActionsKind.File`. The
`FoldioItemActionsSheet` signature gains a new `onShowVersions: () -> Unit` callback that
folder callers can pass a no-op for (same pattern already used for `onDownload`/`onShare`).

**This is a Figma gap.** The DS-section frame does not yet draw this row. **Designer must
file a Figma follow-up task** to extend `1122:1585` to include the new "Versions" row so
future Phase 6 audits can compare apples-to-apples. Logged in §11.

---

## 8. Cross-references — ACs satisfied by each screen / atom

| Surface | AC rows covered (visual / interaction) |
|---|---|
| **Version History screen** (§3.1) | AC-005-003 (entry navigation lands here), AC-005-004 (newest-first order, current at top), AC-005-008 (offline read), AC-005-009 (pagination), REL-001 (cached rows first-frame), REL-003 (error+cached fallback), OFF-001 (cached offline), OFF-002 (write actions disabled offline visual), PERF-001 (LazyColumn keyed), ERR-006 (cancellation on navigate-away) |
| **`FoldioVersionRow`** (§5.1) | AC-005-005 (timestamp + size + device fields), AC-005-006 (pin indicator visual), AC-005-007 (current indicator), ERR-001 (deviceName fallback rendered), ERR-002 (zero-size formatting), AC-005-018/019 visual feedback (optimistic pin) |
| **`FoldioVersionActionsSheet`** (§5.2) | AC-005-010 (View this version triggers read-only preview), AC-005-014 (Restore action), AC-005-018/019 (Pin/Unpin action), AC-005-022 (Delete action), AC-005-023/024 (Delete hidden/disabled for current/pinned — pre-flight block), OFF-002 (offline disables write actions), ERR-009 (current+pinned overlap edge) |
| **Bulk cleanup dialog** (§3.2) | AC-005-026 (confirmation before network call), AC-005-029 (cancel = no API call), DUR-004 (irreversibility copy) |
| **Snackbar host on screen** | AC-005-028 (deletedCount snackbar), REL-004 (error snackbar on optimistic rollback), ERR-003/004/005 (error path messaging) |
| **Offline banner** | OFF-002 (clear messaging when offline), OFF-004 (auto re-enable on reconnect) |
| **Entry — file actions sheet "Versions" row** (§7) | AC-005-003 (entry-point navigation) |
| **Spec out-of-scope guards** (§1) | OOS-001 (no diff view confirmed absent), OOS-002 (no auto-merge confirmed absent), OOS-004 (Save-as-new-file action not shipped — see §5.2 row 5) |

ACs not satisfied at the visual layer (data / shared-dev concerns — pure logic): AC-005-001/
002, AC-005-011/012/013, AC-005-015/016/017, AC-005-020/021, AC-005-025, REL-002, REL-004
(data side), SEC-001-004, DUR-001-003, PERF-002 (data), PERF-003, PERF-004 (data), AND-001-003,
IOS-001-002, ERR-007/008.

---

## 9. Cross-references — related design caches

- `docs/design-cache/opening-files.md` — **past-version preview surface (B/C/D/F)**. When a
  user taps a non-current row OR the "View this version" action in `FoldioVersionActionsSheet`,
  the navigation lands in the same Opening Files / decrypt-on-access surface used by the file
  browser. AC-005-010 explicitly reuses that path (no separate viewer for past versions). For
  the visual states (downloading, decrypt failed, no-app-available), defer to opening-files.md
  sections B / C / D / F. **No new viewer screens ship in this wave.**
- `docs/design-cache/settings.md` Row 2.2 — **destructive confirmation dialog pattern**. The
  bulk cleanup confirmation reuses this pattern verbatim (only copy differs).
- `docs/design-cache/files-browsing.md` row 3 — **file actions sheet entry point**. The
  "Versions" row inserted in §7 lives in this sheet.
- `docs/design-cache/sync.md` / `w5a-4-conflicts-tablet.md` — **multi-device propagation**.
  REL-002 / AC-005-017 / AC-005-020 specify that SSE `ITEM_UPDATED` events refresh the version
  list on a second device. The SSE plumbing is shared with that section.
- `docs/design-cache/ds-components-inventory.md` lines 684-746 — full DS atom inventory entries
  for `version-row`, `version-cell`, `version-actions-sheet`.

---

## 10. Provenance — Figma screenshot URLs (FETCH BLOCKER)

The designer agent that landed this cache **cannot write PNG bytes to disk** — see project
memory `feedback_no_shell_curl_blocker`. The URLs below are short-lived (Figma serves them
for 7 days). A shell-capable follow-up step MUST run the `curl` commands to materialize
PNGs at the listed paths. Once materialized, this section can be replaced with
`![alt](./versioning/<file>.png)` references.

> All captures were made at 2026-05-28 against fileKey `p3GmbWG5ZFgHFM4BzXHzCw`.

| Figma node | Role | Capture URL (short-lived) | Target path |
|---|---|---|---|
| `1819:11221` | `version-row` (4 states laid out in a 406×384 frame) | `https://www.figma.com/api/mcp/asset/7058643a-0ae7-496f-985b-d11a22ec4fa2` | `docs/design-cache/versioning/version-row-1819-11221.png` |
| `1819:11261` | `version-actions-sheet` (390×469) | `https://www.figma.com/api/mcp/asset/3e3a00dc-2955-43a5-a20c-20a5e36128d2` | `docs/design-cache/versioning/version-actions-sheet-1819-11261.png` |
| `1535:8723` | `version-cell` (2 states laid out in a 340×134 frame) | `https://www.figma.com/api/mcp/asset/c3331d0a-c181-4ccd-8ad6-aa3c0c40bb52` | `docs/design-cache/versioning/version-cell-1535-8723.png` |
| `1150:2627` | `item-actions-sheet` (Kind=File + Kind=Folder, 900×541 — for §7 reference) | `https://www.figma.com/api/mcp/asset/cdf291b8-6158-4e00-9b03-3fd418353348` | `docs/design-cache/versioning/item-actions-sheet-1150-2627-existing.png` |

**Capture commands** (run from repo root by shell-capable follow-up step):

```bash
mkdir -p docs/design-cache/versioning
curl -o docs/design-cache/versioning/version-row-1819-11221.png \
  "https://www.figma.com/api/mcp/asset/7058643a-0ae7-496f-985b-d11a22ec4fa2"
curl -o docs/design-cache/versioning/version-actions-sheet-1819-11261.png \
  "https://www.figma.com/api/mcp/asset/3e3a00dc-2955-43a5-a20c-20a5e36128d2"
curl -o docs/design-cache/versioning/version-cell-1535-8723.png \
  "https://www.figma.com/api/mcp/asset/c3331d0a-c181-4ccd-8ad6-aa3c0c40bb52"
curl -o docs/design-cache/versioning/item-actions-sheet-1150-2627-existing.png \
  "https://www.figma.com/api/mcp/asset/cdf291b8-6158-4e00-9b03-3fd418353348"
```

If the URLs above have expired by the time of capture (>7 days after 2026-05-28), re-run:

```text
mcp__figma__get_screenshot(nodeId="1819:11221",  fileKey="p3GmbWG5ZFgHFM4BzXHzCw")
mcp__figma__get_screenshot(nodeId="1819:11261",  fileKey="p3GmbWG5ZFgHFM4BzXHzCw")
mcp__figma__get_screenshot(nodeId="1535:8723",   fileKey="p3GmbWG5ZFgHFM4BzXHzCw")
mcp__figma__get_screenshot(nodeId="1150:2627",   fileKey="p3GmbWG5ZFgHFM4BzXHzCw")
```

**Phase 6 audit (designer Mode B) consequences:** Until PNGs are materialized, the visual
audit must re-fetch via MCP at audit time and store them in `/tmp/visual-comparison/versioning/`
per the `kmp-visual-comparison` skill's Phase 1 — it does not strictly require the
`docs/design-cache/versioning/` PNGs to exist. However, Phase 3 (CODE) devs cannot view the
Figma without MCP if these PNGs do not exist locally. Materializing them is **a blocking
prerequisite for handoff** — the design cache markdown alone is not sufficient.

---

## 11. Open items, Figma gaps, follow-ups

1. **Figma gap — Version History screen frame.** The 3 atoms are drawn, but the full
   screen-level composition (scaffold + LazyColumn + paginate footer + offline banner + error
   states) is NOT in Figma. The §3.1 composition is designer-derived from existing patterns.
   **Follow-up:** request a Figma frame for `FileVersionsScreen` with all 6 states (loading,
   loaded, offline-read-only, error-with-cache, error-no-cache, paginating).
2. **Figma gap — "Versions" entry in `item-actions-sheet` Kind=File.** Currently not drawn.
   §7 inserts it designer-derived. **Follow-up:** request a Figma update to `1122:1585` to add
   the row above Delete with `history` icon.
3. **Figma vs Spec disagreement — "Save as new file" action in `version-actions-sheet`.**
   Figma draws this as the 5th action (`1819:11251` — "Save as new file" with `content_copy`
   icon). Spec §5.4 explicitly says `/fork` was REMOVED in spec 015 (per-chunk AAD binding
   prevents server-side ciphertext copy). **Decision: DO NOT ship this action** in this wave —
   it maps to a removed endpoint. The Figma frame is stale on this row. Log a Figma update
   task to remove the row OR re-spec it as a client-orchestrated re-upload via the KEEP_BOTH
   flow (see `docs/backend-api/10-conflict-resolution.md`).
4. **Figma vs Spec disagreement — `version-cell` (1535:8723) is mis-categorised.** Figma
   labels states "YOUR VERSION" / "SERVER VERSION" → this is a conflict-resolution side-by-side
   atom (spec §7), not a version-history atom (spec §5). The atom does NOT satisfy any AC-005
   acceptance row. **Decision (§5.3):** keep the atom in this wave for re-skin only (so the
   conflicts feature can adopt it later); make sure the existing Compose stub does not get
   accidentally consumed by `FileVersionsScreen`.
5. **Typography drift.** Figma uses JetBrains Mono for version numbers + timestamps + meta
   lines. Theme is Inter only. **Decision (§4):** keep Inter; log `DEVIATION:typography`. If
   product wants mono, escalate to a follow-up that ships JetBrains Mono as a second family.
6. **`PINNED + CURRENT` overlap edge.** §5.1 documents the visual rendering. Spec ERR-009
   confirms current-takes-precedence for delete blocking. Confirmed; not a Figma ask.
7. **AC-005-024 implementation hint — Delete-blocked-for-pinned UX.** Two acceptable UIs (see
   §5.2 hint). Recommendation: visible + disabled row with rationale. Confirm with product.
8. **`Versions` entry icon choice.** §7 proposes `Icons.Filled.History` (matches the
   `version-actions-sheet` Restore icon visually). Confirm with designer when Figma update
   lands.

---

## 12. Out-of-scope mirror (spec §5.1 confirmation)

Per spec §5.1, the following are explicitly OUT of scope. We have **confirmed by direct Figma
inspection** that no UI for these exists in the file:

| Out-of-scope item | Spec ref | Figma confirmation |
|---|---|---|
| Diff view between two versions (side-by-side, inline, char-level) | §5.1 | NOT PRESENT in `1819:11221`, `1819:11261`, or any sibling node. **Confirmed absent.** |
| Automatic merge of conflicting file contents | §5.1 | NOT PRESENT. The conflict-state row on `version-row` (1819:11220) is a **status indicator**, not a merge UI. **Confirmed absent.** |
| Side-by-side / picker comparison of YOUR vs SERVER version | §5.1 (out of scope here; spec §7 owns it) | `version-cell` (1535:8723) supports a picker, but is **NOT used** by AC-005 (see §5.3). The atom ships for spec §7 conflict-resolution, not for version-history browsing. |

OOS guards in AC-005 (OOS-001..004) accordingly:
- **OOS-001** — confirmed: no diff UI shipped or designed.
- **OOS-002** — confirmed: no auto-merge UI shipped or designed.
- **OOS-003** — `ViewCacheStore` (ADR-022) is a future eviction concern; not in scope for this
  cache.
- **OOS-004** — `/fork` endpoint UI ("Save as new file" — Figma 1819:11251) is **drawn in
  Figma** but **NOT shipped** per §11.3. The Phase 3 implementation must omit this row.

---

## 13. Phase 6 audit handoff

When the designer runs Mode B (Phase 6 audit) on the file-versioning implementation, the
artifacts to compare are:

1. **Figma vs running app — `FoldioVersionRow`** — fetch `1819:11221`, capture all 4 states
   side-by-side via screenshot test goldens (per `feedback_ds_component_previews_mandatory`),
   diff against Figma using `kmp-visual-comparison` Phase 4 (pixel diff).
2. **Figma vs running app — `FoldioVersionActionsSheet`** — fetch `1819:11261`, ensure the 5
   shipped actions match Figma 1-4 + 6 (skip 5 "Save as new file" per §11.3).
3. **Composed-only screen — `FileVersionsScreen`** — no Figma counterpart, so the audit gates
   on (a) `goldens:` block having entries for all 6 composed states (loading, loaded,
   offline-read-only, error-with-cache, error-no-cache, paginating); (b) the screen actually
   renders the AC-005 critical paths.
4. **`FoldioItemActionsSheet` Kind=File** — Figma `1122:1585` currently lacks the "Versions"
   row. The audit must mark this as a **REDUCED CONFIDENCE — Figma stale** finding per the
   designer agent rule, NOT a CRITICAL bug. The implementation matches the spec, not the
   stale Figma.

A `goldens:` block must be appended once Phase 3 has recorded the screenshot tests. Template:

```yaml
goldens:
  - state: "FoldioVersionRow / State=Default"
    figmaNode: "1819:11158"
    figmaScreenshot: "versioning/version-row-1819-11221.png"
    composeGolden: "androidApp/src/screenshotTestDebug/reference/.../FoldioVersionRowDefaultDarkPreview_..._<hash>_0.png"
  - state: "FoldioVersionRow / State=Current"
    figmaNode: "1819:11180"
    figmaScreenshot: "versioning/version-row-1819-11221.png"
    composeGolden: "androidApp/src/screenshotTestDebug/reference/.../FoldioVersionRowCurrentDarkPreview_..._<hash>_0.png"
  - state: "FoldioVersionRow / State=Pinned"
    figmaNode: "1819:11198"
    figmaScreenshot: "versioning/version-row-1819-11221.png"
    composeGolden: "androidApp/src/screenshotTestDebug/reference/.../FoldioVersionRowPinnedDarkPreview_..._<hash>_0.png"
  - state: "FoldioVersionRow / State=Conflict"
    figmaNode: "1819:11220"
    figmaScreenshot: "versioning/version-row-1819-11221.png"
    composeGolden: "androidApp/src/screenshotTestDebug/reference/.../FoldioVersionRowConflictDarkPreview_..._<hash>_0.png"
  - state: "FoldioVersionActionsSheet (canonical past-version, online)"
    figmaNode: "1819:11261"
    figmaScreenshot: "versioning/version-actions-sheet-1819-11261.png"
    composeGolden: "androidApp/src/screenshotTestDebug/reference/.../FoldioVersionActionsSheetDarkPreview_..._<hash>_0.png"
  - state: "FoldioVersionActionsSheet (offline — write actions disabled)"
    figmaNode: null  # composed-only — no Figma counterpart
    figmaScreenshot: null
    composeGolden: "androidApp/src/screenshotTestDebug/reference/.../FoldioVersionActionsSheetOfflineDarkPreview_..._<hash>_0.png"
    liveAdb: deferred  # no live screen consumer until presentation lands
  - state: "FoldioVersionCell / State=Default (YOUR VERSION)"
    figmaNode: "1535:8709"
    figmaScreenshot: "versioning/version-cell-1535-8723.png"
    composeGolden: "androidApp/src/screenshotTestDebug/reference/.../FoldioVersionCellDefaultDarkPreview_..._<hash>_0.png"
    liveAdb: "deferred — atom for spec §7 conflict-resolution; no consumer in AC-005"
  - state: "FoldioVersionCell / State=Selected (SERVER VERSION)"
    figmaNode: "1535:8716"
    figmaScreenshot: "versioning/version-cell-1535-8723.png"
    composeGolden: "androidApp/src/screenshotTestDebug/reference/.../FoldioVersionCellSelectedDarkPreview_..._<hash>_0.png"
    liveAdb: "deferred — atom for spec §7 conflict-resolution; no consumer in AC-005"
  # Composed-only screen — no Figma frame; Phase 6 audit gates on goldens existing.
  - state: "FileVersionsScreen — loading (first fetch)"
    figmaNode: null
    figmaScreenshot: null
    composeGolden: "androidApp/.../FileVersionsScreenLoadingDarkPreview_..._<hash>_0.png"
  - state: "FileVersionsScreen — loaded (3 rows)"
    figmaNode: null
    figmaScreenshot: null
    composeGolden: "androidApp/.../FileVersionsScreenLoadedDarkPreview_..._<hash>_0.png"
  - state: "FileVersionsScreen — offline read-only banner"
    figmaNode: null
    figmaScreenshot: null
    composeGolden: "androidApp/.../FileVersionsScreenOfflineDarkPreview_..._<hash>_0.png"
  - state: "FileVersionsScreen — error with cached rows"
    figmaNode: null
    figmaScreenshot: null
    composeGolden: "androidApp/.../FileVersionsScreenErrorBannerDarkPreview_..._<hash>_0.png"
  - state: "FileVersionsScreen — error no cache (empty-state Error)"
    figmaNode: null
    figmaScreenshot: null
    composeGolden: "androidApp/.../FileVersionsScreenErrorEmptyDarkPreview_..._<hash>_0.png"
  - state: "FileVersionsScreen — paginating (footer spinner)"
    figmaNode: null
    figmaScreenshot: null
    composeGolden: "androidApp/.../FileVersionsScreenPaginatingDarkPreview_..._<hash>_0.png"
  - state: "Bulk cleanup confirmation dialog"
    figmaNode: null
    figmaScreenshot: null
    composeGolden: "androidApp/.../FileVersionsScreenCleanupDialogDarkPreview_..._<hash>_0.png"
```

Goldens cited as `figmaNode: null` are **composed-only** — Phase 6 runs the Figma↔ADB pair
only when a Figma counterpart exists; for composed-only states the audit runs Golden↔ADB only
and flags "no Figma counterpart" in the report (not a CRITICAL finding).

---

## 14. Cache status footer

- **Cache regen date:** 2026-05-28 (post the 2026-05-07 revision marker)
- **Source frames re-verified:** `1819:11221`, `1819:11261`, `1535:8723`, `1150:2627`
- **Existing Compose stubs flagged for re-implementation:**
  `FoldioVersionComponents.kt::FoldioVersionRow` (drifts §4 / §5.1 token map);
  `FoldioVersionComponents.kt::FoldioVersionCell` (re-skin per §5.3);
  `FoldioVersionActionsSheet.kt` (extend with header/footer/action list per §5.2).
- **DS-section drift checks:** none flagged. The 3 atoms reuse `colorScheme.primary`,
  `colorScheme.extended.warning`, `colorScheme.surface`, `colorScheme.surfaceVariant`,
  `colorScheme.outline`, `colorScheme.error` — all already shipped per DS canonical (`813:158`).
- **Light theme:** not addressed (dark-only iteration).
