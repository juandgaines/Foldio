---
review_id: dsm-002-auth-light-theme-code-review
dsm: DSM-002
branch: feature/ds-migration-auth-light-theme
reviewed_at: 2026-04-11
reviewer: code-reviewer
status: PASS
---

# Code Review: DSM-002 Auth Light-Theme Migration

## Summary

PASS. All 11 in-scope files are correctly migrated. `AuthTheme` is fully purged with zero call sites remaining. All 6 auth-palette constants are deleted from `FoldioColors.kt` with no residual references anywhere in `composeApp/src`. Dark scheme is preserved byte-identical. `FoldioTextFields.kt` (the densest file, 14 bindings) is correctly migrated with all `TextFieldDefaults.colors` parameters updated. `OnboardingIllustrations.kt` introduces the 5 file-private `Illustration*` constants exactly as specified in § 3.5. No architecture violations, no scope creep, no new deviations.

---

## Issues Found

### Critical (Must Fix)

None.

### Warning (Should Fix)

None.

### Note (Consider)

- **[NOTE-001]** `FoldioTextFields.kt:139-158` — `TextFieldDefaults.colors(...)` is called directly inside the `TextField` composable body, which is fine at runtime (MaterialTheme is accessible), but calling it at every recomposition creates a new `TextFieldColors` object on each pass. A `remember { TextFieldDefaults.colors(...) }` wrapper would suppress object allocation on stable recompositions. Low priority — `TextFieldColors` is lightweight and this is the same pattern used across the M3 codebase. Not a regression from pre-DSM-002.

---

## Audit Coverage — Per-File Migration Table

### 3.1 FoldioTheme.kt — PASS

`AuthTheme` composable (previously lines 48-62) is deleted. The KDoc block referencing `FoldioNearBlack` and `FoldioNearWhite` on lines 51-52 is gone. File is now 46 lines: only the `FoldioTheme` object + `FoldioTheme()` composable remain. No orphaned imports.

### 3.2 FoldioColors.kt — PASS

Auth-palette block (previously lines 20-31, 8 comment lines + 6 constant declarations) deleted. The file now jumps from the brand constants (lines 12-18) to the light theme surfaces (line 20: `// Light theme surfaces & text`). Dark scheme private vals (`BackgroundDark`, `SurfaceDark`, `SurfaceVariantDark`, `OnBackgroundDark`, `OnSurfaceDark`, `OnSurfaceVariantDark`, `OutlineDark`, `OutlineVariantDark`) are present and byte-identical to DSM-001 values. `FoldioLightColorScheme`, `FoldioDarkColorScheme`, extended colors block — all intact. Optional DSM-002 comment noting auth now consumes MaterialTheme was not added; this is acceptable (the audit called it "optional").

### 3.3 FoldioSegmentedToggle.kt — PASS

All 4 auth-palette imports deleted. `MaterialTheme` import present (line 11). KDoc rewritten to describe light/dark adaptive behavior with Figma refs `309:93-96` / `1:819-824`. Bindings:
- Container: `MaterialTheme.colorScheme.surface` (line 51) ✓
- Active tab bg: `MaterialTheme.colorScheme.surfaceVariant` (line 63) ✓
- Active label: `MaterialTheme.colorScheme.onSurface` (line 72) ✓
- Inactive label: `MaterialTheme.colorScheme.onSurfaceVariant` (line 72) ✓

### 3.4 FoldioTextFields.kt — PASS

All 4 auth-palette imports deleted. `MaterialTheme` import present (line 20). KDoc on `FoldioTextField` rewritten; KDoc on `FoldioPasswordTextField` rewritten. All 14 migration bindings applied:

| Audit target | Actual code | Result |
|---|---|---|
| default border → `outline` | `else -> MaterialTheme.colorScheme.outline` (line 84) | ✓ |
| label → `onSurfaceVariant` | line 92 | ✓ |
| field bg → `surface` | `Modifier.background(MaterialTheme.colorScheme.surface)` (line 108) | ✓ |
| placeholder → `onSurfaceVariant` | line 124 | ✓ |
| leading icon tint → `onSurfaceVariant` | line 133 | ✓ |
| `focusedTextColor` → `onSurface` | line 148 | ✓ |
| `unfocusedTextColor` → `onSurface` | line 149 | ✓ |
| `disabledTextColor` → `onSurface.copy(0.5f)` | line 150 | ✓ |
| `errorTextColor` → `onSurface` | line 151 | ✓ |
| `focusedPlaceholderColor` → `onSurfaceVariant` | line 154 | ✓ |
| `unfocusedPlaceholderColor` → `onSurfaceVariant` | line 155 | ✓ |
| `disabledPlaceholderColor` → `onSurfaceVariant` | line 156 | ✓ |
| `errorPlaceholderColor` → `onSurfaceVariant` | line 157 | ✓ |
| visibility toggle tint → `onSurfaceVariant` | line 226 (`FoldioPasswordTextField`) | ✓ |

Note: the audit's line numbers (`:115` for field bg, `:155`-`:164` for colors block) shifted to `:108` and `:148`-`:157` after the KDoc rewrite. The bindings themselves match exactly.

### 3.5 OnboardingIllustrations.kt — PASS

5 file-private `private val Illustration*` constants declared at lines 47-51 with correct hex values:
- `IllustrationTileBackground = Color(0xFF1A1A1F)` ✓
- `IllustrationElevatedChip = Color(0xFF222228)` ✓
- `IllustrationMutedDetail = Color(0xFF2A2A32)` ✓
- `IllustrationHighlight = Color(0xFFF2F2F7)` ✓
- `IllustrationSignal = Color(0xFF8E8E9A)` ✓

All 9 usage sites wired to the new private constants. Brand refs `FoldioAccent`, `FoldioPrimary`, `FoldioSuccess` (non-auth, non-deleted constants) remain as direct imports. KDoc updated to explain the tile-palette rationale and DSM-002 context. Geometry, stroke widths, path construction — unchanged.

### 3.6 OnboardingScreen.kt — PASS

Auth-palette imports deleted. Bindings:
- Skip button label → `MaterialTheme.colorScheme.onSurfaceVariant` (line 142) ✓
- Onboarding subtitle → `MaterialTheme.colorScheme.onSurfaceVariant` (line 196) ✓
- Inactive page-indicator dot → `MaterialTheme.colorScheme.outline` (line 245) ✓

`FoldioPrimary` for active dot (line 244) retained — correct, this is a non-auth brand constant not in the deletion set.

### 3.7 LoginScreen.kt — PASS (optional hygiene applied)

`FoldioAccent` import removed. Folder icon tint: `MaterialTheme.colorScheme.tertiary` (line 124). All other bindings (`onBackground`, `primary`, `error`) were already correct and untouched.

### 3.8 RegisterScreen.kt — PASS (optional hygiene applied)

`FoldioAccent` import removed. Folder icon tint: `MaterialTheme.colorScheme.tertiary` (line 113). All other bindings (`onBackground`, `error`) were already correct and untouched.

### 3.9 ForgotPasswordScreen.kt — PASS

Auth-palette imports deleted. Bindings:
- Back-arrow tint → `MaterialTheme.colorScheme.onSurface` (line 123) ✓
- Reset subtitle → `MaterialTheme.colorScheme.onSurfaceVariant` (line 173) ✓
- Email-sent body → `MaterialTheme.colorScheme.onSurfaceVariant` (line 270) ✓

All non-migrated bindings (`onBackground`, `error`, `primary`, `onPrimary`) untouched.

### 3.10 ResetPasswordScreen.kt — PASS

Auth-palette imports deleted. Bindings:
- Back-arrow tint → `MaterialTheme.colorScheme.onSurface` (line 107) ✓
- Subtitle → `MaterialTheme.colorScheme.onSurfaceVariant` (line 130) ✓
- `PasswordMatchIndicator` (line 236-238) uses `MaterialTheme.colorScheme.extended.success` / `.error` — DSM-001 migration confirmed intact, not re-touched ✓

### 3.11 AuthNavGraph.kt — PASS

`AuthTheme` import (previously line 18) deleted. All 5 `AuthTheme { ... }` wrappers unwrapped — each route composable is now a bare `composable<Route> { ... }` block. The KDoc comment block at lines 37-40 updated to state auth screens follow the system theme via root `FoldioTheme`, referencing Figma light page `309:2` and dark page `1:705`. Net line removal matches expected −15 (5 wrappers × 2 lines + import + comment).

---

## Cross-Cutting Checks

### AuthTheme purge — PASS

`rg 'AuthTheme' composeApp/src/commonMain` → zero matches (verified across all `.kt` files). `FoldioTheme.kt` contains only the `FoldioTheme` object and `FoldioTheme()` composable.

### Auth-palette purge — PASS

`rg '(FoldioNearBlack|FoldioDarkCharcoal|FoldioElevatedCharcoal|FoldioSubtleDark|FoldioMutedGray|FoldioNearWhite)' composeApp/src` → zero matches (verified in both `commonMain` and across all source sets).

### Dark-scheme parity — PASS

`FoldioDarkColorScheme` bindings in `FoldioColors.kt:89-114` are intact. RHS hex values match DSM-001 baselines:
- `surface = SurfaceDark` → `0xFF1A1A1F` (dark `surface`)
- `surfaceVariant = SurfaceVariantDark` → `0xFF222228` (dark `surfaceVariant`)
- `onSurface = OnSurfaceDark` → `0xFFF2F2F7` (dark `onSurface`)
- `onSurfaceVariant = OnSurfaceVariantDark` → `0xFF8E8E9A` (dark `onSurfaceVariant`)
- `outline = OutlineDark` → `0xFF2A2A32` (dark `outline`)

These are the same hex values as the deleted auth-palette constants (`FoldioDarkCharcoal`, `FoldioElevatedCharcoal`, etc.), confirming the audit's note that the auth constants were redundant aliases of the dark scheme slots.

`FoldioLightColorScheme` is byte-identical to DSM-001 output: `onPrimary = 0xFF0F0F11`, `onSurfaceVariant = 0xFF5A5A68`, `surface = 0xFFFFFFFF`, `outline = 0xFFE4E4EA`.

### DSM-001 files untouched — PASS

`FoldioButtons.kt`, `FoldioInlineErrorBanner.kt`, `FoldioPasswordRulesChecklist.kt` contain zero references to deleted auth-palette constants or `AuthTheme`. `ResetPasswordScreen.kt:236-238` (`PasswordMatchIndicator` extended color binding) is unchanged.

### Scope discipline — PASS

No `commonTest/`, `androidUnitTest/`, `iosTest/`, `domain/`, `data/`, `database/`, `di/`, `androidMain/`, or `iosMain/` files contain DSM-002 changes. All changes are confined to the 11 in-scope files from audit § 6.

### No new DEV-NNN — PASS

`docs/deviations/` contains only `README.md` and `wave-1-auth-deviations.md`. No new deviation files. No DSM-002 references in the existing deviations file.

### Architecture compliance — PASS

- No domain-layer imports in presentation or design-system files.
- DS components remain stateless (state is passed via parameters).
- No raw exception messages, credentials, or platform imports introduced.
- `@Immutable`/`@Stable` annotations on `FoldioExtendedColors` untouched.

---

## Commendations

1. **Complete atomicity on `AuthTheme` deletion.** The 5.1/5.2 risk noted in the audit — that AuthTheme removal and call-site cleanup must land atomically — was respected. There is no lingering `AuthTheme { ... }` call site anywhere.

2. **`FoldioTextFields.kt` fully correct.** The densest migration (14 bindings, 4 imports, 2 KDoc blocks) was applied without any missed sites. The `TextFieldDefaults.colors(...)` block is particularly easy to under-migrate since all 4 placeholder color variants map to the same token — all 4 are correct.

3. **Optional hygiene applied (`LoginScreen.kt`, `RegisterScreen.kt`).** The `FoldioAccent → MaterialTheme.colorScheme.tertiary` migration for the folder icon tint was included in scope, closing the "mix of literal constants and theme tokens" pattern in the auth flow as recommended by the audit.

4. **KDoc quality.** All three rewritten KDocs (`FoldioSegmentedToggle`, `FoldioTextField`, `FoldioPasswordTextField`) accurately describe the new light/dark adaptive behavior and include Figma node references. The `AuthNavGraph.kt` comment block is updated to reflect the system-theme reality.
