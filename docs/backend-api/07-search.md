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
| `parentId` | UUID | — | Optional. When omitted, search runs across the user's entire item tree (the default). When provided, search is scoped to the recursive subtree rooted at the given folder — the folder itself is excluded from results. Cross-user folder IDs and non-folder IDs silently yield an empty result set. |

**Scope examples:**

- `GET /api/v1/search?q=foo` — search everywhere (the user's whole tree).
- `GET /api/v1/search?q=foo&parentId=<uuid>` — search recursively within the subtree rooted at `<uuid>`; the root folder itself is excluded.
- `GET /api/v1/search?q=foo&parentId=<uuid-not-owned>` or `parentId=<file-id>` — returns an empty result (no error).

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
