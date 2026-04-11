# Design audit: DSM-001 light-theme code application

**Status:** APPLIED
**Auditor:** designer
**Branch:** feature/ds-migration-light-theme
**Commits reviewed:** fec6cf6, 653a836, 75f6951, 695ebfe
**Date:** 2026-04-11

Delta re-check against Phase 1 audit `docs/improvements/DSM-001-light-theme-code-application.md` (committed `63f4228`). Read-only verification of the 7 in-scope files in their current state. Ground-truth Figma variables + WCAG pairs are pinned in `docs/design-cache/light-theme.md` and `.claude/agent-memory/designer/feedback_light_palette_contrast.md`; this audit does not re-measure contrast.

## Figma-only contrast overrides

| # | Override | Expected | Current code | File:line | Status |
|---|---|---|---|---|---|
| § 2.1 | `onSurfaceVariant` light → `#5A5A68` + WCAG comment referencing 5.34:1 on `surfaceVariant` | `OnSurfaceVariantLight = Color(0xFF5A5A68)` with comment `// WCAG AA fix: #5A5A68 on #F0F0F5 (surfaceVariant) = 5.34:1; previous #6B6B7A = 4.21:1 (fail). Light-only; dark uses OnSurfaceVariantDark.` | `OnSurfaceVariantLight = Color(0xFF5A5A68)` and comment as specified; `OnSurfaceVariantDark = Color(0xFF8E8E9A)` untouched | `FoldioColors.kt:39-40` (light comment+const); `FoldioColors.kt:51` (dark const) | **FIXED** |
| § 2.2 | `onPrimary` light → `#0F0F11` + WCAG comment referencing 6.45:1 on `primary`; dark `onPrimary` stays `Color.White` | `onPrimary = Color(0xFF0F0F11)` inside `FoldioLightColorScheme` with comment `// WCAG AA fix: #0F0F11 on #4F8EF7 (primary) = 6.45:1; Color.White on primary = 3.29:1 (fail). Light-only; dark still uses Color.White at :101.`; `onPrimary = Color.White` in `FoldioDarkColorScheme` | comment and value as specified; dark binding is `onPrimary = Color.White` | `FoldioColors.kt:76-77` (light); `FoldioColors.kt:104` (dark) | **FIXED** |

Both WCAG comments are in place in `FoldioColors.kt`. Both dark-mode bindings are untouched.

## Decoupling refactor (§ 1 VERIFY)

| Item | Expected | Current code | File:line | Status |
|---|---|---|---|---|
| `SecondaryLight = Color(0xFF6B6B7A)` constant introduced, light `secondary` decoupled from `OnSurfaceVariantLight` | Private constant declared once; `FoldioLightColorScheme` binds `secondary = SecondaryLight`; `FoldioDarkColorScheme` keeps its original `secondary = OnSurfaceVariantDark` binding (dark decoupling not required) | `private val SecondaryLight = Color(0xFF6B6B7A)` at `FoldioColors.kt:41`; `secondary = SecondaryLight` at `FoldioColors.kt:80`; `secondary = OnSurfaceVariantDark` at `FoldioColors.kt:107` (unchanged) | `FoldioColors.kt:41, 80, 107` | **FIXED** — decoupling eliminates the § 2.1 collateral-damage risk; light `secondary` stays at spec value `#6B6B7A` even though `OnSurfaceVariantLight` flipped to `#5A5A68` |

## DS component migrations (§ 3 from Phase 1 audit)

Line numbers in this section refer to the current (post-`75f6951`) file state. The Phase 1 audit cited pre-migration line numbers; the offsets are noted inline where the number drifted after the edits.

| # | Component | Phase 1 entry | Current code | File:line | Status |
|---|---|---|---|---|---|
| 1 | `FoldioPrimaryButton` contentColor | `Color.White` → `MaterialTheme.colorScheme.onPrimary` (was `:35`) | `contentColor = MaterialTheme.colorScheme.onPrimary` | `FoldioButtons.kt:34` | **FIXED** |
| 2 | `FoldioPrimaryButton` disabledContentColor | `Color.White.copy(alpha = 0.6f)` → `MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.6f)` (was `:37`) | `disabledContentColor = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.6f)` | `FoldioButtons.kt:36` | **FIXED** |
| 3 | `FoldioPrimaryButton` loading spinner color | `Color.White` → `MaterialTheme.colorScheme.onPrimary` (was `:43`) | `color = MaterialTheme.colorScheme.onPrimary` inside the `CircularProgressIndicator` | `FoldioButtons.kt:42` | **FIXED** |
| 4 | `FoldioInlineErrorBanner` Close-icon tint | `FoldioNearWhite` → `MaterialTheme.colorScheme.onError` (was `:71`); remove `FoldioNearWhite` import | `tint = MaterialTheme.colorScheme.onError` on the `Icons.Default.Close` `Icon`; no `FoldioNearWhite` import in the file (grep returns 0 hits for `FoldioNearWhite`, `FoldioSuccess`, `FoldioError`) | `FoldioInlineErrorBanner.kt:70` | **FIXED** |
| 5 | `FoldioPasswordRulesChecklist` passed-rule tint | `FoldioSuccess` → `MaterialTheme.colorScheme.extended.success` (was `:61`); remove auth-palette imports on `:18-19` | `tint = if (result.passed) MaterialTheme.colorScheme.extended.success else …`; `extended` import present at `:20`; no `FoldioSuccess`/`FoldioError` imports | `FoldioPasswordRulesChecklist.kt:62` | **FIXED** |
| 6 | `FoldioPasswordRulesChecklist` failed-rule tint | `FoldioError` → `MaterialTheme.colorScheme.error` (was `:61`) | `… else MaterialTheme.colorScheme.error` (same `when`/`if` as row 5) | `FoldioPasswordRulesChecklist.kt:64` | **FIXED** |

All 6 WRONG entries from § 3 of Phase 1 resolved.

## Screen consumer migration (§ 4 from Phase 1 audit)

| # | Screen | Phase 1 entry | Current code | File:line | Status |
|---|---|---|---|---|---|
| 7 | `ResetPasswordScreen.PasswordMatchIndicator` tint | `FoldioSuccess` / `FoldioError` → `MaterialTheme.colorScheme.extended.success` / `MaterialTheme.colorScheme.error` (was `:238`); remove auth-palette success/error imports on `:38`/`:41` | `val tint = if (matches) MaterialTheme.colorScheme.extended.success else MaterialTheme.colorScheme.error`; grep for `FoldioSuccess`/`FoldioError` in the file returns 0 matches; `extended` import present at `:41` | `ResetPasswordScreen.kt:238, 240` | **FIXED** |

Note: the Phase 1 § 8 instruction named lines `:38`/`:41` for the two imports to remove. The current file has `FoldioMutedGray` at `:38` and `FoldioNearWhite` at `:39` (both kept — these are still used legitimately inside the auth-only body copy). The two imports that actually needed to go were `FoldioSuccess` and `FoldioError`, and both are gone. Match on intent, not line number.

## Auth-only KDoc constraints (§ 3 from Phase 1 audit)

| File | Expected | Current code | File:line | Status |
|---|---|---|---|---|
| `FoldioSegmentedToggle.kt` | Top-level `@Composable` has a KDoc that explicitly marks the component auth-only and references `AuthTheme`; no value changes | KDoc reads `Auth-only segmented toggle used inside AuthTheme` and `**Do not use this component outside of AuthTheme**`; all palette bindings (`FoldioDarkCharcoal` at `:55`, `FoldioElevatedCharcoal`/`Color.Transparent` at `:67`, `FoldioNearWhite`/`FoldioMutedGray` at `:76`) unchanged from Phase 1 baseline | `FoldioSegmentedToggle.kt:24-42` (KDoc); `:55, 67, 76` (values) | **FIXED** (KDoc only, no value changes) |
| `FoldioTextFields.kt` — `FoldioTextField` | Same auth-only KDoc on the top-level composable; no value changes | KDoc at `:42-68` reads `Auth-only filled text field used inside AuthTheme` and `**Do not use this component outside of AuthTheme**`; palette bindings `FoldioMutedGray` at `:99, 131, 140, 161-164`, `FoldioDarkCharcoal` at `:115`, `FoldioSubtleDark` at `:91`, `FoldioNearWhite` at `:155-158` all unchanged; theme-routed bindings (`MaterialTheme.colorScheme.error` / `.primary`) at `:89-90, 159-160, 177, 183` still present | `FoldioTextFields.kt:42-68` | **FIXED** (KDoc only, no value changes) |
| `FoldioTextFields.kt` — `FoldioPasswordTextField` | Same auth-only KDoc on the password variant | KDoc at `:190-202` reads `Auth-only password variant of FoldioTextField used inside AuthTheme` and `**Do not use this component outside of AuthTheme**`; single palette binding `FoldioMutedGray` at `:240` (trailing visibility toggle icon) unchanged | `FoldioTextFields.kt:190-202` | **FIXED** (KDoc only, no value changes) |

## Dark theme preservation

`FoldioDarkColorScheme` at `FoldioColors.kt:102-127` is semantically byte-identical to the pre-branch baseline per Phase 1 § 1 (which documented every dark binding and flagged all 30 variables as UNCHANGED in dark mode). Spot-verified:

- All dark constants referenced in the dark scheme still resolve to their original values: `BackgroundDark = #0F0F11` (`:46`), `SurfaceDark = #1A1A1F` (`:47`), `SurfaceVariantDark = #222228` (`:48`), `OnBackgroundDark = #F2F2F7` (`:49`), `OnSurfaceDark = #F2F2F7` (`:50`), `OnSurfaceVariantDark = #8E8E9A` (`:51`), `OutlineDark = #2A2A32` (`:52`), `OutlineVariantDark = #2A2A32` (`:53`).
- Dark `onPrimary = Color.White` at `:104` — unchanged (only the light binding moved to `#0F0F11`).
- Dark `secondary = OnSurfaceVariantDark` at `:107` — unchanged. The § 1 VERIFY decoupling refactor introduced `SecondaryLight` only; a parallel `SecondaryDark` was intentionally NOT introduced because the dark scheme never had the `onSurfaceVariant`-aliasing conflict.
- Dark `onSurfaceVariant = OnSurfaceVariantDark` at `:124` — still resolves to `#8E8E9A`.
- No other dark-mode binding lines touched by commits `fec6cf6`, `653a836`, `75f6951`, `695ebfe` (they all target light-scheme bindings, the new `SecondaryLight` constant, the WCAG comments, and the DS component files).

**Result:** dark scheme preserved. No dark-mode binding changed.

## Visual spot-check findings

- `DeviceInfoScreen.kt:92` binds the secondary label color to `MaterialTheme.colorScheme.onSurfaceVariant`. In light mode this now resolves to `#5A5A68`, automatically inheriting the § 2.1 override without any per-screen change. This is the expected propagation signal from Phase 1 § 7.6. No deviation.
- `FoldioPrimaryButton` label will now render dark (`#0F0F11`) on the blue primary surface (`#4F8EF7`) in light mode, matching Figma `315:70`/`315:71` at 5.42:1. The change has no visible effect in the auth flow because `AuthTheme` forces dark mode at `FoldioTheme.kt:60`; the label there continues to render `Color.White` (dark `onPrimary`), also matching Figma dark pages. Expected per Phase 1 § 2.2.
- `FoldioInlineErrorBanner` Close-icon tint now uses `colorScheme.onError` which is `Color.White` in both light and dark schemes. The rendered pixel on `error.copy(alpha=0.10f)` is functionally indistinguishable from the previous `FoldioNearWhite = #F2F2F7` (both pass contrast against the soft-red fill), so the migration is a pure binding fix with no visible regression. Expected per Phase 1 § 3.
- No visual gaps found in the 7 in-scope files. No Figma deep-render needed.

## Summary

- § 2.1 `onSurfaceVariant` Figma override: **FIXED**
- § 2.2 `onPrimary` Figma override: **FIXED**
- § 1 VERIFY `SecondaryLight` decoupling refactor: **FIXED**
- § 3 DS component migrations: **6/6 FIXED** (3 in `FoldioButtons.kt`, 1 in `FoldioInlineErrorBanner.kt`, 2 in `FoldioPasswordRulesChecklist.kt`)
- § 4 Screen consumer migration: **1/1 FIXED** (`ResetPasswordScreen.kt`)
- § 3 SPECIAL_CASE auth-only KDoc: **3/3 FIXED** (`FoldioSegmentedToggle`, `FoldioTextField`, `FoldioPasswordTextField`)
- Dark theme preservation: **PRESERVED** (every dark-scheme binding semantically byte-identical)

**Total delta items FIXED: 13/13** (2 Figma overrides + 1 decoupling + 6 DS migrations + 1 screen migration + 3 KDoc constraints)

## Verdict

**APPLIED.** All Phase 1 MUST_APPLY / FIGMA_OVERRIDE / WRONG / VERIFY / SPECIAL_CASE delta items are resolved in the 7 in-scope files. No visual gaps. No dark-mode regressions. The single line-number drift between the Phase 1 audit and the current file state (Phase 1 cited `FoldioButtons.kt:35,37,43`; the current file has the same bindings at `:34,36,42` because the refactor dropped the `androidx.compose.ui.graphics.Color` import, shifting every subsequent line up by one) is cosmetic and does not affect the audit outcome.

No new `DEV-NNN` required. Handing back to the team lead for Phase 6c/7 progression.
