# Version Management

Every file upload creates a new version. Foldio keeps a version history per file, supports pinning important versions, restoring old versions, and forking a version into a new file.

All version endpoints are under `/api/v1/content-items/{contentItemId}/versions` and require authentication.

## GET `/content-items/{contentItemId}/versions`

List all versions of a file. Page-based pagination.

- **Auth:** Required
- **Status:** `200 OK`

**Path Parameters:**
- `contentItemId` — UUID of the content item

**Query Parameters:**

| Param | Type | Default | Description |
|-------|------|---------|-------------|
| `page` | Int | 0 | Page number (zero-based) |
| `limit` | Int | 50 | Page size |

**Response:**

```json
{
  "items": [
    {
      "versionId": "uuid",
      "versionNumber": 3,
      "sizeBytes": 52428800,
      "deviceName": "iPhone 15",
      "isPinned": false,
      "isCurrent": true,
      "createdAt": "2024-01-01T00:00:00Z"
    }
  ],
  "page": 0,
  "hasMore": false
}
```

### ContentVersionDto

| Field | Type | Description |
|-------|------|-------------|
| `versionId` | UUID | Version ID |
| `versionNumber` | Int | Auto-incremented per item (1, 2, 3...) |
| `sizeBytes` | Long | Size of this version's file |
| `deviceName` | String? | Device that uploaded this version |
| `isPinned` | Boolean | Pinned versions are protected from cleanup |
| `isCurrent` | Boolean | Whether this is the active version |
| `createdAt` | Instant | When this version was created |

---

## GET `/content-items/{contentItemId}/versions/{versionId}/download-url`

Get a presigned download URL for a specific version.

- **Auth:** Required
- **Status:** `200 OK`

**Response:**

```json
{
  "signedUrl": "https://s3.example.com/signed-url...",
  "expiresAt": "2024-01-01T00:15:00Z"
}
```

Download URL TTL: 15 minutes.

---

## POST `/content-items/{contentItemId}/versions/{versionId}/restore`

Restore an old version as the new current version. This creates a new version entry with the content of the specified version (copy-on-restore, not pointer swap).

- **Auth:** Required
- **Status:** `200 OK`

**Response:**

```json
{
  "newVersionId": "uuid",
  "restoredAt": "2024-01-01T00:00:00Z"
}
```

**SSE event:** `ITEM_UPDATED`

---

## PATCH `/content-items/{contentItemId}/versions/{versionId}`

Pin or unpin a version. Pinned versions are protected from automatic cleanup.

- **Auth:** Required
- **Status:** `200 OK`

**Request:**

```json
{
  "isPinned": true
}
```

**Response:** [ContentVersionDto](#contentversiondto)

---

## DELETE `/content-items/{contentItemId}/versions/{versionId}`

Delete a specific version and its S3 object.

- **Auth:** Required
- **Status:** `204 No Content`

**Constraints:**
- Cannot delete the **current** version
- Cannot delete a **pinned** version (unpin first)

**Errors:**
- `409` — Version is current (`VERSION_IS_CURRENT`)
- `409` — Version is pinned (`VERSION_IS_PINNED`)

---

## POST `/content-items/{contentItemId}/versions/{versionId}/fork`

Duplicate a version as an independent new file in the same folder. The new file gets a name like `"originalName (copy)"`. Useful for conflict resolution ("keep both").

- **Auth:** Required
- **Status:** `200 OK`

**Response:**

```json
{
  "newItemId": "uuid",
  "newItemName": "document (copy).pdf",
  "createdAt": "2024-01-01T00:00:00Z"
}
```

**SSE event:** `ITEM_CREATED`

---

## POST `/content-items/{contentItemId}/versions/cleanup`

Delete all non-current, non-pinned versions for a file. Frees storage.

- **Auth:** Required
- **Status:** `200 OK`

**Response:**

```json
{
  "deletedCount": 5
}
```
