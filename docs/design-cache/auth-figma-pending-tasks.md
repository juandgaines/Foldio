# Auth Figma — Pending Tasks / Open Questions

## U5 phone-landscape (added 2026-06-10)

1. **Biometric (Re-lock) landscape card surface — Figma vs brief disagreement.**
   - Brief for U5 says: "Biometric unlock on phone = SHOULD have the card
     surface (deliberate exception)."
   - Figma `1949:13003` ("Re-lock — Landscape") draws **NO inset card** — it is
     two panes edge-to-edge on `#0f0f11`. The root `rounded-[44px]` + bg
     `#0f0f11` is the device-bezel preview, identical to the page color, not a
     tinted surfaceVariant card.
   - **Decision needed:** (A) follow Figma (cardless, recommended), or (B) honor
     the brief via an opt-in `useCardSurface` param on the biometric screen.
   - **Blocker:** design owner sign-off. Do not invent a card without it.
   - Detail + both implementation options in `auth-landscape-u5.md` →
     "Biometric card exception".

2. **`auth-figma-responsive.md` is stale/wrong about phone-landscape sizing.**
   - It claims (lines 55-58, 83-84) phone landscape stays in the phone-portrait
     composition and that the Landscape frames target tablet-class canvases
     (≈972×518).
   - `get_metadata` (2026-06-10) reports the Login/Register/Re-lock landscape
     frames at **844×390** — true phone-landscape. The 972×518 figure was the
     render-padded standalone screenshot size, not the frame size.
   - **Action:** correct that doc to point at `467:2` / `469:2` / `1949:13003`
     and the dedicated `PhoneLandscapeLayout` once U5 lands.

3. **Landscape screenshot PNGs not on disk.**
   - Designer agent has no Bash/curl; cannot land PNG bytes. Run the `curl`
     commands in `auth-landscape-u5.md` → Provenance to populate
     `docs/design-cache/auth-screenshots/`. URLs are short-lived; re-fetch via
     `mcp__figma__get_screenshot` if expired.

---

## iOS AppIcon — still the KMP template placeholder (NEEDS REBRAND)

**Flagged:** 2026-06-10 (U6 splash work, ios-dev)

The iOS `AppIcon` asset set is the **stock Compose-Multiplatform template icon** — a white
cube/box glyph on a **blue (`~#4A6CF0`) background**. It is NOT the Foldio brand.

- Location: `iosApp/iosApp/Assets.xcassets/AppIcon.appiconset/app-icon-1024.png`
- `Contents.json` declares three universal 1024×1024 slots: default, `luminosity=dark`,
  `luminosity=tinted` — but **only the default `app-icon-1024.png` exists**; the dark and
  tinted slots have no filenames assigned (they currently fall back to the default).

The Android launcher icon was rebranded to `#0F0F11` background + `folder_open` `#9B6FEB`
foreground in this same U6 effort. iOS should match, but **cannot be done without raster
exports we do not have**:

- iOS app icons are **full-bleed opaque squares** (no transparency, no vector — the system
  applies the rounded-rect mask). They require **sized PNG raster exports**.
- The single-size modern format still needs a real **1024×1024 PNG** for the default slot,
  plus ideally distinct **dark** and **tinted** 1024 variants per the existing `Contents.json`.
- Figma has **no app-icon artboard** for Foldio (see `splash-icon-u6.md` → "there is no
  separate app icon artboard"). The mark is a single Material Symbol (`folder_open`); a proper
  icon needs to be composed (folder glyph centered on `#0F0F11`, within the iOS icon safe area)
  and exported to PNG by a designer / asset-export step.

**Do NOT fake this** by recoloring the placeholder or generating a low-fidelity raster. It needs
a real designed + exported icon set.

**Action for designer / asset pipeline:**
1. Compose a 1024×1024 icon: `folder_open` `#9B6FEB` centered on `#0F0F11`, full-bleed (no
   rounded corners — iOS masks automatically), glyph sized to the iOS large-icon optical
   safe area.
2. Export PNG(s): default + (optional but declared) `dark` + `tinted` variants.
3. Drop them into `iosApp/iosApp/Assets.xcassets/AppIcon.appiconset/` and wire their filenames
   into `Contents.json`.

> The U6 **launch screen** (splash) does NOT depend on this — it uses an SF Symbol + named
> colors and is already implemented (see `splash-icon-u6.md` → iOS section).
