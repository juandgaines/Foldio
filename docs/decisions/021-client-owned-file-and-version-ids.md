# ADR-021: Client-owned `fileId` + `versionId` — server adopts them on `/uploads/initiate`

**Status:** Accepted — **client deployed + backend applied + decrypt round-trip verified on device 2026-05-27**
**Date:** 2026-05-27
**Related:** [ADR-020](./020-external-edit-saf-documents-provider.md) (the new-version path that surfaced this), [ADR-019](./019-downloads-custom-downloader-decrypt-on-access.md) (decrypt-on-access, the first consumer that could fail on a mismatch), [ADR-011](./011-worker-accessible-master-key.md); backend prompt `docs/backend-changes/initiate-adopt-client-ids.md`; spec `015-security`, `005-file-versioning`, `016-data-durability`

## Context — who owns the identity that crypto binds to

Foldio is zero-knowledge: the server never sees the master key and never decrypts. The client seals **every chunk's AES-GCM nonce + AAD** with:

```
nonce = HKDF(masterKey, fileId ‖ versionId ‖ chunkIndex)
AAD   =                  fileId ‖ versionId ‖ chunkIndex ‖ chunkCount ‖ isLast
```

(`ChunkCipher.kt`). This derivation happens **during the encrypt pass, before `/uploads/initiate`** — the encrypt pass produces the ciphertext SHA-256 that `initiate` requires. So `fileId` and `versionId` are inputs to encryption, fixed before the server is ever contacted. **Identity must therefore be client-owned.**

Originally the server ignored any client identity and minted its own:

```kotlin
// UploadService.kt (old)
val s3FileId = existingItem?.id ?: UUID.randomUUID()
val versionId = UUID.randomUUID()
```

The file was then stored under **server-random** ids, but its chunks were sealed against the **client's** ids. Nothing decrypted ciphertext back until decrypt-on-access (ADR-019/020) shipped — at which point **every chunk failed AEAD integrity** on open (`INTEGRITY: nonce mismatch at chunk 0`), because the client could never reproduce the nonce/AAD without the ids it had sealed with.

## Decision — Option B: the client generates the ids and sends them; the server adopts them verbatim

Considered:
- **A — server reserves ids:** call the server *first* to reserve `fileId`/`versionId`, then encrypt. Rejected: forces a network round-trip before encryption, and the encrypt pass already needs the ids to produce the initiate SHA. Inverts the natural order and adds a failure mode mid-flow.
- **B — client owns ids (chosen):** the client generates both UUIDs, seals against them, and sends them in the `initiate` body. The server adopts them as canonical. Matches the existing flow (encrypt → initiate) with zero added round-trips; the client is already the only party that *can* own them under ZK.

### Coordination rules (the contract between client and server)

| Case | `fileId` | `versionId` |
|---|---|---|
| **New file** (no `(owner, parent, name)` match) | server adopts the **client's `fileId`** | server adopts the **client's `versionId`** |
| **New version of an existing file** (matched by `owner`+`parent`+`name`) | server **keeps the existing file's id**; the client's `fileId` is ignored | server adopts the **client's `versionId`** |

The asymmetry is the crux: **a file's id is permanent; only the version id changes per version.** So for a new version the client must seal against the **existing file's id**, not a fresh one — otherwise the saved version is undecryptable. Every `versionId` is always client-owned (the nonce/AAD bind it), for both new files and new versions.

## Implementation

**Client** (`composeApp`):
- `InitiateUploadRequest` carries `fileId: String` + `versionId: String` (first fields); `build(...)` requires them.
- `UploadRepositoryImpl.upload(...)` gains `existingFileId: String? = null`; the sealed id is `val fileId = existingFileId ?: uuidFactory()`. `versionId` is always a fresh `uuidFactory()` (a new version always gets a new client-owned version id, which the server adopts).
- New-file uploads pass `existingFileId = null`. The **edit/new-version path** (`ExternalEditCoordinator.captureNewVersion`, ADR-020) passes `existingFileId = item.id` so the new version seals against the file's permanent id.
- `FileDecryptor.decrypt(fileId, versionId, ciphertext)` reconstructs the same nonce/AAD from these ids to open the envelope — it only succeeds if the ids the server stored equal the ids the client sealed with, which this ADR guarantees.

**Server** (`foldioserver`, applied — see backend prompt):
- `InitiateUploadRequest` gains `fileId: UUID? = null`, `versionId: UUID? = null` (optional for test back-compat; production always sends them).
- `UploadService.initiate`: `val s3FileId = existingItem?.id ?: (request.fileId ?: UUID.randomUUID())`, `val versionId = request.versionId ?: UUID.randomUUID()`. Everything downstream (`finalKey = "$ownerId/$s3FileId/$versionId/$fileName"`, `UploadSession`, `/complete` persisting `File.id` + `currentVersionId` + `FileVersion.id`) already flows from these — no other server change.
- New server tests: adopts client ids on a new file; adopts client `versionId` while keeping the existing `fileId` on a new version; back-compat with `null` ids → random fallback.

## Verification (device, 2026-05-27)
- New file uploaded against the patched server, then opened via decrypt-on-access → **decrypts cleanly** (was `INTEGRITY` before).
- Edit round-trip (ADR-020): `file.txt` edited via QuickEdit → new version sealed against `existingFileId` → re-opened and **decrypts to the edited 55 bytes** with no integrity error.
- Instrumented test `ExternalEditInstrumentedTest.writeMode_close_mints_one_version_then_wipes_temp` asserts the new version reuses the existing file id (`doc-1`), not a fresh UUID.

## Consequences
- **Zero-knowledge stays intact:** the server adopts opaque ids; it still never decrypts or derives keys. Ids are not secret (they appear in S3 keys); only the master key is.
- **No added round-trips:** identity travels with the existing `initiate` call.
- **Migration:** files uploaded *before* this fix were sealed against un-recorded client ids and stored under server-random ids — they are **not decryptable** and must be re-uploaded. Dev/test data only per the product owner; no data migration performed.
- **Collision risk:** negligible — client UUIDs are random and S3 keys are `ownerId`-prefixed (no cross-tenant leakage); owner-scoping is enforced by `findByOwnerIdAndParentIdAndName`. Optional server-side `400` on a new-file id colliding with a different `(owner,parent,name)` is documented but not required.
- **Future hardening:** per-version DEK envelopes (ADR-020) would change *what* the ids key into but not *who owns them* — this client-owned-identity contract still holds.
