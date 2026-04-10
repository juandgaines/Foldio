---
name: Auth Screens Audit Results
description: Auth screens at node 1:705 audited; 5 gaps found and RESOLVED with full implementation specs in design cache
type: project
---

Auth screens at Figma node `1:705` ("Foldio -- Splash, Onboarding & Auth") -- 16 screens found, 5 spec gaps identified.

**Gap Resolution Status (2026-04-09):**
All 5 gaps now have FULL IMPLEMENTATION SPECS in the design cache files. Figma file remains read-only.

1. GAP-1: "At least one lowercase letter" rule -- SPEC RESOLVED (auth-login-register.md)
2. GAP-2: ResetPasswordScreen (6 states) -- SPEC RESOLVED (auth-onboarding-reset.md)
3. GAP-3: Loading states (4 screens) -- SPEC RESOLVED (both cache files)
4. GAP-4: Network error states (4 screens) -- SPEC RESOLVED (both cache files)
5. GAP-5: Email validation errors (3 screens) -- SPEC RESOLVED (both cache files)

Total: 13 new screen/state specs + 2 existing screen modifications written.

**Why:** Figma file is read-only for designer agent. All specs written as implementation-ready design cache markdown with exact tokens, positions, dimensions, and node references.

**How to apply:** Devs implement from design cache specs. Figma file owner creates matching frames when edit access is available. Design cache files: `docs/design-cache/auth-login-register.md`, `docs/design-cache/auth-onboarding-reset.md`, `docs/design-cache/auth-audit-findings.md`.
