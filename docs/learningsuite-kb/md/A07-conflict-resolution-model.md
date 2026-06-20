# A07 — Conflict Resolution Model

*(Feature context: F07.)* There are **no dedicated `/resolve/*` endpoints** — resolution is a client decision built on the normal upload flow plus an `overwrite` flag.

## Detection (optimistic concurrency)
A conflict is reported to the uploading client as a **`409 FILE_VERSION_CONFLICT`** on the upload call itself, at two points:
1. **`POST /uploads/initiate`** with `baseVersionId` set and stale → zero-bandwidth pre-check; **no session is created and no bytes are sent**.
2. **`POST /uploads/{id}/complete`** (residual race) → the uploaded ciphertext is preserved as a **non-current** version; `currentVersionId` does not advance.

For new files (no `baseVersionId`) the OCC check is skipped.

> **On the device that hit the conflict, the 409 is the authoritative path; the SSE event is for cross-device fan-out.** The 409 response body already carries the full conflict payload, so the uploading device surfaces and resolves the conflict **immediately from the 409** — it does not wait for the SSE round-trip. The `FILE_VERSION_CONFLICT_DETECTED` SSE event exists so the user's **other** devices also see the conflict (cross-device fan-out), and as a fallback for older servers that emit only the event; it is **idempotent** with the 409-derived record (same payload, keyed by `fileId`). It is **not** the resolution trigger — resolution is always **local**, via the upload flow + `overwrite` flag (below). In short: act on the 409 for the acting device; the event is how the conflict propagates to that user's other sessions.

## Conflict payload
The 409 body's `details.conflictDetected` and the SSE `typedPayload` carry the same **ConflictDetectedPayload**:
```
{ _type:"ConflictDetected", fileId,
  mine:   { versionId(null at initiate-time), deviceName, modifiedAt, sizeBytes },
  theirs: { versionId, deviceName, modifiedAt, sizeBytes } }
```
`mine` = the race loser, `theirs` = the race winner. Filenames are omitted (fetch via `GET /files/{id}`).

## The three client-side resolutions
- **Keep mine (overwrite):** retry `POST /uploads/initiate` with `overwrite: true`. The server skips OCC at both initiate and complete and advances `currentVersionId` unconditionally on completion; the previous head becomes non-current history. `baseVersionId` is ignored. No "resolved" event — other devices reconcile from the normal `ITEM_UPDATED`. The UI should warn first (no after-the-fact race auditing).
- **Keep theirs:** no server call — drop the local bytes. Any version saved at complete-time stays in history (can be deleted later).
- **Keep both:** re-encrypt under a fresh `(fileId, versionId)` + wrapped key and `POST /uploads/initiate` with a **different `fileName`**, no `baseVersionId`, no `overwrite` → a new, independent content item.

## "Deleted elsewhere" race
No endpoint; synthesized client-side from (1) an `ITEM_DELETED` SSE joined with a local pending upload, and (2) `404 FILE_NOT_FOUND` at `/uploads/initiate` (only when `baseVersionId` was set). Choices: discard (local only) or save-as-new (`/uploads/initiate` without `baseVersionId`).

## Examples

### POST /uploads/initiate — conflict detected (`409`)

A default (non-overwrite) initiate that fails the zero-bandwidth OCC check. The `details.conflictDetected` carries the `ConflictDetectedPayload` — this 409 is all the acting device needs to surface and resolve. (The server also fans a `FILE_VERSION_CONFLICT_DETECTED` SSE event out to the user's other devices; idempotent with this 409, not a separate resolution step.)

**Request**
```json
{
  "fileName": "report.pdf", "fileSize": 1474616, "mimeType": "application/pdf",
  "checksum": "sha256:…", "plaintextSize": 1474588, "chunkSize": 5242880, "chunkCount": 1,
  "expectedCiphertextSha256": "…", "wrappedDek": "…", "baseVersionId": "uuid-client-last-saw"
}
```

**Error `409`**
```json
{
  "code": "FILE_VERSION_CONFLICT",
  "message": "File was modified by another device",
  "details": {
    "currentVersionId": "uuid-server-current",
    "conflictVersionId": "uuid-client-tried",
    "conflictDetected": {
      "_type": "ConflictDetected", "fileId": "uuid",
      "mine": { "versionId": null, "deviceName": "iPhone 15", "modifiedAt": "2026-05-07T10:00:00Z", "sizeBytes": 52428872 },
      "theirs": { "versionId": "uuid", "deviceName": "MacBook", "modifiedAt": "2026-05-07T10:01:00Z", "sizeBytes": 52428872 }
    }
  }
}
```

### POST /uploads/initiate — overwrite retry ("Keep my edits")

Re-send with `overwrite: true`. The server skips OCC at both initiate and complete; `baseVersionId` is ignored.

**Request**
```json
{
  "fileName": "report.pdf", "fileSize": 1474616, "mimeType": "application/pdf",
  "checksum": "sha256:…", "plaintextSize": 1474588, "chunkSize": 5242880, "chunkCount": 1,
  "expectedCiphertextSha256": "…", "wrappedDek": "…", "overwrite": true
}
```

**Response `200`**
```json
{ "uploadId": "uuid", "chunkSize": 5242880, "totalChunks": 1, "expiresAt": "2026-05-08T10:00:00Z" }
```
