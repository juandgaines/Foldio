# Design Cache: Auth — Phone Landscape (U5)

## Figma Source
- **File:** https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio
- **Login / Register landscape (container):** `474:6` — https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=474-6
  - Sub-frame `467:2` "Sign In — Landscape" (844×390)
  - Sub-frame `469:2` "Create Account — Error — Landscape" (844×390)
- **Biometric / Re-lock landscape:** `1949:13003` "Re-lock — Landscape" (844×390) — https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=1949-13003
- **Metadata trees (saved):** `docs/design-cache/auth-landscape-u5-trees/*.xml`

## Generated: 2026-06-10
## Cache Status: FRESH (REDUCED CONFIDENCE — PNGs not yet on disk, see Provenance)

---

## Scope & motivation

Bug being fixed (U5): `FoldioAuthAdaptiveLayout.kt` (lines ~94-95) maps BOTH
`MOBILE_PORTRAIT` and `MOBILE_LANDSCAPE` to `PhonePortraitLayout`, so phones in
landscape render the squashed portrait composition. Figma publishes dedicated
**phone-landscape** frames at the genuine phone size (844×390) — they are NOT
tablet-class. This cache documents those frames so a dev can add a dedicated
phone-landscape composition.

> **Corrects a prior doc.** `docs/design-cache/auth-figma-responsive.md` (lines
> 55-58, 83-84) claims phone landscape "stays phone-portrait composition by
> design" and that the Landscape frames "target tablet-class canvases
> (≈972×518)". That is wrong: `get_metadata` on `474:6` and `1949:13003`
> reports all three landscape frames at **844×390** — true phone-landscape.
> The 972×518 figure was the render-padded standalone-screenshot size, not the
> frame size. The squashing this U5 fixes is the symptom of that mistaken
> assumption. Re-confirmed 2026-06-10.

---

## Design Proof (Screenshots)

> **Limitation:** the designer agent has no Bash/curl, so it cannot land PNG
> bytes on disk. The Figma screenshot URLs are short-lived (≈ minutes). A shell
> follow-up must run the `curl` commands in the Provenance table below to
> populate `docs/design-cache/auth-screenshots/`. Until then these paths are the
> agreed target locations, not yet-existing files.

| Screen | State | Screenshot (target path) | Figma node |
|---|---|---|---|
| Login (Sign In) | landscape default | `auth-screenshots/login-landscape.png` | `467:2` |
| Register (Create Account) | landscape error | `auth-screenshots/register-landscape-error.png` | `469:2` |
| Login + Register pair | landscape container | `auth-screenshots/auth-landscape-pair.png` | `474:6` |
| Biometric (Re-lock) | landscape locked | `auth-screenshots/biometric-landscape.png` | `1949:13003` |

> Verify designs at the deep links in **Figma Source** above.

### Provenance (curl commands for shell follow-up)

URLs captured 2026-06-10; short-lived — re-fetch via `get_screenshot` if expired.

```bash
mkdir -p docs/design-cache/auth-screenshots
curl -o docs/design-cache/auth-screenshots/auth-landscape-pair.png \
  "https://www.figma.com/api/mcp/asset/4625818d-ae8f-45d0-b3a7-ab550b9d5735"   # 474:6
curl -o docs/design-cache/auth-screenshots/login-landscape.png \
  "https://www.figma.com/api/mcp/asset/3f84d278-b447-4a62-91a5-f0b8ccf0143c"   # 467:2
curl -o docs/design-cache/auth-screenshots/register-landscape-error.png \
  "https://www.figma.com/api/mcp/asset/18877729-5d6c-45fd-895d-c6e710abc9a1"   # 469:2
curl -o docs/design-cache/auth-screenshots/biometric-landscape.png \
  "https://www.figma.com/api/mcp/asset/6fdbf183-c21d-4582-86f5-2dfcaad59937"   # 1949:13003
```

---

## Design Tokens (raw hex — no Figma variables bound on these frames)

| Token / role | Value | Usage |
|---|---|---|
| page / surface background | `#0f0f11` | Full-bleed page behind both panes |
| input fill | `#1a1a1f` | Text-field container fill |
| input border (idle) | `#2a2a32` | 1px field border |
| input border (focused) | `#4f8ef7` | 1.5px focused field border + outline buttons |
| tab-switch track | `#1a1a1f` | Segmented Sign In / Create Account control |
| tab-switch selected pill | `#222228` | Selected segment fill |
| primary CTA fill | `#4f8ef7` | Sign In / Create Account / Unlock buttons |
| brand icon | `#9b6feb` | `folder_open` 44px glyph |
| text primary | `#f2f2f7` | Wordmark, input text, titles |
| text secondary / label | `#8e8e9a` | UPPERCASE field labels, placeholder, hints |
| text muted (re-lock email) | `#9aa0a6` | `philipp@example.com` under "Welcome back" |
| locked-pill fill | `rgba(79,142,247,0.14)` | Re-lock "Locked" chip background |
| locked-pill text/icon | `#4d8df6` | Re-lock chip lock glyph + "Locked" |

Geometry constants seen across the frames:
- Pane width: **364dp** (each pane, both screens)
- Form content width: **342dp** (fields/buttons inside the form pane)
- Field corner radius: **12dp**; button radius **12dp**; tab track radius **12dp**, pill **9dp**
- Field height: **48dp** idle, **53dp** focused (border grows 1px→1.5px)
- Primary button height: **48dp**

---

## Screens

### 1. Login (Sign In) — landscape  `467:2`
- **Figma frame:** node `467:2` inside container `474:6`
- **Screenshot:** `auth-screenshots/login-landscape.png`
- **Canvas:** 844×390 (true phone-landscape)
- **Layout:** **Two-pane Row, NO card surface (edge-to-edge on `#0f0f11`).**
  - **Brand pane (left):** absolute `left=30, top=0, w=364, h=390`; a vertically-centered Column (`justify-center`, `gap 10`): `folder_open` 44dp glyph in `#9b6feb`, then "Foldio" wordmark (Inter Extra Bold, 26sp, `#f2f2f7`).
  - **Form pane (right):** "Form Viewport (scrollable)" `left=450, top=0, w=364, h=390`. Inner "Form Stack" is `w=364`, `gap 16`, `pt 28`, `pb 60`, items centered. For Sign In the stack height equals the viewport (390), so **no scroll needed** on this state.
  - Gap between panes ≈ 56dp (brand ends at x=394, form starts at x=450).
- **Form contents (top→bottom, each 342dp wide):** segmented tab switch (Sign In selected / Create Account), EMAIL label + field, PASSWORD label + focused field (with `visibility_off`), primary "Sign In" button, 15.5dp footer spacer.
- **States:** default shown. Loading/error inherit the existing per-screen states (not re-drawn for landscape — same field/callout atoms).
- **Card surface:** **NONE.** The frame's `rounded-[44px]` + drop-shadow are the device-bezel preview chrome (same bg as page), not an inset card. Matches the rule "Login/Register on phone = NO card".

### 2. Register (Create Account — Error) — landscape  `469:2`
- **Figma frame:** node `469:2` inside container `474:6`
- **Screenshot:** `auth-screenshots/register-landscape-error.png`
- **Canvas:** 844×390.
- **Layout:** identical two-pane structure to Login, NO card.
  - **Brand pane (left):** same `folder_open` + "Foldio", vertically centered (icon at y≈152, wordmark y≈206 — sits a little higher to balance the taller form).
  - **Form pane (right):** "Form Viewport (scrollable)" `w=364, h=390`, but the inner **"Form Stack" is `h=749.5`** — almost 2× the 390 viewport. **The form scrolls** in this state. This is the key landscape behavior: on a 390-tall phone the full Create-Account form (error callout, email, passphrase + 4 rules, confirm passphrase, match line, irrecoverable warning, CTA) cannot fit, so the right pane is a vertical scroller.
- **Form contents (342dp wide):** tab switch, **error callout** ("An account with this email already exists.", `close` icon), EMAIL (error `error_outline`), PASSPHRASE + 4 rule rows (all `check`), CONFIRM PASSPHRASE + field, "Passphrases match" (`check_circle`), irrecoverable-passphrase warning block (`warning`), "Create Account" button.
- **Card surface:** **NONE** (same as Login).

### 3. Biometric / Re-lock — landscape  `1949:13003`
- **Figma frame:** node `1949:13003`
- **Screenshot:** `auth-screenshots/biometric-landscape.png`
- **Canvas:** 844×390.
- **Layout:** **Two-pane Row, items-center, gap 56dp, px 30dp.** Edge-to-edge on `#0f0f11`. **NO inset card surface** (root `rounded-[44px]` + bg `#0f0f11` is the device-bezel mock, identical to the page color — not a tinted card).
  - **Brand / identity pane (left):** `left=30, top=145.5, w=364, h=99`, centered Column: "Welcome back" (Inter Semi Bold, 22sp, `#f2f2f7`), 8dp gap, `philipp@example.com` (Inter Regular, 14sp, `#9aa0a6`), 16dp gap, **locked-pill** (`rgba(79,142,247,0.14)` fill, radius 14dp, `lock` glyph + "Locked", `#4d8df6`).
  - **Form pane (right):** `left=450, top=45.5, w=364, h=299`, centered Column: Master Password field (115dp tall incl. label), 16dp spacer, **Unlock** (primary filled `#4f8ef7`, 48dp), 12dp spacer, **Use biometric unlock** (outline `#4f8ef7` 1.5px, 48dp), 12dp spacer, **Sign in to a different account** (text button, `#f2f2f7`, 48dp).
- **Card surface — DISAGREEMENT WITH PROMPT (see flag below):** The Figma landscape frame has **NO card surface**. The task brief states "Biometric unlock on phone = SHOULD have the card surface (deliberate exception)". The Figma `1949:13003` design does not draw one. Recorded as a Figma-vs-brief disagreement; do not invent a card without a design decision.

---

## Layout comparison (portrait squash vs landscape)

| Aspect | Phone PORTRAIT (current bug renders this) | Phone LANDSCAPE (Figma 844×390) |
|---|---|---|
| Structure | Single scroll Column, brand stacked above form | Two-pane Row: brand left (w=364), form right (w=364) |
| Card surface | None (Login/Register) / none drawn | None on all 3 landscape frames |
| Brand placement | Top of the column | Vertically centered in the LEFT pane |
| Form | Fills the column, scrolls as a whole | Lives in the RIGHT pane; scrolls **independently** when taller than 390 (Register, possibly Login on small heights) |
| Pane gap | n/a | ≈56dp |
| Form content width | full-bleed minus `horizontalPadding` | fixed 342dp inside a 364dp pane |

---

## Implementation notes for dev

> Do not treat this as code to paste — it is the structural intent. The doc author wrote no Kotlin.

### How `FoldioAuthAdaptiveLayout` should branch `MOBILE_LANDSCAPE`

1. **Stop reusing `PhonePortraitLayout` for `MOBILE_LANDSCAPE`.** Split the
   `when` arm at lines ~94-95 so `MOBILE_LANDSCAPE` gets its own branch.

2. **Add a new `PhoneLandscapeLayout` composition — do NOT reuse
   `LandscapeCardLayout`.** `LandscapeCardLayout` wraps the panes in `AuthCard`
   (surfaceVariant @ 40% alpha tinted card, 920dp max width, 48dp outer
   padding). The phone-landscape Figma frames have **no card** and are only
   844dp wide. Reusing the tablet card would re-introduce the wrong surface and
   over-wide max-width.

3. **`PhoneLandscapeLayout` shape** (mirrors `LandscapeCardLayout`'s two-pane
   Row but without the card and without the giant max-width):
   - Root `Box(fillMaxSize)` on the page background (NO `AuthCard`).
   - If `brand != null`: a `Row(verticalAlignment = CenterVertically)` filling
     the width with a small horizontal page padding (~30dp) and a pane gap of
     **~56dp**. Two `weight(1f)` columns:
     - **Brand pane:** `verticalArrangement = Center`, `horizontalAlignment =
       CenterHorizontally` — renders the `brand` slot centered in its half.
     - **Form pane:** `horizontalAlignment = CenterHorizontally`. **Wrap the
       form in its own `verticalScroll`** so the right pane scrolls
       independently when the form is taller than the 390-tall viewport
       (required by Register `469:2`, whose form stack is 749dp). Constrain the
       form content to ~342–364dp (`widthIn(max = 364.dp)`).
   - If `brand == null`: single centered scrollable form column (matches the
     `null`-brand path already in `LandscapeCardLayout`).
   - Reuse the existing `BrandPane` / `FormPane` helper pattern, but the
     `FormPane` here must add `verticalScroll(rememberScrollState())` (the
     tablet `FormPane` does not, because tablet landscape canvases are taller).

4. **Keep the existing per-screen `brand` slot mapping** from
   `auth-figma-responsive.md` (Login/Register/PasswordChange = brand header;
   EmailVerify/PasswordChangeConfirm = null). Biometric brand = the
   "Welcome back / email / Locked pill" identity block.

5. **Publish `AuthSurfaceKind.PhonePortrait`** (or a new `PhoneLandscape` value
   if a descendant needs to distinguish) from `PhoneLandscapeLayout` — NOT
   `AuthSurfaceKind.Card`, since there is no card. Inner stage columns must keep
   `fillMaxSize` semantics, not the `wrapContentSize` card path.

### Biometric card exception — how to apply

- The brief says biometric on phone should have a card surface as a deliberate
  exception, but **Figma `1949:13003` draws no card.** Two consistent options:
  - **(A) Follow Figma (recommended default):** biometric uses the same
    cardless `PhoneLandscapeLayout`. No special-case. This keeps code/design in
    sync and avoids inventing a surface.
  - **(B) Honor the brief's exception:** add an opt-in `useCardSurface: Boolean
    = false` param to `FoldioAuthAdaptiveLayout`; the biometric screen passes
    `true`, and `PhoneLandscapeLayout` (and `PhonePortraitLayout`) wraps the
    panes in `AuthCard` only when the flag is set. This is the cleanest way to
    keep the exception local to one screen without polluting the size-class
    `when`.
- **Do not hardcode the card by device class** — that would also card-ify
  Login/Register, which must stay edge-to-edge.
- **Resolve the disagreement before coding:** pick A or B with the design
  owner. This doc cannot invent a card the Figma does not show.

---

## Open flags / disagreements

1. **Biometric card surface:** brief says "card", Figma `1949:13003` says "no
   card". Logged in `auth-figma-pending-tasks.md`. Needs a design decision
   (option A vs B above) before implementation.
2. **Prior responsive doc is stale/wrong** about phone-landscape sizing
   (`auth-figma-responsive.md` lines 55-58, 83-84). It should be corrected to
   reference these 844×390 frames and the dedicated phone-landscape
   composition. Logged for follow-up.
3. **PNGs not on disk:** designer agent has no shell; run the Provenance `curl`
   commands to populate `auth-screenshots/`. Until then this cache is REDUCED
   CONFIDENCE for any pixel-level Phase 6 audit.

## Verification path (for later)
- Add golden screenshot tests at 844×390 for Login, Register-error, and
  Biometric phone-landscape in
  `androidApp/src/screenshotTest/.../AuthScreenshots.kt`, then
  `./gradlew :androidApp:validateDebugScreenshotTest`.
- Phase 6 audit: `mcp__figma__get_metadata` on `467:2`, `469:2`, `1949:13003`
  vs `android layout` of the running app in forced landscape.
