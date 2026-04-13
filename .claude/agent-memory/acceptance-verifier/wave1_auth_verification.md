---
name: Wave 1 Auth Acceptance Verification
description: Final results from AC-001 verification after pixel-perfect pass, tests, and Phase 6 review (2026-04-10)
type: project
---

Final verification of 63 criteria in AC-001-auth-sessions.md completed 2026-04-10.

Reports:
- Initial: `docs/archived-reviews/wave-1-acceptance-verification-iteration1.md` (2026-04-09)
- Final: `docs/reviews/wave-1-acceptance-verification-final.md` (2026-04-10)

**Result:** PASS WITH DEFERRALS — 49 PASS, 8 DEFERRED/AMBIGUOUS, 6 NOT_TESTABLE_STATICALLY, 0 FAIL

**Why:** All 5 FAILs from the initial pass were resolved in the pixel-perfect pass. Zero unresolved FAILs remain.

**How to apply:** Wave 1 auth is cleared for merge. DEV-001 and DEV-002 are tracked as tech debt for Wave 2.

## Resolved FAILs (now PASS)

1. **AC-001-053/054** — NetworkObserver injected into LoginVM/RegisterVM/ForgotPasswordVM; isOffline state; button disabled; defense-in-depth early-return
2. **AC-001-046/REL-002** — DataErrorRetryable.kt; ShowError(isRetryable=true); snackbar actionLabel="Retry"; SnackbarResult.ActionPerformed re-fires action
3. **AC-001-042** — LogLevel.HEADERS (was BODY); comment cites AC-001-042; HttpClientFactory.kt:52

## Active Deferrals (documented in docs/deviations/wave-1-auth-deviations.md)

- DEV-001: AC-001-010, AC-001-039 — VALIDATION_ERROR body not parsed; client-side catches all practical cases
- DEV-002: AC-001-030, AC-001-049 — TOKEN_REUSE_DETECTED not distinguished; security behavior correct
- GAP-002: AC-001-055 — offline logout behavior; product decision pending
- GAP-003: DUR-002 — token write crash atomicity; engineering decision pending
- GAP-004: AC-001-022 — SESSION_REVOKED SSE; Wave 2 scope; hook in App.kt exists

## Ongoing PARTIAL (not yet Wave 1 scope)

- AC-001-018/019/020: Logout data layer done; no UI trigger (Settings placeholder; Wave 5)
- AC-001-063: userId DB filtering; Wave 2 file browser Room queries
