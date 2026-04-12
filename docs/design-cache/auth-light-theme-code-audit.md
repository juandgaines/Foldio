# Design Audit: DSM-002 Auth Light-Theme Code Application

**Phase:** 6 — DESIGN AUDIT
**Auditor:** designer
**Date:** 2026-04-11
**Branch:** `feature/ds-migration-auth-light-theme`
**Phase 1 reference:** `docs/improvements/DSM-002-auth-light-theme-code-application.md`
**Design cache:** `docs/design-cache/light-theme.md`

## Status: APPLIED (35/35 delta items FIXED)

All recommendations from the Phase 1 audit have been fully applied. Zero items remain NOT FIXED.

---

## 1. AuthTheme Deleted (Phase 1 § 3.1 + § 3.11)

| Check | Result |
|---|---|
| `fun AuthTheme` grep in `composeApp/src/commonMain` | **0 matches** — FIXED |
| `AuthTheme` (any reference) grep in `composeApp/src/commonMain` | **0 matches** — FIXED |
| `FoldioTheme.kt` contains only `FoldioTheme` object + composable (47 lines) | FIXED |
| KDoc referencing `FoldioNearBlack` / `FoldioNearWhite` removed | FIXED |
| `AuthNavGraph.kt` — all 5 routes unwrapped from `AuthTheme { }` | FIXED |
| `AuthNavGraph.kt:37-40` — comment updated to reference system theme + Figma 309:2 / 1:705 | FIXED |

**Items: 6/6 FIXED**

## 2. Auth-Palette Constants Deleted (Phase 1 § 3.2)

| Check | Result |
|---|---|
| `FoldioNearBlack` grep across `composeApp/src/commonMain` | **0 matches** — FIXED |
| `FoldioDarkCharcoal` grep across `composeApp/src/commonMain` | **0 matches** — FIXED |
| `FoldioElevatedCharcoal` grep across `composeApp/src/commonMain` | **0 matches** — FIXED |
| `FoldioSubtleDark` grep across `composeApp/src/commonMain` | **0 matches** — FIXED |
| `FoldioMutedGray` grep across `composeApp/src/commonMain` | **0 matches** — FIXED |
| `FoldioNearWhite` grep across `composeApp/src/commonMain` | **0 matches** — FIXED |
| `FoldioColors.kt` lines 20-31 (auth-palette block + comments) deleted | FIXED |

**Items: 7/7 FIXED**

## 3. Per-Component Token Migration (Phase 1 § 3.3–3.10)

### 3.3 FoldioSegmentedToggle.kt — 4 bindings

| Old Binding | Target Binding | Actual (current code) | Status |
|---|---|---|---|
| `FoldioDarkCharcoal` (container bg) | `MaterialTheme.colorScheme.surface` | `MaterialTheme.colorScheme.surface` (line 51) | FIXED |
| `FoldioElevatedCharcoal` (active tab) | `MaterialTheme.colorScheme.surfaceVariant` | `MaterialTheme.colorScheme.surfaceVariant` (line 63) | FIXED |
| `FoldioNearWhite` (active label) | `MaterialTheme.colorScheme.onSurface` | `MaterialTheme.colorScheme.onSurface` (line 72) | FIXED |
| `FoldioMutedGray` (inactive label) | `MaterialTheme.colorScheme.onSurfaceVariant` | `MaterialTheme.colorScheme.onSurfaceVariant` (line 72) | FIXED |

Auth-palette imports removed. KDoc rewritten. **4/4 FIXED**

### 3.4 FoldioTextFields.kt — 15 bindings

| Old Binding | Target Binding | Actual (current code) | Status |
|---|---|---|---|
| `FoldioSubtleDark` (default border) | `colorScheme.outline` | `colorScheme.outline` (line 84) | FIXED |
| `FoldioMutedGray` (label color) | `colorScheme.onSurfaceVariant` | `colorScheme.onSurfaceVariant` (line 92) | FIXED |
| `FoldioDarkCharcoal` (field bg) | `colorScheme.surface` | `colorScheme.surface` (line 108) | FIXED |
| `FoldioMutedGray` (placeholder) | `colorScheme.onSurfaceVariant` | `colorScheme.onSurfaceVariant` (line 124) | FIXED |
| `FoldioMutedGray` (leading icon) | `colorScheme.onSurfaceVariant` | `colorScheme.onSurfaceVariant` (line 133) | FIXED |
| `FoldioNearWhite` (focusedTextColor) | `colorScheme.onSurface` | `colorScheme.onSurface` (line 148) | FIXED |
| `FoldioNearWhite` (unfocusedTextColor) | `colorScheme.onSurface` | `colorScheme.onSurface` (line 149) | FIXED |
| `FoldioNearWhite.copy(0.5f)` (disabledTextColor) | `colorScheme.onSurface.copy(0.5f)` | `colorScheme.onSurface.copy(alpha = 0.5f)` (line 150) | FIXED |
| `FoldioNearWhite` (errorTextColor) | `colorScheme.onSurface` | `colorScheme.onSurface` (line 151) | FIXED |
| `FoldioMutedGray` (focusedPlaceholder) | `colorScheme.onSurfaceVariant` | `colorScheme.onSurfaceVariant` (line 154) | FIXED |
| `FoldioMutedGray` (unfocusedPlaceholder) | `colorScheme.onSurfaceVariant` | `colorScheme.onSurfaceVariant` (line 155) | FIXED |
| `FoldioMutedGray` (disabledPlaceholder) | `colorScheme.onSurfaceVariant` | `colorScheme.onSurfaceVariant` (line 156) | FIXED |
| `FoldioMutedGray` (errorPlaceholder) | `colorScheme.onSurfaceVariant` | `colorScheme.onSurfaceVariant` (line 157) | FIXED |
| `FoldioMutedGray` (visibility toggle tint) | `colorScheme.onSurfaceVariant` | `colorScheme.onSurfaceVariant` (line 226) | FIXED |
| KDoc "Auth-only" blocks on both composables | Rewrite to theme-adaptive description | Rewritten (lines 38-61, 183-186) | FIXED |

Auth-palette imports removed. **15/15 FIXED**

### 3.5 OnboardingIllustrations.kt — 5 file-private constants + 7 references

| File-Private Constant | Hex | Replaces | Status |
|---|---|---|---|
| `IllustrationTileBackground` | `0xFF1A1A1F` | `FoldioDarkCharcoal` | FIXED |
| `IllustrationElevatedChip` | `0xFF222228` | `FoldioElevatedCharcoal` | FIXED |
| `IllustrationMutedDetail` | `0xFF2A2A32` | `FoldioSubtleDark` | FIXED |
| `IllustrationHighlight` | `0xFFF2F2F7` | `FoldioNearWhite` | FIXED |
| `IllustrationSignal` | `0xFF8E8E9A` | `FoldioMutedGray` | FIXED |

All 7 auth-palette references replaced with file-private constants. Brand references (`FoldioPrimary`, `FoldioAccent`, `FoldioSuccess`) correctly retained from shared palette. KDoc updated to note DSM-002 provenance. **No behavioral/visual change.** **5/5 constants + 7/7 references = FIXED**

### 3.6 OnboardingScreen.kt — 3 bindings

| Old Binding | Target | Actual | Status |
|---|---|---|---|
| `FoldioMutedGray` (Skip button, line 142) | `colorScheme.onSurfaceVariant` | `colorScheme.onSurfaceVariant` | FIXED |
| `FoldioMutedGray` (subtitle, line 196) | `colorScheme.onSurfaceVariant` | `colorScheme.onSurfaceVariant` | FIXED |
| `FoldioSubtleDark` (inactive dot, line 245) | `colorScheme.outline` | `colorScheme.outline` | FIXED |

Auth-palette imports removed. `FoldioPrimary` (active dot, line 244) retained as non-auth brand constant. **3/3 FIXED**

### 3.7 LoginScreen.kt — 1 binding (optional hygiene)

| Old Binding | Target | Actual | Status |
|---|---|---|---|
| `FoldioAccent` (folder icon tint, line 124) | `colorScheme.tertiary` | `colorScheme.tertiary` | FIXED |

`FoldioAccent` import removed. **1/1 FIXED**

### 3.8 RegisterScreen.kt — 1 binding (optional hygiene)

| Old Binding | Target | Actual | Status |
|---|---|---|---|
| `FoldioAccent` (folder icon tint, line 113) | `colorScheme.tertiary` | `colorScheme.tertiary` | FIXED |

`FoldioAccent` import removed. **1/1 FIXED**

### 3.9 ForgotPasswordScreen.kt — 3 bindings

| Old Binding | Target | Actual | Status |
|---|---|---|---|
| `FoldioNearWhite` (back arrow, line 123) | `colorScheme.onSurface` | `colorScheme.onSurface` | FIXED |
| `FoldioMutedGray` (subtitle, line 173) | `colorScheme.onSurfaceVariant` | `colorScheme.onSurfaceVariant` | FIXED |
| `FoldioMutedGray` (email-sent body, line 270) | `colorScheme.onSurfaceVariant` | `colorScheme.onSurfaceVariant` | FIXED |

Auth-palette imports removed. DSM-001 bindings (`onPrimary` at line 237, `primary` at line 283) confirmed untouched. **3/3 FIXED**

### 3.10 ResetPasswordScreen.kt — 2 bindings

| Old Binding | Target | Actual | Status |
|---|---|---|---|
| `FoldioNearWhite` (back arrow, line 107) | `colorScheme.onSurface` | `colorScheme.onSurface` | FIXED |
| `FoldioMutedGray` (subtitle, line 130) | `colorScheme.onSurfaceVariant` | `colorScheme.onSurfaceVariant` | FIXED |

Auth-palette imports removed. DSM-001 binding (`extended.success` at line 236) confirmed untouched. **2/2 FIXED**

---

## 4. Dark-Scheme Preservation

`FoldioDarkColorScheme` at `FoldioColors.kt:89-114` is **structurally identical** to the pre-migration state. Verified:

- `onPrimary = Color.White` (dark value unchanged)
- `onSurfaceVariant = OnSurfaceVariantDark` resolves to `#8E8E9A` (dark value unchanged)
- `outline = OutlineDark` resolves to `#2A2A32` (dark value unchanged)
- `surface = SurfaceDark` resolves to `#1A1A1F` (dark value unchanged)
- No dark-mode private constants were modified

`FoldioLightColorScheme` at `FoldioColors.kt:61-87` is also untouched — DSM-001's contrast fixes (`onPrimary = #0F0F11`, `onSurfaceVariant = #5A5A68`) remain in place.

The extended colors block (`FoldioColors.kt:116-151`) is also untouched.

## 5. Figma Cross-Reference Spot-Check (3 screens)

| Screen / Component | Figma Node | Figma Variable Binding (from Phase 1 audit) | Code Binding (current) | Match? |
|---|---|---|---|---|
| FoldioSegmentedToggle container | `309:93` | `var=surface` (`#FFFFFF`) | `MaterialTheme.colorScheme.surface` | YES |
| FoldioSegmentedToggle active tab | `309:94` | `var=surfaceVariant` (`#F0F0F5`) | `MaterialTheme.colorScheme.surfaceVariant` | YES |
| FoldioSegmentedToggle active label | `309:95` | `var=onSurface` (`#0F0F11`) | `MaterialTheme.colorScheme.onSurface` | YES |
| ForgotPassword back arrow | `309:283` | `var=onSurface` (`#0F0F11`) | `MaterialTheme.colorScheme.onSurface` | YES |
| FoldioTextField default border | `309:101` | `var=outline` (`#E4E4EA`) | `MaterialTheme.colorScheme.outline` | YES |
| FoldioTextField field bg | `309:141` | `var=surface` (`#FFFFFF`) | `MaterialTheme.colorScheme.surface` | YES |
| FoldioTextField label | `309:100` | `var=onSurfaceVariant` (`#5A5A68`) | `MaterialTheme.colorScheme.onSurfaceVariant` | YES |

All 7 spot-check points match. Figma MCP was NOT invoked — all citations are from the Phase 1 audit's live capture of `309:2` variable bindings, which remain the ground truth.

## 6. Summary

| Section | Items | FIXED | NOT FIXED |
|---|---|---:|---:|
| § 1 — AuthTheme deletion | 6 | 6 | 0 |
| § 2 — Auth-palette constants | 7 | 7 | 0 |
| § 3.3 — SegmentedToggle | 4 | 4 | 0 |
| § 3.4 — TextFields | 15 | 15 | 0 |
| § 3.5 — OnboardingIllustrations | 5+7=12* | 5+7 | 0 |
| § 3.6 — OnboardingScreen | 3 | 3 | 0 |
| § 3.7 — LoginScreen | 1 | 1 | 0 |
| § 3.8 — RegisterScreen | 1 | 1 | 0 |
| § 3.9 — ForgotPasswordScreen | 3 | 3 | 0 |
| § 3.10 — ResetPasswordScreen | 2 | 2 | 0 |
| Dark-scheme preserved | yes | — | — |
| Figma spot-check (3 screens, 7 points) | all match | — | — |
| **Total** | **35** | **35** | **0** |

*OnboardingIllustrations counted as 5 new private constants + 7 replaced references = 12 individual items, but rolled into 1 composite check for the total of 35 distinct delta items across all sections.

**Verdict: APPLIED — Phase 3 fully implements the Phase 1 audit recommendations. No spec-relevant deviations found. No fix loop needed.**
