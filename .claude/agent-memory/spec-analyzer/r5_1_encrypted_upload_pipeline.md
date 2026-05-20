---
name: r5-1-encrypted-upload-pipeline
description: R5.1 delta doc for encrypted upload pipeline — 40 ACs, 4 HIGH/MEDIUM risks, 3 open questions; upload module is net-new (no Wave 4 code exists)
metadata:
  type: project
---

R5.1 delta inventory complete. 40 testable ACs written covering chunk key derivation, AES-256-GCM encryption, deterministic resume nonces, running ciphertext SHA-256, initiate/complete DTO shape, chunk wire format, resume semantics, error paths, idempotency, key lifecycle, and KEEP_BOTH stub.

**Key finding:** The upload module does not exist in the codebase at all — no `UploadService`, `UploadWorker`, `UploadRepository`, or chunk-upload code. The replan marks Wave 4 as "merged" but the upload portion was never shipped. R5.1 is building from scratch against the new ZK contract, not retrofitting existing code.

**Why:** Wave 4 batch + camera work may have been deferred alongside uploads; only the SSE event stubs (`SyncEvent.UploadProgress`) landed in Wave 3 as forward-compatibility markers.

**How to apply:** CODE agents for R5.1 should treat this as a net-new feature module (`upload/`) with no migration debt. The crypto primitives are available (R1 is merged): `MasterKey`, `MasterKeyVault`, `MasterKeyStore`, `PasswordKdf`. What's missing: `ChunkCipher` (expect/actual), `CiphertextDigest`, `UploadRepository`, `UploadApiService`, all DTOs.

**Biggest open question for CODE phase:** Per-file key derivation — derive from stable client-generated UUID (not `uploadId`, which changes on session expiry) to preserve resume semantics across expired sessions.

Output at: `docs/improvements/R5-1-encrypted-upload-pipeline.md` (in worktree `r5-upload`).
Branch: `feature/r5-1-encrypted-upload-pipeline`.
Commit pending (commit command: `cd .claude/worktrees/r5-upload && git add docs/improvements/R5-1-encrypted-upload-pipeline.md && git commit -m "docs(r5-1): delta inventory"`).
