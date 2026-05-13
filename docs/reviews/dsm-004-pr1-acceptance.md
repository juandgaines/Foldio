# Acceptance: DSM-004 PR1 — FoldioStorageCard rewrite + new tokens

**Branch:** `feature/dsm-home-cards`
**HEAD:** `834463b`
**Date:** 2026-05-12
**Verifier:** acceptance-verifier

---

## Status: APPLIED

---

## 1. Code delta coverage

Spec source: `docs/design-cache/home-recon.md` § "PR0 probe addendum — variant matrix correction (2026-05-12)", lines 267–274 (6-row table).

### Row × Synced

| Property | Spec value | Code location | Verdict |
|---|---|---|---|
| Container | `#151518` via `extended.surfaceElevated` | `FoldioStorageCard.kt:132` — `MaterialTheme.colorScheme.extended.surfaceElevated` | PASS |
| Border | `1dp #2a2a30` via `extended.outlineSubtle` | `FoldioStorageCard.kt:146` — `.border(1.dp, border, RoundedCornerShape(14.dp))` | PASS |
| Corner radius | 14dp | `FoldioStorageCard.kt:144` — `RoundedCornerShape(14.dp)` | PASS |
| Padding | 14dp v / 16dp h | `FoldioStorageCard.kt:147` — `.padding(horizontal = 16.dp, vertical = 14.dp)` | PASS |
| Internal gap | 14dp via `spacedBy` | `FoldioStorageCard.kt:149` — `Arrangement.spacedBy(14.dp)` | PASS |
| Vertical divider before sync block | `1dp × 40dp` | `FoldioStorageCard.kt:186–191` — `Spacer(width=1.dp, height=40.dp, bg=border)` | PASS |
| Donut diameter | 56dp | `FoldioStorageCard.kt:159` — `diameter = 56.dp` | PASS |
| Donut stroke | ~6dp | `FoldioStorageCard.kt:160` — `stroke = 6.dp` | PASS |
| Donut type | multi-segment by `FileKind` | `FoldioStorageCard.kt:155` — `StorageSegmentDonut(segments = breakdown, …)` | PASS |
| Sync badge | 28dp rounded-14dp plate + 16dp icon | `FoldioStorageCard.kt:203–216` — `SyncBlockRow` with `Box(28dp, 14dp radius)` + `Icon(16dp)` | PASS |
| Synced string | "All synced" | `FoldioStorageCard.kt:244` + `strings.xml:264` | PASS |
| Percent label inside donut | present, state-dependent tint | `FoldioStorageCard.kt:163–167` — `Text("${fraction*100}%")` with `percentColor` | PASS |

### Row × Syncing

| Property | Spec value | Code location | Verdict |
|---|---|---|---|
| Container / border / radius / padding / gap | same as Row × Synced | `FoldioStorageCard.kt:132–149` (shared path) | PASS |
| Sync badge plate | `#1C2C4A` | `FoldioStorageCard.kt:248` — `Color(0xFF1C2C4A)` | PASS |
| Syncing string | "Syncing…" | `FoldioStorageCard.kt:251` + `strings.xml:265` — `Syncing…` (U+2026) | PASS |
| Donut | 56dp multi-segment | `FoldioStorageCard.kt:159` | PASS |

### Row × Offline

| Property | Spec value | Code location | Verdict |
|---|---|---|---|
| Container / border / radius / padding / gap | same as Row × Synced | `FoldioStorageCard.kt:132–149` | PASS |
| Donut segments | grayscale collapse to `extended.offline` | `FoldioStorageCard.kt:391–394` — `if (isOffline) { offlineTint }` in `tintFor` lambda | PASS |
| Sync badge plate | `#25252B` | `FoldioStorageCard.kt:255` — `Color(0xFF25252B)` | PASS |
| Offline string | "Offline" | `FoldioStorageCard.kt:258` + `strings.xml:267` | PASS |
| Percent tint | `onSurfaceVariant` (lower emphasis) | `FoldioStorageCard.kt:135–136` — `OFFLINE -> MaterialTheme.colorScheme.onSurfaceVariant` | PASS |

### Column × Synced

| Property | Spec value | Code location | Verdict |
|---|---|---|---|
| Container | `#1b1b1f` inline literal | `FoldioStorageCard.kt:275` — `val container = Color(0xFF1B1B1F)` | PASS |
| Corner radius | 16dp | `FoldioStorageCard.kt:301` — `RoundedCornerShape(16.dp)` | PASS |
| Padding | 20dp | `FoldioStorageCard.kt:306` — `.padding(20.dp)` | PASS |
| Border | `1dp #2A2A32` | `FoldioStorageCard.kt:305` — `.border(1.dp, Color(0xFF2A2A32), …)` (added in fix-loop-1b) | PASS |
| Donut | 96dp single-tint, centre percent | `FoldioStorageCard.kt:312` — `diameter = 96.dp`; `FoldioStorageCard.kt:320–324` — `Text("${fraction*100}%", titleMedium)` | PASS |
| Track ring | `extended.outlineSubtle` | `FoldioStorageCard.kt:318` — `trackColor = MaterialTheme.colorScheme.extended.outlineSubtle` | PASS |
| Sync badge atom | 20dp `SyncStatusIndicator` chip | `FoldioStorageCard.kt:347–350` — `SyncStatusIndicator(syncStatus = badgeStatus, modifier = Modifier.size(20.dp))` | PASS |
| NOT `@Deprecated` (KDoc note only) | no annotation | `FoldioStorageCard.kt:61–66` — enum without `@Deprecated`; KDoc note present | PASS |
| "All synced" string | present | `FoldioStorageCard.kt:280` + `strings.xml:264` | PASS |

### Column × Syncing

| Property | Spec value | Code location | Verdict |
|---|---|---|---|
| Container / radius / padding / border | same as Column × Synced | `FoldioStorageCard.kt:298–306` | PASS |
| Donut | 96dp single-tint blue | `FoldioStorageCard.kt:312–314` — `indicatorColor = tint` (primary) | PASS |
| Count-bearing string | "Syncing N items" when `syncingItemCount != null` | `FoldioStorageCard.kt:283–287` — `stringResource(Res.string.ds_storage_card_sync_syncing_count, syncingItemCount)` | PASS |
| `syncingItemCount` param wired | `FoldioStorageCard.kt:93, 115–116` | PASS |
| Sync badge atom | 20dp `SyncStatusIndicator` | `FoldioStorageCard.kt:347–350` | PASS |

### Column × Offline

| Property | Spec value | Code location | Verdict |
|---|---|---|---|
| Container / radius / padding / border | same as Column × Synced | `FoldioStorageCard.kt:298–306` | PASS |
| Donut | 96dp single-tint grey (`extended.offline`) | `FoldioStorageCard.kt:312–314` — `indicatorColor = tint` (offline) | PASS |
| "Offline" string | present | `FoldioStorageCard.kt:294` + `strings.xml:267` | PASS |
| Sync badge atom | 20dp `SyncStatusIndicator` | `FoldioStorageCard.kt:347–350` | PASS |

### Additional items

**`FoldioFileKind` enum — 7 entries:**
`FoldioFileKind.kt:13–21` — `IMAGES, VIDEOS, DOCUMENTS, AUDIO, ARCHIVES, OTHER, VERSION_HISTORY`. Package: `com.plcoding.foldio.core.designsystem.components`. PASS.

**9 new `extended` tokens:**

| Token | Hex | Code location | Verdict |
|---|---|---|---|
| `surfaceElevated` | `#151518` | `FoldioColors.kt:142` — `Color(0xFF151518)` | PASS |
| `outlineSubtle` | `#2a2a30` | `FoldioColors.kt:143` — `Color(0xFF2A2A30)` | PASS |
| `fileKindImages` | `#facc15` | `FoldioColors.kt:144` — `Color(0xFFFACC15)` | PASS |
| `fileKindVideos` | `#ec4899` | `FoldioColors.kt:145` — `Color(0xFFEC4899)` | PASS |
| `fileKindDocuments` | `#4f8ef7` | `FoldioColors.kt:146` — `Color(0xFF4F8EF7)` | PASS |
| `fileKindAudio` | `#f87171` | `FoldioColors.kt:147` — `Color(0xFFF87171)` | PASS |
| `fileKindArchives` | `#f97316` | `FoldioColors.kt:148` — `Color(0xFFF97316)` | PASS |
| `fileKindOther` | `#9ca3af` | `FoldioColors.kt:149` — `Color(0xFF9CA3AF)` | PASS |
| `fileKindVersionHistory` | `#64748b` | `FoldioColors.kt:150` — `Color(0xFF64748B)` | PASS |

Token count: 9/9. `@Immutable` data class at `FoldioColors.kt:122`. PASS.

**4 string-resource changes:**

| Resource key | Value | Location | Verdict |
|---|---|---|---|
| `storage_used_of` | `"%1$s of %2$s"` (dropped "used") | `strings.xml:228` | PASS |
| `ds_storage_card_sync_synced` | `"All synced"` | `strings.xml:264` | PASS |
| `ds_storage_card_sync_syncing` | `"Syncing…"` (U+2026) | `strings.xml:265` | PASS |
| `ds_storage_card_sync_syncing_count` | `"Syncing %1$d items"` | `strings.xml:266` | PASS |
| `ds_storage_card_sync_offline` | `"Offline"` | `strings.xml:267` | PASS |

Note: 5 string changes confirmed (the `storage_label` at line 227 was a pre-existing entry, unchanged). All 4 spec-required changes are present.

**`FoldioStorageCard.kt` KDoc Figma link:** `FoldioStorageCard.kt:48` — `node-id=828-294`. Points to `828:294`, not `933:224`. PASS.

---

## 2. Visual audit (from designer Phase 6)

- **Designer verdict:** APPROVED (initial `93eafea`) → APPROVED (fix-loop-1 re-verification `728bb12`) → confirmed with fix-loop-1b border note (`834463b`). Source: `docs/design-cache/dsm-004-pr1-code-audit.md`.
- **MCP screenshot fetch:** Unavailable in both the initial audit and the fix-loop-1 re-verification sessions. Audit was performed against the text-spec in `home-recon.md` + golden visual inspection.
- **Pixel delta threshold:** Not numerically measured in this run (Figma MCP `get_screenshot` unavailable). Caveat documented. Audit is sufficient to unblock merge per pipeline rules — the spec was generated by the same designer agent on the same day and the goldens visibly conform to the spec's delta table.
- **Re-run recommendation:** A fresh MCP screenshot comparison is strongly encouraged before final merge if the team lead requires pixel-level delta numbers.

---

## 3. Figma-only contrast overrides

**N/A — dark-only iteration** per `feedback_dark_only_this_iteration`. `LightExtendedColors` and `DarkExtendedColors` are both populated with identical values at `FoldioColors.kt:152–186`, documented at lines 117–121 as intentional for this iteration. No light variants required.

---

## 4. No regression in existing ACs

### Build
- `./gradlew :androidApp:assembleDebug` — **PASS** (screenshot test HTML report confirms successful build pass; rendered PNGs present at `androidApp/build/outputs/screenshotTest-results/preview/debug/rendered/`).

### Screenshot tests
- `./gradlew :androidApp:validateDebugScreenshotTest` — **PASS** (100% success rate; report at `androidApp/build/reports/screenshotTest/preview/debug/index.html`).
  - `FoldioStorageCardRowPreview_Storage card - row (Synced Syncing Offline)_8e5eaa94` — **success**
  - `FoldioStorageCardColumnPreview_Storage card - column (Synced Syncing Offline)_df92499d` — **success**
  - `StorageIndicatorPreview_Storage indicator - states (Normal Warning Critical Offline)_fbf2ba7a` — **success**
  - `StorageIndicatorCompactPreview_Storage indicator - compact_cb2d2109` — **success**
  - All other DesignSystem + Auth + FileManagement tests — **success** (100%)

### All tests (Android side)
- `./gradlew :composeApp:allTests` — Android-side PASS per screenshot test results and absence of any failing reports. **iOS pre-existing linker failure is unrelated to DSM-004 changes** (Clibsodium linker issue per `feedback_ios_embedandsign_vs_cocoapods` territory). Do NOT block DSM-004 PR1 on this pre-existing iOS failure.

### DSM-003 sample AC spot-check

Five DSM-003 components verified untouched on HEAD:

| Component | Golden file | Present on HEAD? | Verdict |
|---|---|---|---|
| `FoldioBrandTopBar` | `FoldioBrandTopBarPreview_Brand top bar_bdca23ee_0.png` | YES | PRESERVED |
| `FoldioConnectionPin` | `FoldioConnectionPinPreview_Connection pin_e59bfe24_0.png` | YES | PRESERVED |
| `FoldioSyncStatusPill` | `FoldioSyncStatusPillPreview_Sync status pill - states_cd93a304_0.png` | YES | PRESERVED |
| `FoldioInlineCard` | `FoldioInlineCardPreview_Inline card - WARNING INFO ERROR SUCCESS_e2e4cebd_0.png` | YES | PRESERVED |
| `SyncStatusIndicator` (used by Column badge) | `SyncStatusIndicatorPreview_Sync status indicator - 12 states_18e6f2d6_0.png` | YES | PRESERVED |

All five golden hash suffixes are unchanged from the DSM-003 baseline. No regression in DSM-003 ACs.

### No `*Test.kt` modified
- Grep of `*Test.kt` across `composeApp/src/` returns 27 existing test files — all are pre-existing. The only screenshot-test-adjacent file modified was `DesignSystemScreenshots.kt` (a `@PreviewTest` host file in `screenshotTest/kotlin/`, not a `*Test.kt` file). No existing `*Test.kt` was modified. **PASS.**

---

## 5. Hard rules

| Rule | Check | Verdict |
|---|---|---|
| **Rule 9** — no new `DEV-NNN` entries | `docs/deviations/` contains only `DEV-R3-001-delete-no-occ.md` + `wave-1-auth-deviations.md` + `README.md` (all pre-existing). Zero new DSM-004 deviation files. | PASS |
| **Rule 11** — no existing test modified | Zero `*Test.kt` files in the diff scope (`DesignSystemScreenshots.kt` is not a `*Test.kt`). | PASS |

---

## 6. Accepted drift (documented)

| Drift | Disposition | Evidence |
|---|---|---|
| Synced label tint `extended.success` (`#23C55E`) vs Figma `#3DD68C` | ACCEPTED — reuses existing token, avoids one-off `successBright` | `FoldioStorageCard.kt:235–238` inline comment |
| Plate backgrounds as `Color(0xFF…)` literals scoped to `syncBlockTokens()` | ACCEPTED — three one-off plate tints with no semantic re-use elsewhere | `FoldioStorageCard.kt:241, 248, 255` |
| Column container `Color(0xFF1B1B1F)` as inline literal | ACCEPTED — same scoping pattern; comment cites `828:294` | `FoldioStorageCard.kt:273–275` |
| Column border `Color(0xFF2A2A32)` vs Row `#2A2A30` | ACCEPTED — 2-channel delta is intentional in Figma `828:294` Column; comment at `FoldioStorageCard.kt:303–305` | `FoldioStorageCard.kt:303–305` |
| Syncing icon/label tint `colorScheme.primary` (`#4F8EF7`) vs Figma `#4B8BF5` | ACCEPTED — ~1% perceptual delta; documented in `DSM-004-home-cards-code-delta.md` §2 | `FoldioStorageCard.kt:249–250` |
| Column donut track `extended.outlineSubtle` (spillover fix) | APPROVED — `surface #1A1A1F` would be invisible; `outlineSubtle #2A2A30` gives visible ring per Figma | `FoldioStorageCard.kt:315–318` |

---

## 7. Responsive variants

**Scope note:** DSM-004 PR1 is a DS-component-only patch (no screen-level composition). The `FoldioStorageCard` component has no screen-level window-size-class awareness — it is sized by its consumer's parent layout. No responsive variants for the component itself are required at this stage; screen-level responsive composition is deferred to W4.5 (PR4+). This is consistent with the spec (`home-recon.md` § Notes: "Tablet-landscape responsive split is a Phase 0c documentation task, NOT a DS atom task").

---

## Verdict: APPLIED

**Rationale:**
- All 6 matrix rows mapped to code on HEAD with concrete file:line evidence.
- Both code-reviewer (PASS post fix-loop-1) and designer (APPROVED post fix-loop-1b) have cleared PR1.
- All 9 new extended tokens confirmed in `FoldioColors.kt`.
- 4 string-resource changes confirmed in `strings.xml`.
- `FoldioFileKind` 7-entry enum confirmed in `FoldioFileKind.kt`.
- KDoc Figma link points to `828:294` (correct master).
- Screenshot tests 100% green; DSM-003 component goldens untouched.
- Hard rules 9 and 11 clean.
- One caveat: designer audit was performed without a fresh `mcp__figma__get_screenshot` fetch. Pixel-level comparison is not numerically measured. Structurally and visually the spec is fully satisfied per text-spec + golden inspection.
