---
name: ac-r5-2b-worker-key-slot
description: 53 AC items for R5.2b MasterKey Worker-accessible slot; 7 out-of-scope guards for R5.2c items; output at docs/acceptance/r5-2b-worker-key-slot.md
metadata:
  type: project
---

53 AC items across 5 categories for R5.2b (second of four stacked PRs in R5.2 wave).

**Why:** R5.1 (PR #99) shipped encrypted upload pipeline but uploads die on process kill because MasterKeyVault is in-memory only. R5.2b adds the Worker-accessible key slot (ADR-011 path B) so R5.2c's UploadWorker can read the master key without biometric re-prompt.

**How to apply:** Acceptance-verifier reads `docs/acceptance/r5-2b-worker-key-slot.md` against current HEAD. Items prefixed `[OUT-OF-SCOPE]` must not FAIL for R5.2b — they belong to R5.2c or later.

Category breakdown: FUNCTIONAL=23, ARCH=12, SECURITY=7, LIFECYCLE=4, OUT-OF-SCOPE=7.

Key risks captured:
- `clearWorkerKey()` must be called SYNCHRONOUSLY at every logout/token-reuse site (AC-031, 032) — ADR-011 flags this as a "real security leak" if missed.
- iOS Worker slot uses `kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly` NOT `WhenUnlockedThisDeviceOnly` — this is the critical difference from existing slots (AC-018).
- `WorkerMasterKeyProvider` in `upload/data/` must have zero dependency on `MasterKeyVault` (AC-040).

Related: [[ac001_auth_sessions]], ADR-011 at `docs/decisions/011-worker-accessible-master-key.md`.
