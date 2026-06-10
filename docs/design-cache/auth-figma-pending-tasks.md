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
