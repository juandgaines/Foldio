---
name: project-home-recon-2026-05-12
description: W4.5 Home Phase 0a recon + PR0 probe complete; storage-card 828:294 (6 variants Row|Col x 3 sync), breakdown-card 2235:13979 (3 layouts Phone|Tablet|PhoneLandscape, no sync axis)
metadata:
  type: project
---

W4.5 Home dashboard reconnaissance + PR0 probe + variant-matrix correction complete 2026-05-12. Recon + 2 addenda at `docs/design-cache/home-recon.md`. Full design cache (`home.md`) NOT written yet — blocked on PR1+PR2 DS work.

**Canonical DS masters (re-confirmed against user URLs 2026-05-12):**
- `828:294` = `FoldioStorageCard` master — **6 variants** = `Layout = Row | Column` × `Sync = Synced | Syncing | Offline`. Column inner frames tagged `[z-deprecated 2026-04-23]` in their NAMES but **still active variants** on the public master. Do NOT drop Column from the Kotlin API — keep both `ROW` and `COLUMN` enum values; only add a KDoc note about the deprecation tag for future migration. Row variants use new multi-segment donut + `#151518` container + 14dp radius + 28dp plated badges. Column variants keep old single-tint donut + `#1b1b1f` container + 16dp radius + 96dp ring + center-text + 20dp `SyncStatusBadge` chip. Column/Syncing copy is **"Syncing 3 items"** (count) while Row/Syncing is **"Syncing…"** (ellipsis) — needs distinct string resources.
- `2235:13979` = `FoldioStorageBreakdownCard` master — **3 variants** = `Layout = Phone | Tablet | PhoneLandscape`. **No sync axis** (breakdown card carries no sync state; sync lives on the sibling storage-card). Phone = 362×207 (2-col grid). Tablet = 488×203 (2-col flex grid, equal cols). PhoneLandscape = 260×277 (1-col list, header collapses to inline stack). All three share `LegendRow` sub-component with `kind = Default | Empty | VersionHistory`.

**Earlier 933:224 / 2219:13482 readings were SIBLING INSTANCE FRAMES, not the masters.** The canonical masters are `828:294` and `2235:13979` per CLAUDE.md and the user's URLs. The sibling instances only expose a subset of the variants.

**Kotlin API to ship:**
```kotlin
// PR1 — keep both layouts; do NOT @Deprecated COLUMN
enum class StorageCardLayout { ROW, COLUMN }
enum class SyncCardState { SYNCED, SYNCING, OFFLINE }

// PR2 — three layouts mirroring the breakdown master
enum class StorageBreakdownLayout { PHONE, TABLET, PHONE_LANDSCAPE }
```

**Required new `extended` tokens:** `surfaceElevatedDark` (#151518), `outlineSubtle` (#2a2a30), + 7 file-kind tokens (`fileKindImages` yellow, `fileKindVideos` magenta, `fileKindDocuments` blue/primary, `fileKindAudio` pink-red, `fileKindArchives` orange, `fileKindOther` gray, `fileKindVersionHistory` slate). Shared between storage-card donut segments AND breakdown row dots — one source of truth.

**Revised PR estimates (up from earlier numbers):**
- PR1 (`FoldioStorageCard` matrix) — ~320–380 LOC, 6 goldens. Two distinct render paths (Row multi-segment vs Column single-tint) sharing one enum API.
- PR2 (`FoldioStorageBreakdownCard` matrix) — ~260–300 LOC, 3–6 goldens. Three render paths (2-col grid / 2-col flex / 1-col list).

**Open items (Phase 0c):** Quick actions row composition, Live activity tile placement, bottom-nav Home icon — all still need the Home phone-frame node ID drill.

Related: [[project_design_system_cache]], [[feedback_ds_component_previews_mandatory]], [[feedback_dark_only_this_iteration]], [[feedback_section_metadata_too_large]].
