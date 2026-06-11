# Auth — Responsive variants (Tablet Portrait + Landscape)

**Canonical for FIX-LOOP-3 #1.** Figma file `p3GmbWG5ZFgHFM4BzXHzCw`, section
`Authentication` (1:705 / Tablet Portrait 482:3 / Landscape 474:3).

> **CORRECTION (2026-06-11 audit).** The "phone landscape stays in the
> phone-portrait composition / Figma landscape frames are tablet-class ≈972×518"
> claims below are **WRONG** and superseded by U5. Verified via Figma MCP
> `get_metadata`: the landscape frames `467:2` (Sign In), `469:2` (Create
> Account), `1949:13003` (Re-lock) are genuine **phone-landscape 844×390** —
> Brand Hero (x=30, w=364) + Form Viewport (x=450, w=364, scrollable), **gap 56,
> cardless** (a Home Indicator sits at x=829 → it's a phone screen). `MOBILE_LANDSCAPE`
> renders the dedicated **`PhoneLandscapeLayout`** (cardless two-pane, 364dp form
> max-width, 56dp pane gap, independent form scroll) — which **matches these frames**.
> Size-class resolution is `DeviceConfiguration` via `currentWindowAdaptiveInfo()`
> (ADR-008), **not** `BoxWithConstraints`. The card composition described below
> applies to **tablet** landscape only. The phone-landscape sections further down
> are kept for history but are inaccurate.

This file documents the responsive Figma compositions that ship for every auth
screen and the rules `FoldioAuthAdaptiveLayout`
(`composeApp/src/commonMain/kotlin/com/plcoding/foldio/core/designsystem/components/FoldioAuthAdaptiveLayout.kt`)
uses to pick between them.

> **Why this file exists** — phone-portrait-only design caches like
> `auth-figma.md` are insufficient: Figma also publishes Tablet Portrait and
> Landscape compositions for every auth screen, and shipping without the
> responsive variants means the implementation diverges from the spec on every
> non-phone form factor. See `_archive/` for prior phone-only cache files now
> superseded.

## Frame inventory

> ⚠️ The "Landscape" column below is **phone-landscape (844×390)**, not tablet
> (corrected at top): `467:2`, `469:2`, `1949:13003` are verified phone-landscape
> and render via `PhoneLandscapeLayout`. Tablet landscape is a separate (card)
> composition.

| Screen | Phone | Tablet Portrait | Landscape |
|---|---|---|---|
| Sign In (Login) | (default) | `479:2` | `467:2` ✓ phone-landscape 844×390 |
| Create Account (Register) | (default) | `481:2` | `469:2` (error state) ✓ phone-landscape 844×390 |
| Verify Email — Pending | `455:14` | `481:55` | `472:2` (not re-verified) |
| Passphrase (Password Change) | (default) | `499:4` | `491:4` (not re-verified) |
| Re-lock (Biometric Unlock) | (default) | `1949:13005` | `1949:13003` ✓ phone-landscape 844×390 |

✓ = confirmed phone-landscape 844×390 in the 2026-06-11 audit. The unmarked
frames (`472:2`, `491:4`) were not re-verified in that pass.

## Composition rules

> ⚠️ STALE — see the correction at the top. Resolution is `DeviceConfiguration`
> via `currentWindowAdaptiveInfo().windowSizeClass` (ADR-008), **not**
> `BoxWithConstraints`. And there are **four** compositions, not three:
> `MOBILE_LANDSCAPE` has its own dedicated **`PhoneLandscapeLayout`** (cardless
> two-pane, 364dp form, 56dp gap) — frames `467:2`/`469:2`/`1949:13003` (844×390).

`FoldioAuthAdaptiveLayout` resolves the size class with `BoxWithConstraints`
against three breakpoints — width <600dp (compact), width <840dp (medium),
width ≥840dp (expanded); height <600dp (compact), height ≥600dp (regular). No
`material3-adaptive` dependency: the breakpoints are constant and KMP support
on Compose 1.10.x is uncertain.

Three resulting compositions:

1. **Phone portrait (compact width, any height)** — edge-to-edge column on the
   page background. No card surface. The `brand` slot (if non-null) renders
   above the form, both inside the existing `verticalScroll`.

2. **Tablet portrait (medium/expanded width × regular height)** — centered
   rounded card (`shapes.cardShape`, surfaceVariant @ 40% alpha) hovering on
   the dark background with substantial empty space above and below. Card max
   width 520dp; outer padding 24dp. `brand` and `form` are stacked
   single-column inside the card.

3. **Landscape (medium/expanded width × compact height)** — centered rounded
   card spanning the viewport. If `brand` is non-null, the card renders a
   two-pane row: brand left (centered icon + wordmark or analogous block), form
   right. If `brand` is `null`, the card collapses to a single centered pane
   matching `Verify Email — Pending — Landscape` (472:2). Card max width
   920dp; outer padding 48dp; pane gap 48dp.

> ⚠️ STALE (corrected at top). Phone landscape does **not** stay in the
> phone-portrait composition: `MOBILE_LANDSCAPE` → `PhoneLandscapeLayout`
> (cardless two-pane). Frames `467:2`/`469:2`/`1949:13003` are phone-landscape
> **844×390**, not tablet-class 972×518 (that figure was screenshot padding).

## Per-screen brand-slot mapping

| Screen | `brand` slot content |
|---|---|
| Login | `FoldioBrandHeader()` (folder icon + Foldio wordmark) |
| Register | `FoldioBrandHeader()` |
| Email Verify | `null` (Figma landscape `472:2` is single-pane) |
| Password Change | `FoldioBrandHeader()` (matches Figma `Passphrase — Landscape` 491:4) |
| Password Change Confirm | `null` (no Figma landscape frame; reuses Verify Email's single-pane composition) |
| Biometric Unlock | Fingerprint icon-plate + title (the existing icon-plate header repurposed as the brand pane on landscape) |

## Verification — golden previews

12 screenshot tests in
`androidApp/src/screenshotTest/kotlin/com/plcoding/foldio/screenshots/AuthScreenshots.kt`,
covering Tablet Portrait (834×1194) + Landscape (844×390) for all 6 auth
screens. Run `./gradlew :androidApp:validateDebugScreenshotTest` after any
change to `FoldioAuthAdaptiveLayout` or the screen migrations.

## Out of scope

- Onboarding screen — uses `HorizontalPager` and isn't in Figma's responsive
  variant set; the existing layout is acceptable on every form factor.
- ~~Phone landscape (390dp-wide) — stays phone-portrait composition by design;
  the Figma Landscape frame is for tablet-class canvases.~~ **WRONG (corrected at
  top):** phone landscape has its own `PhoneLandscapeLayout` matching the 844×390
  frames; it is NOT out of scope and does NOT reuse the portrait composition.
- Foldable (medium width × medium height) — falls into the tablet-portrait
  composition by default. No dedicated Figma frame exists; revisit if one is
  added.

## Cross-references

- Phone-portrait spec for the same screens: `auth-figma.md`.
- Archived phone-only design notes (kept for git history, not the source of
  truth): `_archive/auth*.md`.
- Process gate that codifies "fetch responsive variants" as a designer +
  acceptance-verifier deliverable: `.claude/agents/designer.md` (Phase 2 / 6)
  and `.claude/agents/acceptance-verifier.md` (Phase 7).
