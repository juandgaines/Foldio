# DSM-004 PR1 — Code Review

**Reviewer:** code-reviewer  
**Branch:** `feature/dsm-home-cards`  
**Commit:** `93eafea`  
**Date:** 2026-05-12

---

## Status: PASS WITH ISSUES

One warning (Column variant missing `SyncStatusBadge` chip per Figma spec) and two notes. No critical issues block merge.

---

## Critical issues (MUST FIX before merge)

_None._

---

## Warnings (SHOULD FIX but non-blocking)

**[WARN-001]** `FoldioStorageCard.kt:335–351` — Column sync row uses a bare `Row(Icon + Text)` instead of the `SyncStatusBadge` chip atom.

The variant-matrix correction (`home-recon.md:279`) explicitly states:
> "Column variants use the `SyncStatusBadge` icon-only chip (20dp, see `794:966/975/1002`), Row variants use a custom 28dp rounded-14dp plate. Two distinct badge atoms."

The current Column implementation renders `Icon(size=16dp) + Text` in a `Row` with no backing chip/badge composable. That is the Row atom pattern (a small icon + label side-by-side), not the Column atom pattern (the `SyncStatusBadge` 20dp chip already in the DS — `FoldioSyncStatusBadge` or equivalent). If `SyncStatusBadge` doesn't exist yet as a standalone component, the pattern is still wrong: the Column Figma variants show a badge chip, not a flat icon+label pair.

**Fix:** Wire the Column sync row to the existing `SyncStatusBadge` DS component (or inline a `Box(20dp, rounded)` plate matching its shape) so it visually matches the `794:966/975/1002` Figma chip, not the Row plated badge.

---

**[WARN-002]** `FoldioStorageCard.kt:298–351` — Column variant donut diameter is `140.dp` but spec says `96dp`.

The variant-matrix correction (`home-recon.md:272`) defines Column dimensions as:
> "96dp Ø, single-tint (NOT multi-segment in Column variant)"

The `StorageCardColumn` passes `diameter = 140.dp` to `StorageDonut`. This is 46dp over-spec. The golden for Column was re-recorded against this code, so the golden captures the wrong dimension; designer's Figma audit will likely catch this, but it is a code bug.

**Fix:** Change `StorageCardColumn` to pass `diameter = 96.dp` and `stroke = 8.dp` (visually proportional) to `StorageDonut`.

---

## Notes (Consider)

**[NOTE-001]** `FoldioStorageCard.kt:198–223` — `SyncBlockRow` composable is not annotated with `@Composable` at the call site — it is a private `@Composable` function which is fine. No action needed; just documenting there's no `modifier: Modifier = Modifier` param on `SyncBlockRow`. Since it's private and callers pass nothing, this is acceptable per the pattern ("modifier first optional param" applies to public API).

**[NOTE-002]** `FoldioColors.kt:118–121` — The KDoc comment references Figma node `828:294` and `2235:13979`. The earlier version of `home-recon.md` used `933:224` / `2219:13482` before the variant-matrix correction identified those as sibling instance frames rather than masters. The corrected node IDs are `828:294` and `2235:13979`. The code comment now matches the corrected spec — **no change needed**. Calling this out because an earlier draft of the delta doc used the wrong IDs; the final code has the right ones.

---

## Per-checklist findings

### 1. Code-delta coverage — variant matrix rows → file:line

| Matrix row | Spec source | Code location | Status |
|---|---|---|---|
| Row/Synced — container `#151518`, 1dp border, 14dp radius, 14dp v/16dp h padding, 14dp gap | `home-recon.md:269` | `FoldioStorageCard.kt:143–149` | PASS |
| Row/Synced — 56dp donut, multi-segment by FileKind | `home-recon.md:269` | `FoldioStorageCard.kt:155–162` | PASS |
| Row/Synced — grayscale collapse in Offline | `home-recon.md:271` | `FoldioStorageCard.kt:385–388` (offline branch of `tintFor`) | PASS |
| Row/Synced — percent label inside donut, state-dependent tint | `home-recon.md:154` | `FoldioStorageCard.kt:163–167` | PASS |
| Row/Synced — 1dp×40dp vertical divider before sync block | `home-recon.md:149` | `FoldioStorageCard.kt:186–192` | PASS |
| Row/Synced — 28dp rounded-14dp plate + 16dp icon | `home-recon.md:156–157` | `FoldioStorageCard.kt:205–216` | PASS |
| Row/Synced — "All synced" string | `home-recon.md:159` | `strings.xml:264` + `FoldioStorageCard.kt:244` | PASS |
| Row/Syncing — "Syncing…" string | `home-recon.md:159` | `strings.xml:265` + `FoldioStorageCard.kt:251` | PASS |
| Row/Offline — "Offline" string | `home-recon.md:159` | `strings.xml:267` + `FoldioStorageCard.kt:258` | PASS |
| Row — sync badge plates `#0F2A1F`/`#1C2C4A`/`#25252B` as inline raw literals | `home-recon.md:157` | `FoldioStorageCard.kt:241,248,255` | PASS — isolated to `syncBlockTokens()`, not duplicated |
| Column/Synced — `#1b1b1f` container (`surfaceVariant`) | `home-recon.md:272` | `FoldioStorageCard.kt:273` — uses `MaterialTheme.colorScheme.surfaceVariant` (`#222228` dark, not `#1b1b1f`) | **DRIFT** — `surfaceVariant` dark is `#222228`, Figma Column container is `#1b1b1f`. Delta accepted in agent's reporting? Not documented as an accepted drift. Minor; designer audit will confirm. |
| Column/Synced — 16dp radius, 20dp padding | `home-recon.md:272` | `FoldioStorageCard.kt:298–301` — `RoundedCornerShape(16.dp)` + `padding(20.dp)` | PASS |
| Column/Synced — single-tint 96dp donut + center percent | `home-recon.md:277` | `FoldioStorageCard.kt:305–317` — diameter=140dp (FAIL — see WARN-002) | FAIL (see WARN-002) |
| Column/Syncing — "Syncing N items" count-bearing string | `home-recon.md:278` | `strings.xml:266` + `FoldioStorageCard.kt:283–287` | PASS |
| Column/Syncing — `syncingItemCount` parameter wired | `home-recon.md:333` | `FoldioStorageCard.kt:93,115–116,270` | PASS |
| Column sync badge — `SyncStatusBadge` chip atom, not Row plate | `home-recon.md:279` | `FoldioStorageCard.kt:335–351` — bare Icon+Text Row (FAIL — see WARN-001) | FAIL (see WARN-001) |
| `storage_used_of` → "%1$s of %2$s" (drops "used") | delta doc §2 | `strings.xml:228` | PASS |
| `StorageCardLayout.COLUMN` NOT marked `@Deprecated` (KDoc note only) | `home-recon.md:281` | `FoldioStorageCard.kt:61–67` — no `@Deprecated` annotation; KDoc comment present | PASS |

### 2. Token additions correct

| Token | Expected hex | Actual in code | Status |
|---|---|---|---|
| `surfaceElevated` | `#151518` | `FoldioColors.kt:142` → `Color(0xFF151518)` | PASS |
| `outlineSubtle` | `#2a2a30` | `FoldioColors.kt:143` → `Color(0xFF2A2A30)` | PASS |
| `fileKindImages` | `#facc15` | `FoldioColors.kt:144` → `Color(0xFFFACC15)` | PASS |
| `fileKindVideos` | `#ec4899` | `FoldioColors.kt:145` → `Color(0xFFEC4899)` | PASS |
| `fileKindDocuments` | `colorScheme.primary` reuse | `FoldioColors.kt:146` → `Color(0xFF4F8EF7)` (matches primary) | PASS |
| `fileKindAudio` | `#f87171` | `FoldioColors.kt:147` → `Color(0xFFF87171)` | PASS |
| `fileKindArchives` | `#f97316` | `FoldioColors.kt:148` → `Color(0xFFF97316)` | PASS |
| `fileKindOther` | `#9ca3af` | `FoldioColors.kt:149` → `Color(0xFF9CA3AF)` | PASS |
| `fileKindVersionHistory` | `#64748b` | `FoldioColors.kt:150` → `Color(0xFF64748B)` | PASS |
| `@Immutable` data class | required | `FoldioColors.kt:122` | PASS |
| Dark + light providers both populated | required (mirror per dark-only iteration) | `FoldioColors.kt:152–186` — `LightExtendedColors` and `DarkExtendedColors` both set identically | PASS |

Token count: 9 new tokens confirmed (2 structural + 7 fileKind). Matches spec.

### 3. Row variant correctness

| Property | Expected | Code | Status |
|---|---|---|---|
| Container | `#151518` via `extended.surfaceElevated` | `FoldioStorageCard.kt:132` | PASS |
| Border | 1dp `outlineSubtle` | `FoldioStorageCard.kt:146` | PASS |
| Radius | 14dp | `FoldioStorageCard.kt:144` | PASS |
| Padding | 14dp v / 16dp h | `FoldioStorageCard.kt:147` | PASS |
| Gap | 14dp via `spacedBy(14.dp)` | `FoldioStorageCard.kt:149` | PASS |
| Vertical divider | 1dp×40dp before sync block | `FoldioStorageCard.kt:186–192` | PASS |
| Donut size | 56dp | `FoldioStorageCard.kt:159` | PASS |
| Donut stroke | ~6dp | `FoldioStorageCard.kt:160` | PASS |
| Multi-segment by FileKind | canvas-arc with `StorageSegment` list | `FoldioStorageCard.kt:355–437` | PASS |
| Grayscale on Offline | collapse to `extended.offline` tint | `FoldioStorageCard.kt:385–388` | PASS |
| Plate badge 28dp rounded-14dp | `FoldioStorageCard.kt:205–209` | PASS |
| Icon 16dp inside plate | `FoldioStorageCard.kt:210–215` | PASS |
| "All synced" / "Syncing…" / "Offline" strings | `strings.xml:264–267` | PASS |
| Percent label inside donut | `FoldioStorageCard.kt:163–167` | PASS |
| Percent tint state-dependent | `FoldioStorageCard.kt:134–137` (`onSurface` / `onSurfaceVariant`) | PASS |

### 4. Column variant preservation

| Property | Expected | Code | Status |
|---|---|---|---|
| NOT `@Deprecated` compile-time | No annotation | `FoldioStorageCard.kt:61–67` | PASS |
| KDoc note about `[z-deprecated 2026-04-23]` | Acceptable comment | `FoldioStorageCard.kt:63–66` | PASS |
| Container | `#1b1b1f` per Figma Column | `FoldioStorageCard.kt:273` — uses `surfaceVariant` = `#222228` | UNDOCUMENTED DRIFT (minor) |
| Radius | 16dp | `FoldioStorageCard.kt:299` | PASS |
| Padding | 20dp | `FoldioStorageCard.kt:301` | PASS |
| Donut | 96dp single-tint with center percent | `FoldioStorageCard.kt:305–317` — diameter=140dp | FAIL (WARN-002) |
| `SyncStatusBadge` chip for sync badge | 20dp chip atom | `FoldioStorageCard.kt:335–351` — bare Row(Icon+Text) | FAIL (WARN-001) |
| `syncingItemCount` input | new param | `FoldioStorageCard.kt:93,115–116` | PASS |
| Count-bearing string | `ds_storage_card_sync_syncing_count` | `strings.xml:266` + `FoldioStorageCard.kt:283–287` | PASS |

### 5. `FoldioFileKind` enum

| Check | Expected | Code | Status |
|---|---|---|---|
| Top-level in `core/designsystem` | `core/designsystem/components/` | `FoldioFileKind.kt:1` — package `com.plcoding.foldio.core.designsystem.components` | PASS |
| IMAGES, VIDEOS, DOCUMENTS, AUDIO, ARCHIVES, OTHER, VERSION_HISTORY (full set) | 7 variants | `FoldioFileKind.kt:13–21` | PASS |
| No feature module imports | Clean | `FoldioFileKind.kt` — no feature imports | PASS |
| KDoc documenting reason for DS-level enum (separate from domain FileKind) | Present | `FoldioFileKind.kt:1–11` | PASS |

### 6. Accepted drift sanity-check

| Drift | Expected documentation | Status |
|---|---|---|
| Synced label uses `extended.success` (`#23C55E`) instead of Figma label `#3DD68C` | Inline comment at `FoldioStorageCard.kt:235–238` explaining `successBright` token avoided | PASS — rationale documented |
| Plate background colors as `Color(0xFF…)` literals scoped to `syncBlockTokens()` | Not duplicated elsewhere; verified by grep — only at lines 241, 248, 255 | PASS |
| Syncing label uses `colorScheme.primary` (~`#4F8EF7`) vs Figma `#4B8BF5` | Not documented inline, but delta doc §2 notes "~1% perceptual delta" acceptable | PASS — documented in delta doc |

### 7. Architecture compliance

| Check | Status |
|---|---|
| DS component in `core/designsystem` — no presentation imports | PASS |
| Stateless composable — no `remember {}` / `mutableStateOf` | PASS — grep confirmed zero internal state |
| `modifier: Modifier = Modifier` as first optional param on public `FoldioStorageCard` | PASS — `FoldioStorageCard.kt:91` |
| No backward-compat hacks | PASS |
| No platform-layer imports (`android.*`, `ios.*`, `ktor.*`) | PASS |

### 8. String resources

| Check | Status |
|---|---|
| All user-facing copy via `stringResource` | PASS — no hardcoded English strings in composable body |
| `storage_used_of` = "%1$s of %2$s" (dropped "used") | PASS — `strings.xml:228` |
| `ds_storage_card_sync_synced` = "All synced" | PASS — `strings.xml:264` |
| `ds_storage_card_sync_syncing` = "Syncing…" | PASS — `strings.xml:265` |
| `ds_storage_card_sync_syncing_count` = "Syncing %1$d items" | PASS — `strings.xml:266` |
| `ds_storage_card_sync_offline` = "Offline" | PASS — `strings.xml:267` |
| Placeholder convention — `%1$d` for int, `%1$s`/`%2$s` for strings | PASS |
| Old `ds_storage_card_sync_synced` consumer impact: only `FoldioStorageCard` uses it | `StorageIndicator` uses `storage_used_of` but not `ds_storage_card_sync_synced`. No other consumer affected. | PASS |

### 9. Goldens

| Golden | Expected | Status |
|---|---|---|
| Row 3-state stack (Synced/Syncing/Offline) | Single PNG covering all three Row variants | PASS — `FoldioStorageCardRowPreview_Storage card - row (Synced Syncing Offline)_8e5eaa94_0.png` present in reference dir |
| Column 3-state stack (Synced/Syncing/Offline) | Single PNG — replaces former single-Synced golden | PASS — `FoldioStorageCardColumnPreview_Storage card - column (Synced Syncing Offline)_df92499d_0.png` present |
| `StorageIndicator` re-record | Required because `storage_used_of` string changed | PASS — `StorageIndicatorPreview_Storage indicator - states_fbf2ba7a_0.png` and compact variant both present in reference dir |
| Total golden count | 2 new + 2 re-records = 4 | PASS |

Note: The Column golden captures `diameter=140dp` donut, which is wrong per WARN-002. After fixing WARN-002, the Column golden must be re-recorded again.

### 10. Hard rules

| Rule | Check | Status |
|---|---|---|
| Rule 9 — no new `DEV-NNN` entries | `docs/deviations/` contains only `DEV-R3-001` + wave-1 entries (pre-existing). No new DSM-004 deviation entries created. | PASS |
| Rule 10 — N/A (DSM, not Bugfix) | — | N/A |
| Rule 11 — no existing test modified | Grep of `*Test.kt` in diff scope — only `DesignSystemScreenshots.kt` (screenshotTest, not a `*Test.kt` file); no existing test file was modified, only the preview file extended. | PASS |

---

## Commendations

- The `syncBlockTokens()` private function is a clean decomposition: returning a typed `SyncBlockTokens` data class lets the `when` arm stay concise and avoids repetitive parameter lists.
- The `StorageSegmentDonut` fallback logic (empty segments → single-arc using `fallbackFraction`) gracefully handles the "no breakdown data yet" case without a visible blank donut — matches spec intent.
- The KDoc comment on `FoldioStorageCard` correctly cites both Figma node IDs and the DSM-004 update date, making the deprecation note on `COLUMN` discoverable.
- The `FoldioFileKind` KDoc explains why the DS-level enum is separate from the domain `FileKind` — prevents future attempts to merge the two.
- Both `LightExtendedColors` and `DarkExtendedColors` are populated with identical values and that is the explicitly documented approach for the dark-only iteration. Comment at line 117–121 documents the intent clearly.

---

## Fix-loop-1 re-verification (2026-05-13)

### Status: PASS (all prior issues closed)

### Item-by-item

- **WARN-001 — Column sync badge atom — CLOSED.**  
  `FoldioStorageCard.kt:344–347`: bare `Row(Icon+Text)` is gone. Column path now calls `SyncStatusIndicator(syncStatus = badgeStatus, modifier = Modifier.size(20.dp))` — the correct 20dp chip atom. `badgeStatus` is `ItemSyncStatus.SYNCED / SYNCING / UNAVAILABLE` mapped per sync state at lines 277–296. Row path (`SyncBlockRow` at line 197) is unchanged — still 28dp plate + 16dp icon.

- **WARN-002 — Column donut diameter — CLOSED.**  
  `FoldioStorageCard.kt:309`: `diameter = 96.dp`, `stroke = 10.dp`. Down from 140dp. Center percent text uses `MaterialTheme.typography.titleMedium` (line 319) — appropriate scale for a 96dp donut. Row donut at line 159 remains `56.dp` / `6.dp` — unchanged.

- **DRIFT — Column container hex — CLOSED.**  
  `FoldioStorageCard.kt:275`: `val container = Color(0xFF1B1B1F)`. Inline literal, Column path only. Documenting comment at lines 273–274 cites Figma `828:294` and uses the same scoping rationale as the Row plate backgrounds — pattern is consistent. Row container at line 132 still reads `extended.surfaceElevated` — unchanged.

- **Spillover fix (Column donut track color) — APPROVED.**  
  `FoldioStorageCard.kt:315`: `trackColor = MaterialTheme.colorScheme.extended.outlineSubtle`. Inline comment at lines 312–314 explains the rationale (container `#1B1B1F` vs `surface` `#1A1A1F` = invisible track; `outlineSubtle` `#2A2A30` gives the faint ring visible in Figma). Change is scoped entirely to the `StorageCardColumn` call site — `StorageCardRow` passes `segmentTrack = MaterialTheme.colorScheme.surface` at line 139, unchanged. No new token introduced.

### No regression in Row variants

Row golden filename and hash suffix `8e5eaa94` confirmed unchanged in `androidApp/src/screenshotTestDebug/reference/`. Column reference golden (`df92499d`) present — this was re-recorded after the 96dp fix, as required.

### Hard rules

- Rule 9 — no new `DEV-NNN` entries: `docs/deviations/` contains only pre-existing entries. PASS.
- Rule 11 — no existing `*Test.kt` modified: only `FoldioStorageCard.kt` and the Column reference golden changed. PASS.
