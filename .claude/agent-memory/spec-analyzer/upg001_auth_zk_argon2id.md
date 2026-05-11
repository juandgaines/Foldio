---
name: UPG-001 Auth ZK/Argon2id Delta
description: Additive delta document for upgrading Wave 1 auth to zero-knowledge Argon2id; 70 new ACs, 18 HIGH-risk regressions, 4 GAPs, closes DEV-001+DEV-002
type: project
---

Produced `docs/improvements/UPG-001-auth-zk-argon2id.md` on 2026-05-07.

**Why:** Backend ZK auth rewrite requires R1 (crypto foundations) + R2 (auth retrofit). Existing AC-001 baseline has 63 criteria; the upgrade adds 70 net-new criteria and reclassifies 18 existing ones as HIGH RISK.

**Key findings:**
- `resolves: DEV-001, DEV-002` — both are closed by typed error code parsing (ApiErrorDto) + TOKEN_REUSE branching in TokenInterceptor.
- `related_deviations: DEV-003 through DEV-007` — remain unresolved, not touched by this upgrade.
- 4 GAPs flagged (A through D): deep-link type (in-app vs browser), post-confirm re-login flow on initiating device, biometric re-enrolment after password change, onboardingCompleted field in new LoginResponseDto.
- GAP-UPG-001-A and GAP-UPG-001-B are Phase 3 blockers.
- AC-001-032 through AC-001-039 (password reset) are all superseded HIGH RISK items that the acceptance-verifier must reclassify.

**How to apply:** When the acceptance-verifier or code-reviewer runs on R2, they must load this file + AC-001 baseline + the deviation file to correctly classify superseded vs new criteria.
