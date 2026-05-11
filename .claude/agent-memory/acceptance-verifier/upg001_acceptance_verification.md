---
name: UPG-001 auth-zk-argon2id Acceptance Verification
description: Phase 7 acceptance result for UPG-001 at HEAD c3c3734 (post-fix-loop-1); UPGRADED verdict issued 2026-05-07
type: project
---

## Result: UPGRADED

**Branch:** feature/auth-zk-argon2id
**HEAD verified:** c3c3734 (fix-loop-1 complete)
**Report:** `docs/reviews/upg-001-auth-zk-argon2id-acceptance.md`

## AC counts

- New ACs (UPG-001-001..070): 61 PASS, 5 PASS-SHOULD, 4 DEFERRED — 0 FAIL
- Regression check (18 HIGH-risk AC-001): 18 PASS — 0 FAIL
- Deviation resolutions: DEV-001 RESOLVED, DEV-002 RESOLVED

## Fix-loop-1 closures verified on disk

- CRIT-001: `AuthRepositoryImpl.currentUserEmail()` now returns `sessionManager.getEmail()` (line 298). `setSession(authInfo, email)` persists email in `SecureTokenStore`. Password-change phase 1 reaches network.
- CRIT-002: `TokenInterceptorTest` updated to ZK endpoint set; new test for explicit Bearer on `/auth/password-change`.
- WARN-002: `applicationScope` no longer has a default value; always required in constructor.
- DESIGN-WARN-001: Pending CTA label changed to `password_change_pending_done` ("Done"); routes to Settings — internally consistent.

## Known residuals (accepted, not blockers)

- WARN-004: `AEADBadTagException` not mapped to `BiometricUnwrapException(KEY_INVALIDATED)` — correct UX, diagnostic gap only.
- iOS Clibsodium test-link blocks `iosSimulatorArm64Test`; main link GREEN.
- Server-side `assetlinks.json` + AASA not published; custom scheme (`foldio://`) is in-app fallback.

**Why:** Tracking final AC gate result for post-merge reference.
**How to apply:** If re-running verification on this branch after additional commits, re-verify CRIT-001/-002 fixes and WARN-004 residual first.
