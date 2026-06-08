# Version Management

Every successful upload creates a new `FileVersion`. Foldio keeps version history per file, supports pinning, restoring, and bulk cleanup of old versions.

> The route prefix is `/api/v1/content-items/{fileId}/versions` (legacy mounting preserved per spec 015 / FR-015). A future spec may move this under `/api/v1/files/{fileId}/...`. The conflict-resolution endpoints are already mounted under the new prefix — see [Conflict Resolution](10-conflict-resolution.md).

All version endpoints require authentication.

## GET `/content-items/{fileId}/versions`

List all versions of a file. Page-based pagination.

- **Auth:** Required
- **Status:** `200 OK`

**Query parameters:**

| Param | Type | Default |
|-------|------|---------|
| `page` | Int | `0` |
| `limit` | Int | `50` |

**Response:** `FileVersionListDto`

```json
{
  "items": [
    {
      "versionId": "uuid",
      "versionNumber": 3,
      "sizeBytes": 52428872,
      "deviceName": "iPhone 15",
      "isPinned": false,
      "isCurrent": true,
      "createdAt": "2026-05-07T10:00:00Z",
      "plaintextSize": 52428800,
      "chunkSize": 5242880,
      "chunkCount": 10,
      "wrappedDek": "<base64>"
    }
  ],
  "page": 0,
  "hasMore": false
}
```

### FileVersionDto

| Field | Type | Notes |
|------|------|-------|
| `versionId` | UUID | |
| `versionNumber` | Int | Auto-incremented per file (1, 2, 3, …). |
| `sizeBytes` | Long | **Encrypted-envelope size** of the stored ciphertext. |
| `deviceName` | String? | Device that uploaded this version. |
| `isPinned` | Boolean | Pinned versions are protected from cleanup. |
| `isCurrent` | Boolean | Whether this is the active version. |
| `createdAt` | Instant | |
| `plaintextSize` | Long | Cleartext byte count (spec 011). |
| `chunkSize` | Int | Plaintext chunk size used for encryption. |
| `chunkCount` | Int | Total encrypted chunks. |
| `wrappedDek` | String | Base64 AES-GCM wrap of the version's per-version DEK under the user's masterKey (~80 chars typical). **Always present** — every version on this backend is created via the per-version DEK flow (spec 019 / ADR-023). The client unwraps with the masterKey to derive the DEK, then decrypts chunks with AAD = chunk-position only. |

---

## GET `/content-items/{fileId}/versions/{versionId}/download-url`

Time-limited presigned URL for the encrypted ciphertext envelope of a specific version.

- **Auth:** Required
- **Status:** `200 OK`

**Response:** `VersionDownloadUrlDto`

```json
{
  "signedUrl": "https://s3.example.com/signed-url...",
  "expiresAt": "2026-05-07T10:15:00Z",
  "wrappedDek": "<base64>",
  "chunkSize": 5242880,
  "chunkCount": 10
}
```

URL TTL: 15 minutes.

> The bytes are the encrypted envelope (spec 011 + 019). `wrappedDek` is bit-identical to the value `FileVersionDto` returns for the same version. Use `chunkSize` + `chunkCount` to compute Range fetch offsets (`offset_i = i * (chunkSize + 28)`), then unwrap `wrappedDek` with the masterKey → DEK → decrypt each chunk under the DEK with AAD = chunk position. Use `plaintextSize` from the version list (still only carried on `FileVersionDto`) when you need the original cleartext size.

---

## POST `/content-items/{fileId}/versions/{versionId}/restore`

Restore an old version as the new current version. This creates a **new** version entry whose ciphertext **and** `wrappedDek` are byte-copied from the source version on the server (version history is never destructive).

Under the per-version DEK model (spec 019 / ADR-023), this byte-copy is safe under zero-knowledge: the source's AEAD tags remain valid on the new row because envelope identity rides with `wrappedDek` (which is copied alongside), not with the chunk AAD (which authenticates chunk position only). The client does **no re-encryption** — it just fetches the new version's `wrappedDek` via the regular read paths and decrypts as usual.

- **Auth:** Required
- **Status:** `200 OK`

**Response:** `RestoreVersionDto`

```json
{
  "newVersionId": "uuid",
  "restoredAt": "2026-05-07T10:00:00Z"
}
```

**SSE event:** `ITEM_UPDATED` (no conflict event — restore is unilateral by design).

> Closes the issue raised by [#185](https://github.com/PL-Coding-GmbH/Foldio/issues/185) and unblocks the SAF restore-race fix in [#178](https://github.com/PL-Coding-GmbH/Foldio/issues/178). Before per-version DEK, this endpoint was broken under zero-knowledge — it would byte-copy ciphertext sealed with the source-versionId's AAD into a new row tagged with a new versionId, causing client decrypt to fail at the AEAD-tag check. With the DEK now carried in `wrappedDek` (not in the chunk AAD), the copy is correct.

---

## PATCH `/content-items/{fileId}/versions/{versionId}`

Pin or unpin a version. Pinned versions are skipped by `cleanup`.

- **Auth:** Required
- **Status:** `200 OK`

**Request:**

```json
{ "isPinned": true }
```

**Response:** [`FileVersionDto`](#fileversiondto)

---

## DELETE `/content-items/{fileId}/versions/{versionId}`

Delete a specific version and its S3 object.

- **Auth:** Required
- **Status:** `204 No Content`

**Constraints:**

- Cannot delete the **current** version.
- Cannot delete a **pinned** version (unpin first).

**Errors:**

- `404 FILE_NOT_FOUND`
- `409 VERSION_IS_CURRENT`
- `409 VERSION_IS_PINNED`

---

## POST `/content-items/{fileId}/versions/cleanup`

Delete all non-current, non-pinned versions for a file.

- **Auth:** Required
- **Status:** `200 OK`

**Response:** `BulkCleanupDto`

```json
{ "deletedCount": 5 }
```

---

## What happened to `/fork`?

`POST /content-items/{id}/versions/{vId}/fork` was **removed in spec 015** because at the time the server could not duplicate ciphertext under zero-knowledge without client re-encryption: spec 011's AAD binding meant the server could not rewrap a ciphertext for a different file ID; only the client (which held the master key) could.

**Per-version DEK (spec 019 / ADR-023) removes that limitation.** The spiritual successor to `/fork` is [`POST /files/{sourceFileId}/copy`](03-items.md#post-filessourcefileidcopy) — a single server-side byte-copy of ciphertext + `wrappedDek` into a brand-new file's first version, with no client re-encryption. See [Files & Folders](03-items.md) for the full endpoint shape (file → sync 200, folder → async 202).

For the "save my **conflicting** version as a new file" use case, the resolution is purely client-local: re-encrypt the conflicting version under a fresh `(fileId, versionId)` and `POST /uploads/initiate` with a different `fileName`. See [Conflict Resolution → Resolving a conflict](10-conflict-resolution.md#resolving-a-conflict).
