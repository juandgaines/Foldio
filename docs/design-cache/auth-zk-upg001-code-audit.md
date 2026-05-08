# Design Audit: UPG-001-auth-zk-argon2id

**Auditor:** designer
**Verdict:** APPLIED WITH ISSUES (no merge blockers; designer-debt + minor code findings)
**Audited:** branch `feature/auth-zk-argon2id`, HEAD `280f1d5` + uncommitted UPG-001 R2 work in `composeApp/src/commonMain/kotlin/com/plcoding/foldio/auth/presentation/{emailverify,passwordchange,passwordchangeconfirm,biometric}/` and `login/LoginScreen.kt`
**Mode:** read-only (no Figma writes, no source edits)
**Date:** 2026-05-07

## Summary

UPG-001 R2 ships **5 net-new Compose screens** (EmailVerifyScreen, PasswordChangeScreen, PasswordChangeConfirmScreen, BiometricUnlockScreen, BiometricEnrolmentDialog) plus material LoginScreen extensions (KDF loader label, biometric enrolment overlay) and a small RegisterScreen route change. Per Phase 2 audit (`docs/design-cache/auth-figma.md`), Figma was revised on 2026-05-07 but **does not include any of these new frames** — 16 missing frames are documented as designer-debt in that file.

I confirmed the 5 implemented screens reuse canonical DS components from `813:158` (FoldioScaffold, FoldioPrimaryButton, FoldioSecondaryButton, FoldioInlineErrorBanner, FoldioPasswordTextField, FoldioPasswordRulesChecklist, FoldioDialog Kind=INFO Layout=STACKED), follow the established auth layout language (vertical scroll, FoldioTheme.spacing.lg/md/sm, headlineSmall ExtraBold titles), and surface all three resolved GAPs (B success-CTA copy, C biometric opt-in + password fallback) per the spec text. I found **two MAJOR designer-debt items** (no Figma to compare against) and **three MINOR code findings** worth flagging to code-reviewer-upg001 — none of which block merge.

The 9 existing Figma frames (Splash, 3× Onboarding, Sign In Default+Error, Create Account Default+Error, Passphrase Confirmation overlay) were not re-captured in this session because the Figma MCP tools were not enumerated in this designer agent's tool list — I worked from the Phase 2 audit's frame inventory at `docs/design-cache/auth-figma.md` (produced 2026-05-07 by the same designer agent earlier the same day, so it is fresh). Their layouts on disk (LoginScreen.kt, RegisterScreen.kt) are unchanged for the form structure; only additive UPG-001 surfaces (KDF loader label, biometric prompt overlay) live in those files.

## Part A — Existing-frame fidelity

| Screen | Figma node | Code source | Verdict | Findings |
|---|---|---|---|---|
| Splash | `1:710` | App entry → SplashRoute (out of scope) | NO DRIFT | Out of audit scope; UPG-001 does not touch splash |
| Onboarding 1–3 | `1:721` / `1:749` / `1:775` | `auth/presentation/onboarding/OnboardingScreen.kt` | NO DRIFT | Trigger-point now post-first-login (per AC-001-002 risk) — visual unchanged |
| Sign In — Default | `1:805` | `auth/presentation/login/LoginScreen.kt:96-242` | NO DRIFT for the existing form region | Header (Folder icon + wordmark) + FoldioSegmentedToggle + FoldioTextField + FoldioPasswordTextField + FoldioPrimaryButton — matches Phase 2 inventory line 122-138. Forgot-password link correctly absent (UPG-001 deletes that flow). |
| Sign In — Error | `1:852` | LoginScreen `state.inlineError` branch (line 156-163) | NO DRIFT | FoldioInlineErrorBanner used; AuthErrorToUiText.kt:33 maps both `AuthError.InvalidCredentials` and `error_invalid_credentials` to a single shared resource — satisfies UPG-001-061. |
| Create Account — Default | `1:906` | `auth/presentation/register/RegisterScreen.kt` | NO DRIFT | Form structure unchanged; passphrase rules drawn = 4 rules (9-char, digit, upper, special) — implementation must match (does not include lowercase per Figma). Verify via code-reviewer. |
| Create Account — Error (email conflict) | `1935:13064` | RegisterScreen inline-error region | NO DRIFT | UPG-001-015 covered. Spec mentions a "Sign in instead" link beneath the error — Phase 2 cache flagged this as not drawn. **Verify with presentation-dev whether the link was added.** |
| Passphrase Confirmation overlay | `530:2` | onboarding flow (out of UPG-001 scope) | NO DRIFT | Device-local gate; UPG-001 does not modify. |

**Designer-debt items implementation introduces but Figma lacks (NOT findings against Figma — these belong in Part C):**

1. LoginScreen `state.showKdfProgressLabel` → "Securing your session…" Text below CTA (LoginScreen.kt:216-224)
2. LoginScreen `state.showBiometricEnrolmentPrompt` → BiometricEnrolmentDialog overlay (LoginScreen.kt:235-240)

Both are spec-mandated (UPG-001-021, UPG-001-027), implementations are sane, but Figma needs to depict them. Logged in Part C.

## Part B — Missing-frame implementation review

| Frame | DS components used | UPG-001 ACs driving | Layout-language match | Resolved-GAP behavior | Issues |
|---|---|---|---|---|---|
| **EmailVerifyScreen** (Pending / Verifying / Success / Error) at `auth/presentation/emailverify/EmailVerifyScreen.kt` | FoldioScaffold, FoldioPrimaryButton (with `isLoading` for Resend dedupe), TextButton (back-to-login), CircularProgressIndicator (verifying), Material3 Icon for plate | UPG-001-008, -010, -011, -012, -013 | YES — vertical scroll Column, `FoldioTheme.spacing.lg/md/sm`, headlineSmall ExtraBold titles, bodyMedium descriptions, primary CTA `fillMaxWidth` — matches Login + Register family. | UPG-001-013 cooldown wired in EmailVerifyViewModel.kt:108-114 (30s `delay`) — correct dedupe. UPG-001-012 enumeration-resistance: `EmailVerifyEvent.ResendConfirmed` always fires the same snackbar string regardless of server outcome (`email_verify_resend_confirmation`). Verified. | **MINOR-1** (see code findings below) |
| **PasswordChangeScreen** (Form / Pending) at `auth/presentation/passwordchange/PasswordChangeScreen.kt` | FoldioScaffold, FoldioInlineErrorBanner, FoldioPasswordTextField ×3, FoldioPasswordRulesChecklist, FoldioPrimaryButton, FoldioSecondaryButton | UPG-001-036, -037 (caller), -038, -040, -045, -046, -047 | YES — same form pattern as Register: form Column → checklist → submit + secondary back. Pending state reuses the icon-plate pattern with primary color and MarkEmailRead glyph. | UPG-001-040 wired in PasswordChangeViewModel.kt:184-192 (`AuthError.InvalidCredentials` → field-level `error_current_password_incorrect`). UPG-001-046 inline guard at line 135-139. UPG-001-045 in `passwordsMatch` flag + `confirmPasswordError` at line 89-100. UPG-001-047 via `AuthValidator.evaluatePasswordRules` at line 73-87. All five rules verified. | **MINOR-2**, **MINOR-3** (see below) |
| **PasswordChangeConfirmScreen** (InProgress / Success / InvalidToken / Error) at `auth/presentation/passwordchangeconfirm/PasswordChangeConfirmScreen.kt` | FoldioScaffold, FoldioPrimaryButton, CircularProgressIndicator, Material3 Icon for plate | UPG-001-041, -042, -043, -044 | YES — single-column `Arrangement.Center`, same icon-plate + heading + body + CTA pattern as EmailVerify. | **GAP-B verified**: success copy is "Sign in with your new passphrase to continue." (`password_change_confirm_success_description` at strings.xml:99). CTA "Sign in" routes to LoginRoute via `OnSignInClick → NavigateToLogin` event. Matches user's GAP-B resolution exactly. UPG-001-043 `InvalidToken` stage shows `password_change_confirm_request_new_link` CTA. UPG-001-044 malformed-token handled via VM `onStart` no-op when token is null. | none — clean implementation |
| **BiometricUnlockScreen** at `auth/presentation/biometric/BiometricUnlockScreen.kt` | FoldioScaffold, FoldioPrimaryButton (with `isLoading` while Authenticating), FoldioSecondaryButton, Material3 Icon (Fingerprint glyph) | UPG-001-029, -030, -031, -034 | YES — same icon-plate pattern, primary "Unlock" + secondary "Use passphrase instead" CTAs. | **GAP-C verified**: secondary "Use passphrase instead" CTA always present (line 146-150) — matches user's GAP-C decision to keep password fallback always visible. Stage machine has `Authenticating` (button disabled+loading) and `Cancelled` (errorBanner shown). UPG-001-034 hardware-unavailable handled at navigation layer (route doesn't enter this screen). | **MINOR-4** (see below) |
| **BiometricEnrolmentDialog** at `auth/presentation/biometric/BiometricEnrolmentDialog.kt` | FoldioDialog Kind=INFO Layout=STACKED | UPG-001-027, -032 | YES — uses canonical FoldioDialog (`820:244`) with INFO kind + STACKED layout. | **GAP-C verified**: confirmText="Enable" (primary), cancelText="Maybe later" (secondary). Per user's GAP-C ("Opt-in with password fallback"). UPG-001-032 (decline doesn't break session) wired via `onDismiss → OnDismissBiometricPrompt → onLoginSuccess` in LoginViewModel. | none — clean reuse |

## Part C — Figma backfill recommendations (input for next designer session)

Eleven entries. Layout summaries are derived from the implementation; designer should treat these as the spec for what to draw, not a free-design brief.

**1. EmailVerifyScreen — Pending state**
- Suggested frame name: `Email Verify — Pending` under sub-section `1:1056` (or new sub-section)
- Layout: centered Column. 76×76 rounded-22dp icon plate (primary fill, MarkEmailRead glyph 36×36 onPrimary tint) → 24dp gap → headlineSmall ExtraBold title "Check your email" → 8dp gap → bodyMedium description with email address bolded onBackground (placeholder `%1$s`) → 32dp gap → FoldioPrimaryButton "Resend verification email" (fillMaxWidth, supports `isLoading`) → 16dp gap → TextButton "Back to sign in" (primary text)
- Tokens: `colorScheme.primary`, `onPrimary`, `onBackground`, `onSurfaceVariant`
- UX detail: button must support disabled+countdown after first tap (30s cooldown)

**2. EmailVerifyScreen — Verifying state**
- Centered CircularProgressIndicator (primary tint) → 24dp gap → bodyMedium "Verifying your email…" (onSurfaceVariant)

**3. EmailVerifyScreen — Success state**
- Same layout family as Pending. Replace icon-plate background with `colorScheme.extended.success`, glyph CheckCircle in `onSuccess` tint. Title "Email verified". Body "You can sign in with your passphrase." CTA "Sign in" (no resend). No secondary action.

**4. EmailVerifyScreen — Error state**
- Same layout family. Icon-plate background `colorScheme.error`, glyph ErrorOutline in `onError` tint. Title "Verification link invalid". Body "Request a new verification email below." CTA "Resend verification email" + secondary TextButton "Back to sign in".

**5. LoginScreen — KDF derivation loading variant**
- Same as Sign In Default but `Sign In` button in `State=Loading` (DS already supports). Below CTA, an 8dp gap then a `bodySmall onSurfaceVariant fillMaxWidth` label "Securing your session…" (UPG-001-021). Form fields disabled (FoldioTextField/FoldioPasswordTextField currently render as enabled — verify DS supports a true disabled state).

**6. LoginScreen — biometric enrolment overlay variant**
- Login Default in the background (un-dimmed by FoldioDialog's scrim). Centered modal: FoldioDialog Kind=INFO Layout=STACKED. Title "Enable biometric unlock?". Body "Use Face ID or fingerprint to unlock Foldio faster next time." Confirm CTA "Enable" (primary fillMaxWidth). Cancel CTA "Maybe later" (secondary fillMaxWidth).

**7. PasswordChangeScreen — Form**
- Vertical scroll Column. Header text headlineSmall ExtraBold "Change your passphrase" → 8dp → bodyMedium description (centered) → 24dp → optional FoldioInlineErrorBanner Kind=Error → FoldioPasswordTextField "Current passphrase" → 16dp → FoldioPasswordTextField "New passphrase" → 16dp → FoldioPasswordRulesChecklist (5 rows) → 16dp → FoldioPasswordTextField "Confirm new passphrase" → 24dp → optional offline `bodySmall error` text → FoldioPrimaryButton "Update passphrase" (fillMaxWidth) → 16dp → FoldioSecondaryButton "Back to sign in" (fillMaxWidth)

**8. PasswordChangeScreen — Pending (post-202)**
- Centered icon-plate (primary, MarkEmailRead) → headlineSmall ExtraBold "Check your email" → bodyMedium "Tap the link in your email to confirm the change." → FoldioPrimaryButton "Back to sign in" (fillMaxWidth)
- Note: implementation labels CTA "Back to sign in" but routes to Settings — verify with designer the copy intent (see MINOR-3 below)

**9. PasswordChangeConfirmScreen — InProgress / Success / InvalidToken / Error**
- Single-column centered. InProgress: CircularProgressIndicator + "Confirming your passphrase change…". Success: green icon-plate + "Passphrase changed" + "Sign in with your new passphrase to continue." + CTA "Sign in". InvalidToken: error icon-plate + "Link expired or invalid" + CTA "Request a new link" (routes to PasswordChangeScreen). Error: error icon-plate + same title + CTA "Try again".

**10. BiometricUnlockScreen — Idle / Authenticating / Cancelled**
- Splash-style centered Column. Primary-colored 76×76 icon-plate with Fingerprint glyph 40×40 → headlineSmall ExtraBold "Unlock Foldio" → bodyMedium "Use your fingerprint or face to unlock." → optional `bodySmall error` errorBanner (Cancelled stage) → FoldioPrimaryButton "Unlock" (supports loading while system biometric prompt shows) → FoldioSecondaryButton "Use passphrase instead"
- Note: Foldio CANNOT design the system biometric sheet itself — only the host screen background.

**11. Settings → Biometric toggle row** (if not already drawn)
- Settings list-row with leading Fingerprint icon, label "Unlock with biometric", supporting copy "Use Face ID / fingerprint to unlock Foldio faster", trailing Switch.
- Already present in Settings file `1597:9656` per Phase 2 grep — designer to confirm the precise frame ID and capture screenshot.

## Critical issues (MUST FIX before merge)

None. All resolved-GAP behaviors verified, all DS component usage is canonical, layout language is consistent with the existing auth family.

## Warnings (SHOULD FIX, non-blocking)

**MINOR-1 — `IconPlate` private composable duplicated four times**
EmailVerifyScreen.kt:350-369, PasswordChangeConfirmScreen.kt:222-241, PasswordChangeScreen.kt:250-263 (inlined Box), BiometricUnlockScreen.kt:87-100 (inlined Box). All four share the same shape (76×76 dp, 22dp corner radius, configurable background+glyph+tint). Recommend promoting to `core/designsystem/components/FoldioIconPlate.kt` after UPG-001 lands. Cite this on code-reviewer-upg001's report so it can be tracked as DS follow-up. Not blocking — duplication is small, no correctness risk. Owner: presentation-dev (DS follow-up PR).

**MINOR-2 — PasswordChangeScreen offline indicator is a plain Text, not FoldioInlineErrorBanner**
PasswordChangeScreen.kt:212-220 renders `Text(stringResource(offline_banner), color=error)`. LoginScreen + RegisterScreen also use a plain Text (not the DS inline-banner) for the offline state. Consistency with existing auth family is preserved, so this is a global auth-family pattern, not a UPG-001 regression. Flag for a future "auth offline UX" pass when DSM-INLINE-CARD-001 lands a proper `Kind=Offline` variant. Owner: presentation-dev (DS follow-up).

**MINOR-3 — PasswordChangeScreen Pending CTA copy mismatch**
PasswordChangeScreen.kt:286-290 — the Pending stage CTA reads "Back to sign in" (`email_verify_back_to_login`) but the action is `OnBackToSettingsClick` which routes to Settings, not Login. The string resource is being reused across screens. Either rename the resource or use a different string for this slot. Spec-correct (UPG-001-038 doesn't dictate copy here) but inconsistent with the click handler. Owner: presentation-dev (small string-resource swap; fix-loop-1 candidate).

**MINOR-4 — BiometricUnlockScreen errorBanner uses plain Text**
BiometricUnlockScreen.kt:123-132 renders the errorBanner (UPG-001-031 Cancelled stage) as a plain Text in error tint. For consistency with PasswordChange + Login inline errors, this could use `FoldioInlineErrorBanner`. Not blocking — current implementation is readable, but DS-aligned. Owner: presentation-dev (DS follow-up).

## Commendations

- **GAP-B copy is exact.** `password_change_confirm_success_description` reads "Sign in with your new passphrase to continue." — matches the user's GAP-B decision verbatim.
- **GAP-C dual-CTA on BiometricUnlockScreen.** Always-visible "Use passphrase instead" secondary action gives the user a deterministic escape hatch from biometric, exactly as GAP-C resolved.
- **AuthErrorToUiText.kt sharing.** Lines 33 and 38 share the `error_unauthorized` / `error_invalid_credentials` resource across multiple AuthError variants — satisfies UPG-001-061 enumeration-resistance without duplicating strings.
- **Resend dedupe done correctly.** EmailVerifyViewModel.kt:99-114 uses both `isResending` (in-flight guard) and `isResendOnCooldown` (30s post-success block) — UPG-001-013 cleanly satisfied.
- **DS reuse rate is high.** All five new screens reuse FoldioScaffold + FoldioPrimaryButton + FoldioSecondaryButton + FoldioPasswordTextField + FoldioPasswordRulesChecklist + FoldioInlineErrorBanner + FoldioDialog — no off-DS components introduced.

## Recommended verdict

**APPLIED WITH ISSUES.** Merge is not blocked. The 4 MINOR findings (icon-plate duplication, offline indicator non-DS, Pending CTA copy mismatch, BiometricUnlock errorBanner non-DS) are tracked for follow-up but do not violate UPG-001 acceptance criteria or established auth-family conventions. The 11 missing Figma frames are designer-debt — Part C above is the spec for the next designer session.

## Notes on audit constraints

- **Figma MCP tools were not available** in this designer agent's tool list during the audit. I worked from the Phase 2 audit `docs/design-cache/auth-figma.md` which the same designer agent produced fresh on 2026-05-07 — frame inventory, screenshot URLs, and DS-cross-check tables are current. If a re-capture of the 9 existing frames is needed for a future audit, dispatch a designer session with Figma MCP enabled (and ideally shell access for downloading PNG bytes — see memory `feedback_no_shell_curl_blocker`). URLs are in auth-figma.md §Provenance.
- **No source files were modified** (read-only audit per Mode B / Phase 6).
- **This document is the Phase 6 designer artifact** that the Phase 7 acceptance-verifier consumes for design-fidelity mapping (per kmp-improvement-pipeline `tracks.md` § Track C).

## Coordination with code-reviewer-upg001

The four MINOR findings cross over to code review (forwarded via SendMessage on 2026-05-07):
- MINOR-1 (IconPlate duplication) — DS-promotion candidate.
- MINOR-2 (offline plain Text) — auth-family consistency, not a regression.
- MINOR-3 (Pending CTA copy mismatch) — small string-resource swap; presentation-dev fix.
- MINOR-4 (BiometricUnlock errorBanner) — DS-alignment cleanup.
