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
  },
  "reservedBytes": 524288000,
  "availableBytes": 3770679296,
  "activeUploadCount": 2
}
```

| Field | Type | Notes |
|------|------|-------|
| `totalBytes` | Long | Quota (default 10 GiB). |
| `usedBytes` | Long | Total **stored** bytes for the user across **all** versions (current + non-current). |
| `versionHistoryBytes` | Long | Subset of `usedBytes` consumed by **non-current** versions. |
| `breakdown` | Map<FileKind, Long> | Per-kind bytes for the **current** version of each regular file. All six keys (`IMAGE`, `VIDEO`, `AUDIO`, `DOCUMENT`, `ARCHIVE`, `OTHER`) are always present. |
| `reservedBytes` | Long | Bytes reserved by the user's **in-flight upload sessions** (`INITIATED`/`IN_PROGRESS`). Counts toward the quota **in addition** to `usedBytes`; **not** included in `usedBytes`. Cancel uploads via [`GET`](04-upload-flow.md#list-active-in-flight-uploads) / `DELETE /uploads/{id}` to free these. |
| `availableBytes` | Long | True free space for a new upload **right now** = `max(0, totalBytes − usedBytes − reservedBytes)`. Use this rather than `totalBytes − usedBytes`, which ignores in-flight reservations. |
| `activeUploadCount` | Int | Number of in-flight upload sessions backing `reservedBytes` (e.g. "2 uploads in progress"). |

### Wire invariant

```
sum(breakdown.values()) + versionHistoryBytes == usedBytes
```

This holds exactly. The breakdown covers current-version bytes only; `versionHistoryBytes` covers everything else.

### Computed values

- True free space (use this): `availableBytes` = `max(0, totalBytes - usedBytes - reservedBytes)`.
- Stored-only headroom (ignores in-flight uploads): `totalBytes - usedBytes`.
- Reclaimable by version cleanup: `versionHistoryBytes`.
- Reclaimable by cancelling in-flight uploads: `reservedBytes` (see [`GET /uploads`](04-upload-flow.md#list-active-in-flight-uploads)).

> The `breakdown` and `versionHistoryBytes` describe **stored** bytes only — the invariant `sum(breakdown.values()) + versionHistoryBytes == usedBytes` still holds exactly. `reservedBytes` is a **separate** axis (in-flight, not yet stored) and is deliberately not part of that sum.

### `FileKind` classification

`FileKind` is a wire-only enum derived from `mimeType`; it is never persisted. The mapping rules live in `MimeKindClassifier` on the server. Folders are excluded by definition (folders carry no mime type). The kind values are also accepted as the `kind` filter on `GET /files`.

> Spec 012 corrected the semantics of `usedBytes` (now all versions, used to be current-only) and `versionHistoryBytes` (now non-current only, used to overlap with `usedBytes`). Clients that previously read these fields should re-derive any UI from the values above.
