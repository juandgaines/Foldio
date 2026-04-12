---
id: DSM-001
slug: light-theme-code-application
severity: Medium
track: DS Migration
related_deviations: (none — no DEV-NNN in docs/deviations/wave-1-auth-deviations.md is adjacent to FoldioColors.kt, FoldioTheme.kt, or the DS component color bindings)
reported_at: 2026-04-11
---

# DSM-001: Apply Figma light theme to code

## Context

The Figma file gained a full 11-page light-theme mirror on 2026-04-10, backed by a `Foldio Colors` variable collection (30 vars × Light/Dark modes) with two Figma-only contrast overrides (`onSurfaceVariant` → `#5A5A68`, `onPrimary` → `#0F0F11`) that were deliberately NOT pushed to code pending a review. This run closes that gap: apply the two overrides, confirm the other 28 variable values already match code, and migrate the remaining hardcoded auth-palette usages that bypass `MaterialTheme` where doing so is safe. No dark-theme values change. Canonical reference: `docs/design-cache/light-theme.md`.

## 1. Variable value deltas

All 30 variables from the `Foldio Colors` collection, reconciled against `composeApp/src/commonMain/kotlin/com/plcoding/foldio/core/designsystem/theme/FoldioColors.kt`. Both modes listed so downstream review can confirm dark-mode parity.

| Variable | Current code value | Current file:line | Target light value | Target dark value | Status | Notes |
|---|---|---|---|---|---|---|
| `primary` | `FoldioPrimary` = `#4F8EF7` | `FoldioColors.kt:13`, used at `:73` + `:100` | `#4F8EF7` | `#4F8EF7` | UNCHANGED | Single brand hex; identical in both modes |
| `onPrimary` | `Color.White` (`#FFFFFF`) | `FoldioColors.kt:74` (light), `:101` (dark) | **`#0F0F11`** | `#FFFFFF` | **FIGMA_OVERRIDE** | Light-mode contrast fix; see § 2 |
| `primaryContainer` | `PrimaryContainerLight` = `#D7E5FD`, `PrimaryContainerDark` = `#1A3866` | `:54`, `:63` (used at `:75`, `:102`) | `#D7E5FD` | `#1A3866` | UNCHANGED | Matches Figma |
| `onPrimaryContainer` | `OnPrimaryContainerLight` = `#1A3866`, `OnPrimaryContainerDark` = `#D7E5FD` | `:55`, `:64` (used at `:76`, `:103`) | `#1A3866` | `#D7E5FD` | UNCHANGED | Matches Figma |
| `secondary` | light: `OnSurfaceVariantLight` = `#6B6B7A`; dark: `OnSurfaceVariantDark` = `#8E8E9A` | `:39`, `:49`, bound at `:77`, `:104` | `#6B6B7A` | `#8E8E9A` | VERIFY | Figma spec says light `secondary` = `#6B6B7A` and dark = `#8E8E9A`. Code already matches *values* (both via the `OnSurfaceVariant*` constants), but the coupling is fragile: if the § 2 override changes `OnSurfaceVariantLight` to `#5A5A68`, it also shifts `secondary` to `#5A5A68` unless explicitly decoupled. Recommend introducing a dedicated `SecondaryLight = Color(0xFF6B6B7A)` constant during Phase 3 to keep `secondary` and `onSurfaceVariant` independent. |
| `onSecondary` | `Color.White` / `BackgroundDark` = `#0F0F11` | `:78`, `:105` | `#FFFFFF` | `#0F0F11` | UNCHANGED | Matches Figma |
| `secondaryContainer` | `SecondaryContainerLight` = `#E4E4EA`, `SecondaryContainerDark` = `#2A2A32` | `:56`, `:65` (used at `:79`, `:106`) | `#E4E4EA` | `#2A2A32` | UNCHANGED | Matches Figma |
| `onSecondaryContainer` | `OnSecondaryContainerLight` = `#0F0F11`, `OnSecondaryContainerDark` = `#F2F2F7` | `:57`, `:66` (used at `:80`, `:107`) | `#0F0F11` | `#F2F2F7` | UNCHANGED | Matches Figma |
| `tertiary` | `FoldioAccent` = `#9B6FEB` | `:17`, used at `:81`, `:108` | `#9B6FEB` | `#9B6FEB` | UNCHANGED | Single brand hex; identical in both modes |
| `onTertiary` | `Color.White` / `BackgroundDark` = `#0F0F11` | `:82`, `:109` | `#FFFFFF` | `#0F0F11` | UNCHANGED | Matches Figma |
| `tertiaryContainer` | `TertiaryContainerLight` = `#EDE5FD`, `TertiaryContainerDark` = `#3D1E7A` | `:58`, `:67` (used at `:83`, `:110`) | `#EDE5FD` | `#3D1E7A` | UNCHANGED | Matches Figma |
| `onTertiaryContainer` | `OnTertiaryContainerLight` = `#3D1E7A`, `OnTertiaryContainerDark` = `#EDE5FD` | `:59`, `:68` (used at `:84`, `:111`) | `#3D1E7A` | `#EDE5FD` | UNCHANGED | Matches Figma |
| `error` | `FoldioError` = `#F24D4D` | `:16`, used at `:85`, `:112` | `#F24D4D` | `#F24D4D` | UNCHANGED | Single brand hex; identical in both modes |
| `onError` | `Color.White` | `:86`, `:113` | `#FFFFFF` | `#FFFFFF` | UNCHANGED | Matches Figma |
| `errorContainer` | `ErrorContainerLight` = `#FDE8E8`, `ErrorContainerDark` = `#7A1A1A` | `:60`, `:69` (used at `:87`, `:114`) | `#FDE8E8` | `#7A1A1A` | UNCHANGED | Matches Figma |
| `onErrorContainer` | `OnErrorContainerLight` = `#7A1A1A`, `OnErrorContainerDark` = `#FDE8E8` | `:61`, `:70` (used at `:88`, `:115`) | `#7A1A1A` | `#FDE8E8` | UNCHANGED | Matches Figma |
| `background` | `BackgroundLight` = `#F8F8FA`, `BackgroundDark` = `#0F0F11` | `:34`, `:44` (used at `:89`, `:116`) | `#F8F8FA` | `#0F0F11` | UNCHANGED | Matches Figma |
| `onBackground` | `OnBackgroundLight` = `#0F0F11`, `OnBackgroundDark` = `#F2F2F7` | `:37`, `:47` (used at `:90`, `:117`) | `#0F0F11` | `#F2F2F7` | UNCHANGED | Matches Figma |
| `surface` | `SurfaceLight` = `#FFFFFF`, `SurfaceDark` = `#1A1A1F` | `:35`, `:45` (used at `:91`, `:118`) | `#FFFFFF` | `#1A1A1F` | UNCHANGED | Matches Figma |
| `onSurface` | `OnSurfaceLight` = `#0F0F11`, `OnSurfaceDark` = `#F2F2F7` | `:38`, `:48` (used at `:92`, `:119`) | `#0F0F11` | `#F2F2F7` | UNCHANGED | Matches Figma |
| `surfaceVariant` | `SurfaceVariantLight` = `#F0F0F5`, `SurfaceVariantDark` = `#222228` | `:36`, `:46` (used at `:93`, `:120`) | `#F0F0F5` | `#222228` | UNCHANGED | Matches Figma |
| `onSurfaceVariant` | `OnSurfaceVariantLight` = `#6B6B7A`, `OnSurfaceVariantDark` = `#8E8E9A` | `:39`, `:49` (used at `:94`, `:121`) | **`#5A5A68`** | `#8E8E9A` | **FIGMA_OVERRIDE** | Light-mode contrast fix; see § 2 |
| `outline` | `OutlineLight` = `#E4E4EA`, `OutlineDark` = `#2A2A32` | `:40`, `:50` (used at `:95`, `:122`) | `#E4E4EA` | `#2A2A32` | UNCHANGED | Matches Figma |
| `outlineVariant` | `OutlineVariantLight` = `#E4E4EA`, `OutlineVariantDark` = `#2A2A32` | `:41`, `:51` (used at `:96`, `:123`) | `#E4E4EA` | `#2A2A32` | UNCHANGED | Matches Figma |
| `extended/success` | `FoldioSuccess` = `#23C55E` | `:14`, used at `:139`, `:148` | `#23C55E` | `#23C55E` | UNCHANGED | Single brand hex; identical in both modes |
| `extended/onSuccess` | `Color.White` | `:140`, `:149` | `#FFFFFF` | `#FFFFFF` | UNCHANGED | Matches Figma |
| `extended/warning` | `FoldioWarning` = `#F5A623` | `:15`, used at `:141`, `:150` | `#F5A623` | `#F5A623` | UNCHANGED | Single brand hex; identical in both modes |
| `extended/onWarning` | `Color.White` | `:142`, `:151` | `#FFFFFF` | `#FFFFFF` | UNCHANGED | Matches Figma |
| `extended/offline` | `FoldioOffline` = `#6B7280` | `:18`, used at `:143`, `:152` | `#6B7280` | `#6B7280` | UNCHANGED | Single brand hex; identical in both modes |
| `extended/onOffline` | `Color.White` | `:144`, `:153` | `#FFFFFF` | `#FFFFFF` | UNCHANGED | Matches Figma |

**Totals for § 1:** 30 variables — 27 UNCHANGED, 2 FIGMA_OVERRIDE (must apply in § 2), 1 VERIFY (decouple `secondary` from `onSurfaceVariant` during override application to avoid collateral damage). 0 variables where Figma and code values disagree aside from the two documented overrides.

## 2. Figma-only contrast overrides (MUST APPLY)

Both overrides are light-mode only. Dark theme values stay untouched. Both fix concrete WCAG AA failures in legibility-critical pairs, as verified by the contrast audit in `docs/design-cache/light-theme.md` § Contrast audit and documented in `.claude/agent-memory/designer/feedback_light_palette_contrast.md`.

### 2.1 `onSurfaceVariant` → `#5A5A68` (light only)

| Field | Value |
|---|---|
| Current code constant | `OnSurfaceVariantLight = Color(0xFF6B6B7A)` |
| Current code file:line | `composeApp/src/commonMain/kotlin/com/plcoding/foldio/core/designsystem/theme/FoldioColors.kt:39` |
| Current binding in `lightColorScheme` | `onSurfaceVariant = OnSurfaceVariantLight` at `FoldioColors.kt:94` |
| Target value | `Color(0xFF5A5A68)` |
| Rationale | `#6B6B7A` on `#F0F0F5` (`surfaceVariant`) = **4.21:1**, below WCAG AA 4.5:1. `#5A5A68` on `#F0F0F5` = **5.34:1** (body) / **5.97:1** measured on Figma `299:34`. Filled text-field placeholder was unreadable in light mode; this override makes it pass. |
| Where to land | Change the value on `FoldioColors.kt:39` to `Color(0xFF5A5A68)`, keep the constant name (`OnSurfaceVariantLight`) so other references don't need touching. Dark constant on `:49` (`#8E8E9A`) stays untouched. |
| Side-effect risk | The constant is ALSO bound to `secondary` at `FoldioColors.kt:77` (`secondary = OnSurfaceVariantLight`). Changing `OnSurfaceVariantLight` would shift `secondary` to `#5A5A68`. Figma says `secondary` light = `#6B6B7A`. **Fix during Phase 3:** introduce a dedicated `SecondaryLight = Color(0xFF6B6B7A)` constant and change `:77` to `secondary = SecondaryLight`. This is the § 1 VERIFY entry. |

### 2.2 `onPrimary` → `#0F0F11` (light only)

| Field | Value |
|---|---|
| Current code value | `Color.White` (`#FFFFFF`) |
| Current code file:line | `FoldioColors.kt:74` |
| Current binding in `lightColorScheme` | `onPrimary = Color.White` at `FoldioColors.kt:74` |
| Target value | `Color(0xFF0F0F11)` |
| Rationale | `#FFFFFF` on `#4F8EF7` (`primary`) = **3.29:1**, below WCAG AA 4.5:1 for normal text. `#0F0F11` on `#4F8EF7` = **6.45:1** (confirmed Figma `315:70`/`315:71` at 5.42:1 on the `error`-filled variant, and 6.45:1 on `primary`). Dialog confirm button labels and primary-filled button labels were hard to read in light mode; darkening the label instead of darkening the brand preserves `#4F8EF7` as the primary brand hex. |
| Where to land | Change `FoldioColors.kt:74` from `onPrimary = Color.White` to `onPrimary = Color(0xFF0F0F11)`. Dark binding on `:101` (`onPrimary = Color.White`) stays untouched. |
| Related (NOT in scope) | `FoldioPrimaryButton` at `FoldioButtons.kt:35` hardcodes `contentColor = Color.White` and `disabledContentColor = Color.White.copy(alpha = 0.6f)` at `:37` — this bypasses `onPrimary` entirely. See § 3 for the binding fix. If § 2.2 is applied but § 3 is not, the override has NO visible effect on `FoldioPrimaryButton` labels. |

## 3. DS component binding changes

All 8 DS component files scanned for `Color(0x...` (hardcoded), `Color.White` / `Color.Transparent`, `MaterialTheme.colorScheme.*` (tokenized), and direct auth-palette imports (`FoldioDarkCharcoal`, `FoldioMutedGray`, `FoldioNearWhite`, `FoldioSubtleDark`, `FoldioElevatedCharcoal`, `FoldioNearBlack`, `FoldioError`, `FoldioSuccess`, `FoldioAccent`, `FoldioPrimary`). Summary counts below; full table follows.

Auth palette is a dark-only, auth-only neutral set (see `FoldioColors.kt:20-31` doc comment). Components that use it INSIDE an `AuthTheme` wrapper (`FoldioTheme.kt:60`) are SPECIAL_CASE — the Figma auth flow is dark-only by design, so auth-only components do not need to migrate. Components that use the auth palette OUTSIDE an auth context would be WRONG.

| Component | Line | Current binding | Recommended binding | Status |
|---|---|---|---|---|
| **FoldioButtons.kt** | | | | |
| `FoldioPrimaryButton` containerColor | `:34` | `MaterialTheme.colorScheme.primary` | same | CORRECT |
| `FoldioPrimaryButton` contentColor | `:35` | `Color.White` | `MaterialTheme.colorScheme.onPrimary` | **WRONG** — bypasses § 2.2 override. Must migrate or § 2.2 has no visible effect on primary-button labels. |
| `FoldioPrimaryButton` disabledContainerColor | `:36` | `MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)` | same | CORRECT |
| `FoldioPrimaryButton` disabledContentColor | `:37` | `Color.White.copy(alpha = 0.6f)` | `MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.6f)` | **WRONG** — same reasoning as `:35` |
| `FoldioPrimaryButton` loading spinner color | `:43` | `Color.White` | `MaterialTheme.colorScheme.onPrimary` | **WRONG** — same reasoning |
| `FoldioSecondaryButton` border | `:64` | `MaterialTheme.colorScheme.outline` | same | CORRECT |
| `FoldioSecondaryButton` contentColor | `:66` | `MaterialTheme.colorScheme.primary` | same | CORRECT |
| `FoldioDestructiveButton` containerColor | `:86` | `MaterialTheme.colorScheme.error` | same | CORRECT |
| `FoldioDestructiveButton` text color | `:89` | `MaterialTheme.colorScheme.onError` | same | CORRECT |
| **FoldioInlineErrorBanner.kt** | | | | |
| Banner `error` ref | `:44` | `MaterialTheme.colorScheme.error` | same | CORRECT |
| Icon tint | `:71` | `FoldioNearWhite` (auth palette import at `:23`) | `MaterialTheme.colorScheme.onError` | **WRONG** — the banner is not an auth-only component; the Close icon must follow theme. The fill is `error.copy(alpha = 0.10f)` so the icon semantically sits on `onError` for contrast. Note the current value `#F2F2F7` already passes contrast on both light and dark `error`, but the token binding is wrong. |
| Banner text | `:65` | `MaterialTheme.colorScheme.error` | same | CORRECT (text is `error` color on `error.copy(alpha=0.10f)` — decorative use, passes) |
| **FoldioLayoutHelpers.kt** | | | | |
| Divider color | `:27` | `MaterialTheme.colorScheme.outlineVariant` | same | CORRECT |
| **FoldioPasswordRulesChecklist.kt** | | | | |
| Passed rule tint | `:61` | `FoldioSuccess` (import at `:19`) | `MaterialTheme.colorScheme.extended.success` | **WRONG** — bypasses theme. `extended.success` is already defined at `FoldioColors.kt:139`/`:148` with the same value; use the token so future theme-scoped changes propagate. Same applies to the `Text` color on `:71` (inherits `tint`). |
| Failed rule tint | `:61` | `FoldioError` (import at `:18`) | `MaterialTheme.colorScheme.error` | **WRONG** — same reasoning; `error` is identical in both modes so the runtime result is identical, but the binding must go through the theme. |
| **FoldioScaffold.kt** | | | | |
| (no color bindings) | — | — | — | CORRECT (pure layout) |
| **FoldioSegmentedToggle.kt** | | | | |
| Container background | `:49` | `FoldioDarkCharcoal` | same | SPECIAL_CASE — this component is auth-only and only ever rendered inside `AuthTheme` (forced dark). It intentionally uses the auth palette (see `FoldioColors.kt:20-25` doc comment). Leave as-is; add a Phase 3 KDoc note that it must never be used outside `AuthTheme`. |
| Active tab background | `:61` | `FoldioElevatedCharcoal` | same | SPECIAL_CASE — same reasoning |
| Active tab label | `:70` | `FoldioNearWhite` | same | SPECIAL_CASE — same reasoning |
| Inactive tab label | `:70` | `FoldioMutedGray` | same | SPECIAL_CASE — same reasoning |
| **FoldioStateComponents.kt** | | | | |
| Loading spinner color | `:24` | `MaterialTheme.colorScheme.primary` | same | CORRECT |
| Error-state text color | `:43` | `MaterialTheme.colorScheme.onSurfaceVariant` | same | CORRECT (will now resolve to `#5A5A68` in light after § 2.1 and render 5.34:1 against `surfaceVariant`) |
| Empty-state text color | `:68` | `MaterialTheme.colorScheme.onSurfaceVariant` | same | CORRECT (same) |
| **FoldioTextFields.kt** | | | | |
| borderColor branches | `:81-83` | error → `MaterialTheme.colorScheme.error`; focus → `MaterialTheme.colorScheme.primary`; default → `FoldioSubtleDark` | same | SPECIAL_CASE — this filled field is the auth-only variant. The `darkCharcoal` filled background (`:107`) is a deliberate Figma choice for dark auth and the error/focus branches already go through theme. Document the auth-only constraint in KDoc during Phase 3. |
| Label text color | `:91` | `FoldioMutedGray` | same | SPECIAL_CASE — auth-only label. Leave. |
| Filled field background | `:107` | `FoldioDarkCharcoal` | same | SPECIAL_CASE — see component-level rationale |
| Placeholder color | `:123`, `:153-156` | `FoldioMutedGray` | same | SPECIAL_CASE — auth-only |
| Leading icon tint | `:132`, `:224` | `FoldioMutedGray` | same | SPECIAL_CASE — auth-only |
| `focusedTextColor` / `unfocusedTextColor` / `disabledTextColor` / `errorTextColor` | `:147-150` | `FoldioNearWhite` (with `.copy(alpha=0.5f)` on disabled) | same | SPECIAL_CASE — auth-only |
| `cursorColor` / `errorCursorColor` | `:151-152` | `MaterialTheme.colorScheme.primary` / `.error` | same | CORRECT |
| Error icon tint | `:169` | `MaterialTheme.colorScheme.error` | same | CORRECT |
| Error text color | `:175` | `MaterialTheme.colorScheme.error` | same | CORRECT |

**Totals for § 3:** 6 WRONG entries across 3 files (`FoldioButtons.kt`: 3, `FoldioInlineErrorBanner.kt`: 1, `FoldioPasswordRulesChecklist.kt`: 2). 2 SPECIAL_CASE files (`FoldioSegmentedToggle.kt`, `FoldioTextFields.kt`) — both auth-only, leave with KDoc notes. All other bindings CORRECT.

## 4. Screen consumer inventory

Grep across `composeApp/src/commonMain/kotlin/com/plcoding/foldio/**/presentation/**/*.kt`. No file in presentation has a hardcoded `Color(0x...)` literal (verified with direct `Color\(0x` grep — zero matches). The auth flow screens import the auth-only palette intentionally because they run inside `AuthTheme` (dark-forced); those are SPECIAL_CASE. `OnboardingIllustrations.kt` is a decorative canvas inside `AuthTheme` and is also SPECIAL_CASE.

| File | Line | Token used | Status |
|---|---|---|---|
| **auth/presentation/onboarding/OnboardingScreen.kt** | | | |
| | `:144` | `FoldioMutedGray` | SPECIAL_CASE — Skip button label inside `AuthTheme` |
| | `:185` | `MaterialTheme.colorScheme.onBackground` | CORRECT |
| | `:198` | `FoldioMutedGray` | SPECIAL_CASE — auth subtitle |
| | `:246-247` | `FoldioPrimary` (active dot) / `FoldioSubtleDark` (inactive dot) | SPECIAL_CASE — auth flow page indicator; explicit brand + dark-charcoal, not tokenized |
| **auth/presentation/onboarding/OnboardingIllustrations.kt** | `:63`, `:75`, `:81`, `:89`, `:94`, `:102`, `:108`, `:120`, `:126`, `:133`, `:146`, `:176`, `:186`, `:191`, `:196`, `:201`, `:206`, `:224`, `:228`, `:260`, `:270`, `:276`, `:289`, `:297`, `:309`, `:314`, `:324` | mixed auth palette + brand (`FoldioDarkCharcoal`, `FoldioAccent`, `FoldioNearWhite`, `FoldioPrimary`, `FoldioElevatedCharcoal`, `FoldioSubtleDark`, `FoldioSuccess`, `FoldioMutedGray`) | SPECIAL_CASE — decorative `Canvas` drawings scoped to the auth onboarding flow; see file KDoc at `:40` ("use tokens from `FoldioColors.kt`"). Leave as-is. |
| **auth/presentation/login/LoginScreen.kt** | | | |
| | `:125` | `FoldioAccent` (Foldio logo tint) | SPECIAL_CASE — auth logo |
| | `:136` | `MaterialTheme.colorScheme.onBackground` | CORRECT |
| | `:203` | `MaterialTheme.colorScheme.primary` | CORRECT |
| | `:221` | `MaterialTheme.colorScheme.error` | CORRECT |
| **auth/presentation/passwordreset/ForgotPasswordScreen.kt** | | | |
| | `:125` | `FoldioNearWhite` (icon tint inside auth) | SPECIAL_CASE |
| | `:165` | `MaterialTheme.colorScheme.onBackground` | CORRECT |
| | `:175` | `FoldioMutedGray` | SPECIAL_CASE |
| | `:197` | `MaterialTheme.colorScheme.error` | CORRECT |
| | `:233` | `MaterialTheme.colorScheme.primary` (success-screen avatar) | CORRECT |
| | `:239` | `MaterialTheme.colorScheme.onPrimary` | CORRECT — will inherit § 2.2 override automatically. **Note:** because `AuthTheme` forces dark mode, the override never triggers here; this is the dark-theme path, `onPrimary` stays `#FFFFFF`. |
| | `:251` | `MaterialTheme.colorScheme.onBackground` | CORRECT |
| | `:265` | `MaterialTheme.colorScheme.onBackground` | CORRECT |
| | `:272` | `FoldioMutedGray` | SPECIAL_CASE |
| | `:285` | `MaterialTheme.colorScheme.primary` | CORRECT |
| **auth/presentation/passwordreset/ResetPasswordScreen.kt** | | | |
| | `:110` | `FoldioNearWhite` | SPECIAL_CASE |
| | `:122` | `MaterialTheme.colorScheme.onBackground` | CORRECT |
| | `:133` | `FoldioMutedGray` | SPECIAL_CASE |
| | `:216` | `MaterialTheme.colorScheme.primary` | CORRECT |
| | `:238` | `FoldioSuccess` / `FoldioError` (rule match indicator) | **WRONG** — same as § 3 rules checklist; should be `extended.success` / `colorScheme.error`. Runtime color is identical (single brand hex in both modes), but binding is wrong. In scope as a pre-existing violation. |
| **auth/presentation/register/RegisterScreen.kt** | | | |
| | `:114` | `FoldioAccent` | SPECIAL_CASE — auth logo |
| | `:125` | `MaterialTheme.colorScheme.onBackground` | CORRECT |
| | `:187` | `MaterialTheme.colorScheme.error` | CORRECT |
| **deviceinfo/presentation/DeviceInfoScreen.kt** | | | |
| | `:46` | `MaterialTheme.colorScheme.primary` | CORRECT |
| | `:56` | `MaterialTheme.colorScheme.surfaceContainer` | CORRECT |
| | `:66` | `MaterialTheme.colorScheme.onSurface` | CORRECT |
| | `:69` | `MaterialTheme.colorScheme.outlineVariant` | CORRECT |
| | `:92` | `MaterialTheme.colorScheme.onSurfaceVariant` | CORRECT — will inherit § 2.1 override automatically in light mode |
| | `:97` | `MaterialTheme.colorScheme.onSurface` | CORRECT |

**Totals for § 4:** 1 WRONG entry (`ResetPasswordScreen.kt:238` — rule match indicator bypasses theme tokens). Every other presentation-layer reference is either CORRECT (routed through `MaterialTheme.colorScheme`) or SPECIAL_CASE (auth-only palette inside `AuthTheme`). Zero hardcoded `Color(0x...)` literals in any presentation file.

## 5. Android / iOS drawable deltas

No drawable deltas. Verified:

- `composeApp/src/androidMain/**/*.xml` — no XML files
- `composeApp/src/iosMain/**/*.{xml,xcassets,json}` — no asset files
- `composeApp/src/androidMain/res/**/*` — no Android res directory
- `androidApp/src/main/res/` — only `strings.xml` and `themes.xml`; `themes.xml` inherits `Theme.Material3.DayNight.NoActionBar` and sets `statusBarColor` and `navigationBarColor` to `@android:color/transparent` (no palette hex values)

All theming flows through `MaterialTheme` + `FoldioColors.kt`. No platform-specific color resources exist. No drawable deltas to apply.

## 6. Test impact

Grep across `composeApp/src/commonTest/kotlin/` for color references (`Color\(0x`, `FoldioColors`, `FoldioLightColorScheme`, `FoldioDarkColorScheme`, `FoldioPrimary`, `FoldioSuccess`, `FoldioWarning`, `FoldioError`, `FoldioAccent`, `FoldioOffline`, `FoldioNearBlack`, `FoldioDarkCharcoal`, `FoldioElevatedCharcoal`, `FoldioSubtleDark`, `FoldioMutedGray`, `FoldioNearWhite`, `0xFF0F0F11`, `0xFF1A1A1F`, `0xFF222228`, `0xFF2A2A32`, `0xFF8E8E9A`, `0xFFF2F2F7`, `0xFF4F8EF7`, `0xFFF24D4D`, `0xFF23C55E`, `0xFFF5A623`, `0xFF9B6FEB`, `0xFF6B6B7A`, `0xFF5A5A68`, `0xFF6B7280`) returned **zero matches** across all 18 test files.

No test references any palette constant or theme scheme. Nothing to flag for code-reviewer / acceptance-verifier. Per hard rule 11 (existing tests locked baseline), the full test suite should pass unchanged after Phase 3 and a pure color refresh does not legitimately change any test contract.

## 7. Risk / rollout ordering

Ordered highest risk first. For a color-only migration the dominant risks are (a) unintended side-effects from constant aliasing (like the `secondary` / `onSurfaceVariant` coupling), (b) runtime-invisible overrides due to hardcoded colors bypassing the theme, and (c) auth-only code accidentally being touched.

### 7.1 `FoldioColors.kt` light scheme (HIGHEST)
Direct target. Two deliberate value changes (§ 2.1, § 2.2) plus one decoupling refactor (introduce `SecondaryLight`) to prevent the § 2.1 override from collaterally shifting `secondary`. Visual impact: filled text-field placeholders and primary-button labels become readable in light mode. Scope: `FoldioColors.kt` only. Risk mitigation: dark-theme block (`FoldioDarkColorScheme` at `:99-124`) must NOT be touched — add a test-run checkpoint to diff `FoldioDarkColorScheme` before/after.

### 7.2 `FoldioPrimaryButton` content binding (HIGH)
Without migrating `:35`, `:37`, `:43` from `Color.White` to `MaterialTheme.colorScheme.onPrimary`, the § 2.2 override has NO visible effect on the primary-button label in light mode — defeating the entire point of the override. This is the single highest-leverage fix because `FoldioPrimaryButton` is used everywhere. Scope: `FoldioButtons.kt` only. Risk: low; `onPrimary` is already defined and the dark-mode path (`onPrimary = Color.White` at `:101`) preserves identical rendering.

### 7.3 `FoldioPasswordRulesChecklist.kt` and `ResetPasswordScreen.kt:238` (MEDIUM)
The rule-indicator tints use `FoldioSuccess` / `FoldioError` directly. Runtime color is identical to `extended.success` / `colorScheme.error`, so the visual is unchanged — but the binding is wrong. Both checklists only run inside `AuthTheme` (dark-forced), so the visible-state impact in light mode is ZERO for these specific screens. Still in scope to clean up as DS hygiene. Scope: two files.

### 7.4 `FoldioInlineErrorBanner.kt` icon tint (MEDIUM)
Single `FoldioNearWhite` → `MaterialTheme.colorScheme.onError` swap at `:71`. The banner is not auth-only, so in light mode the icon currently renders as `#F2F2F7` on `error.copy(alpha=0.10f)`. Migrating to `onError` (currently `#FFFFFF` in both modes) produces a near-identical pixel, but the binding becomes correct. Scope: one file.

### 7.5 Auth-only components (LOWEST — leave alone)
`FoldioSegmentedToggle.kt`, `FoldioTextFields.kt` (filled-dark-charcoal variant), `OnboardingScreen.kt`, `OnboardingIllustrations.kt`, `LoginScreen.kt`, `ForgotPasswordScreen.kt`, `ResetPasswordScreen.kt`, `RegisterScreen.kt`. All SPECIAL_CASE: they live inside `AuthTheme(darkTheme = true)` per `FoldioTheme.kt:60` and use the auth palette (`FoldioNearBlack`, `FoldioDarkCharcoal`, `FoldioElevatedCharcoal`, `FoldioSubtleDark`, `FoldioMutedGray`, `FoldioNearWhite`) intentionally. Phase 3 should ONLY add KDoc notes ("must be used inside `AuthTheme`") on the two DS components — no behavioral changes.

### 7.6 `DeviceInfoScreen.kt` (NONE)
Pure `MaterialTheme.colorScheme.*` consumption. Will inherit § 2.1 (`onSurfaceVariant` at `:92`) automatically. Nothing to change. Flagged here to emphasize that the override propagates correctly to this screen with zero extra work — a good regression signal during Phase 4 audit.

### Escalation items (none)

No gaps that require a `DEV-NNN`. All WRONG entries in § 3 and § 4 can be fixed by `presentation-dev` within the normal migration scope. The `secondary` / `onSurfaceVariant` decoupling in § 1 VERIFY is an in-scope refactor, not a deviation.

## 8. Phase 3 agent scope

- **Primary agent:** `presentation-dev` (solo, no TeamCreate)
- **`shared-dev` status:** IDLE — DSM rule confirmed. No domain-, data-, or repository-layer changes are needed. All touched files are in the `core/designsystem/` layer and in `auth/presentation/` / `deviceinfo/presentation/` UI-only areas.
- **`android-dev` status:** IDLE — no drawable deltas per § 5
- **`ios-dev` status:** IDLE — no drawable deltas per § 5

**Files in scope (7 files):**

1. `composeApp/src/commonMain/kotlin/com/plcoding/foldio/core/designsystem/theme/FoldioColors.kt` — apply § 2.1 (`OnSurfaceVariantLight` → `#5A5A68`), § 2.2 (`onPrimary` light → `#0F0F11`), § 1 VERIFY (introduce `SecondaryLight = Color(0xFF6B6B7A)` and bind `secondary = SecondaryLight` at `:77` to decouple from `onSurfaceVariant`)
2. `composeApp/src/commonMain/kotlin/com/plcoding/foldio/core/designsystem/components/FoldioButtons.kt` — § 3 migrate `:35`, `:37`, `:43` from `Color.White` to `MaterialTheme.colorScheme.onPrimary` (and `.copy(alpha = 0.6f)` for disabled)
3. `composeApp/src/commonMain/kotlin/com/plcoding/foldio/core/designsystem/components/FoldioInlineErrorBanner.kt` — § 3 migrate `:71` icon tint from `FoldioNearWhite` to `MaterialTheme.colorScheme.onError`; remove `FoldioNearWhite` import on `:23`
4. `composeApp/src/commonMain/kotlin/com/plcoding/foldio/core/designsystem/components/FoldioPasswordRulesChecklist.kt` — § 3 migrate `:61` tints from `FoldioSuccess` / `FoldioError` to `MaterialTheme.colorScheme.extended.success` / `MaterialTheme.colorScheme.error`; remove the two auth-palette imports on `:18-19`
5. `composeApp/src/commonMain/kotlin/com/plcoding/foldio/core/designsystem/components/FoldioSegmentedToggle.kt` — § 3 SPECIAL_CASE; add KDoc "must be rendered inside `AuthTheme`" to the top-level `@Composable` declaration. No value changes.
6. `composeApp/src/commonMain/kotlin/com/plcoding/foldio/core/designsystem/components/FoldioTextFields.kt` — § 3 SPECIAL_CASE; add the same KDoc note on `FoldioTextField` and `FoldioPasswordTextField`. No value changes.
7. `composeApp/src/commonMain/kotlin/com/plcoding/foldio/auth/presentation/passwordreset/ResetPasswordScreen.kt` — § 4 migrate `:238` rule tint from `FoldioSuccess` / `FoldioError` to `MaterialTheme.colorScheme.extended.success` / `MaterialTheme.colorScheme.error`; remove the two auth-palette imports on `:38`/`:41`

**Files explicitly OFF-LIMITS:**

- Any `commonTest/` file (§ 6 — locked baseline per hard rule 11)
- `composeApp/src/commonMain/kotlin/com/plcoding/foldio/core/designsystem/theme/FoldioTheme.kt` (theme wiring already correct — reads the light/dark schemes conditionally)
- `composeApp/src/commonMain/kotlin/com/plcoding/foldio/core/designsystem/theme/FoldioShapes.kt`, `FoldioSpacing.kt`, `FoldioTypography.kt` (pure dp/sp tokens, no color concerns)
- `FoldioDarkColorScheme` block in `FoldioColors.kt:99-124` (dark mode must stay untouched)
- `OnboardingScreen.kt`, `OnboardingIllustrations.kt`, `LoginScreen.kt`, `ForgotPasswordScreen.kt`, `RegisterScreen.kt` (all SPECIAL_CASE auth-only; leave the auth-palette imports in place)
- Any `domain/`, `data/`, `database/` layer file
- Any `androidMain/` or `iosMain/` file
- `androidApp/src/main/res/values/themes.xml` (no palette hex values; leave alone)

## 9. Acceptance preview

Phase 7 acceptance-verifier should confirm:

1. **§ 1 value deltas applied.** `OnSurfaceVariantLight` at `FoldioColors.kt:39` is `Color(0xFF5A5A68)`. `onPrimary` binding at `FoldioColors.kt:74` is `Color(0xFF0F0F11)`. Dark scheme at `:99-124` byte-identical to pre-change. New `SecondaryLight = Color(0xFF6B6B7A)` constant exists and is referenced at `secondary = SecondaryLight` in `lightColorScheme`.
2. **§ 2 overrides cited.** Each override has a code-level comment referencing the WCAG contrast pair it fixes.
3. **§ 3 component WRONG entries resolved.** `FoldioPrimaryButton` uses `MaterialTheme.colorScheme.onPrimary` for all three `Color.White` call-sites. `FoldioInlineErrorBanner` icon tint = `MaterialTheme.colorScheme.onError`. `FoldioPasswordRulesChecklist` tint uses `extended.success` / `colorScheme.error`. `FoldioSegmentedToggle` and `FoldioTextFields` have the auth-only KDoc notes.
4. **§ 4 screen WRONG entries resolved.** `ResetPasswordScreen.kt:238` uses `extended.success` / `colorScheme.error`.
5. **Test suite unchanged.** Full `./gradlew :composeApp:allTests` passes without any test file modifications.
6. **No new DEV-NNN.** `docs/deviations/wave-1-auth-deviations.md` byte-identical before/after Phase 3. No new deviation files created.
7. **Visual spot-check in light mode.** Dialog confirm button label on `primary`-filled button is visibly dark (not white). Filled text-field placeholder on `surfaceVariant` is readable against the light container. Dark mode unchanged.
