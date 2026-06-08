# Conflict Resolution

When two devices modify the same file concurrently, Foldio surfaces the race as a `FILE_VERSION_CONFLICT` 409 (and a parallel `FILE_VERSION_CONFLICT_DETECTED` SSE event). Resolution is a **local decision on the conflicting client** — there are no dedicated resolve endpoints. The conflicting client either retries the upload with an `overwrite` flag or discards its local bytes; the server has no other levers to pull.

> There is a **second, distinct conflict family** — **"Deleted Elsewhere" (D2)**: a queued upload races a delete of the same file on another device. It is *not* a version conflict, has no resolve endpoint, and is synthesized client-side. See [Deleted Elsewhere (D2)](#deleted-elsewhere-d2) below.

## How a conflict surfaces

A conflict can show up at two points along the upload pipeline:

1. **`POST /uploads/initiate`** with `baseVersionId` set — the cheap, zero-bandwidth path. The server compares the supplied `baseVersionId` to the current file version *before* creating the upload session. Mismatch ⇒ 409, no session created, no bytes uploaded.
2. **`POST /uploads/{id}/complete`** — caught at finalisation. The uploaded ciphertext is preserved as a non-current `FileVersion` row even on conflict (so it stays in version history; the user can manage it later via `DELETE /content-items/{fileId}/versions/{versionId}` if desired). `currentVersionId` does **not** advance.

In every case, the response is:

```http
HTTP/1.1 409 Conflict
```
```json
{
  "code": "FILE_VERSION_CONFLICT",
  "message": "File was modified by another device",
  "details": {
    "currentVersionId": "uuid-server-current",
    "conflictVersionId": "uuid-client-tried-or-omitted",
    "conflictDetected": { /* see below */ }
  }
}
```

…and a parallel SSE event:

```
event: FILE_VERSION_CONFLICT_DETECTED
id: 12345
data: { "eventId": …, "eventType": "FILE_VERSION_CONFLICT_DETECTED",
        "itemId": "<fileId>", "operationId": null,
        "payload": "{…}", "typedPayload": { /* see below */ },
        "timestamp": "…" }
```

### Conflict payload

`details.conflictDetected` and the SSE `typedPayload` are the **same shape**, byte-identical:

```json
{
  "_type": "ConflictDetected",
  "fileId": "uuid",
  "mine": {
    "versionId": "uuid-or-null",
    "deviceName": "iPhone 15",
    "modifiedAt": "2026-05-07T10:00:00Z",
    "sizeBytes": 52428872
  },
  "theirs": {
    "versionId": "uuid",
    "deviceName": "MacBook",
    "modifiedAt": "2026-05-07T10:01:00Z",
    "sizeBytes": 52428872
  }
}
```

- `mine` — the OCC race loser (the version the client tried to write).
- `theirs` — the OCC race winner (the server's current state).
- `mine.versionId` is `null` when the conflict is detected at upload-initiate (no `FileVersion` allocated yet) and populated when it's detected at complete-time (the `FileVersion` was just saved as non-current history).

Filenames are intentionally omitted from this payload — clients render the file name from local cache or by calling `GET /files/{fileId}`.

---

## Resolving a conflict

There are three user-facing choices. All resolution happens **locally on the conflicting client** — the server has no resolve endpoints.

### "Keep my edits" — overwrite the current version

Retry `POST /uploads/initiate` with `overwrite: true` in the body. The server skips OCC at both initiate and complete; the upload proceeds normally and `currentVersionId` advances to the new version unconditionally on completion.

```json
POST /uploads/initiate
{
  "fileName": "report.pdf",
  "fileSize": 1474616,
  "mimeType": "application/pdf",
  "checksum": "sha256:…",
  "plaintextSize": 1474588,
  "chunkSize": 5242880,
  "chunkCount": 1,
  "expectedCiphertextSha256": "…",
  "wrappedDek": "…",
  "overwrite": true
}
```

- `baseVersionId` is **ignored** when `overwrite: true`. Optionally include it for client-side bookkeeping; the server does not enforce it.
- The previous head is **not deleted** — it becomes a non-current `FileVersion` in history.
- The client UI should warn the user before sending this — the server does not perform after-the-fact race auditing, so a still-newer version uploaded between the user's decision and the new upload's completion will be silently demoted.

After completion, other connected devices learn of the change via the normal `FILE_UPDATED` (or equivalent) event and reconcile. No conflict-resolved SSE event is emitted.

### "Discard my edits" — accept the server's version

Drop the local bytes. There is **no server call**. The conflicting client clears its own local conflict state; other devices were never in a conflict state to begin with (the conflict was reported only to the device whose upload tripped OCC).

If a `FileVersion` was saved during a complete-time conflict, it stays in version history and can be deleted later via `DELETE /content-items/{fileId}/versions/{versionId}`.

### "Keep both as separate files"

Re-encrypt the local version under a fresh `(fileId, versionId)` with a fresh wrapped DEK, then `POST /uploads/initiate` with a **different `fileName`** (e.g. `"<name> (<device>).<ext>"`) and **no `baseVersionId`** and **no `overwrite`**. This is a regular new-file upload; the server creates a brand-new content item.

---

## Deleted Elsewhere (D2)

A different race from the version conflict above: the user has a **queued / in-flight upload** for a file (so the client holds a pending record with `baseVersionId != null`), and meanwhile **another device deletes that file**. There is no current version to keep or discard, so D2 has **no resolve endpoint and no server-side state** — the client synthesizes it from two signals it already receives.

**1. Live — `ITEM_DELETED` SSE.** Every delete fans `ITEM_DELETED` out to *all* of the user's sessions (including the deleting device). The envelope carries `itemId` (the deleted `fileId`) and `timestamp` (deletedAt). Joining that with the local pending-upload row for the same `fileId` yields the "Deleted Elsewhere" state.

**2. Secondary — `404 FILE_NOT_FOUND` at `/uploads/initiate`.** When the queued upload finally flushes, it calls `/uploads/initiate` with its `baseVersionId`. If the target file is gone, the server returns **`404 FILE_NOT_FOUND`** before any S3 work. This catches the case where the SSE event was missed (e.g. offline past the replay window).

- Fires **only** when `baseVersionId` is set (update intent).
- A plain initiate **without** `baseVersionId` is a save-as-new and still succeeds (200) as a new file.

**Catch-up after the SSE window.** There is no server tombstone / `deletedSince` endpoint. A client returning after the 5-minute retention window gets `FULL_SYNC_REQUIRED`, re-lists, and reconciles locally — a tracked `fileId` (e.g. one with a pending upload) that is **absent from the fresh listing** has been deleted/moved.

**Resolution is purely client-side — no new endpoints, payloads, or schema:**

| User choice | Action |
|---|---|
| **Discard** the pending upload | Local only — drop the pending-upload record. |
| **Save as new** | A regular `POST /uploads/initiate` with **no `baseVersionId`** → creates a brand-new file (200). |

---

## Idempotency and replays

- Initiate-time 409s are zero-side-effect: no `UploadSession` is created, no S3 multipart starts. Safe to retry verbatim or with `overwrite: true`.
- Complete-time 409s save the `FileVersion` row (it is needed for history durability). A subsequent retry with `overwrite: true` re-uploads under a *fresh* `versionId` — there is no in-place "promote V_existing" shortcut. In ZK the client re-encrypts anyway, so the bytes on the wire are different on retry.

## Reference: `FILE_VERSION_CONFLICT_DETECTED` payload

This is the only conflict-related SSE event the server emits. See the "Conflict payload" section above for the JSON shape.

There is no `FILE_VERSION_CONFLICT_RESOLVED` event — the resolution decision is purely local, and other devices learn of any resulting head change via the normal `FILE_UPDATED` event.
