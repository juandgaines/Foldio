# Storage

## GET `/storage/usage`

Get the authenticated user's storage quota, total usage, and a per-`FileKind` breakdown.

- **Auth:** Required
- **Status:** `200 OK`

**Response:** `StorageUsageDto`

```json
{
  "totalBytes": 10737418240,
  "usedBytes": 6442450944,
  "versionHistoryBytes": 1073741824,
  "breakdown": {
    "IMAGE":    2147483648,
    "VIDEO":    1610612736,
    "AUDIO":     268435456,
    "DOCUMENT": 1073741824,
    "ARCHIVE":   268435456,
    "OTHER":           0
  }
}
```

| Field | Type | Notes |
|------|------|-------|
| `totalBytes` | Long | Quota (default 10 GiB). |
| `usedBytes` | Long | Total stored bytes for the user across **all** versions (current + non-current). |
| `versionHistoryBytes` | Long | Subset of `usedBytes` consumed by **non-current** versions. |
| `breakdown` | Map<FileKind, Long> | Per-kind bytes for the **current** version of each regular file. All six keys (`IMAGE`, `VIDEO`, `AUDIO`, `DOCUMENT`, `ARCHIVE`, `OTHER`) are always present. |

### Wire invariant

```
sum(breakdown.values()) + versionHistoryBytes == usedBytes
```

This holds exactly. The breakdown covers current-version bytes only; `versionHistoryBytes` covers everything else.

### Computed values

- Free space: `totalBytes - usedBytes`.
- Reclaimable by version cleanup: `versionHistoryBytes`.

### `FileKind` classification

`FileKind` is a wire-only enum derived from `mimeType`; it is never persisted. The mapping rules live in `MimeKindClassifier` on the server. Folders are excluded by definition (folders carry no mime type). The kind values are also accepted as the `kind` filter on `GET /files`.

> Spec 012 corrected the semantics of `usedBytes` (now all versions, used to be current-only) and `versionHistoryBytes` (now non-current only, used to overlap with `usedBytes`). Clients that previously read these fields should re-derive any UI from the values above.
