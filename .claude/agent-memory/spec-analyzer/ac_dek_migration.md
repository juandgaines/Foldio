---
name: ac-dek-migration
description: ADR-023 per-version DEK migration checklist; 48 additive ACs, 25 REGs, 7 OOS; contradiction resolved 2026-06-01
metadata:
  type: project
---

Per-version DEK migration acceptance checklist for PR #186 (branch `fix/178-restore-race-edit`). Output at `/tmp/foldio-wave-v/docs/reviews/dek-migration-acceptance.md`.

**Counts:** 48 additive ACs (CRYPTO=10, UPLOAD=10, DOWNLOAD=7, DTO=7, API=5, REPO=5, SSE=3, INTEGRATION=6, DOCS=5), 25 regression-risk guards, 7 OOS deferrals.

**Contradiction resolved (2026-06-01):** CONTRADICTION-001 closed. Normative: wrap AAD = `<empty>` (ADR-023 §Crypto contracts + ZK guide §14). The strategic plan sub-plan was a stale draft predating PR #187 round-1 fix-loop. Within-user DEK-substitution defense lives at chunk AEAD (AC-DEK-INTEGRATION-005); cross-user defense lives at unwrap AEAD tag (AC-DEK-INTEGRATION-006).

**Top 3 regression risks:**
1. REG-001: `ChunkCipher`/`FileDecryptor` AAD shape change (41-byte → position-only) — any missed call site fails every new-format decrypt.
2. REG-002: `InitiateUploadRequest.build()` missing `wrappedDek` + `reinitiate()` path — breaks all Worker resumes.
3. REG-003: `ExternalEditCoordinator.decryptToTemp` needs `wrappedDek` param from `DownloadUrlInfo` — restore-race fix (ec86301+322caf0) structurally preserved but decrypt call will fail on new-format files.

**Key code surfaces located:**
- `ChunkCipher`: `/tmp/foldio-wave-v/composeApp/src/commonMain/kotlin/com/plcoding/foldio/core/domain/crypto/ChunkCipher.kt` — old 41-byte AAD still present
- `FileDecryptor`: same dir, `FileDecryptor.kt` — calls `chunkAad(fileIdBytes, versionIdBytes, ...)` at line 185 and `deriveNonce` at line 176 — both must change
- `InitiateUploadRequest`: `.../upload/data/dto/InitiateUploadRequest.kt` — no `wrappedDek` field
- `VersionDownloadUrlDto`: `.../downloads/data/dto/VersionDownloadUrlDto.kt` — no `wrappedDek`, `chunkSize`, `chunkCount`
- `PendingUploadEntity`: `.../upload/data/database/PendingUploadEntity.kt` — no `wrappedDek` column
- `ExternalEditCoordinatorRestoreRaceTest`: `composeApp/src/androidDeviceTest/` — must still pass post-migration

**Why:** masterKey-as-KEK + per-version DEK required to make server-side S3 copyObject (restore + copy) correct under ZK. Issue #185 surfaced restore corruption; ADR-023 resolves it.
