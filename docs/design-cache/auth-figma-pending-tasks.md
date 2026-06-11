# Auth — Figma & Design Pending Tasks

Consolidated tracker for auth design work that is **blocked** (Figma edit access for
`juandavidgaines@gmail.com`, or product approval) or deferred for a controlled
follow-up. Created during the auth-hardening stacked-PR program (2026-06-10).

| # | Task | Blocker | GitHub | Figma node |
|---|------|---------|--------|------------|
| 1 | **Email-verification screen** — author a dedicated screen design covering the app's loading / failed / success states. Figma currently only shows opening to Login with a banner. | Figma authoring **+ product/boss approval** on intended behavior | #231 (`blocked`) | (none yet) |
| 2 | **Dialog buttons → column app-wide** — `PassphraseSavedDialog` migrated to `STACKED` in #225. Flipping `FoldioDialog`'s default from `HORIZONTAL` to `STACKED` for *all* dialogs needs a golden/regression audit (short Cancel/Delete dialogs may not want full-width stacked buttons). | Designer golden audit | #225 (follow-up) | `530:69` |
| 3 | **Register warning signal** — a warning indicator shown in Figma is not implemented on the Create Account screen. | Confirm exact glyph/placement in Figma | #227 | `526:13` |
| 4 | **Confirm-passphrase field** — Figma shows a confirm field + validation below the passphrase field; not yet in the app. (Implemented in #227 against described intent.) | Verify final Figma spec | #227 | `1935:13064` |
| 5 | **Phone-landscape auth layouts** — ✅ **VERIFIED 2026-06-11** (Figma MCP audit). Frames `467:2` (Sign In), `469:2` (Create Account), `1949:13003` (Re-lock) are phone-landscape **844×390**, cardless two-pane (Brand Hero 364 + Form Viewport 364, gap 56, scrollable form). `PhoneLandscapeLayout` matches exactly — no code drift. (Onboarding has no dedicated Figma landscape frame; current two-pane is acceptable.) | Done | #228 | `467:2` / `469:2` / `1949:13003` |
| 6 | **Splash screen + launcher icon** — implement from Figma; no splash configured today. | Export assets from Figma | #229 | splash `1:714`, icon `1:716` |
| 7 | **Password-change confirm screen** — the deep-link target (`PasswordChangeConfirmScreen`) has no Figma design. It renders four states in code (InProgress / Success / InvalidToken / Error); device screenshot of the InProgress state attached below. Needs a dedicated Figma frame so the states can be reconciled (copy, icon, CTA). | Figma authoring **+ product/boss approval** (sibling of the email-verify screen, item 1) | (none yet) | (none yet) |
| 8 | **Deep-link host/path mismatch** — the server's confirm email links to `https://foldio.pl-coding.com/confirm-change?token=…`, but the app only registers `https://foldio.app/auth/password-change/confirm` (App Link) and `foldio://auth/password-change/confirm` (custom scheme). The real email link will NOT open the app, so the in-app confirm flow is unreachable from a real device tap (same applies to email-verify). | Align the app intent-filters / `DeepLinkHandler` with the actual email-link host + path (or change the backend links). Functional, not design. | #247 | — |

## Notes
- Items implemented "to described intent" (3, 4, 5, 6) proceed in code now; the
  designer reconciles against Figma in each unit's Phase-6 audit and logs any
  residual drift here.
- Item 1 must NOT be implemented until design + boss approval land.

---

## U5 phone-landscape detail (added 2026-06-10)

1. **Biometric (Re-lock) landscape card surface — Figma vs brief disagreement.**
   - Brief for U5 says: "Biometric unlock on phone = SHOULD have the card
     surface (deliberate exception)."
   - Figma `1949:13003` ("Re-lock — Landscape") draws **NO inset card** — it is
     two panes edge-to-edge on `#0f0f11`. The root `rounded-[44px]` + bg
     `#0f0f11` is the device-bezel preview, identical to the page color, not a
     tinted surfaceVariant card.
   - **Decision:** (A) follow Figma (cardless) — chosen by user 2026-06-10.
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
