# DSM-004 — Home cards (Storage card update + Storage breakdown card)

**Status:** Phase 1 complete — ready for Phase 3.
**Track:** Design System Migration (`kmp-improvement-pipeline` Track B).
**Branch:** `feature/dsm-home-cards`.
**Source of truth for delta:** [`docs/design-cache/home-recon.md`](../design-cache/home-recon.md) § "## PR0 probe addendum" (2026-05-12).
**Resolves:** none (no existing DEV-NNN — this is preparatory DSM work for W4.5 Home).
**Date:** 2026-05-12.

This document is the DSM Phase 1 deliverable per `.claude/skills/kmp-improvement-pipeline/tracks.md` § Track B. The full per-token / per-component delta lives in `home-recon.md`; this file frames it in the DSM Phase 1 shape (variable deltas, binding changes, rollout, risks).

---

## 1. Variable value deltas

**New `FoldioColors.kt` `extended` tokens** (required by both PRs — shipped in PR1):

| Token | Hex | Used by |
|---|---|---|
| `surfaceElevated` | `#151518` | container of both cards (currently uses `surfaceVariant #222228`) |
| `fileKindImages` | `#facc15` | Storage card donut segment + breakdown LegendRow dot (Images) |
| `fileKindVideos` | `#ec4899` | …same (Videos) |
| `fileKindAudio` | `#f87171` | …same (Audio) |
| `fileKindArchives` | `#f97316` | …same (Archives) |
| `fileKindVersionHistory` | `#64748b` | breakdown footer LegendRow square + version-history accent |

**Already-existing tokens reused (no change):**
- `colorScheme.primary` → Documents (file kind)
- `colorScheme.onSurfaceVariant` → Other (file kind, fallback)
- `colorScheme.outline` / `outlineVariant` → 1dp `#2a2a30` border + 0.5dp divider
- `extended.success` / `extended.warning` / `extended.offline` (existing) — re-used by FoldioStorageCard sync states

**Container token decision:** `#151518` is darker than current `surfaceVariant` (`#222228`). Adding a new `surfaceElevated` token rather than remapping `surfaceVariant` (which would cascade across the DS — out of scope). Documented in home-recon § 8 risks.

---

## 2. DS component binding changes

### `FoldioStorageCard.kt` (PR1) — non-trivial DSM patch

Per home-recon.md PR0 addendum § 2 (delta table), the Row variant is rewritten. Highlights (full table in home-recon):

- **Container:** `surfaceVariant` → `extended.surfaceElevated` + 1dp `outlineVariant` border.
- **Layout:** padding 14dp v × 16dp h, gap 14dp, 1dp×40dp vertical divider before sync block, corner radius 14dp, donut 56dp.
- **Donut rendering:** single-tint → **multi-segment by `FileKind`** (canvas-arc rewrite). Offline = grayscale. New `breakdown: List<StorageSegment>` input.
- **Percent label inside donut** with state-dependent tint (`#f2f2f4` / `#7c7c84` for offline).
- **Plated sync badges:** 28dp rounded-14px plate + 16dp icon. Per-state plate + icon tints.
- **String updates:** "Synced" → "All synced", "Syncing" → "Syncing…", `storage_used_of` → terse "X of Y".
- **COLUMN variant:** `StorageCardLayout.COLUMN` marked `@Deprecated("Deprecated in Figma 2026-04-23; use Row + breakdown card composition instead.")`. No callers today — risk-free deprecation.
- **Figma source:** node `933:224`. Update KDoc reference.
- **Golden re-record** required (existing golden is stale).

### `FoldioStorageBreakdownCard.kt` (PR2) — new file

Per home-recon.md PR0 addendum § 4. New file at `composeApp/src/commonMain/kotlin/com/plcoding/foldio/core/designsystem/components/FoldioStorageBreakdownCard.kt`.

- Header (title "Storage breakdown" / subtitle "By file type") + 3×2 legend grid + 0.5dp `#2a2a30` divider + nullable version-history footer.
- Internal `LegendRow` sub-composable with `kind = Default | Empty | VersionHistory`.
- Consumer API:
  ```kotlin
  @Composable
  fun FoldioStorageBreakdownCard(
      breakdown: List<FoldioStorageBreakdownItem>,
      versionHistory: FoldioStorageBreakdownItem? = null,
      modifier: Modifier = Modifier,
  )

  data class FoldioStorageBreakdownItem(
      val kind: FileKind,
      val bytes: Long,
      val isEmpty: Boolean = false,
  )
  ```
- Uses PR1's new extended tokens.
- **Figma source:** node `2219:13482`.

---

## 3. Screen consumer inventory

**Direct consumers of `FoldioStorageCard` today:**
- None outside its own preview. Storage card is currently DS-only — Home is the planned first consumer (W4.5).

**Direct consumers of `FoldioStorageBreakdownCard` today:**
- None — net-new component. Home (W4.5) will be first consumer.

**Pre-existing violations to fix in passing:** None expected — neither component is consumed yet.

**Grep targets** (presentation-dev should grep before claiming "no consumers"):
- `FoldioStorageCard(` — should return zero call-sites outside `core/designsystem`
- `StorageCardLayout.COLUMN` — should return zero call-sites
- `colorScheme.surfaceVariant` in DS components — flag any other DS atoms using the old token (out of scope to fix, but document)

---

## 4. Figma-only overrides that MUST become code overrides

None. Both components are dark-only this iteration (`feedback_dark_only_this_iteration`). No light/dark contrast overrides apply.

---

## 5. Android drawable deltas

None. Both cards use Material Symbols (already shipped) + Canvas drawing primitives.

---

## 6. Test impact

- **Existing FoldioStorageCard golden** (if present at `composeApp/src/.../screenshotTest/...`) — will fail after PR1 due to multi-segment donut + plated badges. Re-record in same PR (`feedback_ds_component_previews_mandatory`).
- **New FoldioStorageBreakdownCard golden** required in PR2 — three variants minimum: full (with version-history footer), collapsed (no footer), with-empty-cells.
- **No existing tests modified** per hard rule 11 (DSM lockstep). Only the affected golden re-records, plus net-new previews/goldens.

---

## 7. Risk / rollout

**Per-PR risk:**

| PR | Risk | Mitigation |
|---|---|---|
| PR1 storage-card | Canvas multi-segment donut math (start-angles, sweep-angles per segment) | Unit-test the segment-fraction math if practical; otherwise rely on golden + designer audit |
| PR1 storage-card | Existing golden + preview may break review CI before re-record | Re-record in same commit |
| PR1 tokens | New `extended` field requires updating `FoldioColors.kt` data class + `LocalExtendedColors` provider | Standard pattern in this repo; low risk |
| PR2 breakdown | LegendRow sub-component variant switching (Default/Empty/VersionHistory) | Stateless `kind` param; figma-component-states pattern |
| PR2 breakdown | FileKind → icon + color lookup table | Centralize in a top-level `val` map; reuse FileKind enum from existing domain layer |
| Stack | PR2 rebases if PR1 changes during review | Don't open PR2 until PR1 has Phase 6 PASS |

**Rollout order:** Sequential. PR1 must land on `main` before PR2 opens (or stack PR2 on `feature/dsm-home-cards`-PR1 head and retarget after PR1 merges per `feedback_stacked_pr_base_deletion`).

**No other risk** — neither component is consumed today, so PR1's `surfaceVariant` → `surfaceElevated` swap has zero cascade.

---

## 8. Out of scope (explicit)

- **Quick actions row** (Home phone-frame composition) — NOT a DS component per home-recon § 5. Handled in W4.5 feature module work.
- **`FileTypeStyle.kt` palette reconciliation** — the existing per-extension palette and the new breakdown palette disagree (yellow Images vs current `primary`). Two-palette divergence is documented in home-recon § 8; reconciliation is a separate follow-up DSM, not part of DSM-004.
- **Light variants** — dark-only iteration. Light contrast overrides deferred.
- **Tablet/foldable variants of the breakdown card** — Figma master exposes only `Phone` variant today; designer flagged this for Phase 0c probe, not DSM-004.

---

## 9. Acceptance criteria (DSM Track B)

Per `tracks.md` § Track B acceptance shape, status must be **APPLIED** with:

- **Code delta coverage** — every row of home-recon's delta table mapped to a code change (file:line citation in Phase 7).
- **Visual audit** — designer Phase 6 confirms both Figma `933:224` and `2219:13482` match the running goldens within agreed pixel delta.
- **Figma-only contrast overrides** — N/A (dark-only).
- **No regression in existing ACs** — full `./gradlew :composeApp:allTests` green; sample re-verification of DSM-003 component ACs (since DSM-003 introduced the current DS shape).

---

## 10. Files touched (predicted — for review readiness)

PR1 (`FoldioStorageCard` patch):
- `composeApp/src/commonMain/kotlin/com/plcoding/foldio/core/designsystem/FoldioColors.kt` (+6 tokens to `extended` data class)
- `composeApp/src/commonMain/kotlin/com/plcoding/foldio/core/designsystem/components/FoldioStorageCard.kt` (rewrite Row, deprecate COLUMN, add `breakdown` input + canvas multi-segment)
- `composeApp/src/commonMain/composeResources/values/strings.xml` (or equivalent) — string updates for sync labels + bytes label
- Existing golden re-record in `composeApp/src/.../screenshotTest/.../FoldioStorageCard*.png`
- KDoc Figma node link update inside `FoldioStorageCard.kt`

PR2 (new `FoldioStorageBreakdownCard`):
- `composeApp/src/commonMain/kotlin/com/plcoding/foldio/core/designsystem/components/FoldioStorageBreakdownCard.kt` (new file)
- `composeApp/src/commonMain/composeResources/values/strings.xml` — "Storage breakdown" / "By file type" / per-FileKind labels if not already shared
- New goldens for the 3 visual variants
- KDoc Figma node link

---

## Phase 1 sign-off

This delta doc + `home-recon.md` constitute the full Phase 1 deliverable. Phase 2 is skipped per DSM Track B rules. Phase 3 unblocks: dispatch `presentation-dev` solo for PR1.
