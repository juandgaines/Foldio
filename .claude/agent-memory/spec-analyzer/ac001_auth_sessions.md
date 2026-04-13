---
name: AC-001 Auth Sessions Checklist
description: Structured acceptance checklist for Wave 1 Authentication produced from spec 001, API docs 00/01/09, and wave-1-auth.md. Covers 48 AC items plus 4 spec gaps.
type: project
---

Checklist written to `docs/acceptance-criteria/AC-001-auth-sessions.md`.

**Why:** Wave 1 is the critical path blocker for all other waves; acceptance criteria needed before shared-dev, android-dev, ios-dev, and presentation-dev can start coding.

**How to apply:** When reviewing Wave 1 PRs, load this file. The acceptance-verifier agent maps each AC-001-XXX item against the implementation.

## Key facts captured

- 48 acceptance criteria across: Registration (12), Login (5), Logout (5), Session Persistence/Expiry (5), Token Rotation (4), Password Reset (8), Onboarding (6), Data Isolation (3)
- 5 security cross-cutting items (SEC-001 to SEC-005)
- 3 reliability items (REL-001 to REL-003)
- 3 offline items (OFF-001 to OFF-003) — OFF-002 flagged AMBIGUOUS
- 2 performance items (PERF-001 to PERF-002)
- 2 data durability items (DUR-001 to DUR-002) — DUR-002 flagged AMBIGUOUS
- 4 Android platform items (AND-001 to AND-004)
- 4 iOS platform items (IOS-001 to IOS-004)
- 7 edge case / error path items (ERR-001 to ERR-007)

## Spec gaps flagged

- GAP-001: Password rules absent from spec 001 (API-doc-only)
- GAP-002: Offline logout behavior undefined in both spec and API docs
- GAP-003: Crash-safety of token write not specified
- GAP-004: AC-001-022 (SESSION_REVOKED) intentionally deferred to Wave 2 SSE integration
