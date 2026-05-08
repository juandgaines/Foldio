# Auth — Design Cache

**Date:** 2026-05-07
**Figma file key:** `p3GmbWG5ZFgHFM4BzXHzCw`
**Feature root node:** `1:705` ("Foldio -- Splash, Onboarding & Auth")
**Deep link:** https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=1-705
**Spec:** [`docs/spec-sections/001-auth-sessions-spec.md`](../spec-sections/001-auth-sessions-spec.md)
**Screenshot directory:** `docs/design-cache/auth-screenshots/`

> **Dark mode only — light deferred.** This iteration ships dark theme only.
> Existing `ColorScheme.extended.*` tokens are canonical; do **not** propose
> `Theme=Light` variants for any auth screen. Memory:
> `feedback_dark_only_this_iteration.md`.

> **DS source of truth.** When a screen references a component by name (e.g.
> "input-field State=Focused"), match it against
> [`ds-components-inventory.md`](./ds-components-inventory.md). The DS node
> wins on disagreement.

---

## How to use this file

Devs should read this cache before opening any auth Compose source. It maps
each screen on the auth feature page to the DS components, layout regions, and
spec criteria the implementation must satisfy. It deliberately does **not**
propose code — drift and gaps belong on the DS inventory or as DSM tasks.

> Treat any prior `auth-*.md` cache file
> (`auth-login-register.md`, `auth-onboarding-reset.md`,
> `auth-audit-findings.md`, `auth-pixel-delta*.md`,
> `auth-light-theme-code-audit.md`, `auth-figma-pending-tasks.md`,
> `spec-vs-figma-gap-report.md`) as **stale** the moment this file lands.
> They were written against the pre-2026-05-07 Figma revision — do not
> cross-reference them for current intent.

---

## Variable bindings (token-level)

`get_variable_defs` for `1:705` returned an empty map — the auth feature has
**no published Figma variables**. The token table below is **observed** from
fills/strokes/typography on the master frames; it aligns with the Foldio
design system's existing dark `ColorScheme` slots in
`composeApp/.../core/designsystem/theme/FoldioColors.kt`. Use the token names,
not the raw hexes, when implementing.

| Role on screen | Existing dark token | Hex (observed) |
|---|---|---|
| Page background | `colorScheme.background` | `#0F0F11` |
| Card / input container | `colorScheme.surface` | `#1A1A1F` |
| Surface variant (callout) | `colorScheme.surfaceVariant` | `#222228` |
| Outline / divider | `colorScheme.outline` / `outlineVariant` | `#2A2A32` |
| On-surface text (primary) | `colorScheme.onBackground` / `onSurface` | `#F2F2F7` |
| On-surface text (label / placeholder) | `colorScheme.onSurfaceVariant` | `#8E8E9A` |
| Brand / CTA fill | `colorScheme.primary` (`FoldioPrimary`) | `#4F8EF7` |
| Brand / CTA on-fill | `colorScheme.onPrimary` (dark) | `#FFFFFF` |
| Error / destructive | `colorScheme.error` (`FoldioError`) | `#F24D4D` |
| Error subtle plate | error @ 12% alpha | `rgba(242,77,77,0.12)` |
| Success | `extended.success` (`FoldioSuccess`) | `#23C55E` |
| Warning | `extended.warning` (`FoldioWarning`) | `#F5A623` |

Type styles observed (mirroring DS inventory):
- Display / hero title (onboarding) — Inter ExtraBold 26 / line height 33
- Body — Inter Regular 14 / line height 23
- Field label — Inter Medium 12 / 0.48 px tracking / **uppercase**
- Field text & placeholder — Inter Regular 15 / 18 line height
- CTA button label — Inter Semi Bold 15
- Skip / inline link — Inter Medium 14
- Status copy (frame label outside the device frame) — Inter Regular 13

Spacing observed: 24 dp horizontal page gutter (auth section uses 342 dp form
width inside a 390 dp frame; the onboarding section uses 28 dp gutter / 334 dp
content width inside the same 390 dp frame). All button heights 48 dp, all
input containers 48 dp, radius 12 dp.

---

## Section map

The auth feature page splits into three sub-section containers, each laid out
horizontally as a row of phone frames:

| Sub-section | Container node | Screens captured |
|---|---|---|
| Splash + Onboarding | `1:709` | 4 (Splash, Onboarding 1, Onboarding 2, Onboarding 3) |
| Auth (sign-in / create account) | `1:804` | 4 (Sign In, Sign In Error, Create Account, Create Account Error) |
| Recovery | `1:1056` | 1 (Passphrase Confirmation, with overlay) |

**Total Auth screens / states captured: 9.**

> **Recovery scope changed.** The pre-revision Figma included separate
> `ForgotPassword` (was `1:1057`) and `ResetEmailSent` (was `1:1101`)
> screens. Both node IDs return invalid against the 2026-05-07 file —
> the only screen present in the recovery sub-section now is
> **Passphrase Confirmation** (`530:2`). The forgot-password and
> reset-email-sent flow appears to have been **removed or pending
> redesign**. Spec criteria 1.3 "A user can reset their password via a
> link sent to their registered email address" is **not satisfied by any
> Figma frame in this revision**. See "Spec gap: password reset" below.

---

## Splash + Onboarding (`1:709`)

### SplashScreen

- **Figma node:** `1:710`
- **Deep link:** https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=1-710
- **Frame:** 390 × 844 dp
- **Layout (top → bottom):**
  - Centered icon `folder_open` (Material Symbols) 88 × 88 at y=378 — uses `colorScheme.primary` brand color
  - Home indicator strip 134 × 5 at bottom (system, not part of Compose)
- **DS components used:** none (custom branding screen). The icon glyph is the
  same `folder_open` symbol the Foldio logo uses elsewhere.
- **States:** single state (no loading variant — the splash screen *is* the
  loading state for app boot).
- **Cross-spec:** Bridges into `001-auth-sessions-spec.md` §1.3 "Onboarding"
  for first-launch users; routes to either Onboarding 1 or Sign In depending
  on the device-local `onboardingCompleted` flag.
- **Screenshot:** `![](./auth-screenshots/01-splash.png)` *(asset URL:
  `https://www.figma.com/api/mcp/asset/698daa2b-541f-45a3-979f-5e18cfe75fd9`,
  expires ~7 days from 2026-05-07; re-fetch via
  `mcp__figma__get_screenshot` on node `1:710`)*

### OnboardingScreen — Step 1 ("Your files, everywhere")

- **Figma node:** `1:721`
- **Deep link:** https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=1-721
- **Layout (top → bottom):**
  - Status bar (system, 50 dp)
  - "Skip" inline link, top-right at y=58
  - Hero illustration block (`1:743`) — 390 × 380 — three file-card silhouettes
    over a glow ellipse, three device chips (Phone, Sync, Laptop) with
    connector lines between them
  - Bottom sheet copy region (`1:727`) at y=563:
    - Page indicator: 3 dots, active one elongated to 28 dp, inactive 8 dp,
      gap 8 dp (custom — not in DS yet, **flag as candidate for new
      `OnboardingPager` DS row**)
    - Title "Your files," / "everywhere" — Inter ExtraBold 26 across 2 lines
    - Body: "Sync seamlessly across all your devices, automatic…" —
      Inter Regular 14, `colorScheme.onSurfaceVariant`
    - Primary CTA `Next` — `button` Kind=Primary, Size=Default (334 dp wide,
      48 dp tall, 12 dp radius) — see DS inventory `button` (`817:198`)
- **DS components used:** `button` (`Kind=Primary, Size=Default, State=Default`).
  Hero illustration is bespoke artwork — not promoted to DS.
- **States:** single state.
- **Cross-spec:** `001-auth-sessions-spec.md` §1.3 "A newly registered user is
  shown the onboarding flow before the main screen".
- **Screenshot:** `![](./auth-screenshots/02-onboarding-1.png)` *(asset URL:
  `https://www.figma.com/api/mcp/asset/1369f2da-6006-4289-bbbd-7532e69cc13a`)*

### OnboardingScreen — Step 2 ("Always available")

- **Figma node:** `1:749`
- **Deep link:** https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=1-749
- **Layout:** identical structure to Step 1 with second dot active
  - Hero illustration: cloud + 3 chips (Document / Image / Bolt)
  - Title "Always available" (single-line)
  - Body: "Access your files even without an internet connect[ion]…"
  - Primary CTA `Next`
- **DS components used:** `button` (`Kind=Primary, Size=Default, State=Default`)
- **States:** single state.
- **Cross-spec:** `001-auth-sessions-spec.md` §1.3 onboarding; reinforces the
  offline-access behavior promised by `008-offline-access-spec.md`.
- **Screenshot:** `![](./auth-screenshots/03-onboarding-2.png)` *(asset URL:
  `https://www.figma.com/api/mcp/asset/5fb60aa4-e620-4699-8ab3-a589dcd9f4aa`)*

### OnboardingScreen — Step 3 ("Private by default")

- **Figma node:** `1:775`
- **Deep link:** https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=1-775
- **Layout:** structure as above with third dot active
  - Hero illustration: concentric rings + lock + shield badge + floating dots
  - Title "Private by default"
  - Body: "End-to-end encrypted. Your passphrase never leaves…"
  - Primary CTA **`Get Started`** (instead of `Next` — distinguishes terminal
    step)
- **DS components used:** `button` (`Kind=Primary, Size=Default, State=Default`)
- **States:** single state.
- **Cross-spec:** `001-auth-sessions-spec.md` §1.3 onboarding;
  `015-security-spec.md` for the encryption claim.
- **Screenshot:** `![](./auth-screenshots/04-onboarding-3.png)` *(asset URL:
  `https://www.figma.com/api/mcp/asset/a23b10ed-4f6f-4f27-b5d7-d9cafd846936`)*

> **Onboarding-pager DS gap.** The 3-dot pager indicator
> (`Container` 8×8 / 28×8 dot row) is **not** in the DS inventory. Three
> onboarding screens reuse it inline. **Drift flag:** track as a DS
> candidate; if not promoted, devs render it inline with current spacing
> (page-indicator container 334 × 8, 8 dp dots, 28 dp active, 8 dp gap).

---

## Auth (`1:804`)

All four screens share the same chrome:

- 390 × 844 frame, `colorScheme.background`
- Top crest (`157.5` dp tall) — folder_open icon (44 × 44, brand) over
  "Foldio" wordmark (Inter typeface, 31 dp height, brand color)
- Mid-section starts at y=193.5 with the form column at 24 dp horizontal
  inset (342 dp wide).
- The mid-section opens with a **tab-toggle** row (`tab-toggle` from DS,
  inventory node `824:259`) — two pill segments labelled "Sign In" / "Create
  Account". The active tab is filled with brand color; the inactive tab is
  transparent text.
- Home indicator strip 134 × 5 at bottom.

> **DS mapping caveat — tab-toggle.** The DS inventory's `tab-toggle`
> (`824:259`) ships only one captured state. The auth tab implementation
> renders both `selected=Sign In` and `selected=Create Account` — it is
> styled identically to that single DS frame. Confirm against
> `FoldioSegmentedToggle` before assuming additional variants.

### SignInScreen — Default

- **Figma node:** `1:805`
- **Deep link:** https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=1-805
- **Layout (top → bottom inside form column at y=193.5):**
  1. `tab-toggle` (`824:259`) — selected = "Sign In"
  2. `input-field` (`819:220`) variant `Kind=Text, State=Filled` — label
     "EMAIL", placeholder/value "philipp@example.com"
  3. `input-field` (`819:220`) variant `Kind=Password, State=Filled` — label
     "PASSWORD", value masked, trailing `visibility_off` glyph (visibility
     toggle slot)
  4. `button` (`817:198`) variant `Kind=Primary, Size=Default, State=Default`
     — label "Sign In"
  5. (Empty 15 dp container at y=311 inside form column — reserved for
     forgot-password link **but no link is currently drawn**, see "Spec gap:
     password reset" below)
- **DS components used:** `tab-toggle`, `input-field` ×2, `button`.
- **States:** the **Default state of this screen** is what's drawn here.
  Loading + Disabled are not separately drawn — devs must derive them from
  the DS `button` `State=Loading` / `State=Disabled` variants.
- **Cross-spec:** `001-auth-sessions-spec.md` §1.3 "A user can register with a
  valid email and password and reach the main screen", "After logout, the
  user is returned to the login screen", "A user with an active session is
  not asked to log in again after closing and relaunching the app".
- **Screenshot:** `![](./auth-screenshots/05-signin-default.png)` *(asset URL:
  `https://www.figma.com/api/mcp/asset/9d31207f-9206-4f96-a91f-27e3aeae4e92`)*

### SignInScreen — Error (invalid credentials)

- **Figma node:** `1:852` (frame name "Sign In — Error")
- **Deep link:** https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=1-852
- **Layout:**
  1. `tab-toggle` selected = "Sign In"
  2. `inline-card` (`813:293`) variant `Kind=Error` — "Incorrect email or
     password. Please try again." with a trailing `close` icon for dismiss
  3. `input-field` Kind=Text, State=Filled — EMAIL
  4. `input-field` Kind=Password, State=Filled — PASSWORD (slightly shorter
     value rendered → suggests this is the post-submit state where the field
     is preserved)
  5. `button` Kind=Primary, Size=Default, State=Default — "Sign In"
- **DS components used:** `tab-toggle`, `inline-card` (Kind=Error),
  `input-field` ×2, `button`.
- **States:** captures the **server-rejected credentials** state. There is
  **no separate offline / network error frame drawn** — flagged below.
- **Cross-spec:** `001-auth-sessions-spec.md` §1.3 "Surface failures with
  actionable recovery" (cross-cutting reliability requirement). This screen
  satisfies the credential-failure path; the network-failure path is **not
  drawn** (see spec gap below).
- **Drift flag:** `inline-card` Kind=Error usage here implies the existing
  `FoldioInlineErrorBanner.kt` must accept the three DS Kinds (Warning, Info,
  Error). **Blocked on DSM-INLINE-CARD-001** if that work is queued. Track
  via the DS inventory `inline-card` Drift block.
- **Screenshot:** `![](./auth-screenshots/06-signin-error.png)` *(asset URL:
  `https://www.figma.com/api/mcp/asset/98c27f81-25e0-480b-be47-f8e83817d640`)*

### CreateAccountScreen — Default

- **Figma node:** `1:906`
- **Deep link:** https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=1-906
- **Layout (top → bottom inside form column at y=193.5):**
  1. `tab-toggle` — selected = "Create Account"
  2. `input-field` Kind=Text, State=Filled — label "EMAIL", placeholder
     "your@email.com"
  3. `input-field` Kind=Password, State=Filled — label "PASSPHRASE", value
     "Pass1!", trailing visibility toggle
  4. `password-rule-row` (`813:222`) ×4 — checklist:
     - " At least 9 characters" — State=Unmet (close icon, muted)
     - " At least one digit" — State=Met (check icon, success)
     - " At least one uppercase letter" — State=Met
     - " At least one special character" — State=Met
  5. `input-field` Kind=Password — label "CONFIRM PASSPHRASE", masked value
  6. Confirm-match indicator row — `check_circle` icon + "Passphrases match"
     copy. Visually a one-off **success row** distinct from
     `password-rule-row` State=Met (uses `check_circle` 13 dp filled instead
     of the `check` outline glyph). **Drift flag:** consider promoting to a
     `password-confirm-match` row variant of `password-rule-row` or accept as
     bespoke. Track via `password-rule-row` Drift block in DS inventory.
  7. `inline-card` Kind=Warning (`813:293` Kind=Warning) — copy: "This
     passphrase cannot be recovered. If you lose i[t]…" — uses `warning`
     icon
  8. `button` Kind=Primary, Size=Default, State=Default — "Create Account"

> **Acceptance-checklist note (passphrase rules).** The four password-rule
> rows here mirror the spec acceptance criterion in
> `001-auth-sessions-spec.md` §1.3:
> *"A user can register with a valid email and password and reach the main
> screen"* — but this Figma uses **passphrase** (no minimum lowercase rule
> drawn). The previous cache flagged a "lowercase rule missing" gap; in the
> revised Figma the rule list is **9-char / digit / uppercase / special**
> (no lowercase). Devs should match this list, not the deprecated checklist.

- **DS components used:** `tab-toggle`, `input-field` ×3, `password-rule-row`
  ×4, `inline-card` Kind=Warning, `button`.
- **States:** Default. (In-progress validation states render via per-row
  `password-rule-row` State variants and the password input's
  `State=Focused`.)
- **Cross-spec:** `001-auth-sessions-spec.md` §1.3 registration;
  `015-security-spec.md` (passphrase non-recoverability).
- **Screenshot:** `![](./auth-screenshots/07-create-account-default.png)`
  *(asset URL:
  `https://www.figma.com/api/mcp/asset/b541f1e6-39a7-4453-9bd7-5b825e74168e`)*

### CreateAccountScreen — Error ("email already exists")

- **Figma node:** `1935:13064` (frame name "Create Account")
- **Deep link:** https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=1935-13064
- **Layout:** identical to Default + `Callout — Error` (`1935:13136`)
  inserted between `tab-toggle` and the EMAIL field. The callout uses the
  same `inline-card` Kind=Error shape (with leading text + trailing `close`
  icon) — copy: "An account with this email already exists." It pushes the
  rest of the form down by 59 dp.
- **DS components used:** same as Default + `inline-card` (Kind=Error).
- **States:** **server-rejected duplicate-email** state (HTTP 409). Network
  / generic failure state is not drawn separately (see gap below).
- **Cross-spec:** `001-auth-sessions-spec.md` §1.3 registration error path;
  `014-reliability-spec.md` "Surface failures with actionable recovery".
- **Drift flag:** same DSM-INLINE-CARD as Sign In Error.
- **Screenshot:** `![](./auth-screenshots/08-create-account-error.png)`
  *(asset URL:
  `https://www.figma.com/api/mcp/asset/8fa746e2-53fe-41f9-ad1b-a2be17892cb4`)*

---

## Recovery (`1:1056`)

### PassphraseConfirmationScreen (with "Have you saved your passphrase?" overlay)

- **Figma node:** `530:2`
- **Deep link:** https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=1-1056
  (frame `530:2`)
- **Layout — base layer:** identical structure to **Create Account — Default**
  (`1:906`) — same form column, same `tab-toggle` selected = Create Account,
  same passphrase rule list, same warning callout. The base layer is **the
  same screen the user sees when submitting Create Account** but in a state
  where the next action is gated behind a confirmation prompt.
- **Layout — overlay (`530:68`–`530:81`):** a **modal card** centered on the
  base screen at y≈287, 334 × 270 dp:
  1. Save icon plate (52 × 52, surface variant background, brand-colored
     `save` glyph 28 × 28)
  2. Title "Have you saved your passphrase?" — Inter Bold 17,
     `colorScheme.onSurface`
  3. Body "Make sure you've written it down somewhere safe. T[here is no
     recovery option]…" — Inter Regular 13, `colorScheme.onSurfaceVariant`
  4. Action row, two `button` instances side by side (each 138 × 43):
     - "I haven't saved it" — `Kind=Secondary, Size=Default` (cancel-equivalent)
     - "Yes, I've saved it" — `Kind=Primary, Size=Default` (confirm)
- **DS components used:**
  - Base layer: same as **CreateAccountScreen — Default**.
  - Overlay: structurally a **dialog** (`820:244`) variant
    `Kind=Info, Layout=Horizontal`. The button width is 138 dp here vs the DS
    dialog's 141 dp — a **1.5 dp discrepancy** likely from the 286 dp action
    row inside a 334 dp card vs the DS dialog's 340 dp card. Treat as **MINOR
    drift** vs the DS `dialog` master.
- **States:** the overlay is the *only state* drawn for recovery in this
  Figma revision. It models the **device-local "have you saved your
  passphrase" gate** that must run after Create Account submission and before
  the session is committed. It is **not** the password-reset (forgot
  passphrase) flow.
- **Cross-spec:** `001-auth-sessions-spec.md` §1.3 onboarding + recovery;
  `015-security-spec.md` "passphrase never leaves device".
- **Drift flag:** `dialog` Kind=Info, Layout=Horizontal. Confirm
  `FoldioDialog` ships an Info Kind. **Blocked on DSM-DIALOG-001** if the
  existing component only ships Destructive/Warning. Track via DS inventory
  `dialog` Drift block.
- **Screenshot:** `![](./auth-screenshots/09-passphrase-confirmation.png)`
  *(asset URL:
  `https://www.figma.com/api/mcp/asset/5ae38b0e-271d-4ee5-9175-1e3526349165`)*

---

## Spec gaps (Figma vs `001-auth-sessions-spec.md`)

These are unmet acceptance criteria the **revised Figma does not draw**.
They are not DS drift — they are missing screens. Track each as a
designer task before dev work that depends on them.

### Spec gap: password reset (forgot passphrase)

- Spec criterion (1.3): *"A user can reset their password via a link sent to
  their registered email address."*
- Pre-revision Figma had `ForgotPasswordScreen` (was `1:1057`) and
  `ResetEmailSentScreen` (was `1:1101`). Both node IDs return **invalid**
  against the 2026-05-07 file.
- Recovery sub-section (`1:1056`) only contains the post-create-account
  Passphrase Confirmation overlay; it is **not** a forgot-passphrase flow.
- **Designer action required.** Either restore the two screens or document
  that the spec is intentionally deferred. Until then, devs implementing the
  Sign In screen have **no Figma reference** for a "Forgot password?" link
  destination.

### Spec gap: Sign In loading + network error states

- The DS `button` Kind=Primary ships a `State=Loading` variant (per DS
  inventory). No auth screen explicitly composes that state, but devs
  should compose it for the in-flight credential check.
- The DS `inline-card` ships `Kind=Error` (used) and `Kind=Warning`
  (used) but **no auth screen draws an offline / network-down banner**.
  The pre-revision Figma carried a "Sign In — Network Error" frame; that
  frame is gone in 2026-05-07. The on-device offline indicator may rely
  on the global `OfflineBanner` (Wave 3 sync) instead — confirm with
  presentation-dev on which surface owns the network-down message during
  auth.

### Spec gap: account-lockout / inactivity-expiry messaging

- Spec criterion (1.3): *"After the configured inactivity period elapses,
  the user is taken to the login screen and must re-authenticate."*
- No Figma frame explicitly covers the "session expired — please sign
  in again" surface. Likely satisfied by routing to Sign In Default with
  no copy hint, but if a banner is intended, it is **not drawn**.

---

## Drift flags (Figma uses a DS component the inventory marked as drifted)

Each row references the DS inventory entry. Resolution belongs in a DSM
ticket, not in this cache.

| Screen | DS component | Inventory entry | Status |
|---|---|---|---|
| Sign In Error, Create Account Error, Create Account Default (warning) | `inline-card` (Kind=Error / Warning) | DS inventory line 152–162 — "Drift: likely yes — existing component is named ErrorBanner" | **Blocked on DSM-INLINE-CARD-001** |
| Create Account Default | `password-rule-row` (Confirm-match row variant) | DS inventory line 121–134 — "Drift: unknown — confirm Compose API exposes per-row state" | **Verify before implementation** |
| Passphrase Confirmation overlay | `dialog` (Kind=Info, Layout=Horizontal) | DS inventory line 268–294 — "Drift: likely yes — Info Kind may not exist" | **Blocked on DSM-DIALOG-001** |
| Auth (all) | `tab-toggle` | DS inventory line 296–305 — "Drift: unknown — single state captured" | **Verify selected/unselected styling** |
| Onboarding 1–3 | (page indicator) | not in inventory | **DS candidate — consider promoting `OnboardingPager` row** |

---

## Provenance — screenshot URLs

The Figma MCP returns short-lived asset URLs (~7 days from 2026-05-07).
After expiry, re-fetch with `mcp__figma__get_screenshot` using the node ID
listed in each section.

| Screenshot file | Node | URL |
|---|---|---|
| `auth-feature-strip.png` | `1:705` | `https://www.figma.com/api/mcp/asset/c4463c4c-0dc9-47d3-90e9-a65733dfd34a` |
| `01-splash.png` | `1:710` | `https://www.figma.com/api/mcp/asset/698daa2b-541f-45a3-979f-5e18cfe75fd9` |
| `02-onboarding-1.png` | `1:721` | `https://www.figma.com/api/mcp/asset/1369f2da-6006-4289-bbbd-7532e69cc13a` |
| `03-onboarding-2.png` | `1:749` | `https://www.figma.com/api/mcp/asset/5fb60aa4-e620-4699-8ab3-a589dcd9f4aa` |
| `04-onboarding-3.png` | `1:775` | `https://www.figma.com/api/mcp/asset/a23b10ed-4f6f-4f27-b5d7-d9cafd846936` |
| `05-signin-default.png` | `1:805` | `https://www.figma.com/api/mcp/asset/9d31207f-9206-4f96-a91f-27e3aeae4e92` |
| `06-signin-error.png` | `1:852` | `https://www.figma.com/api/mcp/asset/98c27f81-25e0-480b-be47-f8e83817d640` |
| `07-create-account-default.png` | `1:906` | `https://www.figma.com/api/mcp/asset/b541f1e6-39a7-4453-9bd7-5b825e74168e` |
| `08-create-account-error.png` | `1935:13064` | `https://www.figma.com/api/mcp/asset/8fa746e2-53fe-41f9-ad1b-a2be17892cb4` |
| `09-passphrase-confirmation.png` | `530:2` | `https://www.figma.com/api/mcp/asset/5ae38b0e-271d-4ee5-9175-1e3526349165` |

> **Screenshot files are not yet downloaded into
> `docs/design-cache/auth-screenshots/`.** This dispatch returned the URLs
> from `mcp__figma__get_screenshot` but does not have shell access to
> `curl`. A reviewer with shell access should `mkdir -p
> docs/design-cache/auth-screenshots/` and download each PNG with the URL
> above (or re-fetch via MCP using the node IDs). The asset URLs are
> short-lived (~7 days). Until that is done, the inline `![](...)`
> references in this file will 404.
