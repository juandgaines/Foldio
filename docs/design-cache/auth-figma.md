# Design cache — auth feature (revised 2026-05-07, UPG-001 audit)

**Track:** UPG-001 (auth ZK / Argon2id) — Phase 2 / pre-Phase 3 audit
**Captured:** 2026-05-07 by designer agent
**Mode:** read-only (no Figma writes)
**Spec ref:** [`docs/improvements/UPG-001-auth-zk-argon2id.md`](../improvements/UPG-001-auth-zk-argon2id.md), [`docs/spec-sections/001-auth-sessions-spec.md`](../spec-sections/001-auth-sessions-spec.md)
**Replan ref:** [`docs/implementation-plan/replan-2026-05-07.md`](../implementation-plan/replan-2026-05-07.md) §R1 + §R2

---

## Supersession notice

This file is the canonical **phone-portrait** auth design cache.

Companion file: [`auth-figma-responsive.md`](auth-figma-responsive.md) — the
**Tablet Portrait + Landscape** variants and the rules
`FoldioAuthAdaptiveLayout` uses to pick between them. Both files are the
source of truth.

Archived (FIX-LOOP-3 #1, 2026-05-08) — moved to `_archive/` so cross-references
keep working but they are no longer cited as canonical by the agents:
- `_archive/auth.md` — pre-redesign cache (superseded by this file)
- `_archive/auth-login-register.md` — references deleted ForgotPasswordScreen
- `_archive/auth-onboarding-reset.md` — references deleted ResetPasswordScreen
- `_archive/auth-pixel-delta.md`, `_archive/auth-pixel-delta-reaudit.md`
- `_archive/auth-audit-findings.md` — references deleted AuthTheme
- `_archive/auth-light-theme-code-audit.md` — DSM-001 light-theme iteration
- `_archive/auth-figma-pending-tasks.md` — password-reset gap superseded by UPG-001

---

## Source

- **Figma file:** `p3GmbWG5ZFgHFM4BzXHzCw`
- **Auth feature root node:** `1:705`
  ([deep link](https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=1-705))
- **DS components root (source of truth):** `813:158`

The auth feature root `1:705` contains exactly **3 sub-section containers**:
| Sub-section | Container node | Y offset on canvas |
|---|---|---|
| Splash + Onboarding | `1:709` | y=81 |
| Auth (sign-in / create account / errors) | `1:804` | y=1029 |
| Recovery (passphrase confirmation overlay) | `1:1056` | y=6417 |

The ~4500dp gap between `1:804` end (y≈1896) and `1:1056` start (y=6417) is
**empty canvas**. Probing IDs `1:976`, `1:1055`, `1:1057`, `1:1060`, `1:1102`,
`1:1300`, `1:1500`, `1:1900`, `1935:13141` etc. all returned "node id invalid"
— **no draft frames exist in that gap**. This was confirmed during the audit
by sequential ID probing (see "Limitations" below).

---

## Frames inventory (what exists)

| # | Frame | Node ID | Sub-section | Status vs UPG-001 | Screenshot URL (short-lived) |
|---|---|---|---|---|---|
| 1 | Splash | `1:710` | 1:709 | EXISTING — no UPG-001 change required | `https://www.figma.com/api/mcp/asset/e1f38a90-cb11-494a-b8fb-f823497d4c18` |
| 2 | Onboarding 1 ("Your files, everywhere") | `1:721` | 1:709 | EXISTING — no UPG-001 change required | `https://www.figma.com/api/mcp/asset/c433254b-2f3a-4754-885a-1d3234d7e8f6` |
| 3 | Onboarding 2 ("Always available") | `1:749` | 1:709 | EXISTING — no UPG-001 change required | `https://www.figma.com/api/mcp/asset/38520411-efb5-41ab-a924-570c4d3e9739` |
| 4 | Onboarding 3 ("Private by default") | `1:775` | 1:709 | EXISTING — no UPG-001 change required (copy still aligned with ZK / "passphrase never leaves device") | `https://www.figma.com/api/mcp/asset/1699e11f-b2ee-4a32-a2e3-2a8c21340486` |
| 5 | Sign In — Default | `1:805` | 1:804 | EXISTING — UPG-001 adds **KDF loading state** + biometric prompt overlay (NEITHER drawn in Figma) | `https://www.figma.com/api/mcp/asset/8e8e2de8-55ca-4094-8f22-337ab371050f` |
| 6 | Sign In — Error | `1:852` | 1:804 | EXISTING — copy still "Incorrect email or password. Please try again." which matches UPG-001-019 / UPG-001-061 generic-error requirement | `https://www.figma.com/api/mcp/asset/5f4da6fc-9bbe-4c97-be4c-e7f430bd143d` |
| 7 | Create Account — Default | `1:906` | 1:804 | EXISTING — passphrase rules drawn (9 chars / digit / upper / special; lowercase NOT drawn) | `https://www.figma.com/api/mcp/asset/b36419be-f91d-456a-b992-e3b3d11e3eff` |
| 8 | Create Account — Error (email conflict) | `1935:13064` | 1:804 | EXISTING — covers UPG-001-015 (`AUTH_EMAIL_CONFLICT`) | `https://www.figma.com/api/mcp/asset/1314c6d3-804d-4c7a-9154-d56046d15ba8` |
| 9 | Passphrase Confirmation overlay | `530:2` | 1:1056 | EXISTING — device-local "have you saved your passphrase" gate; **not** the password-reset flow | `https://www.figma.com/api/mcp/asset/877cb504-15ee-4e8a-9221-8c1f935a61c4` |

**Total existing frames: 9.**

> Asset URLs above are short-lived (~7 days from 2026-05-07). Screenshots
> were NOT downloaded into `docs/design-cache/auth-screenshots/` because
> the designer agent has no shell access (memory: `feedback_no_shell_curl_blocker`).
> A reviewer with shell must `mkdir -p docs/design-cache/auth-screenshots/` and
> `curl -o <name>.png "<url>"` for each row OR re-fetch via
> `mcp__figma__get_screenshot` with the node IDs.

---

## Frames MISSING (UPG-001 required, not drawn)

The full list of UPG-001-mandated screens that have **no Figma frame** in
the 2026-05-07 revision. Each row is a designer-side gap — proceed with
implementation against the spec text, then loop back when designs land.

| UPG-001 AC | Required screen / state | What's needed | Why missing matters |
|---|---|---|---|
| UPG-001-008, -010, -011, -012, -013 | **EmailVerifyScreen — pending state** | "Check your email to verify" copy + email address echo + `Resend verification email` button + back-to-login link | Lands here after 202 PENDING_VERIFICATION on register; no precedent in any existing frame |
| UPG-001-010 | **EmailVerifyScreen — success state** (after deep link returns 204) | "Email verified" confirmation + "Sign in" CTA → routes to LoginScreen | Determines whether the success state is in-screen or just a route to Login |
| UPG-001-011 | **EmailVerifyScreen — error state** (`AUTH_VERIFICATION_TOKEN_INVALID`) | "Verification link expired or invalid" copy + `Resend verification email` action + back-to-login link | Recovery affordance must be discoverable after a stale link |
| UPG-001-012, -062 | **EmailVerifyScreen — resend confirmation** | "Verification email sent" snackbar / inline confirmation; identical for unknown / pending / verified emails (enumeration resistance) | Snackbar surface is undocumented (DS `snackbar` exists per inventory; designer must specify which slot) |
| UPG-001-021 | **LoginScreen — KDF derivation loading state** | Sign In button in `State=Loading`; form fields disabled; possibly inline "Securing your session…" copy | DS `button State=Loading` exists; no auth screen composes it currently |
| UPG-001-014, -019, -063 | **LoginScreen / RegisterScreen — typed-error variants** | Distinct error inline-cards for `AUTH_KDF_MISMATCH`, rate-limit `429 RATE_LIMITED` (with retry-after countdown), generic network-down | Today only "incorrect email/password" error is drawn |
| UPG-001-027, -032 | **Biometric enrolment prompt** (post-first-login) | "Enable Face ID / fingerprint for faster sign-in?" — bottom-sheet or modal dialog with `Enable` (primary) / `Maybe later` (secondary) actions; shown after first successful login | The DS already ships `dialog` (Kind=Info, Layout=Horizontal — see `530:2` overlay) which could be reused, but copy + icon are undocumented |
| UPG-001-029, -030, -031, -034 | **Biometric unlock gate** (cold start) | Splash-style screen with biometric icon + "Unlock with Face ID / fingerprint" copy; auto-presents the system biometric prompt; fallback `Use password instead` link triggers password re-entry; on biometric-hardware-unavailable, fall back silently to LoginScreen | Determines whether splash is reused or a new screen is added |
| UPG-001-035 | **Settings → Biometric toggle row** | Settings list row with toggle, label "Unlock with biometric", supporting copy "Use Face ID / fingerprint to unlock Foldio" | Settings file references "biometric" once (per audit grep); precise frame not enumerated in this audit |
| UPG-001-036, -038, -045, -046, -047 | **PasswordChangeScreen** (phase 1 — authenticated) | "Current passphrase", "New passphrase", "Confirm new passphrase" inputs + same passphrase-rule checklist as Create Account + submit CTA; on success, show "Check your email to confirm" state | Replaces the deleted `ForgotPasswordScreen` flow; entered from Settings or a "Change passphrase" link |
| UPG-001-038 | **PasswordChangeScreen — confirm-pending state** | Empty form replaced by "Check your email" hero + "Resend" + back-to-Settings | Same shape family as EmailVerifyScreen — designer should standardise the pattern |
| UPG-001-040, -046 | **PasswordChangeScreen — error states** (`AUTH_INVALID_CREDENTIALS`, validation errors) | Inline-card error "Current password is incorrect"; per-field error for empty current passphrase; mismatch error for new ≠ confirm | Today no auth screen draws "current password incorrect" |
| UPG-001-041, -042, -044 | **PasswordChangeConfirmScreen** (sessionless deep-link target) | Hero "Confirm your new passphrase" + automatic action (calls `/auth/password-change/confirm`) + success state ("Password changed. Please sign in.") + back-to-login CTA | This screen has NO existing analogue — it's invoked by a deep link with token, no manual input |
| UPG-001-043 | **PasswordChangeConfirmScreen — error state** (`INVALID_PASSWORD_CHANGE_TOKEN`) | "Link expired or invalid" copy + "Request a new link" CTA → routes to PasswordChangeScreen | Recovery affordance |
| UPG-001-044 | **PasswordChangeConfirmScreen — malformed token guard** | Same error frame as -043, no API call made | Treat as same frame |
| UPG-001-049, -050 | **LoginScreen — security snackbar** ("Session terminated due to suspicious activity") | Top-of-Login-screen snackbar, distinct from generic logout copy; must be visible after `AUTH_TOKEN_REUSE` redirect | DS `snackbar` exists but no semantic variant for security alerts; designer must call out copy + dwell duration |
| UPG-001-055 | **LoginScreen — inactivity-expiry snackbar** ("Session expired due to inactivity") | Top-of-Login-screen snackbar | Distinct copy / icon from -049 security one |

**Total missing screens / states: 16 (counted as design tasks).**

---

## Per-frame details (existing frames only)

### Splash (`1:710`) — EXISTING
- **Layout:** centered Foldio glyph (`folder_open`) on solid `colorScheme.background`. 96×96 plate, glyph 88×88. Bottom system pill at y=831.
- **DS components:** none beyond foundational.
- **UPG-001 relevance:** UPG-001-029 may reuse this frame as the cold-start biometric-gate background — **confirm with designer**.
- **Status:** unchanged from auth.md cache.

### Onboarding 1–3 (`1:721`, `1:749`, `1:775`) — EXISTING
- **Layout:** hero illustration (380dp tall) above bottom sheet copy + Next button.
- **Pager indicator:** 3 dots (active = 28dp pill, inactive = 8×8). Indicator at y=8 inside bottom sheet.
- **DS components:** `button` (Kind=Primary), inline pager not in DS inventory — **DS candidate `OnboardingPager`** (re-flagged).
- **UPG-001 relevance:** trigger point moves to **after first successful login** (post email verify, post master-key unwrap), not after register (per AC-001-002 risk). Onboarding visuals unchanged.
- **Status:** unchanged from auth.md cache.

### Sign In — Default (`1:805`) — EXISTING / UPDATED scope
- **Layout:** 390 dp wide phone frame.
  - `1:811` Header band (157.5 dp): folder_open glyph 44×44 + "Foldio" wordmark.
  - `1:818` Form region (650.5 dp at y=193.5):
    - `1:819` Tab toggle (45 dp) — `Sign In` selected, `Create Account` unselected.
    - `1:826` EMAIL field (48 dp input, label 14.5 dp). Placeholder `philipp@example.com` (`onSurfaceVariant`).
    - `1:834` PASSWORD field (53 dp input, label 14.5 dp + visibility_off icon at right edge).
    - `1:845` CTA `Button` 342×48, text `Sign In`.
  - System pill `1:851` at y=831.
- **DS components:** `tab-toggle`, `input-field` ×2, `button` Kind=Primary Size=Default.
- **Tokens (observed):** background = `colorScheme.background`, surface = `colorScheme.surface`, primary fill `colorScheme.primary`. No Figma variable bindings — same as `auth.md` line 41.
- **UPG-001 deltas required (not drawn):**
  - **KDF loading state** (UPG-001-021): `Sign In` button → `State=Loading`; form disabled.
  - **Biometric prompt** post-first-login (UPG-001-027) — overlay on top of this frame after first successful login.
  - **Biometric unlock gate** (UPG-001-029) — separate screen on cold start replacing this entirely.
  - **Security snackbar** (UPG-001-049) — top-of-screen, distinct from inline error.
  - **Inactivity-expiry snackbar** (UPG-001-055) — top-of-screen.
- **Forgot passphrase link:** **NOT drawn in this Figma**; UPG-001-036 routes from Settings, so a Login-screen affordance is not strictly required.
- **Cross-spec:** AC-001-013 (login → main screen), AC-001-014 (master-key unwrap interposed), UPG-001-016/-017/-019.

### Sign In — Error (`1:852`) — EXISTING
- **Layout:** identical to Default + `inline-card` Kind=Error inserted between tab-toggle and EMAIL field. Copy: "Incorrect email or password. Please try again." with trailing `close` icon.
- **DS components:** `tab-toggle`, `inline-card` Kind=Error, `input-field` ×2, `button`.
- **UPG-001 relevance:** the generic "Incorrect email or password" copy directly satisfies UPG-001-019 and UPG-001-061 (string must be identical for unknown email / PENDING / wrong authKey). **Devs MUST share this string resource — do not create three copies.**
- **Drift flag:** `inline-card` Kind=Error per DS inventory line 152–162 — DSM-INLINE-CARD-001 still open.

### Create Account — Default (`1:906`) — EXISTING
- **Layout:** Header band + tab toggle (`Create Account` selected) + EMAIL + PASSPHRASE field with rule checklist + CONFIRM PASSPHRASE field with match indicator + warning callout + CTA.
- **Passphrase rule checklist (rows `1:947`–`1:969`):**
  1. "At least 9 characters" — `close` icon (state=invalid)
  2. "At least one digit" — `check` icon (state=valid)
  3. "At least one uppercase letter" — `check` icon
  4. "At least one special character" — `check` icon
- **NOTE — lowercase rule is NOT drawn.** Per spec gap previously tracked,
  rule list is 9-char / digit / upper / special. Devs MUST match this list.
- **Confirm-passphrase row (`526:9`):** check_circle + "Passphrases match" — state=valid.
- **Warning callout (`526:13`):** Kind=Warning, leading `warning` icon, copy "This passphrase cannot be recovered. If you lose i[t…]".
- **CTA:** `Button` (`1:971`) Kind=Primary, text "Create Account", 342×48 at y=531.5.
- **DS components:** `tab-toggle`, `input-field` ×3, `password-rule-row` ×4, `inline-card` Kind=Warning, `button`.
- **UPG-001 deltas (not drawn):** none on this screen — registration submits the ZK payload but the visible form is unchanged.
- **Cross-spec:** UPG-001-007 (ZK payload, no plaintext password sent), AC-001-004 (rules unchanged).
- **Drift flag:** `password-rule-row` per DS inventory line 121–134 — confirm Compose API exposes per-row state; **verify before implementation**.

### Create Account — Error (`1935:13064`) — EXISTING
- **Layout:** identical to Default + `Callout — Error` (`1935:13136`) at y=62.5, between tab-toggle and EMAIL field. Copy: "An account with this email already exists." Pushes form down by 59 dp.
- **DS components:** same as Default + `inline-card` Kind=Error.
- **UPG-001 relevance:** satisfies UPG-001-015 (`AUTH_EMAIL_CONFLICT` 409). Spec-mandated link to login NOT drawn — devs should add a "Sign in instead" inline link below the error copy.
- **Drift flag:** same DSM-INLINE-CARD-001 as Sign In Error.

### Passphrase Confirmation overlay (`530:2`) — EXISTING
- **Base layer:** identical to Create Account — Default. Same form, same rule list, same warning callout.
- **Overlay:** modal card 334×270 dp at y≈287, centered.
  1. Save icon plate 52×52 (surface variant fill, brand-colored `save` glyph 28×28)
  2. Title "Have you saved your passphrase?" — Inter Bold 17 (`onSurface`)
  3. Body "Make sure you've written it down somewhere safe. T[here is no recovery option…]" — Inter Regular 13 (`onSurfaceVariant`)
  4. Two buttons side-by-side, each 138×43:
     - "I haven't saved it" — `Kind=Secondary`
     - "Yes, I've saved it" — `Kind=Primary`
- **DS components:** dialog (`820:244`) variant Kind=Info, Layout=Horizontal — DS dialog ships 141 dp button width vs 138 dp drawn here (1.5 dp drift, MINOR).
- **UPG-001 relevance:** **device-local** post-create-account gate; runs before session is committed. Not affected by ZK upgrade. **NOT a forgot-passphrase flow.**
- **Drift flag:** DSM-DIALOG-001 (Info Kind may not exist) — blocking.

---

## Biometric flow (REQUIRED — NOT drawn in Figma)

This is the most novel UX in UPG-001. The audit could not find any
biometric-related frames in the auth feature root `1:705`. The Settings root
`1597:9656` references the word "biometric" at least once (per text grep over
its metadata), suggesting a Settings toggle row may exist or be in-progress
— but the specific frame ID could not be enumerated within this audit (see
"Limitations" below).

The flow MUST be designed before Phase 3 implementation. Until then,
presentation-dev must implement against the spec text and route through a
**designer-approved placeholder** (e.g. a plain inline dialog reusing the DS
`dialog` Kind=Info that already ships).

### Recommended sequence (devs implement against this — designer to verify)

1. **First successful password login on a biometric-capable device:**
   - User completes password sign-in → master key unwrapped → before routing to Home, present a **modal dialog** (DS `dialog` Kind=Info, Layout=Horizontal) titled "Enable biometric unlock?" with body "Use Face ID / fingerprint to unlock Foldio faster next time." Two buttons: `Maybe later` (secondary) / `Enable` (primary).
   - If user taps `Enable`: trigger system biometric authentication; on success → wrap master key under hardware-backed key + store in `MasterKeyStore` → route to Home.
   - If user taps `Maybe later`: route directly to Home; show prompt again on next first-login (or surface in Settings).

2. **Cold start with biometric enrolled:**
   - App launches → `SessionManagerImpl.isHydrated` returns true → check `MasterKeyStore.hasBiometricKey()`.
   - If true: show a **dedicated Biometric Unlock screen** — splash-style background with biometric icon (suggest `fingerprint` or `face` glyph 64×64) + copy "Unlock with biometric" + system biometric prompt auto-presents.
   - On success: `MasterKeyStore.unwrap()` → `MasterKeyVault.set(masterKey)` → route to Home.
   - On `Cancel` / failure / decline: show inline `Use password instead` button → routes to LoginScreen with email pre-filled.

3. **Biometric hardware unavailable / no enrolled biometric:**
   - `MasterKeyStore.hasBiometricKey()` returns false → no prompt, no unlock screen, route directly to LoginScreen.

4. **Lockout after N failed biometric attempts (system-controlled):**
   - System BiometricPrompt enforces lockout; on system error code, fall back to password re-entry.

5. **Settings → Disable biometric:**
   - Toggle row in Settings; toggling off calls `MasterKeyStore.clear()`, removes the wrapped key blob. Frame in Settings file at `1597:9656` (text-grep confirms "biometric" mention; precise sub-frame ID not enumerated).

**Designer action:** create frames for (1), (2), and (5). Add to next Figma update under a new sub-section beneath `1:1056` (currently empty canvas y > 7284) or under Settings.

---

## DS component cross-check

The following DS components were referenced by the existing auth frames.
Each row was sanity-checked against `docs/design-cache/ds-components-inventory.md`.

| Component used | Auth frame(s) | DS canonical | Match? | Notes |
|---|---|---|---|---|
| `button` Kind=Primary, Size=Default | 1:805, 1:852, 1:906, 1935:13064, all onboarding | `813:158` (DS root) | YES — visual match against `Loading`/`Default`/`Disabled` variants in inventory | UPG-001-021 needs `State=Loading` composed; today no auth screen does. |
| `button` Kind=Secondary | `530:78` ("I haven't saved it") | `813:158` | YES | |
| `tab-toggle` (Sign In / Create Account) | 1:819, 1:866, 1:920, 1935:13075, 530:13 | DS inventory line 296–305 | UNKNOWN — single state captured | Verify selected/unselected styling per DS. Drift: unknown. |
| `input-field` Default | 1:830, 1:884, 1:931, 526:4, 530:21 | `813:158` | YES | |
| `input-field` Focused / Error | NOT EXPLICITLY drawn (only Default state) | `813:158` | — | Devs must compose Focused / Error states from DS variant — no Figma reference. |
| `password-rule-row` (icon + label per row) | 1:947–1:969, 1935:13095–1935:13110, 530:33–530:48, 526:9, 1935:13120 | DS inventory line 121–134 | UNKNOWN — confirm per-row `State` API | DSM blocker: verify Compose `PasswordRulesChecklist` exposes `valid: Boolean` per row. |
| `inline-card` Kind=Error | 1:873, 1935:13136 | DS inventory line 152–162 | DRIFT — existing component named `ErrorBanner` per inventory | DSM-INLINE-CARD-001 still open. |
| `inline-card` Kind=Warning | 526:13, 1935:13124, 530:62 | DS inventory line 152–162 | DRIFT (same family) | DSM-INLINE-CARD-001. |
| `dialog` Kind=Info, Layout=Horizontal | 530:69 (Passphrase Confirmation overlay) | `820:244` | DRIFT — Info Kind may not exist | DSM-DIALOG-001 blocker. |
| `snackbar` (UPG-001-049, -050, -055) | NOT drawn in any auth frame | DS inventory `snackbar` | — | Designer must specify which snackbar variant covers security / inactivity. |
| `(pager indicator)` | 1:728, 1:756, 1:782 | NOT in DS inventory | DS candidate | Promote `OnboardingPager` row. |

> Per memory `feedback_no_remember_in_ds_components` and DS inventory rules:
> all DS components are stateless. ViewModels own all state; states are
> passed as params to the composable. UPG-001 implementations must follow.

---

## Designer notes / ambiguities (BLOCKING Phase 3 unless resolved)

### A. **EmailVerifyScreen has no Figma frame.**
- 5 of UPG-001's 70 ACs depend on it (UPG-001-008 to -013).
- Devs implementing pl-coding the upgrade can either:
  1. Wait for designer to draw the frame (preferred) — likely re-uses DS components: hero text, body copy, primary `button`, optional `inline-card`.
  2. Implement against spec copy and DS components, expecting a designer revision in the Phase 6 audit. **Document as a deviation** in `docs/deviations/`.
- **Recommendation:** option 2 to unblock R2. File a follow-up designer task.

### B. **PasswordChangeScreen + PasswordChangeConfirmScreen have no Figma frames.**
- 12 of UPG-001's ACs depend on them (UPG-001-036 to -047).
- Same rationale as A. Likely reuses Create Account — Default form structure with three fields instead of two.
- **Recommendation:** option 2 to unblock R2. File a follow-up designer task.

### C. **Biometric unlock has no Figma frames.** (See dedicated section above.)
- 9 of UPG-001's ACs depend on it (UPG-001-027 to -035).
- The hardest gap because the system biometric sheet auto-overlays — only the Foldio-side surfaces (enrolment prompt, unlock screen background, fallback path) need design.
- **Recommendation:** designer MUST draw at least the enrolment prompt and the cold-start unlock screen before ios-dev / android-dev start. Actuals require knowing which icon glyph and copy to use.

### D. **Settings biometric toggle row not enumerated.**
- Text grep confirms one occurrence of "biometric" in the Settings metadata (`1597:9656`). The audit could not enumerate the precise sub-frame ID without shell access.
- **Recommendation:** when shell access is available, run
  `grep -oE 'frame id="[0-9:]+" name="[^"]*[Bb]iometric[^"]*"'` over the metadata
  artifact to extract the node ID and capture a screenshot.

### E. **UPG-001 deletes ForgotPasswordScreen + ResetPasswordScreen.**
- Per memory `auth.md`, the Recovery sub-section `1:1056` already lacks
  these screens — they were removed in the 2026-05-07 revision.
- **No additional Figma cleanup needed** — the screens are already absent.
- The blocker tracked in `auth-figma-pending-tasks.md` for "create reset password screen" is **superseded by UPG-001** and should be closed when the upgrade lands.

### F. **Splash → biometric vs splash → login routing.**
- Splash (`1:710`) currently routes to onboarding for fresh installs and to
  Login for returning users. With biometric enrolled, the routing target
  changes to the new Biometric Unlock screen. Designer must decide whether
  Splash is reused (simpler) or a new dedicated unlock screen is created.

### G. **Network-down banner during auth.**
- No auth screen draws a network-offline banner. Wave 3 ships a global
  `OfflineBanner` — confirm with presentation-dev whether that surface
  covers auth or whether a screen-local banner is needed.

### H. **KDF loading state visual.**
- DS `button` Kind=Primary ships `State=Loading` per inventory. UPG-001-021
  requires this on Login during the ~500ms–2s Argon2id derivation. **No
  copy hint is drawn** — devs may use the loading spinner alone or add
  inline "Securing your session…" copy. Designer to confirm.

### I. **Resend cooldown UX.**
- UPG-001-013 mandates double-tap on Resend sends at most one request.
  Visual debounce (greyed-out button + countdown timer) is NOT drawn.
  Recommend `button State=Disabled` for ~30s after first tap.

---

## Pending tasks for devs (handoff to Phase 3)

| Owner | Task | Cite |
|---|---|---|
| presentation-dev | Implement `EmailVerifyScreen` (pending / success / error / resend-confirm states) against spec copy; document deviation if no Figma frame | UPG-001-008 to -013 |
| presentation-dev | Implement `PasswordChangeScreen` (form + pending-confirm + error states) reusing CreateAccount form structure | UPG-001-036 to -047 |
| presentation-dev | Implement `PasswordChangeConfirmScreen` (auto-action + success + error states), driven by deep link only | UPG-001-041 to -044 |
| presentation-dev | Compose `Sign In` → `State=Loading` during KDF derivation; disable form fields | UPG-001-021 |
| presentation-dev | Add security snackbar slot to LoginScreen; emit on `AUTH_TOKEN_REUSE` and `AUTH_INACTIVITY_EXPIRED` | UPG-001-049, -055 |
| presentation-dev | Reuse DS `dialog` Kind=Info for biometric enrolment prompt; copy from spec; placeholder until designer draws frame | UPG-001-027, -032 |
| presentation-dev | Build Biometric Unlock cold-start screen reusing splash background + DS `button` Kind=Tertiary for "Use password instead" fallback | UPG-001-029, -030, -031, -034 |
| android-dev | `BiometricPrompt` integration must match the surfaces presentation-dev composes; android side controls the system sheet | UPG-001-028, -029, -033 (Android backup-exclusion) |
| ios-dev | `LAContext.evaluatePolicy` integration must match presentation-dev surfaces | UPG-001-028, -029, -033 (iOS `kSecAttrAccessibleWhenUnlockedThisDeviceOnly`) |
| presentation-dev | Add Settings toggle row "Unlock with biometric" — exact frame ID not enumerated; reuse Settings list-row DS component | UPG-001-035 |
| designer (follow-up) | Draw EmailVerifyScreen + PasswordChangeScreen + PasswordChangeConfirmScreen + biometric enrolment prompt + biometric unlock gate; update this cache file | A, B, C, D above |
| reviewer (Phase 6) | Re-audit auth feature when above frames land; promote inline placeholders to DS-aligned visuals if drift flags | Phase 6 visual comparison gate |

---

## Provenance — screenshot URLs (re-fetched 2026-05-07)

These URLs are short-lived (~7 days). The designer agent does NOT have shell
access to download PNGs; a reviewer must `curl` each URL into
`docs/design-cache/auth-screenshots/` OR re-fetch via
`mcp__figma__get_screenshot` with the node IDs.

| Screenshot file | Node | URL |
|---|---|---|
| `auth-feature-strip.png` | `1:705` | `https://www.figma.com/api/mcp/asset/c491dfa4-49e8-4e73-9bf2-b1de6bb61d6f` |
| `01-splash.png` | `1:710` | `https://www.figma.com/api/mcp/asset/e1f38a90-cb11-494a-b8fb-f823497d4c18` |
| `02-onboarding-1.png` | `1:721` | `https://www.figma.com/api/mcp/asset/c433254b-2f3a-4754-885a-1d3234d7e8f6` |
| `03-onboarding-2.png` | `1:749` | `https://www.figma.com/api/mcp/asset/38520411-efb5-41ab-a924-570c4d3e9739` |
| `04-onboarding-3.png` | `1:775` | `https://www.figma.com/api/mcp/asset/1699e11f-b2ee-4a32-a2e3-2a8c21340486` |
| `05-signin-default.png` | `1:805` | `https://www.figma.com/api/mcp/asset/8e8e2de8-55ca-4094-8f22-337ab371050f` |
| `06-signin-error.png` | `1:852` | `https://www.figma.com/api/mcp/asset/5f4da6fc-9bbe-4c97-be4c-e7f430bd143d` |
| `07-create-account-default.png` | `1:906` | `https://www.figma.com/api/mcp/asset/b36419be-f91d-456a-b992-e3b3d11e3eff` |
| `08-create-account-error.png` | `1935:13064` | `https://www.figma.com/api/mcp/asset/1314c6d3-804d-4c7a-9154-d56046d15ba8` |
| `09-passphrase-confirmation.png` | `530:2` | `https://www.figma.com/api/mcp/asset/877cb504-15ee-4e8a-9221-8c1f935a61c4` |

> Re-run command (when shell access is restored):
> ```bash
> mkdir -p docs/design-cache/auth-screenshots
> # then for each row above:
> curl -o docs/design-cache/auth-screenshots/<file>.png "<url>"
> ```

---

## Limitations (for transparency)

1. **`mcp__figma__get_metadata` on `1:705` returns ~120K characters** — exceeds
   the tool's output limit. The Read tool also rejects the file because it's
   one giant XML line (62K+ tokens). Per memory `feedback_section_metadata_too_large`,
   sub-frame enumeration is via sequential ID probing. The audit confirmed
   3 sub-sections (1:709, 1:804, 1:1056) and rejected probes for IDs in the
   gap (1:976–1:1055, 1:1057–1:1102, 1:1300, 1:1500, 1:1900). No frames in
   that gap.
2. **Settings biometric frame not enumerated.** `1597:9656` metadata is
   ~180K characters; same limit. Text grep confirmed at least one occurrence
   of "biometric" but the precise frame ID is unrecovered. Documented as
   ambiguity D.
3. **No PNGs downloaded into `docs/design-cache/auth-screenshots/`** —
   designer agent has no shell / `curl` access (memory:
   `feedback_no_shell_curl_blocker`). URLs are captured in Provenance for
   reviewer follow-up.
4. **Variable bindings empty** for `1:805`, `1:906` — auth feature uses
   raw fills. DS components carry the tokens; tokens documented in
   "Variable bindings" table in `auth.md` (still valid, copied here):
   - `colorScheme.background` `#0F0F11`, `surface` `#1A1A1F`, `primary`
     `#4F8EF7`, `error` `#F24D4D`, `extended.success` `#23C55E`,
     `extended.warning` `#F5A623`.
5. **No Figma writes.** This is a read-only audit per Mode B / Phase 2
   re-audit requirements.

---

## Audit summary

- **Frames captured:** 9 (Splash, 3× Onboarding, Sign In Default+Error, Create Account Default+Error, Passphrase Confirmation overlay)
- **Frames REQUIRED by UPG-001 but MISSING in Figma:** **16 designer tasks** spanning EmailVerify (5), Login KDF/security/inactivity states (3), PasswordChange (5), PasswordChangeConfirm (3), Biometric flow (3 — enrolment prompt, unlock gate, Settings toggle).
- **Biometric flow steps documented:** 5 (first-login enrolment, cold-start unlock, hardware-unavailable fallback, lockout, Settings toggle).
- **Ambiguities flagged:** 9 (A through I).
- **DS drift flags carried over:** DSM-INLINE-CARD-001, DSM-DIALOG-001, password-rule-row Compose API, tab-toggle states.
- **Verdict:** Phase 3 implementation can proceed for KDF / repository / DTO / domain work (R1) using existing Figma. The 6 new screens / states (EmailVerify, PasswordChange, PasswordChangeConfirm, Biometric enrolment, Biometric unlock gate, Settings toggle) **require designer follow-up** but are NOT blockers for R1. R2 (presentation-dev) MAY proceed against spec copy + DS components, documenting deviations to be reconciled in Phase 6.
