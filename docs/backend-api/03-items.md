# Items (Files & Folders)

All item endpoints are under `/api/v1/items` and require authentication.

## GET `/items`

List items in a folder (or root if no `parentId`). Cursor-based pagination.

- **Auth:** Required
- **Status:** `200 OK`

**Query Parameters:**

| Param | Type | Default | Description |
|-------|------|---------|-------------|
| `parentId` | UUID | null | Filter by parent folder. Omit for root items. |
| `cursor` | String | null | Pagination cursor from previous response |
| `limit` | Int | 50 | Page size |
| `sort` | String | `"name"` | Sort field |

**Response:**

```json
{
  "items": [
    {
      "id": "uuid",
      "type": "FILE",
      "name": "document.pdf",
      "parentId": "uuid",
      "mimeType": "application/pdf",
      "sizeBytes": 52428800,
      "currentVersionId": "uuid",
      "createdAt": "2024-01-01T00:00:00Z",
      "updatedAt": "2024-01-01T00:00:00Z"
    }
  ],
  "nextCursor": "opaque-cursor",
  "hasMore": true
}
```

---

## POST `/items`

Create a new file entry or folder.

- **Auth:** Required
- **Status:** `201 Created`

**Request:**

```json
{
  "name": "My Folder",
  "type": "FOLDER",
  "parentId": "uuid-or-null"
}
```

- `type` — `FOLDER` or `FILE`
- `parentId` — Optional. `null` for root level.

**Response:** [ContentItemDto](00-overview.md#contentitemdto)

**Errors:**
- `409` — Duplicate name in same folder (`DUPLICATE_NAME`)

**SSE event:** `ITEM_CREATED`

---

## GET `/items/{id}`

Get a single item by ID.

- **Auth:** Required
- **Status:** `200 OK`

**Path Parameters:**
- `id` — UUID of the item

**Response:** [ContentItemDto](00-overview.md#contentitemdto)

**Errors:**
- `404` — Item not found or not owned by user (`ITEM_NOT_FOUND`)

---

## PATCH `/items/{id}`

Rename or move an item. Supports optimistic concurrency via `baseVersionId`.

- **Auth:** Required
- **Status:** `200 OK`

**Path Parameters:**
- `id` — UUID of the item

**Request:**

```json
{
  "name": "Renamed Document.pdf",
  "parentId": "new-parent-folder-uuid",
  "baseVersionId": "version-uuid-for-occ"
}
```

All fields are optional. Provide at least one.

- `baseVersionId` — For optimistic concurrency control. If the current version doesn't match, returns 409.

**Response:** [ContentItemDto](00-overview.md#contentitemdto)

**Errors:**
- `404` — Item not found (`ITEM_NOT_FOUND`)
- `409` — Duplicate name (`DUPLICATE_NAME`)
- `409` — Circular move detected (`CIRCULAR_MOVE`)
- `409` — Version conflict (`VERSION_CONFLICT`) — includes `details.currentVersionId`
- `409` — Active upload in progress (`ACTIVE_UPLOAD`)

**SSE event:** `ITEM_UPDATED`

---

## DELETE `/items/{id}`

Delete an item and all its versions/storage objects. For folders, deletes recursively.

- **Auth:** Required
- **Status:** `204 No Content`

**Path Parameters:**
- `id` — UUID of the item

**Errors:**
- `404` — Item not found (`ITEM_NOT_FOUND`)

**SSE event:** `ITEM_DELETED`

---

## GET `/items/recents`

Get recently accessed/modified items.

- **Auth:** Required
- **Status:** `200 OK`

**Query Parameters:**

| Param | Type | Default | Description |
|-------|------|---------|-------------|
| `limit` | Int | 20 | Max items to return |

**Response:** `ContentItemDto[]`

---

## POST `/items/batch-delete`

Delete multiple items synchronously. Max 100 items per request.

- **Auth:** Required
- **Status:** `204 No Content`

**Request:**

```json
{
  "itemIds": ["uuid-1", "uuid-2", "uuid-3"]
}
```

- `itemIds` — Required. Max 100 items.

**SSE events:** `ITEM_DELETED` for each item

---

## POST `/items/batch-move`

Move multiple items to a new parent folder synchronously. Max 100 items.

- **Auth:** Required
- **Status:** `204 No Content`

**Request:**

```json
{
  "itemIds": ["uuid-1", "uuid-2"],
  "targetParentId": "destination-folder-uuid"
}
```

- `targetParentId` — `null` to move to root.

**SSE events:** `ITEM_UPDATED` for each item

---

## POST `/items/batch-delete-async`

Start an asynchronous batch delete. Returns immediately with an operation ID for polling.

- **Auth:** Required
- **Status:** `202 Accepted`

**Request:**

```json
{
  "itemIds": ["uuid-1", "uuid-2", "..."]
}
```

**Response:**

```json
{
  "operationId": "uuid",
  "status": "IN_PROGRESS",
  "totalItems": 50,
  "createdAt": "2024-01-01T00:00:00Z"
}
```

**SSE events:** `OPERATION_PROGRESS`, `OPERATION_COMPLETED` or `OPERATION_FAILED`, plus `ITEM_DELETED` per item

---

## GET `/items/batch-delete-async/{operationId}`

Poll the status of an async batch delete operation.

- **Auth:** Required
- **Status:** `200 OK`

**Response:**

```json
{
  "operationId": "uuid",
  "status": "IN_PROGRESS",
  "totalItems": 50,
  "processedItems": 25,
  "failedItems": 0,
  "errorMessage": null,
  "createdAt": "2024-01-01T00:00:00Z",
  "completedAt": null
}
```

**Errors:**
- `404` — Operation not found (`OPERATION_NOT_FOUND`)

---

## POST `/items/batch-move-async`

Start an asynchronous batch move. Returns immediately with an operation ID for polling.

- **Auth:** Required
- **Status:** `202 Accepted`

**Request:**

```json
{
  "itemIds": ["uuid-1", "uuid-2"],
  "targetParentId": "destination-folder-uuid"
}
```

**Response:**

```json
{
  "operationId": "uuid",
  "status": "IN_PROGRESS",
  "totalItems": 50,
  "targetParentId": "uuid",
  "createdAt": "2024-01-01T00:00:00Z"
}
```

**SSE events:** `OPERATION_PROGRESS`, `OPERATION_COMPLETED` or `OPERATION_FAILED`, plus `ITEM_UPDATED` per item

---

## GET `/items/batch-move-async/{operationId}`

Poll the status of an async batch move operation.

- **Auth:** Required
- **Status:** `200 OK`

**Response:**

```json
{
  "operationId": "uuid",
  "status": "COMPLETED",
  "totalItems": 50,
  "processedItems": 50,
  "failedItems": 0,
  "targetParentId": "uuid",
  "errorMessage": null,
  "createdAt": "2024-01-01T00:00:00Z",
  "completedAt": "2024-01-01T00:05:00Z"
}
```

**Errors:**
- `404` — Operation not found (`OPERATION_NOT_FOUND`)

---

## GET `/items/{id}/download`

Get a time-limited presigned download URL for a file.

- **Auth:** Required
- **Status:** `200 OK`

**Path Parameters:**
- `id` — UUID of the item (must be a FILE, not FOLDER)

**Response:**

```json
{
  "downloadUrl": "https://s3.example.com/signed-url...",
  "expiresAt": "2024-01-01T00:15:00Z"
}
```

Download URL TTL: 15 minutes.

**Errors:**
- `404` — Item not found or is a folder (`NOT_DOWNLOADABLE`)
