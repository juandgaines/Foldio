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
      "chunkCount": 10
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

---

## GET `/content-items/{fileId}/versions/{versionId}/download-url`

Time-limited presigned URL for the encrypted ciphertext envelope of a specific version.

- **Auth:** Required
- **Status:** `200 OK`

**Response:** `VersionDownloadUrlDto`

```json
{
  "signedUrl": "https://s3.example.com/signed-url...",
  "expiresAt": "2026-05-07T10:15:00Z"
}
```

URL TTL: 15 minutes.

> The bytes are the encrypted envelope (spec 011). Combine with `plaintextSize`/`chunkSize`/`chunkCount` from `FileVersionDto` to compute Range fetch offsets and decrypt.

---

## POST `/content-items/{fileId}/versions/{versionId}/restore`

Restore an old version as the new current version. This creates a **new** version entry that points to the restored content (copy-on-restore semantics — version history is never destructive).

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

The previous `POST /content-items/{id}/versions/{vId}/fork` endpoint (duplicate a version into a new file) was **removed in spec 015** because it required server-side ciphertext duplication. Under spec 011's AAD binding (Constitution §XV), the server can no longer rewrap a ciphertext for a different file ID — only the client, which has the master key, can.

Use the **KEEP_BOTH** flow for "save my version as a new file" use cases. See [Conflict Resolution](10-conflict-resolution.md#keep_both-coordinated-re-upload).
