# R5.1 — Encrypted upload pipeline

**Track:** Upgrade (kmp-improvement-pipeline)
**Branch:** feature/r5-1-encrypted-upload-pipeline
**Phase 1 owner:** spec-analyzer

---

## Why this pass

The backend rewrite introduced zero-knowledge content encryption: every file is now split into plaintext chunks on the client, each chunk is sealed with AES-256-GCM under a per-file key derived from the user's master key, and only ciphertext ever leaves the device. The server verifies the assembled ciphertext against a SHA-256 digest that the client must declare at session initiation (`expectedCiphertextSha256`), and stores `plaintextSize`, `chunkSize`, and `chunkCount` alongside each file record so future download/decrypt can reconstruct the original bytes.

The shipped code has **no upload module at all** — there is no `UploadService`, `UploadWorker`, `UploadRepository`, or any chunk-upload logic in the repository. Wave 4 is listed as merged in the replan but the upload code was never written. R5.1 is therefore not a retrofit of shipped code; it is the first implementation of the encrypted upload pipeline built directly against the new ZK contract. The R1 crypto foundations that R5.1 depends on *are* present: `MasterKey`, `MasterKeyVault`, `MasterKeyStore`, `PasswordKdf` (Argon2id + AES-256-GCM wrap/unwrap), and `WrappedMasterKey` all exist in `core/domain/crypto` and `core/data/encryption`. What is absent is the content-level chunk cipher — a per-file key derivation + streaming AES-256-GCM codec operating on file content bytes — which is distinct from the token-auth `CryptoProvider` (AES-256-CBC, Keystore-backed, used only for session token storage).

---

## Source contracts

### Backend — `/uploads/initiate` (POST)

New required fields versus the original Wave 4 spec:

| New field | Type | Notes |
|---|---|---|
| `plaintextSize` | Long | Original cleartext byte count |
| `chunkSize` | Int | Must equal server constant 5,242,880 |
| `chunkCount` | Int | `ceil(plaintextSize / chunkSize)` |
| `expectedCiphertextSha256` | String | 64 lowercase hex; SHA-256 over all encrypted chunk bytes concatenated in order |
| `baseVersionId` | UUID? | OCC check at initiate time (zero-bandwidth early fail) |
| `keepBothToken` | String? | Stub for KEEP_BOTH path (R5.3) |
| `fileSize` | Long | **Encrypted-envelope** size: `plaintextSize + chunkCount * 28` |

Response is unchanged: `{ uploadId, chunkSize, totalChunks, expiresAt }`.

### Backend — chunk upload (`PUT /uploads/{id}/chunks/{index}`)

Body is now **encrypted** bytes: `12-byte nonce ‖ ciphertext ‖ 16-byte AEAD tag`. Non-final chunks must be exactly `chunkSize + 28` bytes. `X-Chunk-Checksum: sha256:<hex>` covers the encrypted bytes.

### Backend — `/uploads/{id}/complete` (POST)

`fileChecksum` field (`sha256:<hex>`) must equal `expectedCiphertextSha256` from initiate. New response fields `plaintextSize`, `chunkSize`, `chunkCount` are stored on the `FileDto` and returned to the client.

### Chunk encryption key — single master key (no per-file DEKs)

Per `docs/zero-knowledge-auth-guide-v5.md` §11 (Option B chosen), there is **no per-file derivation step**. The 32-byte master key directly seals every chunk of every file. The "uniqueness by construction" property comes from the nonce derivation (next section), not from per-file keys.

This is critical: do **not** introduce a `clientFileUUID` or any other file-scoped salt as input to a KDF that produces a per-file key. The decision was made at the cryptosystem level and is captured in the ZK guide; deviating breaks the contract that all clients must agree on.

### Per-chunk nonce derivation (HKDF, deterministic)

Every chunk's 12-byte nonce is derived from the master key and the chunk's coordinates per §10 of the ZK guide:

```
nonce = HKDF-SHA-256(
    ikm  = masterKey,                                // 32-byte secret
    info = fileId ‖ versionId ‖ chunkIndex,         // canonical encoding (see below)
    L    = 12 bytes
)
```

Inputs:
- `masterKey` — the in-memory `MasterKey` from `MasterKeyVault`; never written to disk, never sent to the server.
- `fileId` — UUID (16 bytes binary, big-endian) assigned by the **client** before `/uploads/initiate`. Stable across resumes; persisted in the pending-upload Room record.
- `versionId` — UUID (16 bytes binary, big-endian). New file: random UUID. Update of existing file: the server-assigned UUID from the prior `currentVersionId` (becomes the new version's `baseVersionId`); the new `versionId` is also client-generated and sent at initiate.
- `chunkIndex` — `UInt32` big-endian (4 bytes), zero-based.

Canonical `info` encoding: concatenate `fileId.bytes || versionId.bytes || chunkIndex.bigEndianBytes` — **36 bytes total**. No separators, no length prefixes; the order and width are fixed by spec so all clients produce identical bytes.

Properties (guaranteed by HKDF + ZK guide §10):
- **Uniqueness by construction** — distinct `(fileId, versionId, chunkIndex)` triples produce different nonces; ~2⁴⁸ headroom before a hypothetical collision.
- **Determinism** — re-running the same inputs produces the same nonce; ciphertext bytes are bit-identical on retry. Resume just re-encrypts skipped chunks; the server's per-chunk checksum confirms.
- **No cross-device coordination** — two devices computing nonce for the same `(fileId, versionId, chunkIndex)` get the same value (but never both seal the same chunk in practice since `versionId` advances on every write).

### Per-chunk AAD (position label)

Every chunk's AES-GCM AAD is the position-label record:

```
AAD = fileId ‖ versionId ‖ chunkIndex ‖ chunkCount ‖ isLastChunk
        16 B      16 B         4 B          4 B          1 B   = 41 bytes
```

`chunkCount` and `isLastChunk` are computed at initiate time (`chunkCount = ceil(plaintextSize / chunkSize)`, `isLastChunk = (chunkIndex == chunkCount - 1)`). Bound into the AAD so the GCM tag breaks if any of those fields is altered or substituted (§10: defends against cross-manuscript splicing, version-downgrade, page reordering, truncation, append). The reader **must** reconstruct the expected AAD locally from `(fileId, versionId, chunkIndex, chunkCount)` it independently knows — never trust label bytes from the server.

### Resume semantics

Because both the nonce and the AAD are derived from coordinates that are stable across upload-session lifetimes (`fileId`, `versionId`, `chunkIndex`, `chunkCount`), resume is straightforward: the client persists `(fileId, versionId, plaintextSize, chunkSize, chunkCount)` in a `pending_uploads` Room row at initiate time. On resume, the client re-derives nonce + AAD per chunk, re-encrypts skipped chunks, and uploads. Bit-identical ciphertext, server checksum confirms. The `uploadId` from `/uploads/initiate` only authenticates the chunk PUT requests — it does **not** enter the cryptographic derivation.

### Running ciphertext SHA-256

The client must maintain a streaming SHA-256 digest that ingests each encrypted chunk's bytes in order. The final digest value is `expectedCiphertextSha256` sent at initiate time — meaning the entire file must be read and encrypted **before** initiating the session, or the client must use a two-pass approach (encrypt-all → compute digest → initiate → upload).

---

## Acceptance criteria

### Per-chunk nonce derivation (HKDF)

- [ ] AC-R5-1-001 — `ChunkCipher.deriveNonce(masterKey, fileId, versionId, chunkIndex)` returns 12 bytes computed via HKDF-SHA-256 with `ikm = masterKey`, `info = fileId.bytes || versionId.bytes || chunkIndex.bigEndianBytes`, `L = 12` — `core/domain/crypto/ChunkCipher.kt`
- [ ] AC-R5-1-002 — The `info` byte encoding is exactly 36 bytes — UUIDs serialized big-endian (16 B each), `chunkIndex` as `UInt32` big-endian (4 B) — unit test asserts byte-for-byte against a fixed test vector
- [ ] AC-R5-1-003 — Identical inputs (same `masterKey`, `fileId`, `versionId`, `chunkIndex`) produce byte-identical nonces (determinism / resume safety) — unit test
- [ ] AC-R5-1-004 — Changing any single input — `chunkIndex` from 0→1, `versionId`, `fileId`, or `masterKey` — produces a different nonce — table-driven unit test
- [ ] AC-R5-1-005 — The master key is never derived into a per-file DEK; `ChunkCipher` consumes `masterKey` directly as the AES-256-GCM key per ZK-guide §11 (Option B) — verified by static inspection that no `deriveFileKey()` / `clientFileUUID` appears in the cipher surface

### AES-256-GCM chunk encryption

- [ ] AC-R5-1-006 — Encrypting a plaintext chunk produces output of exactly `chunkSize + 28` bytes for non-final chunks and `remainder + 28` for the final chunk — unit test
- [ ] AC-R5-1-007 — The encrypted chunk layout is `12-byte nonce ‖ ciphertext ‖ 16-byte AEAD tag` in that order — verified by parsing the output bytes in a unit test
- [ ] AC-R5-1-008 — Decrypting an encrypted chunk returns the original plaintext bytes — round-trip unit test
- [ ] AC-R5-1-009 — Decrypting a chunk with a tampered AEAD tag throws `AEADIntegrityException` (or equivalent) — unit test
- [ ] AC-R5-1-010 — Decrypting a chunk with a wrong key throws an integrity exception — unit test

### Deterministic resume nonces

- [ ] AC-R5-1-011 — Encrypting the same plaintext chunk at the same `chunkIndex` twice produces identical ciphertext (nonce is deterministic) — unit test
- [ ] AC-R5-1-012 — Encrypting chunk N and chunk N+1 with the same file key produces different nonces — unit test confirming nonce uniqueness per chunk index
- [ ] AC-R5-1-013 — After a simulated resume (re-encrypt chunks 0..k-1, skip, re-upload from k), chunk k-1's ciphertext checksum matches the first-pass checksum — integration test

### Running ciphertext SHA-256

- [ ] AC-R5-1-014 — `CiphertextDigest` accumulates SHA-256 over chunk bytes in index order and produces a 64-character lowercase hex string — unit test
- [ ] AC-R5-1-015 — The final `CiphertextDigest` value equals the value of `expectedCiphertextSha256` passed to `/uploads/initiate` — verified by a fake-server integration test
- [ ] AC-R5-1-016 — Feeding the same encrypted bytes to `CiphertextDigest` in two different orders (wrong order vs correct order) produces different digests — unit test confirming order-sensitivity

### `/uploads/initiate` DTO

- [ ] AC-R5-1-017 — `InitiateUploadRequest` includes `plaintextSize`, `chunkSize`, `chunkCount`, `expectedCiphertextSha256`, `fileSize` (encrypted-envelope), `baseVersionId?`, `keepBothToken?` — verified by DTO field presence
- [ ] AC-R5-1-018 — `fileSize` = `plaintextSize + chunkCount * 28` — unit test on DTO factory / builder
- [ ] AC-R5-1-019 — `chunkCount` = `ceil(plaintextSize / chunkSize)` — unit test with edge cases: exact multiple, one byte over boundary, single-chunk file
- [ ] AC-R5-1-020 — `expectedCiphertextSha256` carries no `sha256:` prefix (raw 64-hex chars) — serialization unit test
- [ ] AC-R5-1-021 — `checksum` field = `sha256:` + the same 64-hex value as `expectedCiphertextSha256` — unit test verifying the two fields are consistent

### Chunk upload wire format

- [ ] AC-R5-1-022 — `PUT /uploads/{id}/chunks/{index}` sends the encrypted chunk bytes as `application/octet-stream` body — network-layer unit test
- [ ] AC-R5-1-023 — `X-Chunk-Checksum` header value equals `sha256:` + SHA-256 of the **encrypted** chunk bytes (not plaintext) — unit test
- [ ] AC-R5-1-024 — Non-final chunk body length is exactly `chunkSize + 28`; the final chunk body length is `(plaintextSize % chunkSize) + 28` — unit test

### Resume semantics

- [ ] AC-R5-1-025 — On resume, `GET /uploads/{id}/status` is called first; upload resumes from `lastSuccessfulChunk + 1` — integration test with mock server
- [ ] AC-R5-1-026 — Already-uploaded chunks are not re-encrypted from scratch on resume; only chunks from `lastSuccessfulChunk + 1` onward are sent — verified by tracking encrypted-bytes-produced count in a unit test
- [ ] AC-R5-1-027 — When `status = COMPLETED`, the upload pipeline treats the session as done and does not call `/uploads/{id}/complete` again — unit test
- [ ] AC-R5-1-028 — When `status = FAILED` or `status = CANCELLED` or server returns `410 UPLOAD_SESSION_EXPIRED`, a new session is initiated (new `uploadId`, new per-file key, new digest) — unit test

### Error paths

- [ ] AC-R5-1-029 — `400 CHUNK_CHECKSUM_MISMATCH` causes the pipeline to retry the same chunk index up to the configured max-retry count before marking the upload as failed — unit test
- [ ] AC-R5-1-030 — `400 INVALID_CHUNK_SIZE` is treated as a fatal error (not retried) because it indicates a client-side logic bug — unit test
- [ ] AC-R5-1-031 — `409 WRONG_CHUNK_INDEX` is treated as fatal — unit test
- [ ] AC-R5-1-032 — `409 FILE_VERSION_CONFLICT` returned by `/uploads/initiate` surfaces an `UploadError.VersionConflict(currentVersionId)` to the caller — unit test
- [ ] AC-R5-1-033 — `400 CIPHERTEXT_CHECKSUM_MISMATCH` from `/uploads/complete` surfaces as a fatal, non-retryable `UploadError.ChecksumMismatch` — unit test
- [ ] AC-R5-1-034 — `400 KEEP_BOTH_TOKEN_INVALID` from `/uploads/initiate` surfaces as `UploadError.KeepBothTokenInvalid` (stub for R5.3 consumer) — unit test
- [ ] AC-R5-1-035 — Network connectivity loss mid-chunk causes the pipeline to pause and wait for network restoration before retrying the in-flight chunk — tested via `NetworkObserver` fake

### Idempotency

- [ ] AC-R5-1-036 — Resubmitting a chunk at an index the server already accepted (matching checksum) is treated as success by the pipeline (server returns the same `ChunkDto`) — unit test with idempotent mock response

### Security / key lifecycle

- [ ] AC-R5-1-037 — `MasterKeyVault.get()` returning `null` (vault locked) causes the pipeline to fail immediately with `UploadError.VaultLocked` rather than attempting encryption with a null key — unit test
- [ ] AC-R5-1-038 — The master key is held only via a borrowed `MasterKeyVault.get()` reference for the duration of the upload coroutine; the cipher never copies it into any Repository, ViewModel state, or Room table — verified by static inspection
- [ ] AC-R5-1-039 — The pre-encryption plaintext bytes are not retained after encryption per chunk (each chunk's plaintext buffer is released before the next chunk is read) — verified by implementation review

### KEEP_BOTH path stub

- [ ] AC-R5-1-040 — `keepBothToken` is accepted as an optional parameter on the `UploadRepository.upload(...)` call signature and forwarded to `/uploads/initiate` — compile-time verification; no business logic required in R5.1

### `/uploads/complete` response

- [ ] AC-R5-1-041 — `CompleteUploadDto` maps `plaintextSize`, `chunkSize`, `chunkCount` from the response body — DTO field presence + serialization unit test

---

## Regression risk register

| Risk | Severity | Affected existing code | Mitigation |
|---|---|---|---|
| `SyncEvent.UploadProgress` is parsed but has no consumer (noted as "Wave 4 deferred" in `SyncEvent.kt:43`). R5.1 introduces an upload pipeline that will generate `UPLOAD_PROGRESS` SSE events. The event is already modeled but no UI wires to it. | LOW | `composeApp/src/commonMain/kotlin/com/plcoding/foldio/sync/domain/SyncEvent.kt:44` | No action in R5.1. W5a (Sync tab) consumes it. Document in SyncEvent KDoc that the consumer lands in W5a. |
| `FileManagementError.VersionConflict(currentVersionId)` already exists in `filemanagement/domain/FileManagementError.kt` for PATCH/DELETE flows. The upload pipeline will need the same concept. Re-using the type risks coupling file-CRUD error handling with upload error handling. | MEDIUM | `FileManagementError.kt` | Define `UploadError` as a separate sealed hierarchy in `upload/domain/`. Do not reuse `FileManagementError`. |
| `CryptoProvider` (Android: `CryptoProvider.android.kt:24`, AES-256-CBC, Keystore-backed) is named generically but handles **only token-auth data**. Adding a content chunk codec under the same name or in the same class would break the single-responsibility boundary. | HIGH | `composeApp/src/androidMain/kotlin/com/plcoding/foldio/core/data/encryption/CryptoProvider.android.kt:24` | Introduce a separate `ChunkCipher` expect/actual. Do not extend `CryptoProvider`. |
| `PasswordKdf.wrapMasterKey` uses AES-256-GCM with a 12-byte IV — the same algorithm the chunk cipher needs, but with a different key material and purpose. Risk of copy-paste reuse that accidentally leaks wrapping-key material into chunk encryption. | MEDIUM | `composeApp/src/commonMain/kotlin/com/plcoding/foldio/core/domain/crypto/PasswordKdf.kt:43` | `ChunkCipher` must be implemented independently of `PasswordKdf`. Shared AES-GCM primitives should come from a common internal utility, not by calling `PasswordKdf`. |
| `FilesRemoteMediator` and `FileBrowserViewModel` will need to react to `ITEM_CREATED` after a successful upload completes. The SSE event is already handled, but there is no upload entry point in the file browser today. | LOW | `FilesRemoteMediator.kt`, `FileBrowserViewModel.kt` | R5.2 wires the upload trigger into the file browser. R5.1 only delivers the pipeline; no UI wiring is required. |

---

## What stays / changes / deletes

| Component | Action | Notes |
|---|---|---|
| `core/domain/crypto/MasterKey.kt` | Stays | Consumed as-is by `ChunkCipher` |
| `core/domain/crypto/MasterKeyVault.kt` | Stays | `ChunkCipher` reads the vault to obtain the master key |
| `core/domain/crypto/PasswordKdf.kt` | Stays | Not involved in chunk encryption |
| `core/data/encryption/CryptoProvider` (both platforms) | Stays unchanged | Token-auth data only; do not touch |
| `sync/domain/SyncEvent.UploadProgress` | Stays, KDoc updated | Update KDoc to note "consumed by W5a Sync tab" |
| `upload/domain/ChunkCipher` (expect/actual) | **NET NEW** | AES-256-GCM chunk encrypt/decrypt + deterministic nonce scheme |
| `upload/domain/CiphertextDigest` | **NET NEW** | Running SHA-256 over assembled ciphertext |
| `upload/domain/UploadError` | **NET NEW** | Sealed hierarchy for upload-specific errors |
| `upload/domain/UploadRepository` | **NET NEW** | `upload(...)` + `resume(uploadId)` + `cancel(uploadId)` |
| `upload/data/UploadApiService` | **NET NEW** | Ktor calls for initiate / chunk PUT / status GET / complete POST / DELETE |
| `upload/data/dto/InitiateUploadRequest` | **NET NEW** | All new fields per backend contract |
| `upload/data/dto/InitiateUploadResponse` | **NET NEW** | `{ uploadId, chunkSize, totalChunks, expiresAt }` |
| `upload/data/dto/ChunkDto` | **NET NEW** | `{ chunkIndex, nextExpectedChunk, lastSuccessfulChunk }` |
| `upload/data/dto/CompleteUploadRequest` | **NET NEW** | `{ totalChunks, fileChecksum, deviceName?, baseVersionId? }` |
| `upload/data/dto/CompleteUploadDto` | **NET NEW** | Includes `plaintextSize`, `chunkSize`, `chunkCount` |
| `upload/data/dto/UploadStatusDto` | **NET NEW** | `{ uploadId, status, lastSuccessfulChunk, totalChunks, expiresAt }` |
| `upload/data/UploadRepositoryImpl` | **NET NEW** | Orchestrates ChunkCipher + CiphertextDigest + UploadApiService |
| Background task wiring (`UploadWorker` / `BGTask`) | **OUT OF SCOPE R5.1** | Added in R5.2 alongside the DTO rewrite PR |

---

## Decisions locked (per ZK-guide §10/§11)

1. **Chunk encryption uses the master key directly, no per-file DEKs.** Option B from §11. `ChunkCipher` consumes `MasterKey` as the AES-256-GCM key for every chunk of every file. There is no `clientFileUUID`, no `deriveFileKey()` step.
2. **Nonce derivation** = `HKDF-SHA-256(ikm = masterKey, info = fileId ‖ versionId ‖ chunkIndex, L = 12)`. Canonical `info` is exactly 36 bytes (UUIDs big-endian 16 B each + `chunkIndex` `UInt32` big-endian 4 B). See §10.
3. **AAD** = `fileId ‖ versionId ‖ chunkIndex ‖ chunkCount ‖ isLastChunk` (41 bytes — position label per §10). Reader reconstructs locally; never trust label bytes from the server.

## Open questions for CODE phase

1. **Two-pass vs streaming initiate.** `expectedCiphertextSha256` must be known before `/uploads/initiate` is called. This forces either (a) a full encrypt pass first (high memory / disk) or (b) a streaming encrypt-to-temp-file approach. On a 1 GB file, (a) requires 1 GB + overhead of extra memory. The CODE agent should decide: encrypt to a local temp file, compute the running digest as it writes, then initiate and upload from the temp file. This must be stated explicitly so the Worker does not attempt in-memory buffering.

2. **`deviceName` source.** The `/uploads/complete` request accepts an optional `deviceName` field. Where does the client read this from? (Likely `Build.MANUFACTURER + Build.MODEL` on Android; `UIDevice.current.name` on iOS.) This needs an `expect/actual` accessor or a Settings value — not in scope for R5.1 but the DTO must accept it as optional.

---

## Out of scope (later R5 PRs)

- **R5.2** — Background Worker wiring (WorkManager / BGTaskScheduler) for survive-kill/reboot semantics; also the UI entry points (FAB → file picker → upload queue) and the `UploadWorker` / `BGTask` platform actuals
- **R5.3** — `keepBothToken` business logic and KEEP_BOTH resolution path (stub only in R5.1)
- **R5.4** — Decrypt-on-download path (inverse of R5.1; needed by W5' preview and W5b downloads manager)
- **R5.5** — `GET /operations` discovery endpoint + Room `operations` table mirror
- **R5.6** — `ITEM_OPERATION_FAILED` per-item failure handling in the UI
