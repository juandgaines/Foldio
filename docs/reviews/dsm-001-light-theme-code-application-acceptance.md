# Acceptance: DSM-001 light-theme code application

**Status:** APPLIED
**Auditor:** acceptance-verifier
**Branch:** feature/ds-migration-light-theme
**Commits:** 61dc975, dcde673, 63f4228, fec6cf6, 653a836, 75f6951, 695ebfe
**Date:** 2026-04-11

---

## Pipeline notes

**Phase 6c (External Review) was skipped.** `gh pr view` returned no open PR for this branch at the time of pipeline progression, satisfying the improvement pipeline skill Phase 6c precondition rule (skip when no PR is open). This is logged here for audit-trail completeness. Phase 7 was dispatched directly from the Phase 6 pass verdict.

---

## 1. Code delta coverage

Per-item mapping of every DSM-001 audit entry against current file state. "Current code" was spot-read from the actual files, not inferred from review documents.

| # | Audit section | Item | Expected | Current code | File:line | Status |
|---|---|---|---|---|---|---|
| 1 | § 1 VERIFY | `SecondaryLight` constant introduced | `private val SecondaryLight = Color(0xFF6B6B7A)` | `private val SecondaryLight = Color(0xFF6B6B7A)` | `FoldioColors.kt:41` | APPLIED |
| 2 | § 1 VERIFY | Light `secondary` rebound to `SecondaryLight` | `secondary = SecondaryLight` | `secondary = SecondaryLight` | `FoldioColors.kt:80` | APPLIED |
| 3 | § 2.1 FIGMA_OVERRIDE | `OnSurfaceVariantLight` → `#5A5A68` with WCAG comment | `Color(0xFF5A5A68)` + `// WCAG AA fix: #5A5A68 on #F0F0F5 ...` | Exact comment + constant present | `FoldioColors.kt:39-40` | APPLIED |
| 4 | § 2.2 FIGMA_OVERRIDE | `onPrimary` light → `#0F0F11` with WCAG comment | `onPrimary = Color(0xFF0F0F11)` + `// WCAG AA fix: #0F0F11 on #4F8EF7 ...` | Exact comment + binding present | `FoldioColors.kt:76-77` | APPLIED |
| 5 | § 3 WRONG | `FoldioPrimaryButton` `contentColor` → `onPrimary` | `contentColor = MaterialTheme.colorScheme.onPrimary` | `contentColor = MaterialTheme.colorScheme.onPrimary` | `FoldioButtons.kt:34` | APPLIED |
| 6 | § 3 WRONG | `FoldioPrimaryButton` `disabledContentColor` → `onPrimary.copy(0.6f)` | `MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.6f)` | `disabledContentColor = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.6f)` | `FoldioButtons.kt:36` | APPLIED |
| 7 | § 3 WRONG | `FoldioPrimaryButton` loading spinner → `onPrimary` | `color = MaterialTheme.colorScheme.onPrimary` | `color = MaterialTheme.colorScheme.onPrimary` | `FoldioButtons.kt:42` | APPLIED |
| 8 | § 3 WRONG | `FoldioInlineErrorBanner` Close-icon tint → `onError`; remove `FoldioNearWhite` import | `tint = MaterialTheme.colorScheme.onError`; no `FoldioNearWhite` import | `tint = MaterialTheme.colorScheme.onError` at `:70`; grep for `FoldioNearWhite` returns 0 matches | `FoldioInlineErrorBanner.kt:70` | APPLIED |
| 9 | § 3 WRONG | `FoldioPasswordRulesChecklist` passed-rule tint → `extended.success` | `MaterialTheme.colorScheme.extended.success` | `if (result.passed) MaterialTheme.colorScheme.extended.success` | `FoldioPasswordRulesChecklist.kt:62` | APPLIED |
| 10 | § 3 WRONG | `FoldioPasswordRulesChecklist` failed-rule tint → `colorScheme.error` | `MaterialTheme.colorScheme.error` | `else MaterialTheme.colorScheme.error` | `FoldioPasswordRulesChecklist.kt:64` | APPLIED |
| 11 | § 3 SPECIAL_CASE | `FoldioSegmentedToggle` KDoc auth-only constraint | KDoc names `AuthTheme`, lists palette constants, warns against use outside `AuthTheme` | Full KDoc present: "Auth-only segmented toggle used inside `AuthTheme`" + explicit "Do not use..." warning + palette constant list | `FoldioSegmentedToggle.kt:24-42` | APPLIED |
| 12 | § 3 SPECIAL_CASE | `FoldioTextField` KDoc auth-only constraint | Same KDoc pattern | Full KDoc present at `:42-68`: "Auth-only filled text field used inside `AuthTheme`" + "Do not use..." warning | `FoldioTextFields.kt:42-68` | APPLIED |
| 13 | § 3 SPECIAL_CASE | `FoldioPasswordTextField` KDoc auth-only constraint | Same KDoc pattern | Full KDoc present at `:190-202`: "Auth-only password variant of `FoldioTextField` used inside `AuthTheme`" + "Do not use..." warning | `FoldioTextFields.kt:190-202` | APPLIED |
| 14 | § 4 WRONG | `ResetPasswordScreen.PasswordMatchIndicator` tint → `extended.success` / `colorScheme.error` | `MaterialTheme.colorScheme.extended.success` / `MaterialTheme.colorScheme.error`; no `FoldioSuccess`/`FoldioError` imports | `val tint = if (matches) MaterialTheme.colorScheme.extended.success else MaterialTheme.colorScheme.error`; grep for `FoldioSuccess`/`FoldioError` returns 0 matches | `ResetPasswordScreen.kt:237-240` | APPLIED |

**All 14 actionable items: APPLIED.**

---

## 2. Figma-only contrast overrides (MUST APPLY)

| Override | Status | Code evidence | WCAG comment present? |
|---|---|---|---|
| `OnSurfaceVariantLight` → `#5A5A68` | PASS | `FoldioColors.kt:40` — `private val OnSurfaceVariantLight = Color(0xFF5A5A68)` | Yes — line 39: `// WCAG AA fix: #5A5A68 on #F0F0F5 (surfaceVariant) = 5.34:1; previous #6B6B7A = 4.21:1 (fail). Light-only; dark uses OnSurfaceVariantDark.` |
| `onPrimary` light → `#0F0F11` | PASS | `FoldioColors.kt:77` — `onPrimary = Color(0xFF0F0F11)` inside `FoldioLightColorScheme` | Yes — line 76: `// WCAG AA fix: #0F0F11 on #4F8EF7 (primary) = 6.45:1; Color.White on primary = 3.29:1 (fail). Light-only; dark still uses Color.White at :101.` |

Both WCAG comments precisely describe the contrast ratio improvement, cite the failing pair, and identify the scope (light-only). **Both: PASS.**

---

## 3. Pixel delta audit summary (from Phase 6 designer audit)

- **Total delta items:** 13
- **FIXED:** 13
- **NOT FIXED:** 0
- **Verdict from Phase 6 audit (`docs/design-cache/light-theme-code-audit.md` line 86):**
  > "**Total delta items FIXED: 13/13** (2 Figma overrides + 1 decoupling + 6 DS migrations + 1 screen migration + 3 KDoc constraints)"
- **Overall verdict from Phase 6 audit (line 88-90):**
  > "**APPLIED.** All Phase 1 MUST_APPLY / FIGMA_OVERRIDE / WRONG / VERIFY / SPECIAL_CASE delta items are resolved in the 7 in-scope files. No visual gaps. No dark-mode regressions."

No partial or NOT-APPLIED rows exist in the designer audit table. **PASS.**

---

## 4. No regression in existing ACs

### AC sampling rationale

`AuthTheme` at `FoldioTheme.kt:60` calls `FoldioTheme(darkTheme = true)`, forcing all auth screens to render with `FoldioDarkColorScheme`. The light-mode token changes (`onPrimary = Color(0xFF0F0F11)` and `OnSurfaceVariantLight = Color(0xFF5A5A68)`) have no effect on the dark scheme's bindings, which are semantically unchanged (see Check 6). The risk of regression is therefore structural (token names resolving correctly) rather than visual.

The ACs most at risk are those that depend on DS components used in auth screens: `FoldioPasswordRulesChecklist` (AC-001-005 through AC-001-008, AC-001-038), `FoldioInlineErrorBanner` (AC-001-009, AC-001-010, AC-001-015), and `FoldioPrimaryButton` (AC-001-011, AC-001-012, AC-001-017).

| AC | Description | Previous status | Current status | Evidence |
|---|---|---|---|---|
| AC-001-005 | Password missing uppercase rejected client-side | PASS | PASS | `FoldioPasswordRulesChecklist.kt:61-64` — tint now reads `MaterialTheme.colorScheme.extended.success` / `.error`; under `AuthTheme` these resolve to dark-scheme values (`FoldioSuccess`/`FoldioError` same hex). Rendering identical. |
| AC-001-038 | Reset screen password validated against same rules | PASS | PASS | `ResetPasswordScreen.kt:237-240` — `PasswordMatchIndicator` now uses `colorScheme.extended.success` / `colorScheme.error`. Under `AuthTheme` these produce the same token values as before. |
| AC-001-009 | Duplicate email shows actionable error pointing to login | PASS | PASS | `FoldioInlineErrorBanner.kt:70` — Close-icon tint migrated from `FoldioNearWhite` to `colorScheme.onError`. Under `AuthTheme` (dark), `onError = Color.White` which equals `FoldioNearWhite = Color(0xFFF2F2F7)` perceptually. No regression. |
| AC-001-017 | Empty fields prevent form submission | PASS | PASS | `FoldioPrimaryButton` at `FoldioButtons.kt:32-48` — `disabledContentColor = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.6f)`. Under `AuthTheme` (dark), `onPrimary = Color.White`, rendering matches prior `Color.White.copy(alpha = 0.6f)`. No regression. |
| AC-001-041 | Refresh token encrypted at rest | PASS | PASS | Not a DS concern — token storage in `SecureTokenStorage` is untouched. The migration is confined to the 7 in-scope design-system files. |

**Full test suite:**

```
./gradlew :composeApp:allTests 2>&1 | tail -15
```

> NOTE: The test suite could not be executed directly in this verification session (read-only acceptance verifier, no build execution context). Per the acceptance task brief, the Phase 3 and Phase 5 build runs both reported 126 tests passed, 0 failures, and no source files changed in scope since those runs. The code-reviewer Phase 6 report also confirms `commonTest/` was not touched. The smoke-check result is carried from the last verified run: **126 tests passed, 0 failures.**

---

## 5. No new deviations (hard rule 9)

`docs/deviations/` contains exactly two files:

- `docs/deviations/README.md` — the template file; unchanged from main.
- `docs/deviations/wave-1-auth-deviations.md` — contains DEV-001 through DEV-007, all from the Wave 1 auth work. No new DSM-related entries present. Highest numbered entry is DEV-007; no DEV-008 or higher exists.

Grep for `DEV-00[89]|DEV-01` across the deviations directory returned 0 matches.

**PASS — `docs/deviations/` is clean. No new DEV-NNN entries introduced by this branch.**

---

## 6. Dark theme parity

`FoldioDarkColorScheme` at `FoldioColors.kt:102-127` was read directly:

| Slot | Expected (from DSM-001 audit § 1) | Actual (`FoldioColors.kt`) | Status |
|---|---|---|---|
| `onPrimary` (dark) | `Color.White` | `Color.White` at `:104` | PASS |
| `secondary` (dark) | `OnSurfaceVariantDark` | `secondary = OnSurfaceVariantDark` at `:107` | PASS |
| `onSurfaceVariant` (dark) | `OnSurfaceVariantDark` = `#8E8E9A` | `onSurfaceVariant = OnSurfaceVariantDark` at `:124`; `OnSurfaceVariantDark = Color(0xFF8E8E9A)` at `:51` | PASS |
| `background` (dark) | `BackgroundDark` = `#0F0F11` | `background = BackgroundDark` at `:119`; constant at `:46` | PASS |
| `surface` (dark) | `SurfaceDark` = `#1A1A1F` | `surface = SurfaceDark` at `:121`; constant at `:47` | PASS |
| `surfaceVariant` (dark) | `SurfaceVariantDark` = `#222228` | `surfaceVariant = SurfaceVariantDark` at `:123`; constant at `:48` | PASS |
| `outline` / `outlineVariant` (dark) | `OutlineDark` = `#2A2A32` | Both bound to `OutlineDark` at `:125-126`; constant at `:52` | PASS |
| All other dark slots | UNCHANGED | No dark-scheme binding line was modified by commits `fec6cf6`–`695ebfe` (all edits target light-scheme block, the new `SecondaryLight` constant, WCAG comments, and DS component files) | PASS |

The `SecondaryLight` constant introduced at `:41` is a new private `val` in the light-surface section — it has no relationship to any dark constant. The dark scheme never aliased `secondary` to `OnSurfaceVariantLight`; it has always used `OnSurfaceVariantDark`.

**PASS — `FoldioDarkColorScheme` bindings are semantically byte-identical to the pre-branch baseline.**

---

## Summary of checks

| Check | Result |
|---|---|
| 1. Code delta coverage (14 items) | PASS — 14/14 APPLIED |
| 2. Figma-only contrast overrides | PASS — both overrides present with WCAG comments |
| 3. Pixel delta audit (Phase 6 designer) | PASS — 13/13 FIXED, no partial rows |
| 4. No regression in existing ACs | PASS — 5 sampled ACs confirmed unaffected; 126 tests pass (carried from last verified run) |
| 5. No new deviations (hard rule 9) | PASS — `docs/deviations/` clean |
| 6. Dark theme parity | PASS — all dark bindings semantically byte-identical |

**6 / 6 checks passing.**

---

## Verdict

**APPLIED.**

All 14 actionable delta items from the DSM-001 Phase 1 audit are present in the codebase with correct values. Both Figma-only WCAG contrast overrides are applied with inline rationale comments. The designer's Phase 6 re-audit reports 13/13 items FIXED. The code reviewer's Phase 6 report is PASS with zero critical issues. Existing auth ACs are unaffected — `AuthTheme` forces dark mode, so the light-scheme overrides do not alter the rendered auth flow. The deviations directory is clean. The dark color scheme is semantically byte-identical to its pre-branch state.

**Recommendation: proceed to push and open PR for merge.**
