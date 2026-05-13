---
name: project-home-recon-2026-05-12
description: W4.5 Home Phase 0a recon + PR0 probe complete; storage-card needs DSM patch (933:224), new FoldioStorageBreakdownCard (2219:13482), quick actions row is screen-level not DS
metadata:
  type: project
---

W4.5 Home dashboard reconnaissance + PR0 probe complete 2026-05-12. Recon + addendum at `docs/design-cache/home-recon.md`. Full design cache (`home.md`) NOT written yet — blocked on PR1+PR2 DS work.

**Corrected findings after user supplied DS node IDs (initial recon was wrong: had assumed `FoldioStorageCard.kt` was complete and that breakdown could be Option-A extension):**
- `933:224` = updated DS `storage-card` master (Row only — Column is DEPRECATED as of 2026-04-23 per Figma `[z-deprecated 2026-04-23]` tag on `2232:13967/13990/14013`). Requires non-trivial DSM patch (~200–250 LOC): new container token `#151518`, 1dp border `#2a2a30`, 14dp radius/padding, **multi-segment donut by FileKind breakdown** (was single tint), plated 28dp sync badges, updated strings ("All synced" / "Syncing…"), 56dp donut (down from 72dp).
- `2219:13482` = NEW DS `storage-breakdown-card` (sibling, NOT a slot on storage-card — **Option B confirmed by Figma structure**). 362×207dp Phone variant; internal frame `2206:13392`. Three `LegendRow` kinds (`2205:13402` master): Default / Empty / VersionHistory. Footer row separated by 0.5dp divider.
- Quick actions row is NOT a published DS component (verified via `search_design_system` — only Apple HIG hits). It's a screen-level composition for `feature/home/presentation/components/`, can compose existing `FoldioButton`.

**Required new `extended` tokens** (cannot reuse existing — colors don't match): `fileKindImages` (yellow `#facc15`), `fileKindVideos` (magenta `#ec4899`), `fileKindDocuments` (`#4f8ef7` — already exists as `primary`), `fileKindAudio` (pink-red `#f87171`), `fileKindArchives` (orange `#f97316`), `fileKindVersionHistory` (slate `#64748b`), plus `surfaceElevated` (`#151518`). `FileTypeStyle.kt` palette and new breakdown palette diverge — treat as two token families; reconcile in follow-up DSM if needed.

**Revised build order:**
1. PR1 (stacked) — DSM patch to `FoldioStorageCard.kt` + add new `extended` tokens to `FoldioColors.kt`.
2. PR2 (stacked on PR1) — new `FoldioStorageBreakdownCard.kt` consuming the tokens introduced in PR1.
3. PR3 — Phase 0c full `home.md` design cache; also drills Quick actions row + Live activity tile + bottom-nav icon (still need Home phone-frame node ID).
4. PR4+ — W4.5 feature module; Quick actions row lives in feature module, not DS.

**Blockers / open items:**
- Quick actions row exact composition still requires drilling the populated Home phone-frame node ID (Phase 0c).
- Live activity tile placement on Home — still unconfirmed; likely existing `FoldioSyncStatusPill` / `FoldioOperationsPill` composition.
- Tablet/Foldable variants of `2219:13482` not yet drawn in Figma; flag for designer follow-up before Phase 0c.

Related: [[project_design_system_cache]], [[feedback_ds_component_previews_mandatory]], [[feedback_dark_only_this_iteration]], [[feedback_section_metadata_too_large]].
