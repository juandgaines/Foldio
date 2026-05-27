# Backend change prompt — `/uploads/initiate` must adopt the client's `fileId` + `versionId`

> Paste this to a coding agent working in `foldioserver` (or do it by hand). It is a **zero-knowledge correctness fix**, not a feature. Validate against the existing upload + ZK test suites and add the new tests described.

## The bug (why this is required)

Foldio is zero-knowledge: the server never sees the master key and never decrypts. The client seals **every chunk's AES-GCM nonce + AAD** with `HKDF(masterKey, fileId‖versionId‖chunkIndex)` — derived **before** `/uploads/initiate` (the encrypt pass produces the ciphertext SHA that initiate needs). So the client **generates `fileId` and `versionId` itself** and must use them as the canonical IDs.

Today `UploadService.initiate` **ignores any client identity and mints its own**:

```kotlin
// UploadService.kt (~176–177)
val s3FileId = existingItem?.id ?: UUID.randomUUID()
val versionId = UUID.randomUUID()
```

Result: the file is stored under server-random IDs, but the chunks were sealed against the client's IDs. **Decrypt-on-access (download-open, edit, preview) can never reproduce the nonce/AAD → every chunk fails AEAD integrity** (`nonce mismatch at chunk 0`). It went unnoticed because nothing decrypted ciphertext back until the client's R5.4 decrypt-on-access path shipped.

The client now **sends** its `fileId` + `versionId` in the initiate body (already deployed client-side). The server must **adopt them verbatim** as the canonical content-item id (new file) and version id (every version).

## The change

### 1. `upload/dto/InitiateUploadRequest.kt` — accept the client IDs (optional, for test back-compat)
Add two nullable fields (keep them optional so existing tests that build the DTO directly still compile; production clients always send them):
```kotlin
@get:Schema(description = "Client-generated content-item id (ZK §10). The client seals chunk nonces/AAD against this id, so the server MUST adopt it as the canonical file id for a NEW file. Ignored when the (owner,parent,name) already exists (the existing file's id is kept).")
val fileId: UUID? = null,

@get:Schema(description = "Client-generated version id (ZK §10). The client seals against this, so the server MUST adopt it as the new version's id for EVERY version.")
val versionId: UUID? = null,
```

### 2. `upload/service/UploadService.initiate` (~176–177) — use them
```kotlin
// New file → adopt the client's fileId; existing file → keep its id (the client
// seals a new version against the EXISTING file id, see client note below).
val s3FileId = existingItem?.id ?: (request.fileId ?: UUID.randomUUID())
// EVERY version id is client-owned (the nonce/AAD bind it). Fall back to random
// only for legacy callers that don't supply one.
val versionId = request.versionId ?: UUID.randomUUID()
```
Everything downstream already flows from these (`finalKey = "$ownerId/$s3FileId/$versionId/$fileName"`, the `UploadSession`, and `/complete` which persists `File.id = s3FileId` + `currentVersionId = versionId`). No other server change is needed — `complete()` already uses `session.s3FileId` / `session.versionId`.

### 3. Light validation (recommended, not required)
- The `UUID?` type already rejects malformed input via bean binding.
- Optional: for a NEW file, if `request.fileId` collides with an existing `File.id` of a DIFFERENT (owner,parent,name), reject `400`. In practice client UUIDs are random so collisions are negligible, and the S3 key is `ownerId`-prefixed so there's no cross-tenant leakage. Owner-scoping is already enforced by `findByOwnerIdAndParentIdAndName`.

## Validate against the existing tests (run these — they must stay green)
- `UploadServiceTest`, `UploadServiceConflictDetectionTest`, `UploadCleanupServiceTest`, `UploadControllerTest` — these build `InitiateUploadRequest` directly; keeping the new fields **optional** (`= null`) means they compile + still pass (they exercise the random-id fallback).
- ZK / pipeline suite — `ZkPipelineSmokeTest`, `ZeroKnowledgeInvariantTest`, `MultiSizePipelineTest`, `ResumeAfterFailureTest`, `TruncationDefenseTest`, `SequentialChunkIndexAndRangeTest`, `RewrapByteIdentityTest`, `NoContentProcessingGuardTest`, `MetadataLogScrubTest`. The fix changes only the *source* of the IDs, not whether the server processes/decrypts content, so these must remain green. If any ZK test asserts the server **generates** the IDs, update it to allow client-supplied IDs.
- Run: `./gradlew test` (or the upload + security suites).

## Add new tests (`UploadServiceTest`)
1. **adopts client ids (new file):** initiate with `fileId=F`, `versionId=V` for a brand-new (owner,parent,name) → assert the saved `UploadSession.s3FileId == F` and `versionId == V`, and the S3 `finalKey` contains `F/V/`. After `/complete` → `File.id == F`, `File.currentVersionId == V`, and the `FileVersion.id == V`.
2. **adopts client versionId on a new version of an existing file:** existing file `Fexisting`; initiate with `fileId=<anything>`, `versionId=V2`, same name/parent, `baseVersionId=current` → assert `s3FileId == Fexisting` (existing id kept) and `versionId == V2`; `/complete` → `currentVersionId == V2`.
3. **back-compat:** initiate with `fileId=null, versionId=null` → server still mints random ids (no NPE).

## Note for the CLIENT side (already partly done; remaining follow-up)
- New-file upload: the client sends its generated `fileId`/`versionId` ✅ (deployed).
- **New version (edit round-trip):** the server keeps `existingItem.id` for an existing file, so the client must seal a new version against the **existing file's id** (not a freshly generated one) — otherwise the new version's chunks mismatch. This is a client follow-up (thread the existing fileId into the new-version upload); the server side above is already correct for it (it adopts the client `versionId` and keeps the existing `fileId`).

## Migration
Files uploaded before this fix were sealed against un-recorded client IDs and stored under server-random IDs — they are **not decryptable** and must be re-uploaded. Dev/test data only per the product owner; no data migration.
