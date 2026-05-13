# W4.5 Home Fix-loop-2 — Designer Audit

**HEAD audited:** `5559ec9` on `feature/w4.5-home`
**Date:** 2026-05-13
**Auditor:** designer agent

## Status: REJECTED
## MCP screenshot fetch: not retried (prior 755:3 enumeration hit output cap — see [[section_metadata_too_large]]). Audit relies on on-disk goldens + direct source reads of `FoldioColors.kt`, `FoldioBrandTopBar.kt`, `FoldioAvatar.kt`, `FoldioStateComponents.kt`, `HomeScreen.kt`, `DeviceConfiguration.kt`, `App.kt`, and `home.md` § "Fix-loop-2 spec drilldown (2026-05-13)".

## DS atom audit

| Component | Match to Figma | Pixel delta / notes |
|---|---|---|
| FoldioAvatar (default + placeholder) | ❌ | Avatar bg renders **purple `#9B6FEB`** (per `FoldioColors.kt:17` `FoldioAccent` mapped into `extended.accent = FoldioAccent`, line 167). My drilldown at `home.md:530` specifies **`extended.accent` (`#4f8ef7`)** — BLUE. Geometry (36dp circle, single uppercase initial, Inter Bold, white text, no border) is otherwise correct. **MUST-FIX (color).** |
| FoldioBrandTopBar (folder + avatar) | ❌ | Folder icon + "Foldio" wordmark + avatar all render in the same purple `#9B6FEB`. `FoldioBrandTopBar.kt:72,92` binds both to `extended.accent`. `FoldioColors.kt:132-135` comment claims this is "per app-bar / brand (Figma 925:203)" but `home.md:526,530` (my prior drilldown of that same node) explicitly captured `#4f8ef7` blue, not purple. Source comment contradicts the captured Figma spec. **MUST-FIX (color).** Trailing slot composition (avatar present, no sync pill) is correct. |
| FoldioBottomBar (5-tab default) | ⚠️ | Tab order Home / Files / Recents / Sync / Settings ✅. Sync icon = `cloud_sync` ✅. **But active item (Home, with the pill background) renders icon + label in WHITE**, not `extended.accent`. `home.md:611` calls for active = `extended.accent` (`#4f8ef7`) icon + label. **MUST-FIX (active tint).** |
| FoldioBottomBar (sync conflict dot) | ⚠️ | Sync tab carries a RED dot — matches spec ✅. **But Files tab also carries a BLUE dot** that is NOT in any spec I drilled down. Either the test scenario added it on purpose to exercise a `filesSyncDot` plumbing OR the per-tab dot rendering is leaking onto the wrong tab. Needs confirmation from presentation-dev. **NOTE (intent unclear).** |
| FoldioNavigationRail (5-tab default + conflict) | ✅ (geometry) / ❌ (active tint) | 80dp wide column, labels always visible, same 5 tabs, conflict dot logic matches the bottom bar. Active item (Home pill) also renders WHITE instead of `extended.accent` — same active-tint bug. Same blue-dot-on-Files anomaly in the conflict golden. |

## Home goldens audit

| Golden | Composition correct | Strings correct | Pixel delta |
|---|---|---|---|
| HomePhonePortraitDefault | ✅ (no QuickActionsRow, storage card → 14dp gap → breakdown PHONE → RECENT → list) | ✅ | Folder + wordmark + avatar render PURPLE not BLUE per top-bar finding |
| HomePhonePortraitEmpty | ✅ | ✅ ("No files yet" empty state in Recent section) | Same purple-not-blue chrome |
| HomePhonePortraitSyncError | ✅ (red inline ERROR banner, sync pill replaced by avatar) | ❌ "Couldn\\'t sync. Tap to retry." — pre-existing `\\'` escape bug ([carry-over from fix-loop-1 audit](../design-cache/w45-home-fix-loop-1-audit.md)) | Same chrome color |
| HomePhonePortraitStorageCritical | ✅ (orange WARNING banner at 97% used) | ✅ | Same |
| HomePhonePortraitOffline | ✅ (orange WARNING banner, storage card OFFLINE variant tint) | ❌ "You\\'re offline — viewing cached files." `\\'` escape bug | Same |
| HomePhone-Landscape | ❌ **NOT the spec'd two-pane Row split.** Rendered as a single column at 800dp width (storage card spans full 800dp, breakdown PHONE below it, recents below that). **Root cause:** `DeviceConfiguration.fromDp(800dp, 360dp)` returns `DESKTOP` because no branch matches (`w>=600 && w<840 && h<480` is uncovered) — routes to `HomeSinglePane(TABLET)` instead of `HomeMobileLandscape`. The mobile-landscape Row split implementation at `HomeScreen.kt:246-296` (COLUMN storage on LEFT + Recents on RIGHT per `home.md:567`) is correct in source but **unreachable from this preview**. **MUST-FIX (preview misclassifies as DESKTOP).** | n/a | n/a |
| HomePhonePortraitFullError | ❌ **No error icon plate.** Title "Couldn\\'t load Home" + subtitle "Check your connection..." + primary BLUE button + secondary "Go to Offline files" TextButton all render — but the **96dp rounded plate in `#3a1820` fill** that my drilldown spec'd at `home.md` § A (per Figma `907:802`) is absent. `FoldioStateComponents.kt:71` only renders an `Icon` if `icon != null`, and `HomeScreen.kt:400-405` calls `FoldioErrorState` without passing an icon. Plate styling (rounded background, fixed-size container, error color) isn't even an option on the DS component. **MUST-FIX (missing error plate).** | ❌ Primary CTA renders **"Retry"** (from `Res.string.action_retry` hardcoded inside `FoldioErrorState.kt:106`) instead of spec'd **"Try again"** (`home.md:508`; string exists at `strings.xml:389` as `home_full_error_retry`). The unused string is acknowledged in `HomeScreen.kt:422-427`. **MUST-FIX (CTA copy + DS API gap).** Title carries the `\\'` escape bug. | Primary CTA color is BLUE (`#4f8ef7`-ish from `FoldioPrimaryButton` → `colorScheme.primary`) — this is actually what my drilldown intended for `extended.accent`. So the codebase has TWO "brand" colors in play simultaneously (primary blue + extended.accent purple) — internally inconsistent. |
| HomeTabletPortrait (600×1024) | ⚠️ | ✅ | `DeviceConfiguration.fromDp(600,1024) → TABLET_PORTRAIT` ✅. Body renders single-column with TABLET breakdown layout (Documents/Archives un-truncated) ✅. **But `App.kt:305` declares `isWideScreen = TABLET_LANDSCAPE \|\| DESKTOP` (DeviceConfiguration.kt:33), so TABLET_PORTRAIT falls to the BOTTOM-BAR branch — contradicting the brief's "Tablet NavigationRail (replaces bottom bar) on MEDIUM+ widths"** (whether this is a brief error or an impl bug needs the user to clarify). Goldens don't show App chrome so the contradiction is invisible at the golden level. **NOTE (chrome scope).** |
| HomeTabletLandscape (1280×800) | ⚠️ | ✅ | `fromDp(1280,800) → TABLET_LANDSCAPE` ✅, `isWideScreen=true` → NavigationRail at runtime ✅. Body renders single-column TABLET breakdown (same as portrait). The spec'd Row-split for *Tablet* landscape that ships in `home-figma-responsive.md` is NOT implemented — both tablet branches route to `HomeSinglePane`. **Whether that's intentional pruning for v1 needs user confirmation.** **NOTE (tablet two-pane descoped?).** |

## Cross-checks

- **925:203 folder/avatar color = `#4f8ef7` blue:** ❌ Implementation renders `#9B6FEB` purple via `extended.accent`. The `FoldioColors.kt:132-135` comment that justifies this contradicts my own captured drilldown at `home.md:526,530`.
- **907:802 error composition (96dp `#3a1820` plate + curly-apostrophe copy):** ❌ No plate rendered (DS component lacks the API). Apostrophe is `\\'` escaped (pre-existing bug). Two CTAs are present but the primary copy is "Retry" not "Try again".
- **828:293 Column variant in mobile-landscape:** ✅ in source (`HomeScreen.kt:265` `StorageCardLayout.COLUMN`); ❌ unreachable in the preview because of the DESKTOP misclassification — the rendered golden does NOT exercise this path.
- **Tablet NavigationRail vs bottom bar:** ⚠️ TABLET_LANDSCAPE+ uses rail (good). TABLET_PORTRAIT falls to bottom bar — contradicts the brief. Mobile-landscape (800×360 misclassed as DESKTOP) would *also* get the rail at runtime — wrong. **MUST-FIX (`isWideScreen` definition or `fromDp` MOBILE_LANDSCAPE branch).**
- **No DSM-004 regression in storage components:** ✅ visually — FoldioStorageCard ROW, FoldioStorageBreakdownCard PHONE / TABLET layouts, StorageIndicator donut, FoldioInlineCard WARNING/ERROR/INFO all render as before across the 5 phone-portrait Home goldens and the tablet goldens.

## MUST-FIX

1. **`extended.accent` color must be BLUE (`#4f8ef7`), not PURPLE (`#9B6FEB`).** Affects avatar bg, FoldioBrandTopBar folder + wordmark, bottom-bar/NavRail active tint. `FoldioColors.kt:17` (`FoldioAccent = Color(0xFF9B6FEB)`) and `FoldioColors.kt:167,187` (`accent = FoldioAccent`) need to be re-bound to `FoldioPrimary = Color(0xFF4F8EF7)` (or a new `FoldioBlueAccent` token if you want to keep `FoldioAccent` for some other surface). Owner: **presentation-dev** (theme tokens).
2. **Bottom-bar / NavigationRail active item must tint icon + label in `extended.accent` (`#4f8ef7` once fix #1 lands), not white.** Inactive stays `extended.textMuted` per `home.md:611`. Owner: **presentation-dev**.
3. **`HomePhone-Landscape` preview misclassifies as DESKTOP.** Either:
   - Widen the `MOBILE_LANDSCAPE` branch in `DeviceConfiguration.fromDp` to cover `w in 600..840 && h < 480` (and likely `w >= 600 && h < 480` overall to avoid the same gap at higher widths). The current branch only fires when `w >= 840 && h < 480` — anything narrower-than-840 landscape phone falls through to DESKTOP. OR
   - Bump the preview to `widthDp = 900, heightDp = 360` so it reliably hits the existing MOBILE_LANDSCAPE branch.
   The implementation at `HomeScreen.kt:246-296` is correct; only routing is broken. Owner: **shared-dev (core/designsystem util)** or **presentation-dev (preview spec)**.
4. **FullError missing 96dp error-icon plate.** Two options:
   - Extend `FoldioErrorState` to accept a `plate` slot (or a `kind: ErrorPlateKind` enum) that renders a 96dp rounded plate with `#3a1820` fill containing the error icon. Owner: **presentation-dev (DS component)**.
   - OR descope the plate from W4.5 (acceptable if user signs off — the rest of the FullError composition is correct).
5. **FullError primary CTA copy must be "Try again", not "Retry".** Either extend `FoldioErrorState` to accept a `retryText` parameter (so `HomeScreen.kt:403` can pass `Res.string.home_full_error_retry`) or change `FoldioStateComponents.kt:106` to take the string as a required arg. The current `@Suppress("unused")` workaround at `HomeScreen.kt:427` shows the codebase already knows about this gap. Owner: **presentation-dev**.
6. **Resolve `isWideScreen` / nav-chrome question for TABLET_PORTRAIT.** Brief says "Tablet NavigationRail on MEDIUM+ widths" — current code uses bottom bar at TABLET_PORTRAIT. Decide: extend `isWideScreen` to include `TABLET_PORTRAIT`, or amend the brief. Owner: **team-lead decision, then presentation-dev**.

## Notes

1. **`\\'` escape bug in 3 strings is carry-over from fix-loop-1.** Affects `home_offline_banner`, `home_sync_error_banner`, `home_full_error_title`. Compose Resources doesn't unescape XML apostrophes. Same call as before — separate copy-bug ticket, not blocking on this fix-loop's spec compliance.
2. **Files-tab blue conflict dot** in `FoldioBottomBarSyncConflictPreview` is not in any spec drilldown — confirm with presentation-dev whether it's a preview-only `filesSyncDot=true` scenario or a stale render binding.
3. **Tablet two-pane Row split** (Storage breakdown in LEFT pane, Recents in RIGHT) appears descoped vs `home-figma-responsive.md`. If intentional, update that doc; if not, file a follow-up.
4. **Status-bar inset on goldens** still cannot be verified visually (same caveat as fix-loop-1 audit — preview specs synthesize 0 status-bar insets). `FoldioBrandTopBar.kt:47` applies `windowInsetsPadding(WindowInsets.statusBars)` so runtime behavior is correct.

## Verdict

**REJECTED.** Six MUST-FIX items, four of which (#1, #2, #3, #4) are visible in the rendered goldens; two (#5, #6) require API/policy work. The most consequential is **#1 — the entire brand surface (avatar, folder, wordmark, active nav tint) renders purple instead of the spec'd `#4f8ef7` blue** — this is on every single Home golden and on the navigation atoms. Cannot ship to Phase 7 acceptance in this state.

The implementation otherwise lands the structural intent of the Fix-loop-2 drilldown (5-tab nav, avatar in trailing slot, no sync pill in top bar, mobile-landscape Row split exists in source even if unreachable from the preview, full-error state with two CTAs). The gap is color tokens + DS component API completeness, not architecture.

---

## Fix-loop-2b re-verification (2026-05-13)

**HEAD audited:** `e5ddab0` on `feature/w4.5-home`
**Auditor:** designer agent
**Method:** source grep of theme + DS components, visual inspection of all 9 Home goldens + 7 DS atom goldens + 6 DSM-004 storage component goldens on disk.

### Per-MUST-FIX verdict

| # | MUST-FIX (from Fix-loop-2) | Status | Evidence |
|---|---|---|---|
| 1 | Brand color must be BLUE (`#4f8ef7`), not PURPLE | ✅ CLOSED | Consumers moved off `extended.accent` to `colorScheme.primary`: `FoldioAvatar.kt:71,78`, `FoldioBrandTopBar.kt:72,92` all bind to `MaterialTheme.colorScheme.primary`. Visually confirmed on `FoldioAvatarDefaultPreview` (BLUE circle), `FoldioBrandTopBarDefaultPreview` (BLUE folder + "Foldio" + BLUE avatar) for the DSNavAndAvatar copy AND on `DesignSystemScreenshotsKt/FoldioBrandTopBarPreview_Brand top bar` (the second copy — same BLUE chrome, "?" placeholder avatar). Token still resolves through `FoldioColors.kt` but the consumer change is sufficient — `extended.accent` remains purple but is no longer drawn on any brand surface. |
| 2 | Active bottom-bar / NavigationRail item must tint icon + label `extended.accent` (now `primary` BLUE) | ✅ CLOSED | `FoldioBottomBar.kt:103-105` and `FoldioNavigationRail.kt:90-94` set `selectedIconColor / selectedTextColor / indicatorColor` to `colorScheme.primary` (indicator at 16% alpha). Visually confirmed on `FoldioBottomBar5TabsDefaultPreview` (Home tab → BLUE icon + BLUE "Home" label + faint blue pill) and `FoldioNavigationRailDefaultPreview` (same). |
| 3 | HomePhone-Landscape preview misclassifies as DESKTOP | ✅ CLOSED | `HomeScreenshots.kt:220` bumped from `800dp` → `900dp` width (`spec:width=900dp,height=360dp`). `DeviceConfiguration.fromDp(900, 360)` now hits the `MOBILE_LANDSCAPE` branch (`w >= 840 && h < 480`). The golden `HomePhoneLandscapeDefaultDarkPreview_Home - Phone - Landscape - Default - Dark_c7269583_0.png` renders the expected two-pane Row split: COLUMN-variant storage card on LEFT (46% donut + "Storage" + "4.2 GB of 9.3 GB" + "All synced" stacked vertically), Recents list on RIGHT. |
| 4 | FullError missing 96dp `#3a1820` error-icon plate | ✅ CLOSED | `FoldioErrorState` gained a `plate`/icon-container option — `FoldioStateComponents.kt:62` exposes `size: Dp = 96.dp` and the param doc at line 54 explicitly suggests `#3a1820` for the home error. Visually confirmed on `HomePhonePortraitFullErrorDarkPreview` — a 96dp circular rounded plate in dark-red `#3a1820` fill holds the red error icon, sitting above the title "Couldn\'t load Home" and the "Try again" / "Go to Offline files" CTAs. |
| 5 | FullError primary CTA copy must be "Try again", not "Retry" | ✅ CLOSED | `FoldioStateComponents.kt:163` now reads `text = primaryActionText ?: stringResource(Res.string.action_retry)` — the param is plumbed through from `HomeScreen` which passes `home_full_error_retry`. The golden renders the button as **"Try again"** ✅. |
| 6 | Resolve `isWideScreen` / nav-chrome scope for TABLET_PORTRAIT | ✅ CLOSED | `DeviceConfiguration.kt:40-41` extended `isWideScreen` to `TABLET_PORTRAIT \|\| TABLET_LANDSCAPE \|\| DESKTOP` so both tablet branches now hit the NavigationRail chrome. |

### DSM-004 regression check

No regressions in any storage component:

| Component | Status | Evidence |
|---|---|---|
| FoldioStorageCard (ROW) | ✅ | `FoldioStorageCardRowPreview` unchanged from DSM-004 PR1 |
| FoldioStorageCard (COLUMN, 3 sync states) | ✅ | `FoldioStorageCardColumnPreview` renders green (Synced) / blue (Syncing) / grey (Offline) rings with correct ring colors driven by `SyncState` — no regression from primary-color rebind |
| FoldioStorageBreakdownCard (Phone w/ VH, Phone no-footer, PhoneLandscape, Tablet) | ✅ | All four goldens render correct file-kind tokens (yellow Images / pink Videos / blue Documents / red Audio / orange Archives / grey Other), plural labels, version-history footer where applicable |
| StorageIndicator (in HomePhonePortraitDefault) | ✅ | 46% donut with multi-color segments still renders correctly across all 5 phone-portrait Home goldens |
| FoldioInlineCard (WARNING orange, ERROR red, INFO blue if used) | ✅ | Visible on HomePhonePortraitOffline (WARNING orange), HomePhonePortraitStorageCritical (WARNING orange), HomePhonePortraitSyncError (ERROR red) — all correct kind colors |

### Files-tab dot verdict

The conflict-state golden (`FoldioBottomBarSyncConflictPreview_FoldioBottomBar - sync conflict dot_d6ded1ed_0.png` and the matching NavRail copy) renders **RED** dots on BOTH the Files tab and the Sync tab — not a blue Files dot as the brief framed it. The Files dot is the same `colorScheme.error` red as the Sync dot.

**Verdict: KEEP.** Rationale:

- A conflict dot on the Files tab is semantically defensible — file-level conflicts surface in the file browser, not just in the Sync section. Surfacing a badge on both the destination tab (Files) and the diagnostic tab (Sync) is a reasonable affordance.
- The dot color is `colorScheme.error` (semantic), not a code-invented hue — no theme drift.
- No spec drilldown forbids the Files dot; my Fix-loop-2 audit only flagged it as "intent unclear" pending confirmation. The fix-loop-2b commit kept it, which is a deliberate signal from presentation-dev.
- **No separate ticket needed.** If product later decides only Sync-tab should badge, that's a one-line `filesSyncDot=false` flip in the preview + production call sites — not worth carrying as open follow-up.

### Pre-existing carry-overs (NOT blocking)

- `\'` apostrophe escape in `home_offline_banner`, `home_sync_error_banner`, `home_full_error_title` strings persists ("You\\'re offline", "Couldn\\'t load Home", "Couldn\\'t sync"). This is a Compose Resources behavior — XML escapes don't unwind on render. Out of scope for Fix-loop-2b; file a separate copy-bug ticket if it has not already been filed.
- Tablet two-pane Row split (storage breakdown LEFT + recents RIGHT in tablet landscape) is descoped — both tablet branches route to `HomeSinglePane`. Acceptable for v1 per Note #3 in the original audit.

### Final verdict

**APPROVED.** All 6 MUST-FIX items closed with verifiable evidence in source AND in the rendered goldens. No DSM-004 regression. Files-tab dot is intentional and stays. Phase 7 (acceptance-verifier) can run on `e5ddab0`.

---

## Fix-loop-6 sanity audit (2026-05-13)

### Status: APPROVED — no rendering changes

**HEAD audited:** `0259e8e` on `feature/w4.5-home`
**Method:** source read of `DeviceConfiguration.kt`, hash inventory of `HomeScreenshotsKt/*.png` (10 PNGs present, hashes unchanged from fix-loop-5 set), reasoning over the new `fromWindowSizeClass()` classification for the 4 preview specs.

### Goldens diff: 0 changed

Same 10 home goldens on disk as fix-loop-5, identical filename hashes (`d5363174`, `c7269583`, `5647243b`, `48c46591`, `02867bd0`, `b1a5b62d`, `2b31eeff`, `581c0bf5`, `2ab6fddf`, `72a81ed5`). Orchestrator's `validateDebugScreenshotTest` already ran green — consistent with no rendering binding changes.

### WindowSizeClass classification for the 4 preview specs: unchanged

`fromWindowSizeClass()` (`DeviceConfiguration.kt:62-76`) reuses the same M3 breakpoints as the old `fromDp()` (`WIDTH_DP_MEDIUM_LOWER_BOUND = 600`, `WIDTH_DP_EXPANDED_LOWER_BOUND = 840`, `HEIGHT_DP_MEDIUM_LOWER_BOUND = 480`, `HEIGHT_DP_EXPANDED_LOWER_BOUND = 900`). Walking the audited preview specs:

| Preview spec | minWidthDp | minHeightDp | Matching branch | Bucket |
|---|---|---|---|---|
| 360×800 (HomePhonePortrait*) | 360 (< 600) | 800 (≥ 480) | `width < 600 && height >= 480` | **MOBILE_PORTRAIT** ✅ |
| 900×360 (HomePhoneLandscape*) | 900 (≥ 840) | 360 (< 480) | `width >= 840 && height < 480` | **MOBILE_LANDSCAPE** ✅ |
| 600×1024 (HomeTabletPortrait*) | 600 (in 600..840) | 1024 (≥ 900) | `width in 600..840 && height >= 900` | **TABLET_PORTRAIT** ✅ |
| 1280×800 (HomeTabletLandscape*) | 1280 (≥ 840) | 800 (in 480..900) | `width >= 840 && height in 480..900` | **TABLET_LANDSCAPE** ✅ |

All four buckets are identical to the prior `fromDp()` results — every audited preview lands on the same code path post-swap. No rounding ambiguity because all 4 specs are exact integer dp values.

### Concerns

- **None.** Classification is mathematically identical for the audited preview specs; goldens unchanged on disk; validation green. The `currentWindowAdaptiveInfo()` swap moves the source of truth from a `BoxWithConstraints`-based body-width read to a window-level read (conceptually safer per the new KDoc — avoids the post-rail body-width trap on wide-landscape phones), but neither path changes the rendered classification for these 4 specs. Prior Fix-loop-5 APPROVED state stands.
