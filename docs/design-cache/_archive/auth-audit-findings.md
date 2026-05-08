# Auth Design Audit Findings

## Audit Date: 2026-04-09
## Auditor: Designer Agent
## Spec Reference: 001-auth-sessions-spec.md, 01-authentication.md (API), wave-1-auth.md
## Figma File: https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio
## Auth Frame: Node `1:705` ("Foldio -- Splash, Onboarding & Auth")

---

## Executive Summary

Auth screens DO exist in the Figma file, but were not previously documented in the design cache. They are located in the top-level frame `1:705` ("Foldio -- Splash, Onboarding & Auth"), which contains 4 sections with 16 screens total. The initial design cache (design-system.md) was missing this frame entirely from its page listing.

The existing screens provide GOOD coverage of the core auth flows but have several spec gaps that need to be addressed: missing password rule, missing loading states, missing network error states, and a missing Reset Password screen (new password entry after email link click).

---

## What Exists (Verified via Figma MCP)

### Section 1: Splash & Onboarding (1:709) -- 4 screens

| Screen | Node ID | Status | Notes |
|---|---|---|---|
| Splash Screen | 1:710 | COMPLETE | Foldio logo on dark bg |
| Onboarding 1 | 1:721 | COMPLETE | "Your files, everywhere" + file device illustrations + Next/Skip |
| Onboarding 2 | 1:749 | COMPLETE | "Always available" + cloud/offline illustration + Next/Skip |
| Onboarding 3 | 1:775 | COMPLETE | "Private by default" + encryption illustration + Get Started/Skip |

**Spec compliance:** Onboarding is a 3-step intro flow, self-contained (not tied to registration), consistent with spec 001 1.4 requirement that it is device-local. Page dots indicate progress. Skip available on every step.

### Section 2: Authentication (1:804) -- 4 screens

| Screen | Node ID | Status | Notes |
|---|---|---|---|
| Sign In -- Default | 1:805 | COMPLETE | Email + password fields, "Sign In" CTA, "Forgot password?" link, tab-style Sign In/Create Account toggle |
| Sign In -- Error | 1:852 | COMPLETE | Red banner: "Incorrect email or password. Please try again." with dismiss X |
| Create Account -- Typing | 1:906 | PARTIAL | Password rules checklist (4 of 5 shown), typing state with partial entry |
| Create Account -- Error (409) | 1:975 | COMPLETE | "An account with this email already exists" error, red error icon on email field |

**Spec compliance:**
- Login error message correctly says "Incorrect email or password" (anti-enumeration) -- PASS
- Tab-style toggle between Sign In / Create Account -- good navigation pattern
- Password rules shown but MISSING one rule (see gaps)

### Section 3: Password Recovery & Encryption Setup (1:1056) -- 4 screens

| Screen | Node ID | Status | Notes |
|---|---|---|---|
| Forgot Password | 1:1057 | COMPLETE | Email input + "Send reset link" button, back arrow, descriptive text |
| Reset Email Sent | 1:1101 | COMPLETE | "Check your email" with email address shown, "Back to sign in" link |
| Passphrase Setup | 1:1123 | N/A (not auth) | Encryption passphrase, not password reset -- separate feature |
| Passphrase Confirmation | 1:1204 | N/A (not auth) | Passphrase save confirmation dialog -- separate feature |

**Spec compliance:**
- Forgot password shows generic success ("We sent a reset link to...") regardless of email existence -- PASS
- NO "Reset Password" screen exists (entering new password from email deep link) -- FAIL

### Section 4: Device Setup & Permissions (1:1270) -- 4 screens

| Screen | Node ID | Status | Notes |
|---|---|---|---|
| New Device Passphrase | 1:1271 | N/A (not auth) | Encryption passphrase entry for new device |
| New Device Wrong Passphrase | 1:1320 | N/A (not auth) | Passphrase error state |
| First Launch Loading | 1:1375 | COMPLETE | Loading spinner for app initialization |
| Notification Permission | 1:1383 | N/A (not auth) | "Stay in the loop" notification prompt |

---

## Gap Analysis: Spec Requirement Violations

### GAP-1: Missing Password Rule "At least one lowercase letter" -- SPEC VIOLATION
- **Severity:** HIGH
- **Spec reference:** API docs POST /auth/register -- "At least one lowercase letter"
- **Current state:** Create Account screen (1:906) shows 4 rules: 9+ chars, 1 digit, 1 uppercase, 1 special char
- **Missing:** "At least one lowercase letter" -- the 5th rule required by the API
- **Fix:** Add 5th rule line to the password validation checklist on Create Account screen
- **Also affects:** Reset Password screen (which does not yet exist)

### GAP-2: Missing "Reset Password" Screen (New Password Entry) -- SPEC VIOLATION
- **Severity:** CRITICAL
- **Spec reference:** AC 1.3 "Following the reset link and setting a new password allows the user to log in with the new password"
- **API reference:** POST /auth/password-reset/confirm requires `token` + `newPassword`
- **Current state:** Figma has "Forgot Password" (email input) and "Check your email" (confirmation) but NO screen for entering a new password after clicking the email link
- **Fix:** Create "Reset Password" screen with: new password field + confirm password field + password rules checklist (all 5 rules) + "Reset Password" CTA
- **Required states:** Default, Loading, Error (invalid/expired token), Validation (password rules), Success

### GAP-3: Missing Loading States -- SPEC VIOLATION
- **Severity:** HIGH
- **Spec reference:** Performance spec (013) -- "UI never blocks during heavy operations"; implied by all API calls taking non-zero time
- **Current state:** No loading indicators on any auth form submissions (Sign In, Create Account, Send Reset Link)
- **Fix:** Create loading variants for Sign In, Create Account, Send Reset Link, and Reset Password buttons (disabled state + spinner/progress indicator)

### GAP-4: Missing Network Error States -- SPEC VIOLATION
- **Severity:** HIGH
- **Spec reference:** Reliability spec (014) -- "Surface failures with actionable recovery"
- **Current state:** Only credential-level errors are shown. No screen shows what happens when the network is unavailable during auth operations
- **Fix:** Create network error state(s) -- could be a banner similar to the credential error, with message like "No internet connection. Please check your connection and try again."

### GAP-5: Missing Validation States for Empty/Invalid Email -- MINOR
- **Severity:** LOW
- **Spec reference:** API returns 400 VALIDATION_ERROR for invalid email format
- **Current state:** No screen shows email format validation error (only the 409 conflict error is shown)
- **Fix:** Add email validation error state (red border on email field + helper text like "Please enter a valid email address")

---

## Design System Compliance Check

### Colors Used in Auth Screens (Verified)

| Element | Color Used | DS Token | Status |
|---|---|---|---|
| Background | #0F0F11 | Near Black | MATCH |
| App icon | #9B6FEB | Raycast Purple | MATCH |
| Primary button | #4F8EF7 | Vivid Sky Blue | MATCH |
| Error text/icon | #F24D4D | Clear Red | MATCH |
| Success checkmarks | #23C55E | Vivid Green | MATCH |
| Text primary | #F2F2F7 | Near White | MATCH |
| Text secondary | #8E8E9A | Muted Gray | MATCH |
| Form labels | #8E8E9A (uppercase, 12dp) | Muted Gray + Form Label style | MATCH |
| Field text | #F2F2F7, 15dp | Near White + Body style | MATCH |
| Placeholder text | #8E8E9A, 15dp | Muted Gray + Body style | MATCH |
| Tab inactive text | #8E8E9A | Muted Gray | MATCH |
| Tab active bg | #4F8EF7 | Vivid Sky Blue | MATCH |

**Result:** All auth screens use correct design system tokens. Full compliance.

### Typography Used in Auth Screens (Verified)

| Element | Font/Weight/Size | DS Token | Status |
|---|---|---|---|
| App wordmark "Foldio" | Inter ExtraBold 26dp | App Wordmark style | MATCH |
| Section labels (frame names) | Inter Regular 11dp | Internal label, not user-facing | N/A |
| Form labels (EMAIL, PASSWORD) | Inter Medium 12dp, uppercase, +tracking | Form Label style | MATCH |
| Field input text | Inter Medium 15dp | Body style | MATCH |
| Button text | Inter SemiBold 15dp | Button Label style (14dp in DS) | MINOR DEVIATION (15 vs 14) |
| Error message text | Inter Medium 12dp | Caption-adjacent | ACCEPTABLE |
| Onboarding heading | Inter ExtraBold 26dp+ | Display style adjacent | ACCEPTABLE |
| Onboarding body | Inter Regular 15dp | Body style | MATCH |

**Result:** Very good typography compliance. One minor deviation: button text is 15dp vs DS-defined 14dp. Not a spec violation.

### Shape Language (Verified)

| Element | Radius Used | DS Token | Status |
|---|---|---|---|
| Buttons | 12dp | Buttons/Inputs (12dp) | MATCH |
| Text fields | 12dp | Buttons/Inputs (12dp) | MATCH |
| Error banner | ~12dp | Buttons/Inputs adjacent | ACCEPTABLE |
| Tab toggle container | Pill (fully rounded) | Chips/Badges (pill) | MATCH |

**Result:** Full shape compliance.

---

## Gap Resolution Summary

All 5 gaps now have FULL IMPLEMENTATION SPECS written in the design cache files. Implementation-ready.

| # | Gap | Severity | Figma Status | Spec Status | Design Cache File |
|---|---|---|---|---|---|
| 1 | Missing lowercase rule | HIGH | PENDING Figma edit | RESOLVED | `auth-login-register.md` > RegisterScreen > GAP-1 Implementation Details |
| 2 | Missing Reset Password screen | CRITICAL | PENDING Figma edit | RESOLVED | `auth-onboarding-reset.md` > ResetPasswordScreen (6 states) |
| 3 | Missing loading states | HIGH | PENDING Figma edit | RESOLVED | Both cache files > Loading sections for each screen |
| 4 | Missing network error states | HIGH | PENDING Figma edit | RESOLVED | Both cache files > Network Error sections for each screen |
| 5 | Missing email validation | LOW | PENDING Figma edit | RESOLVED | Both cache files > Email Validation sections for each screen |

### New Screen Count (Total: 13 new screens/states specified)

| Screen | State | Design Cache Location |
|---|---|---|
| Sign In -- Loading | GAP-3 | auth-login-register.md |
| Sign In -- Network Error | GAP-4 | auth-login-register.md |
| Sign In -- Email Validation | GAP-5 | auth-login-register.md |
| Create Account -- Loading | GAP-3 | auth-login-register.md |
| Create Account -- Network Error | GAP-4 | auth-login-register.md |
| Create Account -- Email Validation | GAP-5 | auth-login-register.md |
| Forgot Password -- Loading | GAP-3 | auth-onboarding-reset.md |
| Forgot Password -- Network Error | GAP-4 | auth-onboarding-reset.md |
| Forgot Password -- Email Validation | GAP-5 | auth-onboarding-reset.md |
| Reset Password (Default/Empty) | GAP-2 | auth-onboarding-reset.md |
| Reset Password -- Typing | GAP-2 | auth-onboarding-reset.md |
| Reset Password -- Valid | GAP-2 | auth-onboarding-reset.md |
| Reset Password -- Loading | GAP-2+3 | auth-onboarding-reset.md |
| Reset Password -- Token Error | GAP-2 | auth-onboarding-reset.md |
| Reset Password -- Network Error | GAP-2+4 | auth-onboarding-reset.md |

### Existing Screens Modified (via spec, not yet in Figma)

| Screen | Modification | Gap |
|---|---|---|
| Create Account Typing (1:906) | Add 5th password rule "At least one lowercase letter" (green, passed) | GAP-1 |
| Create Account Error (1:975) | Add 5th password rule "At least one lowercase letter" (green, passed) | GAP-1 |

---

## Existing Screens to Keep As-Is

These screens pass all spec requirements and design system compliance checks:
- Splash Screen (1:710)
- Onboarding 1-3 (1:721, 1:749, 1:775)
- Sign In Default (1:805) -- correct layout, tokens, navigation
- Sign In Error (1:852) -- correct anti-enumeration message
- Create Account Error/409 (1:975) -- correct error message (add lowercase rule only)
- Forgot Password (1:1057) -- correct layout
- Reset Email Sent (1:1101) -- correct anti-enumeration behavior
- First Launch Loading (1:1375) -- loading spinner

---

## Figma File Access Note

The Figma file `p3GmbWG5ZFgHFM4BzXHzCw` is **read-only** for the designer agent (juandavidgaines@gmail.com, authenticated via Figma MCP). All write operations (createFrame, clone, saveVersionHistory) return "Can't call X in read-only mode."

**To create Figma frames:** A file owner with edit access on the "PL Coding" team must:
1. Read the design cache files for exact specs
2. Create the frames listed above in the correct sections
3. Follow the naming conventions ("Screen Name -- State")
4. Use the exact tokens, positions, and dimensions specified

All specs have been written with enough detail that a Figma editor can reproduce them pixel-perfectly.
