# Auth Figma Pending Tasks

## Status: BLOCKED (Read-Only Access)
## Created: 2026-04-09
## Blocker: `juandavidgaines@gmail.com` has read-only access to Figma file `p3GmbWG5ZFgHFM4BzXHzCw`

---

## Prerequisites

1. Grant **Editor** access to `juandavidgaines@gmail.com` on the Foldio Figma file (or at team/project level)
2. Alternatively, create a Figma **branch** and share the branch URL — the designer agent can work on the branch safely

---

## Tasks (5 Gaps to Fix)

| # | Gap | Severity | Screens Affected | Spec Source |
|---|---|---|---|---|
| GAP-1 | Add "At least one lowercase letter" password rule | HIGH | Create Account (1:906, 1:975) | API docs: POST /auth/register |
| GAP-2 | Create "Reset Password" screen (new password from email deep link) | CRITICAL | New screen (6 states) | AC 1.3, POST /auth/password-reset/confirm |
| GAP-3 | Add loading states for all auth buttons | HIGH | Sign In, Create Account, Forgot Password, Reset Password | Spec 013 (Performance) |
| GAP-4 | Add network error banner states | HIGH | Sign In, Create Account, Forgot Password, Reset Password | Spec 014 (Reliability) |
| GAP-5 | Add email validation error states | LOW | Sign In, Create Account, Forgot Password | API 400 VALIDATION_ERROR |

**Total new screens/states:** 15
**Existing screens to modify:** 2 (add lowercase rule)

---

## Execution Plan (Once Access Granted)

1. Save Figma version checkpoint: `"Pre-Auth-Gap-Fixes Checkpoint"`
2. Fix GAP-1: Add 5th password rule to nodes 1:906 and 1:975
3. Fix GAP-2: Create Reset Password screen (Default, Typing, Valid, Loading, Token Error, Network Error)
4. Fix GAP-3: Create loading variants for 4 screens
5. Fix GAP-4: Create network error variants for 4 screens
6. Fix GAP-5: Add email validation states to 3 screens
7. Save Figma version checkpoint: `"Auth Gap Fixes Complete"`
8. Take screenshots of all new/modified screens
9. Update design cache files with new node IDs

---

## Implementation Specs (Ready Now)

Full pixel-perfect specs are already written — devs can implement without waiting for Figma:

| File | Contents |
|------|----------|
| `auth-login-register.md` | Login + Register screens, all states, component specs, tokens |
| `auth-onboarding-reset.md` | Onboarding + Forgot/Reset Password, all states, component specs |
| `auth-audit-findings.md` | Gap analysis, DS compliance audit, screen inventory |

---

## Design Tokens Reference

| Token | Value | Usage |
|-------|-------|-------|
| Background | `#0F0F11` | Screen bg |
| Dark Charcoal | `#1A1A1F` | Field bg |
| Vivid Sky Blue | `#4F8EF7` | CTA buttons, links |
| Clear Red | `#F24D4D` | Errors (10% bg, 30% border, full text) |
| Vivid Green | `#23C55E` | Passed rules |
| Near White | `#F2F2F7` | Primary text |
| Muted Gray | `#8E8E9A` | Secondary text |
| Subtle Dark | `#2A2A32` | Default borders |

---

## Figma Frame Location

- Auth frame: Node `1:705` ("Foldio -- Splash, Onboarding & Auth")
- Authentication section: Node `1:804`
- Password Recovery section: Node `1:1056`
