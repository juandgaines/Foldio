# Search

## GET `/search`

Search the authenticated user's items by name. Cursor-based pagination.

- **Auth:** Required
- **Status:** `200 OK`

**Query parameters:**

| Param | Type | Default | Description |
|-------|------|---------|-------------|
| `q` | String | `""` | Search query (matches against item names). |
| `cursor` | String | — | Opaque cursor from the previous response. |
| `limit` | Int | `30` | Page size. |

**Response:** `FileListDto` (same shape as `GET /files`)

```json
{
  "items": [
    {
      "id": "uuid",
      "type": "REGULAR",
      "name": "report.pdf",
      "parentId": "uuid",
      "mimeType": "application/pdf",
      "sizeBytes": 52428872,
      "currentVersionId": "uuid",
      "createdAt": "2026-05-07T10:00:00Z",
      "updatedAt": "2026-05-07T10:00:00Z"
    }
  ],
  "nextCursor": "opaque-cursor",
  "hasMore": false
}
```

Results are scoped to the authenticated user's items only. The `type` value `REGULAR` corresponds to non-folder files (formerly `FILE`).
