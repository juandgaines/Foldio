# Per-Version DEK Migration — Acceptance Checklist
## Branch: `fix/178-restore-race-edit` (extended in-place)
## Date: 2026-06-01
## Scope: ADR-023 client implementation + race-fix preservation (PR #186)

> **Normative AAD shape:** `aad = <empty>` on the wrap; `aad = (chunkIndex, chunkCount, isLastChunk)` on chunks. Confirmed by team lead 2026-06-01 against ADR-023 + ZK guide §14.

---

## Summary

**81 total items:** 48 additive ACs (AC-DEK-*) + 25 regression-risk guards (REG-*) + 7 explicit deferrals (OOS-*) + 1 INTEGRATION AC added (AC-DEK-INTEGRATION-006).

Additive AC breakdown by group:
- CRYPTO: 10
- UPLOAD: 10
- DOWNLOAD: 7
- DTO: 7
- API: 5
- REPO: 5
- SSE: 3
- INTEGRATION: 6
- DOCS: 5 (note: these are spec-rewrite obligations, not code ACs)

**Contradictions:** None — CONTRADICTION-001 (wrap AAD shape) resolved by team lead on 2026-06-01. Normative: `aad = <empty>` per ADR-023 §Crypto contracts + ZK guide §14. The strategic plan sub-plan was a stale draft predating PR #187 round-1 fix-loop and has been corrected.

**Top 3 regression risks** (ranked by likelihood × blast-radius):
1. **REG-001** — `ChunkCipher`/`FileDecryptor` AAD shape change. Current code has 41-byte AAD `(fileId ‖ versionId ‖ chunkIndex ‖ chunkCount ‖ isLastChunk)` hardwired across two layers. Any call site missed in the swap will silently encrypt under the old shape but decrypt under the new, producing AEAD-tag failures for every chunk of every new upload on first download. Blast radius: every new file upload after the update.
2. **REG-002** — `InitiateUploadRequest.build()` factory missing `wrappedDek`. The factory is a `companion object` method that constructs the exact wire body; it omits the field today. If the factory is patched but the `PendingUploadEntity` + `reinitiate` path is not, resumed/re-initiated uploads will send a request that the new backend rejects with `400 VALIDATION_ERROR`. Blast radius: every background-Worker resume after process death.
3. **REG-003** — `ExternalEditCoordinator.decryptToTemp` calls `FileDecryptor.decrypt(fileId, versionId, ciphertext)` which, post-migration, must also receive or unwrap `wrappedDek`. If the decrypt interface is extended with a `dek: ByteArray` parameter but `ExternalEditCoordinator` is not updated, the restore-race fix from `ec86301`+`322caf0` will continue to pass structurally but the decrypt call will produce a different code-path failure (VAULT_LOCKED or wrong-overload) during the External Edit flow. Blast radius: External Edit on any file created after the DEK migration ships.

---

## 1. Additive ACs — What the Client PR Must Deliver

### AC-DEK-CRYPTO: Wrap/Unwrap Contracts

#### AC-DEK-CRYPTO-001
**Assertion:** `wrapDek(dek, masterKey)` produces output of the form `nonce(12B) ‖ ciphertext(32B) ‖ tag(16B)` encoded as base64, totalling ≤ 512 chars and matching the regex `^[A-Za-z0-9+/]+={0,2}$`.

**How to verify:** Unit test `wrapDekOutputShapeTest` in `commonTest`. Verify `base64Decode(wrappedDek).size == 60`, `wrappedDek.length <= 512`, and the regex.

**Traceability:** ADR-023 §Crypto contracts; `docs/backend-api/04-upload-flow.md` field table row for `wrappedDek`.

---

#### AC-DEK-CRYPTO-002
**Assertion:** `unwrapDek(wrapDek(dek, masterKey), masterKey)` round-trips to byte-identical `dek` for any 32-byte random `dek`.

**How to verify:** Unit test `wrapUnwrapRoundTripTest` in `commonTest`. Assert `dek.contentEquals(unwrapped)` for 100 random DEK samples.

**Traceability:** ADR-023 §Crypto contracts; `transient-squishing-crab.md` §Verification.

---

#### AC-DEK-CRYPTO-003
**Assertion:** `unwrapDek` called with a `wrappedDek` that was wrapped under a *different* masterKey throws an `AeadIntegrityException` (or equivalent) — never silently returns wrong bytes.

**How to verify:** Unit test `unwrapWrongKeyThrowsTest`. Wrap under `keyA`, attempt to unwrap under `keyB`. Assert exception is thrown, no partial plaintext is returned.

**Traceability:** ADR-023 §Crypto contracts ("a swapped `wrappedDek`… fails the unwrap tag"); ZK guide §14 threat-model table row "Server swapping wrappedDek between rows".

---

#### AC-DEK-CRYPTO-004
**Assertion:** The wrap nonce is randomly generated per `wrapDek` call. Two calls with the same `(dek, masterKey)` produce different `wrappedDek` values (non-deterministic nonce).

**How to verify:** Unit test `wrapNonceRandomnessTest`. Call `wrapDek` twice with identical inputs. Assert `wrappedDek1 != wrappedDek2`.

**Traceability:** ADR-023 §Crypto contracts ("iv = random12"); ZK guide §14.

---

#### AC-DEK-CRYPTO-005
**Assertion:** The wrap AAD is empty (`aad = <empty>`). Wrapping with a non-empty AAD must be absent from the implementation — i.e., the wrap function does not accept or bind any `(fileId, versionId)` input.

**How to verify:** Code inspection of `wrapDek` implementation on Android (`androidMain`) and iOS (`iosMain`). Assert no `fileId` or `versionId` parameter exists on the wrap function signature and the GCM call passes an empty byte array for AAD.

**Traceability:** ADR-023 §Crypto contracts ("The wrap intentionally carries **no AAD binding** to `(fileId, versionId)`"); ZK guide §14 ("wrap stays AAD-free so byte-copy works").

---

#### AC-DEK-CRYPTO-006
**Assertion:** After the migration, `ChunkCipher.chunkAad(fileId, versionId, chunkIndex, chunkCount)` is replaced or superseded by a new chunk-position-only AAD of the form `(chunkIndex, chunkCount, isLastChunk)` — the `fileId` and `versionId` bytes are absent from the per-chunk AAD for new uploads.

**How to verify:** Unit test `chunkAadShapeTest`. Call the new AAD builder with `(chunkIndex=0, chunkCount=10, isLastChunk=false)` and assert the output is exactly `[0,0,0,0, 0,0,0,10, 0x00]` (9 bytes or whatever the new canonical size is). Assert `fileId`/`versionId` bytes do NOT appear.

**Traceability:** ADR-023 §Crypto contracts ("AAD = chunk position only — `chunkIndex`, `chunkCount`, `isLastChunk`. No `fileId` / `versionId` in the chunk AAD"); `docs/backend-api/04-upload-flow.md` §Per-version DEK note.

---

#### AC-DEK-CRYPTO-007
**Assertion:** The new chunk nonce is **random per chunk** (not HKDF-derived). `ChunkCipher.deriveNonce` either becomes unused for new uploads or is replaced by a `generateNonce()` function that reads from a CSPRNG.

**How to verify:** Code inspection: verify the upload path calls `SecureRandom` (Android) / `randombytes_buf` (iOS) for each chunk nonce rather than `ChunkCipher.deriveNonce`. Unit test `chunkNonceRandomnessTest`: encrypt two chunks at the same index under the same DEK; assert nonces differ.

**Traceability:** ADR-023 §Crypto contracts ("Per-chunk random nonce — no longer HKDF-derived"); `docs/backend-api/04-upload-flow.md` body "12-byte nonce ‖ ciphertext ‖ AEAD tag".

---

#### AC-DEK-CRYPTO-008
**Assertion:** `ChunkCipher.seal` (or its DEK-mode counterpart) accepts a `dek: ByteArray` (32 bytes) as the AES key rather than `masterKey: MasterKey`. The `masterKey` parameter is absent from the chunk-encryption call path for new uploads.

**How to verify:** Code inspection of the updated `ChunkCipher` interface. Assert the first key parameter is a raw `ByteArray` named `dek` (or equivalent). Ensure `UploadRepositoryImpl.encryptAllChunks` passes the in-memory DEK, not `masterKey`.

**Traceability:** ADR-023 §"What changes — by layer" client §1 ("chunk-cipher's first parameter changes from `masterKey: ByteArray` to `dek: ByteArray`"); `transient-squishing-crab.md` §"What changes".

---

#### AC-DEK-CRYPTO-009
**Assertion:** The byte encoding of the chunk-position AAD is identical between Android and iOS implementations for the same `(chunkIndex, chunkCount, isLastChunk)` inputs — no endianness drift, no length-prefix divergence.

**How to verify:** Cross-platform parity test (commonTest, with `actual` runners): encrypt a 2-chunk file on Android and decrypt on iOS (or vice versa via a shared fixture). Alternatively, compare `chunkAad(0, 2, false)` byte-by-byte across platforms in a `commonTest` expect/actual test.

**Traceability:** ADR-023 §Consequences ("AAD shape change must produce byte-identical bytes on Android and iOS"); `transient-squishing-crab.md` §Risk register ("lock in a cross-platform test").

---

#### AC-DEK-CRYPTO-010
**Assertion:** `ChunkCipher.open` (or its DEK-mode counterpart) accepts a `dek: ByteArray` for decryption. Calling it with the **correct DEK** and the new chunk-position AAD decrypts the chunk cleanly. Calling it with a **different DEK** throws `AeadIntegrityException`.

**How to verify:** Unit tests `decryptCorrectDekSucceedsTest` and `decryptWrongDekFailsTest` in `commonTest`.

**Traceability:** ADR-023 §Crypto contracts; ZK guide §14 threat-model table.

---

### AC-DEK-UPLOAD: Upload Pipeline

#### AC-DEK-UPLOAD-001
**Assertion:** A fresh random 32-byte DEK is generated **before** `POST /uploads/initiate` is called — specifically, before `encryptAllChunks` begins, so chunks are encrypted under it before the initiate request is constructed.

**How to verify:** Code inspection of `UploadRepositoryImpl.internalUpload`: assert `generateDek()` is called before the `encryptAllChunks` call and before `InitiateUploadRequest.build()`.

**Traceability:** ADR-023 §Decision DEK lifecycle; `transient-squishing-crab.md` §"What changes — client" §2.

---

#### AC-DEK-UPLOAD-002
**Assertion:** The DEK is held in a local `val dek: ByteArray` variable for the duration of one upload session (pass 1 encrypt + pass 2 PUT loop). It is not stored in a `var`, not written to any persistent store in the clear, and its reference goes out of scope when `internalUpload` returns.

**How to verify:** Code inspection: assert `dek` is a `val`, there is no `tempCipherStore.append(_, dek)` or DAO write containing `dek`. Review for accidental capture in a lambda that escapes the function scope.

**Traceability:** ADR-023 §Decision DEK lifecycle ("Held in RAM for the duration of one upload session… Never persisted in the clear").

---

#### AC-DEK-UPLOAD-003
**Assertion:** `InitiateUploadRequest.build()` factory includes a `wrappedDek: String` parameter that is serialised as the `wrappedDek` JSON field in the request body. The field is non-null for every new upload.

**How to verify:** Code inspection of `InitiateUploadRequest.kt`. Assert the `wrappedDek` field exists, is annotated `@Serializable`, and the `build()` companion method accepts and assigns it. Unit test: call `build(...)` and serialise to JSON; assert the JSON contains `"wrappedDek"`.

**Traceability:** `docs/backend-api/04-upload-flow.md` request field table (`wrappedDek`, Required, base64); ADR-023 §Wire shape.

**Regression note:** Current code at `/tmp/foldio-wave-v/composeApp/src/commonMain/kotlin/com/plcoding/foldio/upload/data/dto/InitiateUploadRequest.kt:19-88` does NOT have a `wrappedDek` field. The KDoc comment on line 22 still describes the old HKDF AAD model.

---

#### AC-DEK-UPLOAD-004
**Assertion:** `PendingUploadEntity` gains a new nullable column `wrappedDek: String?`. Rows written **after** the migration carry the wrapped DEK; rows written **before** (pre-update in-flight) have `wrappedDek = null`.

**How to verify:** Room migration test for the schema bump. Assert `CREATE TABLE` DDL contains `wrappedDek TEXT`. Assert old-format rows (wrappedDek column absent pre-migration) are readable without error after migration and carry `null` for the new column.

**Traceability:** ADR-023 §Migration ("Worker temp store schema bump must handle pre-update records… One unit test pins the contract"); `transient-squishing-crab.md` §"One small in-flight migration".

---

#### AC-DEK-UPLOAD-005
**Assertion:** On Worker/BGTask resume, if `PendingUploadEntity.wrappedDek != null`, the Worker unwraps it using `WorkerMasterKeyProvider.unwrapWorkerKey()` to obtain the in-memory DEK, then passes that DEK to the chunk-cipher. If `wrappedDek == null` (pre-update in-flight record), the Worker falls back to the legacy masterKey-direct path (or surfaces `SessionExpired` to force re-upload — team lead must decide; see §Contradictions).

**How to verify:** Unit test `workerResumeDekPathTest`: seed a `PendingUploadEntity` with a non-null `wrappedDek`; run `resumeUpload`; assert the DEK unwrap is called before `streamChunksFrom`.

**Traceability:** ADR-023 §Decision DEK lifecycle ("resume unwraps it under the worker-accessible masterKey slot"); `transient-squishing-crab.md` §Verification "Worker resume".

---

#### AC-DEK-UPLOAD-006
**Assertion:** `UploadRepositoryImpl.reinitiate()` reads `PendingUploadEntity.wrappedDek` from the old row and includes it verbatim in the new `InitiateUploadRequest`. No new DEK is generated on reinitiate — the same `wrappedDek` must be reused so the server stores the correct DEK for the already-encrypted temp blob.

**How to verify:** Unit test `reinitiatePreservesWrappedDekTest`. Seed a row with `wrappedDek = "abc..."`. Call `reinitiate`. Assert the network request body contains `wrappedDek = "abc..."`.

**Traceability:** `transient-squishing-crab.md` §"Resume semantics" ("re-initiate = re-run ONLY initiate → persist → enqueue… NO re-encryption"); `UploadRepositoryImpl.reinitiate` at file line 380.

---

#### AC-DEK-UPLOAD-007
**Assertion:** The `wrappedDek` stored in `PendingUploadEntity` is the base64-encoded wrapped blob, not the raw DEK bytes. Assert that the stored value decodes from base64 to exactly 60 bytes (12 nonce + 32 ciphertext + 16 tag).

**How to verify:** Integration test: run a full `upload()` call through a fake DAO; assert `pendingUploadDao.upsert` is called with `wrappedDek.length ≤ 512` and `base64Decode(wrappedDek).size == 60`.

**Traceability:** ADR-023 §Decision DEK lifecycle ("persists the wrapped blob… resume unwraps it").

---

#### AC-DEK-UPLOAD-008
**Assertion:** `uploadExternalEdit()` generates its own fresh DEK per invocation (same as `internalUpload`) and includes the `wrappedDek` in the initiate request. It does NOT reuse any DEK from a prior upload to the same `existingFileId`.

**How to verify:** Code inspection + unit test `externalEditFreshDekTest`: call `uploadExternalEdit` twice for the same `existingFileId`; capture both `wrappedDek` values from the DAO upsert; assert they differ.

**Traceability:** ADR-023 §Decision ("Generated client-side at upload time — each version of each file gets its own random 32-byte DEK"); `UploadRepositoryImpl.uploadExternalEdit` at file line 155.

---

#### AC-DEK-UPLOAD-009
**Assertion:** The SHA-256 digest used for `expectedCiphertextSha256` is computed over the chunk bytes encrypted under the **DEK** (not the masterKey). The SHA-256 value included in `InitiateUploadRequest.wrappedDek` and `InitiateUploadRequest.expectedCiphertextSha256` is consistent with the same ciphertext.

**How to verify:** Integration test: encrypt a small file, capture `expectedCiphertextSha256`; independently re-encrypt the same file bytes under the same DEK; assert SHA-256 matches.

**Traceability:** `docs/backend-api/04-upload-flow.md` Step 1 and Step 4 §CIPHERTEXT_CHECKSUM_MISMATCH.

---

#### AC-DEK-UPLOAD-010
**Assertion:** `cancelAllUploads()` and `cancel(uploadId)` behaviour is unchanged — neither call touches the DEK or masterKey slot; cleanup is limited to temp blob deletion and DAO row deletion, same as before.

**How to verify:** Code inspection of `UploadRepositoryImpl.cancel` and `cancelAllUploads`. Assert no `wrapDek`/`unwrapDek` call appears in these paths. Existing unit tests for cancel must still pass.

**Traceability:** ADR-023 §"What does not change" (Worker plumbing, cancel path unchanged at the orchestration level).

---

### AC-DEK-DOWNLOAD: Download Pipeline

#### AC-DEK-DOWNLOAD-001
**Assertion:** `DownloadApiService.getDownloadUrl(fileId, versionId)` (which calls `GET /content-items/{fileId}/versions/{versionId}/download-url`) returns a `VersionDownloadUrlDto` that includes `wrappedDek`, `chunkSize`, and `chunkCount`. The current DTO at `/tmp/foldio-wave-v/composeApp/src/commonMain/kotlin/com/plcoding/foldio/downloads/data/dto/VersionDownloadUrlDto.kt:15-18` has only `signedUrl` and `expiresAt` — these fields must be added.

**How to verify:** Code inspection: assert `VersionDownloadUrlDto` has `wrappedDek: String`, `chunkSize: Int`, `chunkCount: Int` fields annotated `@Serializable`. Deserialisation test: parse the spec JSON example from `docs/backend-api/06-versions.md` and assert all fields are populated.

**Traceability:** `docs/backend-api/06-versions.md` `VersionDownloadUrlDto` JSON block; ADR-023 §Wire shape.

---

#### AC-DEK-DOWNLOAD-002
**Assertion:** `DownloadUrlInfo` domain model (or a new `VersionDownloadInfo`) carries `wrappedDek: String`, `chunkSize: Int`, and `chunkCount: Int` so callers do not need a separate fetch for chunking geometry.

**How to verify:** Code inspection of `DownloadUrlInfo.kt` (or successor). Assert the domain model fields are present and `VersionDownloadUrlDto.toDomain()` populates them.

**Traceability:** `docs/backend-api/06-versions.md` §VersionDownloadUrlDto ("Use `chunkSize` + `chunkCount` to compute Range fetch offsets… use `wrappedDek` to unwrap and decrypt").

---

#### AC-DEK-DOWNLOAD-003
**Assertion:** `FileDecryptor.decrypt` (or a new overload) accepts a `wrappedDek: String` parameter. It unwraps the DEK using the masterKey from `MasterKeyVault` once per `decrypt` call, then passes the raw `dek: ByteArray` to each `ChunkCipher.open` call.

**How to verify:** Code inspection: the `decrypt` method signature must include `wrappedDek: String`. Assert no `masterKey` is passed to `ChunkCipher.open`; the key argument must be the unwrapped DEK bytes. Unit test `decryptUsesUnwrappedDekTest`.

**Traceability:** ADR-023 §Decrypt routing ("unwrapped once per file-open, held in RAM for the duration of that decrypt session, discarded"); `transient-squishing-crab.md` §"What changes — client" §3.

---

#### AC-DEK-DOWNLOAD-004
**Assertion:** The `DefaultFileDecryptor` does **not** call `ChunkCipher.deriveNonce` for new-format versions (the chunk nonce is now random and read from the wire, not HKDF-derived). The nonce is extracted from the first 12 bytes of each wire chunk envelope, not recomputed.

**How to verify:** Code inspection of `DefaultFileDecryptor.decrypt` at `/tmp/foldio-wave-v/composeApp/src/commonMain/kotlin/com/plcoding/foldio/core/domain/crypto/FileDecryptor.kt:176`. After the migration this line must not call `chunkCipher.deriveNonce`. Integration test: download a file encrypted under a random nonce; verify decryption succeeds.

**Traceability:** ADR-023 §Crypto contracts ("Per-chunk random nonce — no longer HKDF-derived"); ZK guide §14.

---

#### AC-DEK-DOWNLOAD-005
**Assertion:** The reconstructed per-chunk AAD uses only `(chunkIndex, chunkCount, isLastChunk)` — `fileId` and `versionId` are absent. The current `FileDecryptor` at line 185 calls `chunkAad(fileIdBytes, versionIdBytes, index, chunkCount)` which produces the old 41-byte shape; after the migration the call must produce the new 9-byte (or equivalent) position-only shape.

**How to verify:** Code inspection: assert `chunkAad` (or its replacement) is called without `fileId`/`versionId` arguments in the download path. Unit test: decrypt a chunk encrypted with position-only AAD; assert success.

**Traceability:** ADR-023 §Crypto contracts; `docs/backend-api/04-upload-flow.md` §Per-version DEK note.

---

#### AC-DEK-DOWNLOAD-006
**Assertion:** The DEK is held in a local variable for the duration of one `decrypt` call and not stored in any class-level field, shared state, or cache. A second call to `decrypt` for the same version ID re-unwraps the DEK from the `wrappedDek` string.

**How to verify:** Code inspection: no `val currentDek` class-level state in `DefaultFileDecryptor`. Concurrency test: two simultaneous `decrypt` calls for different files do not share DEK state (each gets its own unwrap result).

**Traceability:** ADR-023 §Decision DEK lifecycle ("On read: unwrapped once per file-open, held in RAM for the duration of that decrypt session, discarded").

---

#### AC-DEK-DOWNLOAD-007
**Assertion:** `ExternalEditCoordinator.decryptToTemp` passes the `wrappedDek` from the downloaded version's metadata to `FileDecryptor.decrypt`. The coordinator obtains `wrappedDek` from the `DownloadUrlInfo` (or equivalent) returned by `DownloadApiService.getDownloadUrl`.

**How to verify:** Code inspection of `ExternalEditCoordinator` (at `/tmp/foldio-wave-v/composeApp/src/androidMain/kotlin/com/plcoding/foldio/externaledit/data/ExternalEditCoordinator.kt`). Assert `wrappedDek` flows from the download-url response through to `fileDecryptor.decrypt`. Integration test `externalEditDecryptWithDekTest`.

**Traceability:** ADR-023 §"What does not change" ("Everything above the crypto core… External Edit… unchanged" — but the decrypt call site DOES change because `FileDecryptor.decrypt` gains a `wrappedDek` param). This is the most likely accidental omission.

---

### AC-DEK-DTO: Data Transfer Objects

#### AC-DEK-DTO-001
**Assertion:** `InitiateUploadRequest` at `composeApp/src/commonMain/kotlin/com/plcoding/foldio/upload/data/dto/InitiateUploadRequest.kt` gains a `wrappedDek: String` field annotated `@Serializable`. The `build()` companion method adds a `wrappedDek: String` parameter. The KDoc comment referencing HKDF/AAD is updated to describe the DEK model.

**How to verify:** Code inspection. Serialise an instance and assert the JSON key `"wrappedDek"` is present with a base64 value.

**Traceability:** `docs/backend-api/04-upload-flow.md` field table; ADR-023 §Wire shape.

---

#### AC-DEK-DTO-002
**Assertion:** `VersionDownloadUrlDto` at `composeApp/src/commonMain/kotlin/com/plcoding/foldio/downloads/data/dto/VersionDownloadUrlDto.kt` gains `wrappedDek: String`, `chunkSize: Int`, and `chunkCount: Int` fields. The `toDomain()` mapper passes all three to the domain model.

**How to verify:** Code inspection + deserialisation unit test against the spec JSON example.

**Traceability:** `docs/backend-api/06-versions.md` §VersionDownloadUrlDto.

---

#### AC-DEK-DTO-003
**Assertion:** A `FileVersionDto` is added to (or updated in) the versions data layer with fields: `versionId`, `versionNumber`, `sizeBytes`, `deviceName`, `isPinned`, `isCurrent`, `createdAt`, `plaintextSize`, `chunkSize`, `chunkCount`, `wrappedDek`. The `wrappedDek` field is non-null (aligned with backend's "always present" guarantee for this backend).

**How to verify:** Code inspection of the versions data module (not yet present in the worktree). Deserialisation test against the spec JSON in `docs/backend-api/06-versions.md`.

**Traceability:** `docs/backend-api/06-versions.md` §FileVersionDto field table; ADR-023 §Wire shape.

---

#### AC-DEK-DTO-004
**Assertion:** A `DownloadDto` (for `GET /files/{id}/download`) is added or updated with fields `downloadUrl: String`, `expiresAt: String`, `wrappedDek: String`, `chunkSize: Int`, `chunkCount: Int`. This DTO maps to the same domain type as `VersionDownloadUrlDto` (or a shared `DecryptableDownloadInfo`).

**How to verify:** Code inspection. Deserialisation test against the spec JSON in `docs/backend-api/03-items.md` §GET /files/{id}/download.

**Traceability:** `docs/backend-api/03-items.md` download response JSON; ADR-023 §Wire shape.

---

#### AC-DEK-DTO-005
**Assertion:** DTOs for `CopyFileResultDto` (200 FILE source), `FolderCopyAcceptedDto` (202 FOLDER source), and `FolderCopyStatusDto` (GET copy-async poll) exist in the codebase, annotated `@Serializable`, and match the spec shapes in `docs/backend-api/03-items.md`.

**How to verify:** Code inspection + deserialisation tests against the spec JSON examples.

**Traceability:** `docs/backend-api/03-items.md` §POST /files/{sourceFileId}/copy and §GET /files/copy-async/{operationId}.

---

#### AC-DEK-DTO-006
**Assertion:** `CopyFileRequest` DTO exists with fields `sourceVersionId: String?`, `parentId: String?`, `name: String?`, `deviceName: String?`, all optional, and serialises to the correct JSON shape.

**How to verify:** Code inspection + serialisation unit test. Assert JSON omits null fields (or uses explicit null — match backend expectation per the spec).

**Traceability:** `docs/backend-api/03-items.md` §CopyFileRequest.

---

#### AC-DEK-DTO-007
**Assertion:** `RestoreVersionDto` (response of `POST /content-items/{fileId}/versions/{versionId}/restore`) exists with `newVersionId: String` and `restoredAt: String`. The domain mapper maps `newVersionId` to a version ID the caller can use to fetch the restored version's `wrappedDek`.

**How to verify:** Code inspection. Deserialisation test against the spec JSON in `docs/backend-api/06-versions.md`.

**Traceability:** `docs/backend-api/06-versions.md` §POST /restore response.

---

### AC-DEK-API: API Service Layer

#### AC-DEK-API-001
**Assertion:** `UploadsApiService.initiate(request: InitiateUploadRequest)` serialises the `wrappedDek` field in the request body and sends it to `POST /uploads/initiate`. The field is required — the function must not accept a null `wrappedDek`.

**How to verify:** Integration test with a mock HTTP server: capture the raw request body; assert `"wrappedDek"` key is present and its value is a non-empty base64 string.

**Traceability:** `docs/backend-api/04-upload-flow.md` §Step 1.

---

#### AC-DEK-API-002
**Assertion:** `FilesApiService` gains a `copyFile(sourceFileId: String, request: CopyFileRequest)` method that calls `POST /files/{sourceFileId}/copy`. For a FILE source (200 OK) it returns `Result.Success(CopyFileResultDto)`; for a FOLDER source (202 Accepted) it returns `Result.Success(FolderCopyAcceptedDto)` — the dual-mode response requires checking the HTTP status code to distinguish.

**How to verify:** Code inspection of the new method. Integration test against mock server returning 200 vs 202.

**Traceability:** `docs/backend-api/03-items.md` §POST /files/{sourceFileId}/copy; `transient-squishing-crab.md` §backend step 5.

---

#### AC-DEK-API-003
**Assertion:** `FilesApiService` gains a `getCopyAsyncStatus(operationId: String)` method that calls `GET /files/copy-async/{operationId}` and returns `Result<FolderCopyStatusDto, DataError>`.

**How to verify:** Code inspection. Integration test: mock a 200 response with a `FolderCopyStatusDto` JSON body; assert the result is deserialized correctly.

**Traceability:** `docs/backend-api/03-items.md` §GET /files/copy-async/{operationId}.

---

#### AC-DEK-API-004
**Assertion:** Error codes for `copyFile` are mapped: `404 FILE_NOT_FOUND` → `DataError.Remote.NOT_FOUND`; `409 FILE_DUPLICATE_NAME` → `DataError.Remote.CONFLICT`; `409 STORAGE_QUOTA_EXCEEDED` → `DataError.Remote.CONFLICT` (or a dedicated `FileManagementError.StorageQuotaExceeded`).

**How to verify:** Code inspection of the `FilesApiService.copyFile` error-handling block. Unit test for each error code.

**Traceability:** `docs/backend-api/03-items.md` §Errors for copy endpoint.

---

#### AC-DEK-API-005
**Assertion:** A `VersionApiService` (or existing versions API service) gains a `restoreVersion(fileId: String, versionId: String)` method calling `POST /content-items/{fileId}/versions/{versionId}/restore` and returning `Result<RestoreVersionDto, DataError>`. The implementation does NOT send any `wrappedDek` in the request body — restore is server-side-only.

**How to verify:** Code inspection: no `wrappedDek` in the restore request body. Integration test: verify the request body is empty (or matches the spec, which shows no body for this endpoint).

**Traceability:** `docs/backend-api/06-versions.md` §POST /restore ("The client does NO re-encryption").

---

### AC-DEK-REPO: Repository Layer

#### AC-DEK-REPO-001
**Assertion:** `FileRepository` gains `copyFile(sourceFileId: String, request: CopyFileRequest): Result<CopyResult, DataError>` where `CopyResult` is a sealed type for FILE (sync, `CopyFileResultDto`) and FOLDER (async, `FolderCopyAcceptedDto`). This method is the single call site for both sync and async copy.

**How to verify:** Code inspection of `FileRepository.kt`. Assert new method signature present. Unit test: mock `FilesApiService.copyFile(200)` and `copyFile(202)` separately; verify the repository correctly wraps each.

**Traceability:** `docs/backend-api/03-items.md` §POST /files/{sourceFileId}/copy; ADR-023 §Consequences ("Copy is possible under ZK").

---

#### AC-DEK-REPO-002
**Assertion:** `FileRepository` gains `pollCopyAsyncStatus(operationId: String): Result<FolderCopyStatusDto, DataError>` for folder-copy progress polling. The existing `pollBatchDeleteStatus` / `pollBatchMoveStatus` pattern is followed.

**How to verify:** Code inspection. Unit test with mocked `FilesApiService.getCopyAsyncStatus`.

**Traceability:** `docs/backend-api/03-items.md` §GET /files/copy-async; `docs/backend-api/11-operations.md` §When to use which endpoint.

---

#### AC-DEK-REPO-003
**Assertion:** `VersionRepository` (or `VersionRepositoryImpl`) gains a `restoreVersion(fileId: String, versionId: String): Result<RestoredVersionInfo, DataError>` method. The implementation calls `VersionApiService.restoreVersion` and returns the `newVersionId` and `restoredAt` to the caller. The method does NOT perform any client-side re-encryption.

**How to verify:** Code inspection: no `ChunkCipher`, `wrapDek`, or `MasterKeyVault` reference in `restoreVersion`. Integration test: mock the restore endpoint returning `{ "newVersionId": "uuid", "restoredAt": "..." }` and assert the domain result matches.

**Traceability:** `docs/backend-api/06-versions.md` §POST /restore; ADR-023 §Consequences ("The client does NO re-encryption").

---

#### AC-DEK-REPO-004
**Assertion:** After `restoreVersion` succeeds, the caller can fetch the new version's `wrappedDek` via the standard version-list or version download-url endpoints. The repository does NOT cache the source version's `wrappedDek` and assume it equals the restored version's — it must read the `wrappedDek` from the API response for the new version.

**How to verify:** Integration test `restoreVersionRoundTripTest`: upload v1 (with `wrappedDek=A`), restore to get v3; fetch v3's download-url; assert `wrappedDek` returned is the value for v3 (server copied it from v1, so it should equal `wrappedDek=A` — but this must be fetched from the server, not assumed client-side).

**Traceability:** ADR-023 §Consequences; `transient-squishing-crab.md` §Verification "Cross-version restore round-trip".

---

#### AC-DEK-REPO-005
**Assertion:** `OperationsRepository` (if it exists) or the `FileRepository.pollBatchMoveStatus` query pattern supports `operationType = COPY` in `OperationSummaryDto`. `GET /operations` results with `operationType: "COPY"` are not silently discarded or mapped to an error state.

**How to verify:** Code inspection: the `operationType` parser does not fail on `"COPY"`. Unit test: deserialise an `OperationSummaryDto` JSON with `"operationType": "COPY"` and assert parsing succeeds.

**Traceability:** `docs/backend-api/11-operations.md` §OperationSummaryDto `operationType MOVE | DELETE | COPY`.

---

### AC-DEK-SSE: SSE Event Parsing

#### AC-DEK-SSE-001
**Assertion:** `SyncEvent.parse` (via `SyncEventMapper.toDomain`) handles `OPERATION_PROGRESS`, `OPERATION_COMPLETED`, and `OPERATION_FAILED` events where the `payload.operationType` field equals `"COPY"`. These must NOT map to `SyncEvent.Unknown`; they must be accepted as `OperationProgress`, `OperationCompleted`, and `OperationFailed` respectively, with `operationType` data available to the caller if modelled.

**How to verify:** Unit test `operationTypeкопiyParseTest`: synthesise a `SyncEventDto` with `eventType = "OPERATION_PROGRESS"` and `payload = '{"processed":5,"failed":0,"total":10,"operationType":"COPY"}'`. Assert the result is `SyncEvent.OperationProgress` (not `Unknown`).

**Traceability:** `docs/backend-api/05-sse-events.md` §OPERATION_PROGRESS (`operationType: MOVE | DELETE | COPY`); `docs/backend-api/11-operations.md` §OperationSummaryDto.

---

#### AC-DEK-SSE-002
**Assertion:** `ItemOperationFailedPayload.errorCode` handles the `"FILE_QUOTA_EXCEEDED"` value without crashing or mapping to `SyncEvent.Unknown`. The `errorCode` field is currently stored as a raw `String` in `SyncEvent.ItemOperationFailed` — no enum change is needed, but the value must round-trip cleanly.

**How to verify:** Unit test `itemOperationFailedFileQuotaExceededTest`: synthesise an `ITEM_OPERATION_FAILED` event with `payload = '{"errorCode":"FILE_QUOTA_EXCEEDED","name":"report.pdf"}'`. Assert the result is `SyncEvent.ItemOperationFailed` with `errorCode = "FILE_QUOTA_EXCEEDED"`.

**Traceability:** `docs/backend-api/05-sse-events.md` §ITEM_OPERATION_FAILED (`errorCode … FILE_QUOTA_EXCEEDED`); `docs/backend-api/03-items.md` §POST /files/{sourceFileId}/copy SSE for FOLDER-mode.

---

#### AC-DEK-SSE-003
**Assertion:** `SyncEventMapper` does not hard-code the `operationType` enum values — any unknown future `operationType` string is handled gracefully (stored as-is or logged) rather than causing a parse exception that corrupts the SSE stream.

**How to verify:** Code inspection: the `operationType` field is treated as a raw string or parsed with a `when(...) { else -> "UNKNOWN" }` fallback. Unit test with `operationType = "FUTURE_OP"`.

**Traceability:** `SyncEvent.Unknown` safety valve pattern (AC-006-140); ADR-023 §"What does not change" (SSE unchanged at the UI layer — but the data layer must accept new operationType values).

---

### AC-DEK-INTEGRATION: Cross-Layer Integration Tests

#### AC-DEK-INTEGRATION-001
**Assertion:** Upload → list versions → download → decrypt round-trip for a new-format version completes without error. The decrypted plaintext is byte-identical to the original plaintext.

**How to verify:** Integration test `newFormatUploadDownloadRoundTripTest` (commonTest or androidDeviceTest): upload a 1 MB file → call version-list endpoint → get `wrappedDek` → call download-url → fetch ciphertext → call `FileDecryptor.decrypt(wrappedDek, ciphertext)` → assert plaintext equality.

**Traceability:** `transient-squishing-crab.md` §Verification "upload → list versions → download → decrypt round-trip".

---

#### AC-DEK-INTEGRATION-002
**Assertion:** Cross-version restore round-trip: upload v1 (new DEK format), upload v2 (new DEK format, different DEK), call `POST /restore` on v1, download v3 using v3's `wrappedDek`, decrypt successfully. Plaintext of v3 is byte-identical to v1's plaintext.

**How to verify:** Integration test `crossVersionRestoreRoundTripTest`. This is the headline test per `transient-squishing-crab.md` §Verification.

**Traceability:** `transient-squishing-crab.md` §Verification "Cross-version restore round-trip"; ADR-023 §Consequences ("Restore is correct under ZK"); `docs/backend-api/06-versions.md` §POST /restore.

---

#### AC-DEK-INTEGRATION-003
**Assertion:** Cross-file copy round-trip: upload file A (new DEK format), call `POST /files/{A}/copy`, download file B's current version using B's `wrappedDek`, decrypt successfully. Plaintext of B is byte-identical to A's current version's plaintext.

**How to verify:** Integration test `crossFileCopyRoundTripTest`.

**Traceability:** `transient-squishing-crab.md` §Verification "Cross-file copy round-trip"; ADR-023 §Consequences ("Copy is possible under ZK").

---

#### AC-DEK-INTEGRATION-004
**Assertion:** Worker resume across process death: initiate an upload, kill the process after at least one chunk has been PUT, resume (simulating a Worker restart with `WorkerMasterKeyProvider.unwrapWorkerKey()`), assert the upload completes and the resulting version is downloadable and decryptable.

**How to verify:** Device test or integration test using a fake HTTP server: persist `PendingUploadEntity` with `wrappedDek`, call `resumeUpload(uploadId, masterKey)` in isolation, assert `/complete` is called and the version decrypts correctly.

**Traceability:** `transient-squishing-crab.md` §Verification "Worker resume".

---

#### AC-DEK-INTEGRATION-005
**Assertion:** Within-user DEK-substitution produces a hard integrity failure. Upload file A (DEK-A) and file B (DEK-B), both owned by the same user (same masterKey). Swap `wrappedDek_B` into the download attempt for A's ciphertext. The unwrap of `wrappedDek_B` succeeds (both are wrapped under the same masterKey with `aad = <empty>`), but `ChunkCipher.open` throws `AeadIntegrityException` (or `AEADBadTagException`) because DEK-B was not used to seal A's chunks. No partial plaintext is returned; the call site must surface `DecryptionException(Reason.INTEGRITY)`.

**How to verify:** Unit test `withinUserDekSubstitutionAttackTest` in `commonTest`. Wrap DEK-A under masterKey → encrypt chunk under DEK-A. Wrap DEK-B under masterKey (different random DEK). Call `unwrapDek(wrappedDek_B, masterKey)` — assert it succeeds and returns DEK-B bytes. Then call `ChunkCipher.open(dek = DEK-B, chunkCiphertext = chunkEncryptedUnderDekA, aad = positionAad)` — assert `AeadIntegrityException` is thrown. Verify no plaintext bytes are returned or accessible.

**Traceability:** ADR-023 §Crypto contracts ("(b) unwraps cleanly to a DEK that doesn't match the row's ciphertext, in which case the per-chunk AEAD tag fails — `AEADBadTagException` / `AEADBadTagError`"); ZK guide §14 threat-model table row "within-user server swap of wrappedDek".

---

#### AC-DEK-INTEGRATION-006
**Assertion:** Cross-user DEK-substitution produces a hard integrity failure at the unwrap step. Upload file A under user-1's masterKey (wrapping DEK-A under masterKey-1). Attempt to unwrap `wrappedDek_A` using user-2's masterKey (masterKey-2). Assert `AeadIntegrityException` is thrown at `unwrapDek` — the AEAD tag on the wrap fails because the key differs. No DEK bytes are returned; `ChunkCipher.open` is never reached.

**How to verify:** Unit test `crossUserDekSubstitutionAttackTest` in `commonTest`. Generate masterKey-1 and masterKey-2 as distinct random 32-byte keys. Wrap DEK-A under masterKey-1. Call `unwrapDek(wrappedDek_A, masterKey-2)` — assert `AeadIntegrityException` is thrown immediately, before any chunk decryption is attempted. The test must NOT need to call `ChunkCipher.open` at all.

**Traceability:** ADR-023 §Crypto contracts ("a swapped `wrappedDek`… (a) fails the unwrap tag check — `AEADBadTagException` / `AEADBadTagError`"); ZK guide §14 threat-model table row "cross-user server swap of wrappedDek".

---

### AC-DEK-DOCS: Spec Rewrite Obligations

#### AC-DEK-DOCS-001
**Assertion:** `docs/spec-sections/015-security-spec.md` §15.4 (or a new §15.4 Implementation Notes) is rewritten to remove the claim that "binding envelope identity into the AEAD prevents server-side ciphertext copy under ZK" and replace it with: "Envelope identity is carried by a per-version wrapped DEK (`wrappedDek`). Server-side ciphertext copy IS permitted under ZK and is the primary mechanism for restore + copy. AAD authenticates chunk position only. The masterKey is a KEK, not a content key."

**How to verify:** Grep `docs/spec-sections/015-security-spec.md` for any reference to "server-side ciphertext copy" or "AAD binding envelope identity" — these phrases must no longer appear as prohibitions.

**Traceability:** `transient-squishing-crab.md` §Documentation §2 ("Spec 015 rewrite"); ADR-023 §Sequencing step 3.

---

#### AC-DEK-DOCS-002
**Assertion:** `docs/spec-sections/005-file-versioning-spec.md` §5.3 "Preview and restore" and §5.4 Implementation Notes are updated to state: "Restore is a server-side byte-copy of ciphertext + `wrappedDek` into a new version row. Plaintext is bit-identical to source by construction. No client-side re-encryption." The Note at §5.4 line 82 ("The previous `POST /fork` endpoint has been **removed**… per-chunk AAD binding prevents server-side ciphertext copy") must be updated to reflect that the limitation is lifted by ADR-023.

**How to verify:** Read the spec file and assert the Note on line 82 of the current `005-file-versioning-spec.md` no longer states the AAD-binding limitation.

**Traceability:** `transient-squishing-crab.md` §Documentation §3 ("Spec 005 rewrite"); ADR-023 §Sequencing step 3.

---

#### AC-DEK-DOCS-003
**Assertion:** `docs/zero-knowledge-auth-guide-v5.md` §12 (Field reference card) is updated: the `chunk AAD` row shows `(chunkIndex, chunkCount, isLastChunk)` for post-§14 (with a note that pre-§14 was `(fileId, versionId, chunkIndex, chunkCount, isLastChunk)`). New rows for `wrappedDek` and `per-version DEK` are added.

**How to verify:** Read §12 of the guide; assert the `chunk AAD` row shows the new shape, and at least two new rows for `wrappedDek` and `DEK` are present.

**Traceability:** `transient-squishing-crab.md` §Documentation §1 ("§12 field reference card" update); ZK guide §12 existing at line ~913.

---

#### AC-DEK-DOCS-004
**Assertion:** ADR-023 is present at `docs/decisions/023-per-version-dek-envelope-encryption.md` (already written as of this run — confirmed readable at `/tmp/foldio-wave-v/docs/decisions/023-per-version-dek-envelope-encryption.md`). The client PR does not need to create it, but must not contradict it.

**How to verify:** The file exists and is readable (confirmed). Client implementation must not deviate from the crypto contracts in §Crypto contracts.

**Traceability:** ADR-023 is already present.

---

#### AC-DEK-DOCS-005
**Assertion:** The KDoc comment in `InitiateUploadRequest.kt` (lines 21-27, which currently describes HKDF nonce derivation and `(fileId, versionId, chunkIndex)` AAD) is updated to describe the DEK envelope model: "A fresh random 32-byte DEK is generated per upload, wrapped under the masterKey, and sent as `wrappedDek`. Chunks are encrypted under the DEK; AAD = chunk position only."

**How to verify:** Code inspection of `InitiateUploadRequest.kt` after the migration; assert the HKDF/`fileId`/`versionId` language is gone from the class KDoc.

**Traceability:** `InitiateUploadRequest.kt` lines 21-27 (current incorrect KDoc referencing ZK §10 HKDF model).

---

## 2. Preserved ACs — Regression-Risk List

#### REG-001 (HIGH — blast radius: every new upload + download)
**Invariant:** Chunks encrypted before the migration (using the 41-byte AAD `(fileId ‖ versionId ‖ chunkIndex ‖ chunkCount ‖ isLastChunk)`) can still be decrypted if any pre-migration data exists on the backend. (For this greenfield backend there are no such chunks, but the code path must not break the compile-time interface.)

**Risk:** The `chunkAad` helper at `ChunkCipher.kt:202-233` currently always produces the 41-byte shape. After the migration this function either changes signature or is replaced. Any call site that was not updated (e.g., `FileDecryptor.decrypt` line 185, or a test helper) will use the wrong AAD shape and every decrypt will fail.

**Verified by:** Grep all call sites of `chunkAad` and `deriveNonce`; assert every call site is updated or explicitly removed.

**Source:** `ChunkCipher.kt:202-233`; `FileDecryptor.kt:185`.

---

#### REG-002 (HIGH — blast radius: every background Worker resume)
**Invariant:** `UploadRepositoryImpl.reinitiate()` can re-open a server session for an in-flight upload using the data in `PendingUploadEntity`.

**Risk:** After the migration, `PendingUploadEntity` gains `wrappedDek`. The `reinitiate` method at line 394-408 reads the old entity and calls `InitiateUploadRequest.build()`. If `build()` now requires `wrappedDek` but the old code path doesn't supply it (because the Row was created pre-migration and has `wrappedDek = null`), the call will fail at compile time (good) or at runtime (bad — `null` sent as `wrappedDek` fails the `@NotBlank` validation on the backend).

**Verified by:** `reinitiatePreservesWrappedDekTest`; manual check of `reinitiate` code path after schema bump.

**Source:** `UploadRepositoryImpl.kt:394-408`; `PendingUploadEntity.kt`.

---

#### REG-003 (HIGH — blast radius: External Edit on any post-migration file)
**Invariant:** `ExternalEditCoordinator.decryptToTemp` decrypts file content correctly and the restore-race fix (`freshItemForOpen`) continues to function.

**Risk:** `FileDecryptor.decrypt` will gain a `wrappedDek: String` parameter. If `ExternalEditCoordinator` (at `androidMain/.../ExternalEditCoordinator.kt`) is not updated to pass `wrappedDek` from `DownloadUrlInfo`, it will fail to compile (if the interface change is breaking) or call the wrong overload.

**Verified by:** `ExternalEditCoordinatorRestoreRaceTest` must continue to pass; add `externalEditDecryptWithDekTest` for the new code path.

**Source:** `ExternalEditCoordinator.kt:84-130` (`freshItemForOpen` + decrypt path); `DownloadApiService.kt:39-49` (VersionDownloadUrlDto currently missing `wrappedDek`).

---

#### REG-004 (MEDIUM — blast radius: biometric unlock)
**Invariant:** `WorkerMasterKeyProvider.unwrapWorkerKey()` returns the masterKey for use in the Worker. The ADR-011 slot (`masterKeyStore.unwrapWorkerKey()`) must continue to work identically — the masterKey itself is unchanged; only what it's used FOR changes (unwrap DEK vs encrypt chunks).

**Risk:** If any migration code accidentally calls `masterKeyStore.clearWorkerKey()` or `masterKeyStore.enrollWorkerKey()` outside the intended auth lifecycle, the Worker will be unable to resume uploads.

**Verified by:** Grep `clearWorkerKey` + `enrollWorkerKey` call sites; assert they only appear in `AuthRepositoryImpl` and `TokenRefresher`, not in upload/download code.

**Source:** `WorkerMasterKeyProvider.kt:17-26`; ADR-011.

---

#### REG-005 (MEDIUM — blast radius: MasterKey lifecycle)
**Invariant:** `wrappedMasterKey` / `MasterKeyVault` / biometric unlock / password change flow is untouched by the DEK migration. The masterKey itself is never rotated or modified.

**Risk:** Adding `wrapDek`/`unwrapDek` helpers that use the masterKey might accidentally be called at the wrong lifecycle point (e.g., during logout). Assert these helpers are only called within upload + download coroutines, never in auth flows.

**Verified by:** Code inspection: `wrapDek`/`unwrapDek` appear only in the upload and download data layers. Existing auth unit tests must pass unchanged.

**Source:** ADR-023 §"What does not change"; `transient-squishing-crab.md` §"What stays unchanged".

---

#### REG-006 (MEDIUM — blast radius: Sync feed / batch aggregator)
**Invariant:** SSE event parsing in `SyncEventMapper.toDomain()` does not crash on any new `operationType` value (`COPY`). The `SyncEvent.ItemOperationFailed` structure continues to accept new `errorCode` strings without crashing.

**Risk:** The `parseOperationFailed` / `parseOperationProgress` / `parseOperationCompleted` parsers at `SyncEventMapper.kt:109-117` do not currently read `operationType` at all (they only extract `operationId` and `reason`). If the UI later depends on `operationType`, it must be added to the domain model. For now, the risk is that a `FILE_QUOTA_EXCEEDED` errorCode breaks `ItemOperationFailedPayload` deserialisation if the payload parser is strict.

**Verified by:** `SyncEvent.ItemOperationFailed.errorCode` is a raw `String` (confirmed at `SyncEvent.kt:92-97`), so `FILE_QUOTA_EXCEEDED` already round-trips safely. No code change needed; confirm by unit test.

**Source:** `SyncEvent.kt:92-97`; `SyncEventMapper.kt:119-132`.

---

#### REG-007 (MEDIUM — blast radius: restore correctness)
**Invariant:** `ExternalEditCoordinatorRestoreRaceTest` at `/tmp/foldio-wave-v/composeApp/src/androidDeviceTest/kotlin/com/plcoding/foldio/externaledit/data/ExternalEditCoordinatorRestoreRaceTest.kt` must continue to pass after the DEK migration lands.

**Risk:** The test fakes (`FakeDownloadApiService`, `FakeFileRepository`) will need to be updated to provide `wrappedDek` in the `VersionDownloadUrlDto` response. If the fakes are not updated, the test will compile and run but the `freshItemForOpen` / decrypt path will fail on a missing `wrappedDek` field.

**Verified by:** Run `ExternalEditCoordinatorRestoreRaceTest` after the migration; explicitly verify fakes provide `wrappedDek`.

**Source:** `ExternalEditCoordinatorRestoreRaceTest.kt`; `ExternalEditTestFakes.kt`.

---

#### REG-008 (LOW — blast radius: download UI)
**Invariant:** `DownloadRepositoryImpl` correctly fetches and decrypts files. The current implementation uses `DownloadApiService.getDownloadUrl(fileId, versionId)` which returns a `VersionDownloadUrlDto` currently without `wrappedDek`. After the migration the DTO gains the field; any deserialization cache (DataStore, Room column) that stores the old DTO format must be invalidated or migrated.

**Verified by:** Check if `DownloadUrlInfo` is persisted to Room or DataStore. If it is, a migration is needed.

**Source:** `DownloadRepositoryImpl.kt`; `DownloadCacheStore.kt`.

---

#### REG-009 (LOW — blast radius: offline file decryption)
**Invariant:** Offline files (previously downloaded) remain readable after the migration. Since the backend is greenfield (no pre-migration data), there are no legacy ciphertext blobs on the server. However, if the app has cached ciphertext locally (in `DownloadCacheStore`) from a pre-migration build, those blobs were encrypted under the old AAD model. The client must not attempt to decrypt them with the new DEK path.

**Verified by:** Confirm that `DownloadCacheStore` does NOT cache `wrappedDek` alongside the ciphertext bytes (it only caches the raw bytes and the version ID). On a fresh backend, previously cached blobs would already be invalid since the server is greenfield (no legacy data).

**Source:** `DownloadCacheStore.kt`; `DownloadEntity.kt`.

---

#### REG-010 (LOW — blast radius: version history UI)
**Invariant:** The version history UI continues to list versions correctly. The `FileVersionDto` must be parseable by the version-list endpoint mapper.

**Risk:** The new `FileVersionDto` adds `wrappedDek`, `chunkSize`, `chunkCount` fields. If the existing version-list endpoint on the backend doesn't yet return these fields (because backend is still mid-deployment), the client mapper will fail to deserialise. The ADR specifies the backend ships first, so this should be a non-issue if sequencing is respected.

**Verified by:** Integration test against the real backend after backend lands.

**Source:** `docs/backend-api/06-versions.md` §FileVersionDto; ADR-023 §Sequencing ("Client cannot land ahead of backend").

---

#### REG-011 (LOW — blast radius: conflict resolution)
**Invariant:** KEEP_BOTH conflict resolution (re-upload with `keepBothToken`) still works. The re-upload path calls `upload()` which will now generate a DEK and include `wrappedDek` in the initiate request. The `keepBothToken` field in `InitiateUploadRequest` is unchanged.

**Verified by:** Existing conflict resolution tests; check that `InitiateUploadRequest.build()` still accepts `keepBothToken`.

**Source:** `InitiateUploadRequest.kt:39,84`; `docs/backend-api/10-conflict-resolution.md`.

---

#### REG-012 (LOW — blast radius: OCC baseVersionId flows)
**Invariant:** Upload with `baseVersionId` (new version of existing file) still correctly sends the OCC base version ID. The `InitiateUploadRequest.build()` extension must continue to pass `baseVersionId` through.

**Verified by:** Code inspection + existing OCC integration tests.

**Source:** `InitiateUploadRequest.kt:39,57`; `docs/backend-api/04-upload-flow.md` §baseVersionId.

---

#### REG-013 (LOW — blast radius: batch upload aggregator)
**Invariant:** `uploadBatch()` iterates sources and calls `upload()` per source. After the migration each `upload()` generates its own DEK. The batch aggregator's `BatchUploadEntry` structure (uploadId + displayName) is unchanged.

**Verified by:** Existing `uploadBatch` unit tests; verify `BatchUploadEntry` still maps correctly.

**Source:** `UploadRepositoryImpl.kt:312-360`.

---

#### REG-014 (LOW)
**Invariant:** `PendingUploadEntity` Room schema migration must be backward-compatible. The new `wrappedDek TEXT` column must be nullable (allows old rows to be read).

**Verified by:** Room migration test verifying old schema → new schema without data loss on existing rows.

**Source:** `PendingUploadEntity.kt`; `Migration_4_5.kt` (check if a `Migration_5_6` is needed for the upload DB or if a new migration file is required).

---

#### REG-015 (INFO — spec assertion now FALSE under DEK)
**`docs/spec-sections/015-security-spec.md` assertions now false:** No item in the current §15.3 acceptance checklist explicitly states "server-side ciphertext copy is forbidden" — the spec is written in terms of "encrypted at rest" and "backup exclusion" which remain true. However, if any internal test or review criterion was written against the text "per-chunk AAD binding prevents server-side ciphertext copy" (which appears in `005-file-versioning-spec.md` §5.4 Note at line 82), that assertion is now false and must be removed/updated.

**Verified by:** Grep `docs/` for "AAD binding prevents server-side" and "ciphertext copy" — any occurrence that frames this as a security property must be updated.

**Source:** `005-file-versioning-spec.md:82`.

---

#### REG-016 (LOW — ADR-013 temp store contract)
**Invariant:** `AndroidFileTempCipherStore` and `IosFileTempCipherStore` APIs (`allocate`, `append`, `read`, `size`, `delete`) are unchanged. The stores do not need to know about `wrappedDek` — they only store raw bytes. The `wrappedDek` blob is persisted separately in `PendingUploadEntity.wrappedDek`.

**Verified by:** Code inspection: `TempCipherStore` interface at `TempCipherStore.kt` must not gain a `wrappedDek` parameter. Existing `AndroidFileTempCipherStore` and `IosFileTempCipherStore` tests must pass unchanged.

**Source:** `TempCipherStore.kt:29-49`; `AndroidFileTempCipherStore.kt`; ADR-013.

---

#### REG-017 (LOW — ADR-011 slot shape)
**Invariant:** The Worker-accessible masterKey slot shape (ADR-011: `MasterKeyStore.unwrapWorkerKey()` / `enrollWorkerKey()` / `clearWorkerKey()`) is unchanged. The masterKey bytes returned are still 32 bytes.

**Verified by:** `WorkerMasterKeyProvider.kt:25` call to `masterKeyStore.unwrapWorkerKey()` must remain valid. No parameter changes to `unwrapWorkerKey`. Existing worker integration tests must pass.

**Source:** `WorkerMasterKeyProvider.kt:17-26`; ADR-011.

---

#### REG-018 (MEDIUM — upload Worker / BGTask)
**Invariant:** The Android `UploadWorker` and iOS `BGTaskScheduler` handler call `resumeUpload(uploadId, masterKey)` and handle the result. After the migration they must also unwrap the DEK (via `PendingUploadEntity.wrappedDek`) before calling `streamResume`. If this step is missed, the Worker will call `ChunkCipher.open` with the masterKey instead of the DEK, producing AEAD failures on all resumed uploads.

**Verified by:** Device test or integration test simulating Worker execution with a DEK-carrying `PendingUploadEntity`.

**Source:** `UploadRepositoryImpl.kt:369-378` (`resumeUpload`); `AndroidUploadWorker` (not in this tree's commonMain — in `androidMain`).

---

#### REG-019 (LOW — UploadProgress phases)
**Invariant:** `UploadProgress.Phase` enum (`ENCRYPTING`, `INITIATING`, `UPLOADING`, `FINALIZING`, `DONE`) is unchanged. The progress events emitted during `internalUpload` still use these phases.

**Verified by:** Code inspection + existing progress unit tests.

**Source:** `UploadRepositoryImpl.kt:598-607` (ENCRYPTING emit), `265-267` (INITIATING emit), `641-648` (UPLOADING emit).

---

#### REG-020 (LOW — DownloadUrlInfo domain model)
**Invariant:** `DownloadUrlInfo` at `downloads/domain/DownloadUrlInfo.kt` is the existing domain model. After the migration, if it gains new fields (`wrappedDek`, `chunkSize`, `chunkCount`), all existing consumers of `DownloadUrlInfo` must be checked for compile-time compatibility.

**Verified by:** Compile check + grep for `DownloadUrlInfo` usages.

**Source:** `DownloadUrlInfo.kt`; `VersionDownloadUrlDto.toDomain()`.

---

#### REG-021 (LOW — batch-delete/move async — operationType)
**Invariant:** `SyncEvent.OperationProgress`, `OperationCompleted`, `OperationFailed` are currently parsed without capturing `operationType`. Batch-delete and batch-move events continue to work because the UI doesn't distinguish by `operationType`. If `operationType` is added to the domain models to support COPY, the existing batch-delete/move consumers must not break.

**Verified by:** Existing batch-ops integration tests pass unchanged.

**Source:** `SyncEventMapper.kt:99-117`; `SyncEvent.kt:65-82`.

---

#### REG-022 (INFO — `chunkNonceInfo` helper)
**Invariant:** `chunkNonceInfo(fileId, versionId, chunkIndex)` at `ChunkCipher.kt:180-193` is a helper for HKDF-based nonce derivation. After the migration this function becomes unused on the upload path (nonces are random). It may remain in the codebase for historical reference or be removed. If it remains, it must not be called on the new upload path.

**Verified by:** Grep for `chunkNonceInfo` call sites after migration; assert zero calls from upload/download code paths.

**Source:** `ChunkCipher.kt:180-193`.

---

#### REG-023 (LOW — test helpers)
**Invariant:** `InMemoryTempCipherStore` (commonTest) is used in upload unit tests and is a valid test double. It must not gain a `wrappedDek` concern — DEK handling is at the repository layer, above the store.

**Verified by:** Code inspection of the test fake; assert its interface matches `TempCipherStore` without DEK methods.

**Source:** `TempCipherStore.kt:29-49` (interface is unchanged per REG-016).

---

#### REG-024 (LOW — iOS BGContinuedProcessingTask, ADR-014)
**Invariant:** The iOS BGContinuedProcessingTask integration (ADR-014) is unchanged. The task handler calls `resumeUpload` with the masterKey; after the migration it must additionally obtain the DEK from `PendingUploadEntity.wrappedDek`. The `IosUploadTerminalEventBus` replay=0 contract is unchanged.

**Verified by:** iOS integration test simulating a background task resume.

**Source:** ADR-014; `IosFileTempCipherStore.kt`.

---

#### REG-025 (LOW — Photo Picker / SAF persistable grants)
**Invariant:** The Photo Picker / SAF `takePersistableUriPermission` defensive wrapping (feedback memory `saf_photo_picker_persistable_grants`) is not touched by the DEK migration. The `SourceFile` abstraction layer between the picker and `UploadRepositoryImpl` is unchanged.

**Verified by:** Existing Photo Picker device test; code inspection of `SourceFile` and `SourceFileFactory`.

**Source:** `SourceFile.kt`; `SourceFileFactory.kt`.

---

## 3. Out-of-Scope Deferrals

#### OOS-001
**Per-version DEK envelope rotation and per-version revocation.**
Justification: Architecture enables it but UI/UX is future work per ADR-023 §Out of scope and `transient-squishing-crab.md` §Out of scope.

#### OOS-002
**Per-version sharing (per-DEK access grants to other users).**
Justification: Tractable with the wrap design but requires new sharing primitives and UI. Deferred per ADR-023 §Out of scope.

#### OOS-003
**Proxy-FD streaming edit (ADR-020 future hardening).**
Justification: Still out of v1 per ADR-023 §Out of scope and ADR-020.

#### OOS-004
**Re-encrypting legacy versions to the new DEK format.**
Justification: Dual-path is the migration strategy; no proactive migration. Deferred per `transient-squishing-crab.md` §Out of scope.

#### OOS-005
**Removing the legacy masterKey-direct decrypt path from the codebase** (if a dual-path is ever implemented for production data).
Justification: Both paths live indefinitely per `transient-squishing-crab.md` §Out of scope. Not applicable to this greenfield backend rollout.

#### OOS-006
**Backend-side audit of every version-read endpoint to confirm `wrappedDek` is plumbed through every DTO surface.**
Justification: This is the backend owner's responsibility per ADR-023 §Out of scope. The client PR's integration tests catch any missing endpoint as an AEAD-tag failure, which is the agreed detection mechanism.

#### OOS-007
**Copy affordance UI (UI surface for triggering a file/folder copy from the file browser).**
Justification: The client PR wires the API, repository, and SSE layers; a UI affordance is a separate feature decision. `transient-squishing-crab.md` §Verification mentions "via API for now" for copy verification.

---

## Phase 7 Hand-off Note

This document is the additive-delta + regression-risk acceptance checklist for the per-version DEK migration (ADR-023) landing in PR #186. The acceptance-verifier at Phase 7 must do the following:

1. **Read this doc alongside the current HEAD of `fix/178-restore-race-edit`** after the client DEK implementation is complete. Do not reuse any prior PASS/FAIL results — verify each AC against what is actually in the code at that commit.

2. **For each AC-DEK-* item:** confirm the stated assertion holds by the stated verification method (code inspection, unit test name, or integration test). Mark PASS only when the exact criterion is satisfied. Mark FAIL with the file:line reference where the assertion is violated.

3. **For each REG-* item:** verify the invariant is preserved. High-priority items (REG-001, REG-002, REG-003) must be verified before signing off.

4. **Normative wrap AAD shape is `aad = <empty>` — confirmed by team lead 2026-06-01.** AC-DEK-CRYPTO-005, AC-DEK-INTEGRATION-005, and AC-DEK-INTEGRATION-006 are all written to this model. If the implementation wraps with any non-empty AAD, AC-DEK-CRYPTO-005 is a FAIL.

5. **The race-fix commits `ec86301` and `322caf0` are out-of-scope for this checklist** but must still pass `ExternalEditCoordinatorRestoreRaceTest` (REG-007). The verifier must confirm this test runs and passes on the merged HEAD.

6. **Out-of-scope items (OOS-*) must NOT be flagged as FAILs** — they are explicit deferrals, not omissions.
