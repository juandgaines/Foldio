# Design Cache: Offline / Download / Sync Badges + Offline Row Contrast (issue #197)

## Figma Source
- **File:** https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=1375-8169
- **Canonical component set:** `file-list-item · v2` — node `1375:8169`
- **Badge atom:** `sync-badge` — node `1001:472` (the code's stale KDoc reference `1001:472` is still the live badge node; the *consumer* set was renumbered to `1375:8169`)
- **Generated:** 2026-06-11
- **Cache Status:** FRESH (re-fetched live via Figma MCP 2026-06-11; supersedes any pre-2026-05-07 cache)
- **Theme:** DARK only (per current iteration `feedback_dark_only_this_iteration`)

> **Authoritative state model** (verbatim from the Figma component description, locked 2026-04-28 as `foldio-sync-state-model-2026-04-28`):
> The Sync property carries **three orthogonal concerns** in one slot. **Resolution priority when more than one is non-default: Activity → Freshness → Offline readiness.**
> - **ACTIVITY** (transient — takes priority over everything): Syncing, Uploading, UploadQueued, Downloading, DownloadQueued, DownloadFailed, Error, Conflict.
> - **FRESHNESS** (passive, vs. cloud): Synced (default), Stale (cloud has newer).
> - **OFFLINE READINESS** (pinned-for-offline): **Available** = pinned AND bytes downloaded; **Unavailable** = pinned AND bytes NOT yet downloaded. **Non-pinned files do NOT show any offline-readiness badge, regardless of cache state.**

---

## Provenance (Figma node → screenshot URL)
PNG bytes not landed on disk by the designer agent (`feedback_no_shell_curl_blocker`). A human/shell pass should `curl` these into `docs/design-cache/offline-sync-badges-screenshots/`. URLs are short-lived (~7 days).

| Cluster / state | Figma node | Screenshot URL |
|---|---|---|
| Full component set (all 79 symbols) | `1375:8169` | https://www.figma.com/api/mcp/asset/2898f550-6e85-44df-9eb7-e5a417a0f529 |
| File · Synced | `1004:484` | (inline render captured during fetch) |
| File · Available | `1004:494` | (inline render captured during fetch) |
| File · Unavailable | `1004:504` | (inline render captured during fetch) |
| File · Conflict (+Resolve pill) | `1308:7855` | (inline render captured during fetch) |
| File · Stale (`?` badge) | `1159:3105` | (inline render captured during fetch) |
| File · DownloadFailed (red badge) | `1165:3781` | (inline render captured during fetch) |
| Folder · Unavailable (dimmed) | `1326:7900` | (inline render captured during fetch) |
| Selection On / Unchecked | `1129:1624` / `1147:2580` | (inline render captured during fetch) |
| Drag pickup / drop-valid / drop-invalid | `1330:7872` / `1330:7884` / `1330:7890` | (inline render captured during fetch) |

---

## Design Tokens (hex → code token)
All colors are hardcoded hex on this component (no Figma variable bindings — `get_variable_defs` returns `{}` for every symbol). Map by closest existing code token:

| Figma hex | Meaning | Closest code token | Match? |
|---|---|---|---|
| `#23c55e` | success green (Synced, Available badge) | `extended.success` = `FoldioSuccess` `#23C55E` | EXACT |
| `#4f8ef7` | brand blue (Syncing/Uploading/Downloading + all *Queued) | `colorScheme.primary` = `FoldioPrimary` `#4F8EF7` | EXACT |
| `#6b7280` | offline gray (Unavailable badge) | `extended.offline` = `FoldioOffline` `#6B7280` | EXACT |
| `#f5a623` | amber (Conflict badge + Resolve pill) | `extended.warning` = `FoldioWarning` `#F5A623` | EXACT |
| `#ff5a5a` | red (Error + DownloadFailed badge + drop-invalid) | `colorScheme.error` = `FoldioError` `#F24D4D` | **DRIFT** — Figma uses `#FF5A5A`, code error token is `#F24D4D` |
| `#f2f2f7` | onSurface (row name, full contrast) | `colorScheme.onSurface` (dark) `#F2F2F7` | EXACT |
| `#8e8e9a` | onSurfaceVariant (metadata + dimmed name) | `colorScheme.onSurfaceVariant` (dark) `#8E8E9A` | EXACT |
| `#2a2a32` | outline / surfaceVariant edge (Stale badge bg) | `colorScheme.outline` (dark) `#2A2A32` | EXACT |
| `#1a1a1f` | row surface | `colorScheme.surface` (dark) `#1A1A1F` | EXACT |
| `#07132a` | selection-control check glyph (on blue fill) | none — near-black blue tint; use `onPrimary` or literal | minor |

**Token decision needed:** the Figma "red" for Error/DownloadFailed/drop-invalid is `#FF5A5A`, but `FoldioError`/`colorScheme.error` is `#F24D4D`. These are visibly close but not identical. Recommendation: keep using `colorScheme.error` in code (single source of truth, already WCAG-tuned) and treat `#FF5A5A` as a non-blocking deviation — OR retune `FoldioError` to `#FF5A5A` to match Figma exactly. **Product/design call.** (See Open Questions.)

---

## Badge geometry & placement (all states)
- **Badge size:** 20×20 dp rounded square, `rounded-[10px]` (10 dp corner). Inner glyph 12×12 dp, centered. (Stale `?` badge is the same 20×20 but text-filled, not icon-filled.)
- **Glyph family:** Material **Symbols** (the Figma uses `Material Symbols Outlined` for folder thumb + drop-invalid `do_not_disturb_on`; badge glyphs are filled SVG exports — `check_circle`, `cloud_done`, `cloud_off`, `cloud_sync`, `sync`, `upload`, `download`, `error`).
- **Placement:** trailing edge of the row, the **last** child before the kebab when ContextMenu=On (badge sits left of the kebab). Row is `flex gap-[12px]`, badge has `shrink-0`. Row height fixed 72 dp, padding `px-16 py-12`.
- **Code today:** `SyncStatusIndicator` renders a bare 16 dp `Icon` (no 20 dp rounded plate). **DRIFT** — Figma badge is a filled colored 20 dp rounded square with a 12 dp white/tinted glyph inside; code draws only a 16 dp tinted glyph on transparent. See reconciliation §Row treatment.

---

## FILE Sync states (12)

| # | State | Badge glyph | Badge fill (Figma hex → token) | Glyph color | Row name | Row metadata | Lifecycle |
|---|---|---|---|---|---|---|---|
| 1 | **Synced** | `check_circle` | `#23c55e` → `extended.success` | white | onSurface `#f2f2f7` | onSurfaceVariant | freshness (default) |
| 2 | **Available** | `cloud_done` | `#23c55e` → `extended.success` | white | onSurface | onSurfaceVariant | **download** (pinned + downloaded) |
| 3 | **Unavailable** | `cloud_off` | `#6b7280` → `extended.offline` | white | **DIMMED → onSurfaceVariant `#8e8e9a`** | onSurfaceVariant ("Not downloaded") | **download** (pinned, not downloaded) |
| 4 | **Syncing** | `sync` | `#4f8ef7` → `primary` | white | onSurface | onSurfaceVariant | sync/upload |
| 5 | **Uploading** | `upload` | `#4f8ef7` → `primary` | white | onSurface | onSurfaceVariant (progress) | **upload** |
| 6 | **UploadQueued** | `upload` (+ dashed/queued `bg` ring overlay) | `#4f8ef7` → `primary` | white | onSurface | onSurfaceVariant ("Queued to upload") | **upload** |
| 7 | **Error** | `error` | `#ff5a5a` → `error` (hex drift, see tokens) | white | onSurface | onSurfaceVariant | sync/upload |
| 8 | **Conflict** | `error` | `#f5a623` → `warning` | white | onSurface | **AMBER `#f5a623`** ("Conflict — resolve to continue") | sync/conflict |
| 9 | **Stale** | inline `?` char (NOT a glyph badge) | `#2a2a32` → `outline` plate | `?` in onSurfaceVariant `#8e8e9a`, Inter Semi Bold 11 dp | onSurface | onSurfaceVariant ("Status unavailable") | freshness |
| 10 | **Downloading** | `download` (+ progress `bg` ring) | `#4f8ef7` → `primary` | white | onSurface | onSurfaceVariant (e.g. "42%") | **download** |
| 11 | **DownloadFailed** | `download` (+ `bg` overlay paints RED) | renders **red `#ff5a5a`** (base class says `#4f8ef7` but the `bg` img layer overrides → red badge) → `error` | white | onSurface | onSurfaceVariant ("Download failed") | **download** |
| 12 | **DownloadQueued** | `download` (+ queued `bg` ring) | `#4f8ef7` → `primary` | white | onSurface | onSurfaceVariant ("Queued to download") | **download** |

### Notes on the file states
- **Conflict is NOT just a badge** — it adds a leading **"Resolve" action pill** before the badge: bg `rgba(245,166,35,0.1)`, 1 dp border `rgba(245,166,35,0.4)`, label "Resolve" in `#f5a623` Inter Medium 12 dp, `px-10 py-6` `rounded-[10px]`. Metadata line turns amber. (node `1308:7865/7866`.)
- **Stale** renders an **inline `?`** in an outline-colored plate, *not* via the sync-badge atom — matches the badge description note exactly. Distinct from any "?" code currently emits (code has no Stale state at all — see reconciliation).
- **UploadQueued / Downloading / DownloadQueued / DownloadFailed** all share the same 2-layer badge structure: a base blue plate + a `bg` overlay image (the queued-ring / progress-ring / failed-recolor) + the directional glyph at `left-4 top-4`. The overlay is what differentiates queued vs active vs failed. Code currently has NO progress ring — it draws a flat directional glyph only.

---

## FOLDER Sync states (7)
Folders expose a **7-state subset** — no Upload*/Download* (folders aren't a single transferable blob). The activity/freshness/offline-readiness model still applies, aggregated over contents.

| # | State | Badge | Badge fill → token | Folder glyph + name | Metadata | Notes |
|---|---|---|---|---|---|---|
| 1 | **Synced** | **NONE** (no badge) | — | `#f2f2f7` full | onSurfaceVariant | Folder Synced = clean default, **no badge drawn** (differs from file Synced which shows green check). node `1129:1587` |
| 2 | **Available** | `cloud_done` | `#23c55e` → success | full contrast | onSurfaceVariant | folder pinned + all contents downloaded |
| 3 | **Unavailable** | `cloud_off` | `#6b7280` → offline | **DIMMED**: folder glyph + name + meta all `#8e8e9a` | "Not downloaded" | full-row dim. node `1326:7900` |
| 4 | **Syncing** | `sync` | `#4f8ef7` → primary | full contrast | onSurfaceVariant | |
| 5 | **Error** | `error` | `#ff5a5a` → error | name full contrast; **metadata red `#ff5a5a`** ("N failed") | — | node `1326:7873` |
| 6 | **Conflict** | `error` | `#f5a623` → warning | name full; metadata amber | "Conflict…" | (Resolve pill applies on folders too where a conflict aggregates) |
| 7 | **Stale** | inline `?` | `#2a2a32` plate | full contrast | "Status unavailable" | same inline `?` treatment as file |

> **PartiallyOffline (`cloud_sync`)** is documented in the `sync-badge` atom description as **folder-only — subset of contents pinned** — BUT it is **NOT exposed on the `file-list-item · v2` folder variants** (the folder Sync axis only publishes the 7 states above; there is no PartiallyOffline symbol in node `1375:8169`). The glyph exists in the badge atom but has no consumer in the canonical row set. **Treat PartiallyOffline as a badge-atom-only state with no row variant** — see Open Questions / reconciliation for what to do with the code's `PARTIALLY_OFFLINE` enum value.

---

## Row treatment — offline contrast / dimming (the heart of #197)
Two distinct row-dimming rules, both driven by **offline readiness**, not by a global alpha:

1. **Unavailable** (file AND folder): the **leading text** dims. Name drops from onSurface `#f2f2f7` to onSurfaceVariant `#8e8e9a`; metadata already onSurfaceVariant. Folder glyph also drops to `#8e8e9a`. There is **no `alpha()` on the whole row** — the icon plate / badge keep full opacity; only the text + folder glyph recolor. This is a **token swap (onSurface → onSurfaceVariant)**, not an opacity multiplier.
2. **Available / Synced / all activity states:** name stays full-contrast onSurface; only metadata is the standard onSurfaceVariant.

So "offline contrast" = **Unavailable rows render their primary text at onSurfaceVariant** (the dimmed token), distinguishing "pinned but not yet here" from everything that is locally readable. This is the visual the issue calls "offline contrast on file rows."

**Drag-related dimming (separate axis):**
- **Pickup:** whole row `opacity: 0.6` + 1 dp `#4f8ef7` border + elevation drop-shadow.
- **DropInvalid:** name dims to `#8e8e9a`, metadata red, 2 dp `rgba(255,90,90,0.55)` border, `do_not_disturb_on` trailing glyph. (Code uses `0.85f` alpha for DropInvalid; Figma does NOT alpha the row — it recolors text + adds border. Minor drift.)

---

## Selection axis (on the same component)
| State | Row bg | Border | Selection control | Name color |
|---|---|---|---|---|
| **Off** | surface `#1a1a1f` | none | none | onSurface |
| **On (checked)** | `rgba(79,142,247,0.1)` (primary @10%) | 1.5 dp `rgba(79,142,247,0.35)` | 22 dp `#4f8ef7` rounded square (`rounded-[11px]`) with `check` glyph in `#07132a` | onSurface |
| **Unchecked** | surface `#1a1a1f` (unchanged) | none | 22 dp **empty** ring, 1.5 dp border `#8e8e9a`, `rounded-[11px]` | onSurface |

> **DRIFT vs code:** `FileItemRow` renders a stock M3 `Checkbox` (24 dp) and a `primaryContainer` row fill for checked. Figma uses a **custom 22 dp rounded-square selection control** (filled blue + check when checked; empty gray ring when unchecked) and a **translucent primary @10% fill with a 1.5 dp primary @35% border** — not `primaryContainer`. This is a visual deviation but **out of scope for #197** (badges + offline contrast). Flag for a follow-up DS pass, do not fix here.

## Drag axis (on the same component)
| State | Row bg | Border | Metadata | Extra |
|---|---|---|---|---|
| **none** | surface | none | normal | — |
| **pickup** | `rgba(79,142,247,0.04)` | 1 dp `#4f8ef7` | normal | `opacity:0.6` + drop-shadow `0 2 3 /.30, 0 16 18 /.55` |
| **drop-valid** | `rgba(79,142,247,0.08)` | 2 dp `#4f8ef7` | "Drop to move here" in `#4f8ef7` | — |
| **drop-invalid** | `rgba(255,90,90,0.06)` | 2 dp `rgba(255,90,90,0.55)` | "Can't move here" in `#ff5a5a` | name dimmed `#8e8e9a`; `do_not_disturb_on` 24 dp trailing in `#ff5a5a` |

Code's `FileItemRowDragState` (None/Pickup/DropValid/DropInvalid) matches the Figma drag axis 1:1. Borders/alpha roughly match; metadata-override + `do_not_disturb_on` glyph already supported via `dragOverrideMetadata`. In scope only insofar as drop-invalid reuses the red token — same `#FF5A5A` vs `#F24D4D` decision as badges.

---

# Reconciliation Audit (Figma vs current code)

Code read (all in `composeApp/src/commonMain/kotlin/com/plcoding/foldio/core/designsystem/components/`):
- `ItemSyncStatus.kt` — the per-item enum (12 values today)
- `SyncStatusIndicator.kt` — enum → (icon, tint, a11y) mapper, draws a bare 16 dp Icon
- `FoldioSyncStatusPill.kt` — ambient engine-wide pill (`sync.domain.SyncStatus`), unrelated to per-item badge
- `FileItemRow.kt` — row that hosts the badge via `syncStatus: ItemSyncStatus?`

## Mapping table: Figma Sync state → existing `ItemSyncStatus` enum

| Figma state | Code enum value | Status |
|---|---|---|
| Synced | `SYNCED` | OK (icon drift: code `Check`, Figma `check_circle`) |
| Available | `AVAILABLE` | OK semantics; **icon drift**: code `CloudQueue`, Figma `cloud_done`; **tint drift**: code uses `extended.success` ✔ (Figma green ✔) |
| Unavailable | `UNAVAILABLE` | OK; icon `CloudOff` ✔ ≈ `cloud_off`; tint `extended.offline` ✔ |
| Syncing | `SYNCING` | OK; icon `Sync` ✔; tint `primary` ✔ |
| Uploading | `UPLOADING` | OK; icon `Upload` ✔; tint `primary` ✔ |
| UploadQueued | `UPLOAD_QUEUED` | **icon drift**: code `ArrowUpward` @ offline tint; Figma `upload` @ primary + queued ring |
| Error | `ERROR` | OK; icon `ErrorOutline` ≈ `error`; **tint**: code `error` `#F24D4D` vs Figma `#FF5A5A` |
| Conflict | `CONFLICT` | partial — code icon `Warning` @ `warning` tint ✔ amber; **MISSING the leading "Resolve" pill + amber metadata** (row-level, not badge) |
| Stale | **(none)** | **MISSING enum value** — code has no Stale. Figma renders inline `?` on outline plate |
| Downloading | `DOWNLOADING` | OK; icon `Download` ✔; tint `primary` ✔; **missing progress ring** |
| DownloadFailed | `DOWNLOAD_FAILED` | **icon drift**: code `Refresh` @ `error`; Figma `download` @ red badge |
| DownloadQueued | `DOWNLOAD_QUEUED` | **icon drift**: code `ArrowDownward` @ offline tint; Figma `download` @ primary + queued ring |
| — (no Figma state) | `PARTIALLY_OFFLINE` | **OFF-SPEC on file rows** — Figma's PartiallyOffline (`cloud_sync`) is folder-only AND has no row variant in `1375:8169`. Code maps it `Cloud` @ `warning` — wrong glyph + wrong tint + wrong semantic |

## DRIFT summary — exact enum changes

The enum currently has **12 values** but they **don't line up 1:1 with Figma's 12 file states**, because it carries `PARTIALLY_OFFLINE` (off-spec for files) and **lacks `STALE`**.

### Required enum edits (`ItemSyncStatus.kt`)
1. **ADD `STALE`** — Figma file + folder both have a Stale state; code has none. This is the headline gap.
2. **`PARTIALLY_OFFLINE`** — two valid options, pick one (Open Question Q3):
   - **(A · recommended) Remove it** from `ItemSyncStatus`. It is folder-aggregate-only and the canonical row set never renders it on a file. If a folder-rollup "partially pinned" badge is ever needed, model it on the folder data path with its own `cloud_sync` rendering, not via this file-row enum.
   - **(B) Keep but re-scope** to folders only + re-map to `cloud_sync` glyph at `extended.offline`/`primary` tint, and guarantee callers never pass it for a file. Riskier (callers can still misuse).
3. Net result if (A): enum becomes the **exact 12 Figma file states**: `SYNCED, AVAILABLE, UNAVAILABLE, SYNCING, UPLOADING, UPLOAD_QUEUED, ERROR, CONFLICT, STALE, DOWNLOADING, DOWNLOAD_FAILED, DOWNLOAD_QUEUED`. Folders use the 7-value subset of the same enum (SYNCED→no badge, AVAILABLE, UNAVAILABLE, SYNCING, ERROR, CONFLICT, STALE).

### Required icon + token map (`SyncStatusIndicator.kt`)
Target mapping (Material Symbols names → nearest `Icons.*` until the Symbols set is wired; today the row uses `material-icons-*` so list the closest):

| Enum | Figma glyph | Badge fill token | Notes for impl |
|---|---|---|---|
| `SYNCED` | `check_circle` | `extended.success` | wrap glyph in a 20 dp success-filled plate; glyph tint = onSuccess/white. (file only — folders draw nothing) |
| `AVAILABLE` | `cloud_done` | `extended.success` | swap `CloudQueue` → a `cloud_done`-equivalent (`Icons.Default.CloudDone`) |
| `UNAVAILABLE` | `cloud_off` | `extended.offline` | + **dim row name to onSurfaceVariant** (row-level, in FileItemRow) |
| `SYNCING` | `sync` | `primary` | |
| `UPLOADING` | `upload` | `primary` | use `Icons.Default.Upload` ✔ |
| `UPLOAD_QUEUED` | `upload` + queued ring | `primary` | change from `ArrowUpward`/offline → `Upload`/primary; queued ring optional v1 |
| `ERROR` | `error` | `error` (`#FF5A5A` per Figma, see Q2) | `Icons.Default.Error` filled, not `ErrorOutline` |
| `CONFLICT` | `error` | `warning` | + Resolve pill + amber metadata handled in row, not badge |
| `STALE` | inline `?` | `outline` plate, `?` in onSurfaceVariant | NOT an Icon — render a 20 dp `outline` plate with a `?` Text (Inter SemiBold 11sp) |
| `DOWNLOADING` | `download` + progress ring | `primary` | `Icons.Default.Download` ✔ |
| `DOWNLOAD_FAILED` | `download` | `error` | change from `Refresh`/error glyph → `Download` glyph on red plate |
| `DOWNLOAD_QUEUED` | `download` + queued ring | `primary` | change from `ArrowDownward`/offline → `Download`/primary |

### Badge container drift (`SyncStatusIndicator.kt`)
Code draws a **bare 16 dp tinted glyph**. Figma draws a **20 dp rounded (10 dp) filled plate with a 12 dp glyph inside** (white/contrast glyph on the colored plate). To match Figma, `SyncStatusIndicator` should render `Box(20.dp, background = tint, shape = RoundedCornerShape(10.dp)) { Icon(12.dp, tint = onColor) }` instead of a flat 16 dp icon. **In scope for #197.**

### Row-level treatment that lives in `FileItemRow.kt`, not the badge
1. **Unavailable offline contrast:** when `syncStatus == UNAVAILABLE`, render the row name at `onSurfaceVariant` (and folder glyph at onSurfaceVariant), not onSurface. Currently no such branch exists.
2. **Conflict Resolve pill + amber metadata:** when `syncStatus == CONFLICT`, show a leading "Resolve" pill and tint metadata amber. Currently not implemented.
3. **Folder Synced = no badge:** `FileItemRow` must suppress the badge for a Synced folder (file Synced still shows the green check). Needs a Kind-aware branch (the row already knows file vs folder via the `icon` slot, but not declaratively — may need a `kind`/`isFolder` flag).

`FoldioSyncStatusPill.kt` is **out of scope** — it renders the engine-wide `sync.domain.SyncStatus` (CONNECTING/SYNCED/PAUSED/ERROR/OFFLINE) as an ambient pill, a different concept from the per-item badge. No #197 changes there. (Note: that pill's `PAUSED`/wifi states are correct for the engine and are NOT the off-spec values — the off-spec values are in `ItemSyncStatus`.)

---

## Download lifecycle vs Sync/Upload lifecycle (data-source routing)
Tells the dev which data feed drives each state:

**DOWNLOAD lifecycle** (driven by `DownloadState` / `OfflineAvailableItem` / pinned-for-offline pipeline):
- `AVAILABLE` — pinned AND bytes downloaded
- `UNAVAILABLE` — pinned AND bytes NOT downloaded
- `DOWNLOADING` — active download (carries progress %)
- `DOWNLOAD_QUEUED` — queued download
- `DOWNLOAD_FAILED` — download attempt failed

**SYNC / UPLOAD lifecycle** (driven by sync engine + upload Worker state):
- `SYNCED` — clean, in sync with cloud (freshness default)
- `STALE` — cloud has a newer version (freshness)
- `SYNCING` — generic sync in flight
- `UPLOADING` — active upload
- `UPLOAD_QUEUED` — queued upload
- `ERROR` — failed sync/upload
- `CONFLICT` — OCC conflict, needs resolution

The badge is a **projection of whichever lifecycle is active**, resolved by the priority **Activity → Freshness → Offline readiness**. Practically: a pinned file that is also mid-download shows `DOWNLOADING` (activity) not `UNAVAILABLE` (offline readiness); once bytes land it shows `AVAILABLE`; if cloud then changes it shows `STALE` (freshness) over `AVAILABLE`. The view-model must compute one `ItemSyncStatus` per item by walking activity → freshness → offline-readiness in that order.

---

## Grid card (#277-A — grid view badge + kebab parity)
Figma: grid **item** `2587:15136`, grid **folder** `2565:14418`. The grid tile
(`FoldioGridCard`, 170×170 dp) reaches list-view parity for the Sync axis +
overflow:

| Element | Placement | Token / spec | Notes |
|---|---|---|---|
| **Sync badge** | top-right corner of the card | same 20 dp filled-plate `SyncStatusIndicator` as the list row | `Box.align(TopEnd).padding(2.dp)` |
| **Kebab (⋮)** | bottom-right corner | `MoreVert` 18 dp glyph in `onSurfaceVariant`, 28 dp `IconButton` | only drawn when `onOverflowClick != null` |
| **Selection check** | top-left, overlapping icon | 20 dp `primary` circle + `Check` glyph | unchanged from prior grid scope |

Badge state semantics are identical to the list row:
- **Folder-Synced draws NO badge** (`isFolder && syncStatus == SYNCED → null`) —
  same suppression as `FileItemRow`. A Synced **file** shows the green
  `check_circle`.
- Every other state renders the same badge the list row would.

API (mirrors `FileItemRow`): `FoldioGridCard` gains `syncStatus: ItemSyncStatus?`,
`isFolder: Boolean`, and `onOverflowClick: (() -> Unit)?`. The `FileBrowserScreen`
grid call site feeds the **same** `syncStatusByItemId` map (via the shared
`resolveRowSyncStatus` offline-unreachable resolver) and the **same**
`OnItemOverflowClick` handler the list rows use. Home/Recents have no grid mode,
so the grid wiring is FileBrowser-only.

> Figma insets for the badge/kebab corners were taken from the list-row badge
> tokens (20 dp plate) + standard corner insets (`padding(2.dp)` badge,
> bottom-right `IconButton`); the two grid nodes above were not re-fetched live
> (no MCP call needed — the badge atom is shared with the list row).

---

## #277-B badge-state semantics (facet wiring)
| # | Rule | Status | Source |
|---|---|---|---|
| 1 | Offline + not pinned/cached → **UNAVAILABLE** | **DONE** | `resolveItemSyncStatus(isOfflineUnreachable=…)` + per-row `resolveRowSyncStatus(isOffline, isDownloaded)` |
| 2 | New-version upload of an existing/cached file → **SYNCING** | **GAP** | no observable per-`fileId` upload feed (see below) — `TODO(#277-B items 2 & 3)` in `FileBrowserViewModel.observeDownloadedFiles` |
| 3 | Failed **download** → DOWNLOAD_FAILED (done); failed **upload** of an existing file → ERROR | **PARTIAL** | download half wired via `toDownloadFacet`; upload half blocked by same gap as item 2 |
| 4 | Existing file in conflict → **CONFLICT** | **DONE** | `ConflictRepository.observeConflicts()` → `ItemSyncFacet.CONFLICT` (Files/Home/Recents) |

**Items 2 & 3 (upload-side) gap:** the only observable upload feeds
(`UploadProgressObserver.observeActivity()` / `observe()` / `UploadTerminalEvent`)
are keyed by `uploadId` + `displayName` and carry **no `fileId`**. The only place
holding the `fileId`↔`baseVersionId` linkage that distinguishes a brand-new-file
upload from a new-version upload — `PendingUpload` via `PendingUploadQuery` —
exposes only non-reactive `suspend` lookups. A displayName-based join would be
unreliable (two files can share a name), so these two facets are intentionally
left at `NONE` until a durable `Flow<List<PendingUpload>>` (keyed by `fileId`,
carrying `baseVersionId` + activity status) lands. **Needs a shared-dev domain
addition** to the upload feature.

---

## Open Questions (need product/design decision)
- **Q1 — `STALE` confirmed in scope?** It's a genuine Figma state missing from code. Adding it is the cleanest fix, but it needs a freshness signal from the sync engine (cloud-version-newer). Confirm the engine exposes "stale" before the dev wires it; otherwise the enum value lands but is never emitted (acceptable as forward-compat, flag it).
- **Q2 — Error/DownloadFailed red:** Figma `#FF5A5A` vs code `colorScheme.error` `#F24D4D`. Keep code token (recommended) or retune `FoldioError` to `#FF5A5A`? Pure design call; not blocking #197.
- **Q3 — `PARTIALLY_OFFLINE` disposition:** remove (recommended, option A) vs re-scope to folder-only (option B). Figma has the `cloud_sync` glyph in the badge atom but **no row variant** in the canonical set, so there is no pixel target to audit against today. Removing avoids a value with no Figma backing.
- **Q4 — Selection-control + checked-row fill drift** (custom 22 dp control + primary@10% fill vs M3 Checkbox + primaryContainer). Out of scope for #197 — confirm it should be a separate DS follow-up, not bundled here.
- **Q5 — Badge plate:** confirm `SyncStatusIndicator` should grow from a 16 dp flat glyph to the 20 dp filled rounded plate (matches Figma; changes every existing row's trailing visual). In scope, but it's a visible change to all rows — confirm appetite.
