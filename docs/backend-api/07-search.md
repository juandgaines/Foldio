# Search

## GET `/search`

Search items by name. Cursor-based pagination.

- **Auth:** Required
- **Status:** `200 OK`

**Query Parameters:**

| Param | Type | Default | Description |
|-------|------|---------|-------------|
| `q` | String | `""` | Search query (matches item names) |
| `cursor` | String | null | Pagination cursor from previous response |
| `limit` | Int | 30 | Page size |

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
  "hasMore": false
}
```

Results are scoped to the authenticated user's items only.
