# Storage

## GET `/storage/usage`

Get the authenticated user's storage quota and usage.

- **Auth:** Required
- **Status:** `200 OK`

**Response:**

```json
{
  "totalBytes": 10737418240,
  "usedBytes": 524288000,
  "versionHistoryBytes": 104857600
}
```

| Field | Type | Description |
|-------|------|-------------|
| `totalBytes` | Long | Total storage quota (default: 10 GB) |
| `usedBytes` | Long | Currently used storage across all files and versions |
| `versionHistoryBytes` | Long | Storage consumed by non-current versions only |

**Usage calculation:**
- `usedBytes` includes all versions (current + historical)
- `versionHistoryBytes` is the portion of `usedBytes` from non-current versions
- Available space: `totalBytes - usedBytes`
- Space reclaimable by version cleanup: `versionHistoryBytes`
