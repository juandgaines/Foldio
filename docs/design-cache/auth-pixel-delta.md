# Auth Screens — Pixel Delta (Figma → Implementation)

Authored by designer agent on 2026-04-10. Source: Figma file `p3GmbWG5ZFgHFM4BzXHzCw`, auth frame `1:705`.

Verified live against Figma via MCP `get_screenshot` for nodes `1:805` (Sign In), `1:906` (Create Account), `1:721` (Onboarding 1), `1:1057` (Forgot Password), `1:1101` (Reset Email Sent). Design cache entries at `docs/design-cache/auth-login-register.md` and `docs/design-cache/auth-onboarding-reset.md` match the live Figma screenshots and are treated as authoritative.

## Summary

The implementation is semantically correct (right components, right flow, right copy) but visually diverges from Figma on nearly every screen. The biggest issue is that the auth screens in Figma are **dark-mode-only**: they always render on `#0F0F11` with `#F2F2F7` text regardless of system theme. The current code uses `MaterialTheme.colorScheme` tokens, so in a light environment the whole flow flips to white-on-black and the "Foldio" identity (purple folder glyph, vivid-sky-blue CTAs on charcoal) is lost. On top of that, several design-system primitives (text field, primary button, primary text field chrome) don't match Figma exactly — OutlinedTextField renders a floating label and an outer 16dp margin that Figma never shows. Structural deltas are also present: **Login and Register are missing the segmented Sign In / Create Account tab toggle entirely, and the purple `folder_open` app icon above the wordmark is missing from both screens.** Onboarding has placeholder illustrations (a gray rounded box) instead of the per-page vector art, and password rules (the checklist) are not rendered at all on Register or Reset Password. Nothing about the screens is catastrophic to re-do — the fixes are: (1) force dark colors + add new tokens for auth-specific gray shades, (2) add the two missing compound components (tab toggle + password-rules checklist), (3) replace `OutlinedTextField` chrome with a filled, bordered, uppercase-label text field that matches Figma, (4) add top-of-screen app-icon+wordmark header to Login/Register, (5) render real onboarding illustrations.

## Screen 1: Login

### Figma reference
- Node ID: `1:805` (Sign In — Default), `1:852` (Sign In — Error)
- Direct link: https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=1-805
- Screenshot: verified live 2026-04-10 via MCP. (Recommend dev team save to `docs/design-cache/screenshots/auth-login.png` via MCP when Figma access is available.)

### Pixel spec from Figma (authoritative)
| Element | Property | Figma value | Current token / equivalent |
|---|---|---|---|
| Screen background | color | `#0F0F11` | `colorScheme.background` — resolves light in light mode |
| App icon (folder_open) | size / color | 44dp `#9B6FEB` | `FoldioAccent` token exists, glyph not rendered |
| Wordmark "Foldio" | font | Inter ExtraBold 26sp / ~32lh / `#F2F2F7` | `headlineMedium` = 26sp ExtraBold (OK) |
| Segmented tab toggle container | size / bg / radius | 342×45dp `#1A1A1F` r=12 pad=4dp | Does not exist in DS |
| Tab — active | size / bg / radius / text | 167×37dp `#222228` r=9 Inter SemiBold 14sp `#F2F2F7` | n/a |
| Tab — inactive | size / bg / text | 167×37dp transparent Inter SemiBold 14sp `#8E8E9A` | n/a |
| Field label "EMAIL"/"PASSWORD" | font / case | Inter Medium 12sp `#8E8E9A` UPPERCASE | labelMedium ~12sp but M3 OutlinedTextField floats a label inside the border — not an uppercase label above the field |
| Field container | w×h / bg / border / radius | 342×48dp `#1A1A1F` 1dp `#2A2A32` r=12 | OutlinedTextField transparent bg, outline is `outline` token — wrong in light mode |
| Field border — focused | color | `#4F8EF7` | `primary` (OK) |
| Field border — error | color | `#F24D4D` | `error` (OK) |
| Field input text | font | Inter Regular 15sp `#F2F2F7` | bodyLarge is Medium 15sp — weight off |
| Password visibility icon | size / color | 18dp `#8E8E9A` | 24dp default IconButton — too large |
| Primary button | w×h / bg / radius | 342×48dp `#4F8EF7` r=12 | 48dp min (OK), `primary` color (OK), radius 12dp (OK) |
| Primary button text | font | Inter SemiBold 15sp `#FFFFFF` | labelLarge SemiBold 15sp (OK) |
| "Forgot password?" link | font | Inter Medium 13sp `#4F8EF7` | bodyMedium Medium 14sp — size 1sp off, color `primary` (OK) |
| Error banner (when shown) | w×h / bg / border / radius / text | 342×44dp `#F24D4D` @10% / 1dp `#F24D4D` @30% / r=12 / Inter Regular 13sp `#F24D4D` + close icon 18dp `#F2F2F7` | Not rendered inline — errors surface via Snackbar |
| Top padding (status bar → icon) | gap | 72dp | Current: `spacing.xl` (32dp) + scaffold insets |
| Icon → wordmark | gap | 10dp | Current: `spacing.sm` (8dp) — close |
| Wordmark → tab toggle | gap | 36dp | n/a (toggle missing) |
| Horizontal padding | left/right | 24dp | `spacing.lg` = 24dp (OK) |

### Current implementation
- File: `composeApp/src/commonMain/kotlin/com/plcoding/foldio/auth/presentation/login/LoginScreen.kt`
- Uses: `FoldioScaffold`, `FoldioTextField`, `FoldioPasswordTextField`, `FoldioPrimaryButton`, `TextButton` for "Forgot password?" and "Don't have an account?"

### Deltas
1. **[LOGIN-BG-1] MUST FIX — Auth flow is dark-only in Figma.** `LoginScreen` draws on `MaterialTheme.colorScheme.background`, so in light mode the screen renders white with dark text. Figma always uses `#0F0F11`. Either force dark mode for the entire auth nav graph via an `AuthTheme` wrapper, or introduce a dedicated `authBackground` token.
2. **[LOGIN-HEADER-1] MUST FIX — App icon missing.** Figma shows a 44dp `folder_open` Material Symbols Outlined glyph in `#9B6FEB` centered above the wordmark. Current code renders only the "Foldio" text. Add the icon (use `Icons.Filled.Folder` or the outlined variant) with `tint = FoldioAccent` and 10dp gap to the wordmark.
3. **[LOGIN-TAB-1] MUST FIX — Segmented Sign In / Create Account toggle is missing.** Figma treats Login and Register as one screen with a sticky 342×45dp segmented toggle (container `#1A1A1F`, active pill `#222228`, labels Inter SemiBold 14sp). Current code uses a `TextButton` with "Don't have an account?" at the bottom. This is a fundamental navigation pattern difference. Add a new DS component `FoldioSegmentedToggle(options, selectedIndex, onSelect)` and place it directly below the header on both LoginScreen and RegisterScreen.
4. **[LOGIN-FIELD-1] MUST FIX — Text field chrome does not match.** `FoldioTextField` uses `OutlinedTextField` which (a) floats the label inside the border, (b) leaves the container transparent, and (c) animates a cutout in the border. Figma uses a filled rectangle (`#1A1A1F`), 1dp border (`#2A2A32` default, `#4F8EF7` focused, `#F24D4D` error), 12dp radius, a **separate uppercase label above the field** ("EMAIL" / "PASSWORD" Inter Medium 12sp `#8E8E9A` with 6dp gap), and placeholder inside. Rewrite `FoldioTextField` to use a basic `BasicTextField` (or `TextField` with filled, labelless config) wrapped in a `Column` that renders the uppercase label above.
5. **[LOGIN-LABEL-1] SHOULD FIX — Labels should be uppercase.** Currently `label = stringResource(Res.string.email_label)` passes the string as-is. In Figma the label reads "EMAIL" / "PASSWORD" in all-caps. Either uppercase the resource values or apply `text.uppercase()` / `TextStyle(textTransform = ...)` when rendering the label inside the new field component.
6. **[LOGIN-PWICON-1] SHOULD FIX — Password visibility icon is too large.** Figma shows 18dp `#8E8E9A`. Default `IconButton` renders 24dp inside a 48×48dp hit target; tighten the icon via `Icon(modifier = Modifier.size(18.dp), tint = onSurfaceVariant)`.
7. **[LOGIN-ERR-1] MUST FIX — Error banner pattern is missing.** Figma's error state (1:852) shows an inline 44dp banner between the tab toggle and the first field: `#F24D4D @ 10%` fill, 1dp `#F24D4D @ 30%` border, 12dp radius, 13sp red text on the left, dismiss X on the right. Current code pops a Snackbar instead. Add a `FoldioInlineErrorBanner(text, onDismiss, modifier)` DS component and render it in `LoginState` when the user just hit an invalid-credentials or network error.
8. **[LOGIN-ERR-2] SHOULD FIX — Error state should also recolor the password field border to red.** Figma 1:852 shows the password field border in `#F24D4D` at the same time as the banner is visible. The current implementation can already do this via `passwordError`, but the ViewModel wiring should set `passwordError` whenever a credential mismatch occurs so the visual matches.
9. **[LOGIN-FORGOT-1] SHOULD FIX — "Forgot password?" link size.** Figma is 13sp Inter Medium. Code uses `bodyMedium` = 14sp. Either use `bodySmall` (13sp but Normal weight) or add a new typography style. Small but visible difference.
10. **[LOGIN-BOTTOM-1] MUST FIX — Remove the bottom "Don't have an account?" TextButton.** Once the tab toggle is added, this link becomes redundant and directly contradicts the Figma layout (Figma has nothing below "Forgot password?" at the bottom of Login).
11. **[LOGIN-SPC-1] SHOULD FIX — Top spacing.** Figma has 72dp from the top safe-area to the app icon. Current is `spacing.xl = 32dp` plus the scaffold inset, which typically resolves to ~56dp on iPhone. Add `VerticalSpacer(height = 40.dp)` after inset, or introduce `spacing.xxl = 48.dp` combined with the inset.
12. **[LOGIN-OFFLINE-1] NICE TO HAVE — Offline indicator is a bare red Text.** Figma doesn't show an offline variant for Login, but if this stays in, it should use the inline error banner component (item LOGIN-ERR-1) so visually it fits the system.

### Severity
- **MUST FIX:** LOGIN-BG-1, LOGIN-HEADER-1, LOGIN-TAB-1, LOGIN-FIELD-1, LOGIN-ERR-1, LOGIN-BOTTOM-1
- **SHOULD FIX:** LOGIN-LABEL-1, LOGIN-PWICON-1, LOGIN-ERR-2, LOGIN-FORGOT-1, LOGIN-SPC-1
- **NICE TO HAVE:** LOGIN-OFFLINE-1

---

## Screen 2: Register (Create Account)

### Figma reference
- Node IDs: `1:906` (typing), `1:975` (409 error)
- Direct link: https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=1-906
- Screenshot: verified live 2026-04-10 via MCP. Visible features: same header as Login, segmented toggle with "Create Account" active, email field with `your@email.com` placeholder, focused password field with "Pass1!" visible and blue border, password rules checklist (currently 4 rules in Figma — the "lowercase" rule is the known GAP-1), disabled Create Account button in darker blue.

### Pixel spec from Figma
Inherits everything from Login (background, header, toggle, text field chrome, primary button). Additional elements:

| Element | Property | Figma value | Current token / equivalent |
|---|---|---|---|
| Password rule item container | w×h / spacing | 342dp wide × 14.5dp each, 5dp gap | Does not exist |
| Rule icon — passed | glyph / size / color | Material Symbols "check" 13dp `#23C55E` | `FoldioSuccess` exists, no component |
| Rule icon — failed | glyph / size / color | Material Symbols "close" 13dp `#F24D4D` | `FoldioError` exists, no component |
| Rule text | font | Inter Regular 12sp, `#23C55E` passed / `#F24D4D` failed | `labelMedium` Medium 12sp — weight off |
| Rule-to-button gap | gap | ~15dp | n/a |
| Below-field error (409 pattern) | layout | 6dp below field → icon 13dp `#F24D4D` + "An account with this email already exists" 12sp | Not rendered this way |
| Disabled CTA opacity | value | ~0.4 (visible in 1:906) | Default Material disabled alpha |

### Current implementation
- File: `composeApp/src/commonMain/kotlin/com/plcoding/foldio/auth/presentation/register/RegisterScreen.kt`
- Uses: Same primitives as Login, plus a `confirmPassword` field that does not exist in Figma.

### Deltas
1. **[REG-ALL-1]** All Login deltas apply identically: LOGIN-BG-1, LOGIN-HEADER-1, LOGIN-TAB-1, LOGIN-FIELD-1, LOGIN-LABEL-1, LOGIN-PWICON-1, LOGIN-ERR-1, LOGIN-BOTTOM-1, LOGIN-SPC-1. (Do not duplicate in the tracker — apply via the shared DS fixes.)
2. **[REG-CONFIRM-1] MUST FIX — Remove the Confirm Password field.** Figma's Create Account screen (1:906) has NO confirm-password field. It uses a single password field plus a live rules checklist. The confirm pattern only exists on Reset Password. Remove `FoldioPasswordTextField` for `state.confirmPassword` from `RegisterScreen.kt` and delete the corresponding state/action.
3. **[REG-RULES-1] MUST FIX — Password rules checklist is missing.** Figma shows a live-validating 5-rule checklist directly below the password field. Current screen renders nothing. Add a new DS component `FoldioPasswordRulesChecklist(rules: List<PasswordRule>)` where each rule item is `Row(spacedBy=6dp) { Icon(13dp) + Text(Inter Regular 12sp) }` with 5dp vertical spacing between rules. The canonical rule order per GAP-1 is: 9 characters, lowercase, uppercase, digit, special character.
4. **[REG-RULES-2] MUST FIX — Rule set must include "at least one lowercase letter."** GAP-1 in the existing cache. The API requires this rule; the checklist must surface it regardless of whether Figma has been updated.
5. **[REG-CTA-1] MUST FIX — Create Account button should be disabled until all 5 rules pass AND email is non-blank.** Current code only disables on loading/offline. Figma's 1:906 shows the button in `#4F8EF7 @ ~0.4` opacity while "Pass1!" fails rules.
6. **[REG-CTA-2] SHOULD FIX — Disabled CTA visual.** Material's default disabled alpha tints the button with `onSurface @ 12%`. Figma uses the primary blue at reduced opacity. Apply `colors = ButtonDefaults.buttonColors(disabledContainerColor = FoldioPrimary.copy(alpha = 0.4f), disabledContentColor = Color.White.copy(alpha = 0.6f))` on `FoldioPrimaryButton`.
7. **[REG-ERR-1] SHOULD FIX — 409 "account exists" should use the below-field helper pattern.** Figma 1:975 shows a red error_outline icon inside the email field (18dp) plus a helper row (icon 13dp + text 12sp Inter Regular in `#F24D4D`) 6dp below the field. The new `FoldioTextField` design (item LOGIN-FIELD-1) should support an `error: String?` param that renders this pattern directly.

### Severity
- **MUST FIX:** REG-CONFIRM-1, REG-RULES-1, REG-RULES-2, REG-CTA-1
- **SHOULD FIX:** REG-CTA-2, REG-ERR-1

---

## Screen 3: Onboarding

### Figma reference
- Node IDs: `1:721` (step 1), `1:749` (step 2), `1:775` (step 3)
- Direct link: https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=1-721
- Screenshot verified live 2026-04-10: each page has a distinct rich vector illustration (step 1 = purple/blue file cards with phone/sync/laptop chips, step 2 = cloud + offline bolt, step 3 = padlock with AES-256-GCM label). Skip button is top-right, dots + heading + body + primary button are bottom-anchored.

### Pixel spec from Figma
| Element | Property | Figma value | Current token |
|---|---|---|---|
| Background | color | `#0F0F11` | colorScheme.background |
| Skip button | font / color | Inter Medium 14sp `#8E8E9A` | bodyMedium Medium 14sp, `onSurfaceVariant` (OK on token, weight OK) |
| Skip position | layout | Top-right, y≈58 from safe-area | Row with Arrangement.End — close |
| Illustration area | w×h / position | 390×380dp centered from y≈183 | Placeholder `Box(240×240dp, primaryContainer)` — wrong |
| Page dots — active | w×h / radius / color | 28×8dp, r=4, `#4F8EF7` | `28×8dp`, CircleShape, `primary` — shape OK, color OK |
| Page dots — inactive | w×h / radius / color | 8×8dp, r=4, `#2A2A32` | 8×8dp, `outline` — token is `#2A2A32` (OK) |
| Dots-to-heading gap | gap | ~24dp | `spacing.lg = 24dp` via VerticalSpacer (OK) |
| Heading | font | Inter ExtraBold 28sp `#F2F2F7` | `headlineMedium` is 26sp ExtraBold — 2sp off |
| Heading-to-body gap | gap | ~12dp | `spacing.sm = 8dp` — a hair tight |
| Body | font | Inter Regular 15sp `#8E8E9A` | `bodyMedium` = Medium 14sp `onSurfaceVariant` — size + weight off |
| Body-to-button gap | gap | ~32dp | `spacing.lg = 24dp` — a hair tight |
| Primary button | w×h / bg / radius / text | 342×48dp `#4F8EF7` r=12, "Next" / "Get Started" Inter SemiBold 15sp white | OK (via FoldioPrimaryButton) |
| Button bottom safe-area gap | gap | ~16dp | `spacing.md = 16dp` — OK |

### Current implementation
- File: `composeApp/src/commonMain/kotlin/com/plcoding/foldio/auth/presentation/onboarding/OnboardingScreen.kt`

### Deltas
1. **[ONB-BG-1] MUST FIX — Dark-mode-only.** Same as LOGIN-BG-1. Onboarding is always dark in Figma.
2. **[ONB-ILLUS-1] MUST FIX — Placeholder gray box instead of real illustrations.** Code has a `TODO(designer)` comment and renders a `Box(240×240, primaryContainer)` placeholder. Figma has 3 distinct 390×380dp vector illustrations. Recommended approach: export each Figma illustration as SVG/PNG via the Figma export dialog, drop into `composeApp/src/commonMain/composeResources/drawable/onboarding_1.xml`, `onboarding_2.xml`, `onboarding_3.xml`, and reference via `Image(painterResource(Res.drawable.onboarding_1))`. Until assets are provided, at minimum use three distinct colored placeholders (blue, purple, green) so the pages are visually distinguishable.
3. **[ONB-HEADING-1] SHOULD FIX — Heading font size.** Figma uses 28sp Inter ExtraBold. `headlineMedium` is 26sp. Either override the heading on this screen to `displaySmall` (28sp ExtraBold, matches exactly), or update `headlineMedium` to 28sp (risks cascading changes — prefer the override).
4. **[ONB-BODY-1] SHOULD FIX — Body text weight + size.** Figma: Inter **Regular** 15sp. Current: `bodyMedium` = **Medium** 14sp. Use `bodyLarge` (15sp) but override weight to `FontWeight.Normal`, or add a new `onboardingBody` style.
5. **[ONB-BODY-2] SHOULD FIX — Body color.** Figma is `#8E8E9A` (muted gray). `onSurfaceVariant` resolves correctly in dark mode but will drift in light mode — fix once ONB-BG-1 is resolved.
6. **[ONB-LAYOUT-1] SHOULD FIX — Layout should pin content to bottom 40% of screen, not center the pager.** Figma keeps the illustration in the upper ~60% and pins dots/heading/body/CTA to the bottom. Current code uses `HorizontalPager` with `weight(1f)` which centers the whole pager. Introduce a structural split: top 60% for the pager (illustration only), bottom 40% for dots + text + button pinned at the bottom via `Spacer(weight=1f)` or a bottom-aligned column.
7. **[ONB-SKIP-1] MINOR — Skip button is correctly hidden on the last page (matches Figma behavior).** No action needed; positive finding, keep as-is.
8. **[ONB-DOT-COLOR-1] NICE TO HAVE — Inactive dot uses `outline` which is `#2A2A32` in dark. Works today. If light mode is ever re-enabled, will break. Pin to `FoldioColors.SubtleDark` (a new token).

### Severity
- **MUST FIX:** ONB-BG-1, ONB-ILLUS-1
- **SHOULD FIX:** ONB-HEADING-1, ONB-BODY-1, ONB-BODY-2, ONB-LAYOUT-1
- **NICE TO HAVE:** ONB-DOT-COLOR-1

---

## Screen 4: Forgot Password (request reset)

### Figma reference
- Node ID: `1:1057`
- Direct link: https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=1-1057
- Screenshot verified live 2026-04-10: status bar at top, arrow_back icon, heading "Reset your password", body copy, single EMAIL field (focused with blue border), "Send reset link" button pinned to the bottom.

### Pixel spec from Figma
| Element | Property | Figma value | Current token |
|---|---|---|---|
| Background | color | `#0F0F11` | background token |
| Back icon | glyph / size / color | arrow_back 22dp `#F2F2F7` | Icons.AutoMirrored.Filled.ArrowBack (default 24dp) `onBackground` — 2dp too large |
| Heading | font | Inter ExtraBold 26sp `#F2F2F7` | headlineMedium 26sp ExtraBold (OK) |
| Body | font | Inter Regular 14sp `#8E8E9A` | bodyMedium Medium 14sp — weight off |
| Form width | w | 294dp (note: narrower than Login's 342dp because horizontal padding is 48dp, not 24dp) | Current uses `spacing.lg = 24dp` (= 342dp width) — wrong width |
| Send reset link CTA | position | Pinned ~32dp above home indicator | Current: stacked after field via `VerticalSpacer` — no pinning |
| Status bar | presence | Shown in Figma mock (cosmetic) | Scaffold handles this automatically — OK |

### Current implementation
- File: `composeApp/src/commonMain/kotlin/com/plcoding/foldio/auth/presentation/passwordreset/ForgotPasswordScreen.kt`
- Implements both the "request reset" view and the "email sent" view in one composable, branching on `state.isEmailSent`.

### Deltas
1. **[FP-BG-1] MUST FIX — Dark-mode-only.** Same root cause as LOGIN-BG-1.
2. **[FP-FIELD-1] MUST FIX — Field chrome.** Same as LOGIN-FIELD-1. This will be free once `FoldioTextField` is rewritten.
3. **[FP-WIDTH-1] SHOULD FIX — Horizontal padding is 48dp in Figma, not 24dp.** The form elements on Forgot Password are 294dp wide because the content is indented further than on Login (48dp left padding versus 24dp). Either use `spacing.xxl = 48dp` as horizontal padding on this screen, or accept the 24dp padding if the product decides to align it with Login. Flag for product decision — this is a design-intent deviation in Figma, not an obvious error.
4. **[FP-CTA-1] SHOULD FIX — CTA should be pinned to the bottom of the screen.** Figma shows the button anchored ~32dp above the home indicator with empty space between the field and the button. Current code uses natural vertical stacking. Use `Spacer(Modifier.weight(1f))` between field and button inside a `Column` with `fillMaxHeight()`.
5. **[FP-BODY-1] SHOULD FIX — Body weight.** Inter Regular 14sp vs bodyMedium Medium 14sp. Tiny delta, but list it.
6. **[FP-BACK-1] SHOULD FIX — Back icon size 22dp not 24dp.** Override via `Icon(modifier = Modifier.size(22.dp))` or leave at 24 and document the 2dp drift.
7. **[FP-LAYOUT-1] MUST FIX — Heading should be left-aligned, not centered.** Figma's ForgotPassword heading is left-aligned with the content column, current code centers horizontally via the column default. Remove the `horizontalAlignment = Alignment.CenterHorizontally` from the outer Column on this specific screen (currently it's not set, but verify after adding pinning logic).

### Severity
- **MUST FIX:** FP-BG-1, FP-FIELD-1, FP-LAYOUT-1
- **SHOULD FIX:** FP-WIDTH-1, FP-CTA-1, FP-BODY-1, FP-BACK-1

---

## Screen 5: Forgot Password — Email Sent

### Figma reference
- Node ID: `1:1101`
- Direct link: https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=1-1101

### Pixel spec from Figma
| Element | Property | Figma value | Current token |
|---|---|---|---|
| Background | color | `#0F0F11` | background token |
| Email icon container | w×h / bg / radius | 76×76dp `#4F8EF7` r=22 | 76dp `RoundedCornerShape(22.dp)` `primary` (OK) |
| Email icon glyph | glyph / size / color | mark_email_read 36dp white | `Icons.Default.MarkEmailRead`, 36dp, `onPrimary` (OK) |
| Heading "Check your email" | font | Inter ExtraBold 24sp `#F2F2F7` | `headlineSmall` = 24sp ExtraBold (OK) |
| Body line 1 | font | Inter Regular 14sp `#8E8E9A` (with bold email inline) | bodyMedium Medium — weight off, no inline bold styling |
| Email (inline bold) | font | Inter SemiBold 14sp `#F2F2F7` | Not rendered bold |
| "Back to sign in" link | font / color | Inter Medium 14sp `#4F8EF7` | bodyMedium Medium 14sp `primary` (OK) |

### Current implementation
- File: same (`ForgotPasswordScreen.kt`, `EmailSentContent` inner composable)

### Deltas
1. **[ES-BG-1] MUST FIX — Dark-mode-only.** Same LOGIN-BG-1.
2. **[ES-EMAIL-BOLD-1] SHOULD FIX — Email address inline styling.** Figma renders the email address inside the body paragraph in Inter SemiBold `#F2F2F7` while the surrounding text is Inter Regular `#8E8E9A`. Current code just interpolates the email into the string. Replace with `buildAnnotatedString` + `SpanStyle(fontWeight = FontWeight.SemiBold, color = onBackground)` for the email portion, and adjust the `forgot_password_email_sent_description` resource to use a placeholder that the screen splits on.
3. **[ES-BODY-1] SHOULD FIX — Body font weight.** Inter Regular 14sp in Figma; use `bodySmall` (Normal 13sp) or override `bodyMedium` on this screen.
4. **[ES-LAYOUT-1] SHOULD FIX — Content should be vertically centered in the screen, not top-aligned.** Figma centers the icon+heading+body+link in the vertical middle of the screen. Current code stacks from the top with `Arrangement.Top` and a `VerticalSpacer(spacing.xxl)` push. Use a `Column(fillMaxSize, verticalArrangement = Arrangement.Center)`.

### Severity
- **MUST FIX:** ES-BG-1
- **SHOULD FIX:** ES-EMAIL-BOLD-1, ES-BODY-1, ES-LAYOUT-1

---

## Screen 6: Reset Password (set new password from deep link)

### Figma reference
- **Does NOT exist in Figma (GAP-2 in the existing cache).** The design cache at `auth-onboarding-reset.md` provides a full implementation spec for this screen that the designer authored. The spec is the authoritative source.

### Pixel spec
See `docs/design-cache/auth-onboarding-reset.md` "ResetPasswordScreen (GAP-2 — FULL IMPLEMENTATION SPEC)" section. Summary:
- Header: back arrow + heading "Set new password" (Inter ExtraBold 26sp) + body "Enter your new password below." (Inter Regular 14sp `#8E8E9A`)
- **Two** password fields: "NEW PASSWORD" and "CONFIRM PASSWORD" (same chrome as Login)
- 5-rule password checklist below the new-password field
- Password match indicator below the confirm field (`check_circle` + "Passwords match" in green, or `close` + "Passwords do not match" in red)
- "Reset Password" CTA, disabled until all 5 rules pass AND passwords match
- Horizontal padding: 24dp (form width 342dp, matching Login — NOT 48dp like ForgotPassword)

### Current implementation
- File: `composeApp/src/commonMain/kotlin/com/plcoding/foldio/auth/presentation/passwordreset/ResetPasswordScreen.kt`
- Renders 3 branches via `when`: `SuccessContent`, `InvalidTokenContent`, `ResetFormContent`.

### Deltas
1. **[RP-ALL-1]** Inherits all Login deltas for dark mode, text field chrome, labels, button disabled style. Same fix path via shared DS updates.
2. **[RP-BACK-1] MUST FIX — Back button missing.** The spec includes a back arrow at the top. Current code renders neither a `topBar` nor an inline back button. Add `IconButton(Icons.AutoMirrored.Filled.ArrowBack)` at the top left of the form content.
3. **[RP-BODY-1] MUST FIX — Body text missing.** Spec requires "Enter your new password below." under the heading. Current code renders only the heading. Add a `Text` with the body copy.
4. **[RP-RULES-1] MUST FIX — Password rules checklist missing.** Same component as REG-RULES-1. Render between the new password field and the confirm password field.
5. **[RP-MATCH-1] MUST FIX — Password match indicator missing.** Render a row below the confirm password field with:
   - If `confirmPassword.isEmpty()`: hide
   - If passwords match: `check_circle` 13dp `#23C55E` + "Passwords match" 12sp Regular `#23C55E`
   - If mismatch: `close` 13dp `#F24D4D` + "Passwords do not match" 12sp Regular `#F24D4D`
6. **[RP-CTA-1] MUST FIX — CTA disable condition wrong.** Current code only checks `newPassword.isNotBlank() && confirmPassword.isNotBlank()`. Must additionally require all 5 password rules pass AND passwords match.
7. **[RP-INVALID-1] SHOULD FIX — Invalid token state uses a hard red heading.** Spec is more nuanced: show the regular form + an error banner at the top ("This reset link has expired or is invalid. Please request a new one.") with a "Request New Link" text link below the form. Current code replaces the entire screen with an error-only view. Move closer to spec so the user can still see what they were trying to do.
8. **[RP-SUCCESS-1] NICE TO HAVE — Success state is minimal.** The spec does not require a dedicated in-screen success state — after a successful reset, the spec says to navigate to Login (optionally with a snackbar). Consider removing `SuccessContent` entirely and navigating on `ResetPasswordEvent.ResetSuccess`.
9. **[RP-BOTTOM-LINK-1] SHOULD FIX — "Back to login" bottom link is not in the Figma spec.** Remove the bottom `TextButton` from `ResetFormContent`.

### Severity
- **MUST FIX:** RP-BACK-1, RP-BODY-1, RP-RULES-1, RP-MATCH-1, RP-CTA-1
- **SHOULD FIX:** RP-INVALID-1, RP-BOTTOM-LINK-1
- **NICE TO HAVE:** RP-SUCCESS-1

---

## Screen 7 & 8: Reset Password Success / Invalid Token

These are states of the Reset Password screen, covered above under RP-INVALID-1 and RP-SUCCESS-1. Figma does not have dedicated frames for these states; the implementation spec lives in the design cache only.

---

## Cross-cutting findings

1. **Auth is dark-mode-only.** Figma never shows a light-mode auth screen. The cleanest fix is to wrap the entire auth nav graph in a `FoldioTheme(darkTheme = true)` override. This is a one-line fix in `AuthNavGraph.kt` (or wherever the auth entry point is) and eliminates LOGIN-BG-1, REG-*, ONB-BG-1, FP-BG-1, ES-BG-1, RP-* at once. Alternative: introduce `AuthTheme` that exposes only the dark palette — but this is heavier for no win.

2. **`FoldioTextField` needs a rewrite.** The current `OutlinedTextField`-based implementation cannot achieve the Figma visual (filled background, external uppercase label, custom border states, no floating-label cutout). Rewriting it unlocks 5 separate deltas across Login, Register, ForgotPassword, and ResetPassword simultaneously. Signature should become:
   ```kotlin
   FoldioTextField(
       value: String,
       onValueChange: (String) -> Unit,
       label: String,        // rendered uppercase above the field
       placeholder: String? = null,
       error: String? = null, // renders error state + helper row below
       leadingIcon: ImageVector? = null,
       trailingIcon: @Composable (() -> Unit)? = null,
       modifier: Modifier = Modifier
   )
   ```

3. **Two missing DS components block multiple fixes:**
   - `FoldioSegmentedToggle(options: List<String>, selectedIndex: Int, onSelect: (Int) -> Unit)` — needed for LOGIN-TAB-1 and REG (via tab nav)
   - `FoldioPasswordRulesChecklist(rules: List<PasswordRule>)` — needed for REG-RULES-1 and RP-RULES-1
   - `FoldioInlineErrorBanner(text: String, onDismiss: () -> Unit)` — needed for LOGIN-ERR-1

4. **Typography deltas are small but consistent.** Figma uses **Inter Regular** for body text and **Inter Medium** for labels/links, while the current `FoldioTypography` uses **Medium** for `bodyLarge`/`bodyMedium`. Consider changing `bodyMedium` and `bodyLarge` weights from Medium → Normal to match Figma, and introducing `bodyLinkMedium` at 14sp Medium for text links.

5. **Disabled primary button looks wrong.** Material's default disabled state grays out the button; Figma uses the primary blue at 0.4 opacity. Fix globally inside `FoldioPrimaryButton` by providing `disabledContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)`.

6. **Error handling pattern inconsistency.** The ViewModels surface errors via `ShowError` events → Snackbar, but Figma expects inline error banners and below-field helpers. The pattern should be: **validation/field errors → below-field helper; auth errors (401, 409, network) → inline banner at the top of the form; unknown/system errors → Snackbar.**

## Required new assets
| Asset | Where from (Figma) | Target path |
|---|---|---|
| Onboarding step 1 illustration | `1:721` child illustration | `composeApp/src/commonMain/composeResources/drawable/onboarding_files.xml` (or .png) |
| Onboarding step 2 illustration | `1:749` child illustration | `composeApp/src/commonMain/composeResources/drawable/onboarding_cloud.xml` |
| Onboarding step 3 illustration | `1:775` child illustration | `composeApp/src/commonMain/composeResources/drawable/onboarding_lock.xml` |
| `folder_open` outlined icon | Material Symbols Outlined | Use material-icons-extended or ship a local vector |
| `mark_email_read` | Already in material-icons-extended | Already used in `ForgotPasswordScreen.kt` (OK) |
| `error_outline` 13dp / 18dp | Material Symbols | Use `Icons.Outlined.ErrorOutline` |

## Required new design system tokens
| Token | Value | Reason |
|---|---|---|
| `FoldioColors.nearBlack` | `#0F0F11` | Auth background; may differ from `background` if a dedicated auth theme is declined |
| `FoldioColors.darkCharcoal` | `#1A1A1F` | Filled text-field background, segmented-toggle container |
| `FoldioColors.elevatedCharcoal` | `#222228` | Active segmented-tab background |
| `FoldioColors.subtleDark` | `#2A2A32` | Default text-field border, inactive onboarding dots |
| `FoldioColors.mutedGray` | `#8E8E9A` | Labels, placeholder, inactive tab text, Skip button |
| `FoldioColors.nearWhite` | `#F2F2F7` | Primary foreground on dark auth |
| `typography.fieldLabel` | Inter Medium 12sp, letterSpacing 0.5sp, UPPERCASE | External text-field label style |
| `typography.fieldInput` | Inter Regular 15sp | Text-field input content (Regular, not Medium) |
| `typography.ruleItem` | Inter Regular 12sp | Password rule checklist items |
| `typography.tabLabel` | Inter SemiBold 14sp | Segmented toggle labels |
| `typography.inlineLink` | Inter Medium 13sp | "Forgot password?" link (13sp, not 14sp) |
| `shapes.fieldShape` | RoundedCornerShape 12dp | Already exists inside `FoldioTextFields.kt` — promote to theme.Shapes |
| `shapes.buttonShape` | RoundedCornerShape 12dp | Already exists inside `FoldioButtons.kt` — promote to theme.Shapes |
| `shapes.tabPill` | RoundedCornerShape 9dp | Active tab inside segmented toggle |

## Suggested fix ordering (for the dev team)

1. **Infra wave (unblocks everything):** Rewrite `FoldioTextField`/`FoldioPasswordTextField`, add new color + typography tokens, force dark theme on the auth nav graph, update `FoldioPrimaryButton` disabled style.
2. **New DS components:** `FoldioSegmentedToggle`, `FoldioPasswordRulesChecklist`, `FoldioInlineErrorBanner`.
3. **Login:** add header (icon + wordmark), add segmented toggle, add inline error banner wiring, remove bottom "Don't have an account?" link.
4. **Register:** add segmented toggle (shared), remove confirm password field, add password rules checklist, tighten CTA disable logic.
5. **Onboarding:** add real illustrations (even if placeholder-distinct), split layout into top pager / bottom pinned content, fix heading + body typography.
6. **Forgot password:** pin CTA to bottom, possibly switch to 48dp horizontal padding (product decision).
7. **Reset password:** add back button, add body copy, add password rules checklist, add match indicator, tighten CTA disable logic, rework invalid-token state.

## Verified positive findings (NO action needed)
- `FoldioPrimaryButton` height (48dp) and corner radius (12dp) match Figma.
- `FoldioPrimaryButton` loading state (white 20dp spinner with 2dp stroke, text hidden) matches the GAP-3 spec exactly.
- Page indicator shape + dimensions (28×8dp active, 8×8dp inactive, `primary` vs `outline`) match Figma.
- Onboarding "Skip" hidden on the last page matches Figma behavior.
- Email-sent icon container (76dp, radius 22dp, primary background, 36dp mark_email_read icon) matches Figma.
- Horizontal padding `spacing.lg = 24dp` matches Figma for Login, Register, and Reset Password.
- `FoldioSpacing.sm/md/lg/xl` token values align with Figma's 8/16/24/32 grid.
- Spec-compliant behavior (login anti-enumeration error message, always-succeed forgot-password response, tab navigation preserving state, snackbar retry wiring) is already implemented in the ViewModels and does not need visual correction.
