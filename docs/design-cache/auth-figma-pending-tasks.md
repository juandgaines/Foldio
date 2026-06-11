# Auth — Figma & Design Pending Tasks

Consolidated tracker for auth design work that is **blocked** (Figma edit access for
`juandavidgaines@gmail.com`, or product approval) or deferred for a controlled
follow-up. Created during the auth-hardening stacked-PR program (2026-06-10).

> **2026-06-11 — Auth Figma reconciliation batch A–E shipped.** The following are
> DONE and have been removed from this tracker: email-verification screen behavior
> (Unit E #259 — verify *result* is now a Login banner, post-register Pending+Resend
> screen kept), dialog buttons → STACKED app-wide (Unit C #257), register warning
> copy + "Passphrases match" indicator (Unit A #255), confirm-passphrase field
> (Unit A #255), phone-landscape auth layouts (Unit D #258 — verified, no drift),
> splash + launcher icon (Unit B #256). Only the items below remain.

| # | Task | Blocker | GitHub | Figma node |
|---|------|---------|--------|------------|
| 1 | **Password-change confirm screen** — the deep-link target (`PasswordChangeConfirmScreen`) has no Figma design. It renders four states in code (InProgress / Success / InvalidToken / Error). Needs a dedicated Figma frame so the states can be reconciled (copy, icon, CTA). Re-scoped as a Settings concern (deferred, not in the A–E batch). | Figma authoring **+ product/boss approval** | (none yet) | (none yet) |
| 2 | **Deep-link host/path mismatch** — the server's confirm email links to `https://foldio.pl-coding.com/confirm-change?token=…`, but the app only registers `https://foldio.app/auth/password-change/confirm` (App Link) and `foldio://auth/password-change/confirm` (custom scheme). The real email link will NOT open the app, so the in-app confirm flow is unreachable from a real device tap (same applies to email-verify). | Align the app intent-filters / `DeepLinkHandler` with the actual email-link host + path (or change the backend links). Functional, not design. | #247 | — |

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
foreground in the U6 effort (Unit B). iOS should match, but **cannot be done without raster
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
