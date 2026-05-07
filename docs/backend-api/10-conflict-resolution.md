# Conflict Resolution

When two devices modify the same file concurrently, Foldio surfaces the race as a `FILE_VERSION_CONFLICT` 409 (and a parallel SSE event). The client picks one of three resolution strategies.

> **Stateless model (spec 016).** The server does **not** persist a "pending conflict" record. Each resolution endpoint is independent — KEEP_MINE is a compare-and-swap, KEEP_THEIRS is a validation + SSE fan-out, KEEP_BOTH issues an opaque token for a client-orchestrated re-upload. Calls against already-resolved state return idempotent success.

All endpoints in this section live under `/api/v1/files/{fileId}/versions/resolve` and require authentication.

## How a conflict surfaces

A conflict can show up at three points:

1. **`POST /uploads/initiate`** with `baseVersionId` set — the cheap, zero-bandwidth path. The server compares the supplied `baseVersionId` to the current file version *before* creating the upload session.
2. **`POST /uploads/{id}/complete`** — caught at finalisation. The uploaded ciphertext is preserved as a non-current version even on conflict (so it can be recovered with KEEP_BOTH or restore later).
3. **`POST /resolve/keep-mine` or `/resolve/keep-theirs`** — a fresh race between the time the client decided what to do and the time it submitted the resolution.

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
- `mine.versionId` is `null` when the conflict is detected at upload-initiate (no `FileVersion` allocated yet) and on KEEP_THEIRS stale-base errors.

Filenames are intentionally omitted from this payload — clients render the file name from local cache or by calling `GET /files/{fileId}`.

---

## KEEP_MINE — compare-and-swap

> "Promote the version I just uploaded to be the current one."

### POST `/files/{fileId}/versions/resolve/keep-mine`

- **Auth:** Required
- **Status:** `200 OK` (success), `409 FILE_VERSION_CONFLICT` (stale base)

**Request:** `ResolveKeepMineRequest`

```json
{
  "baseVersionId": "uuid-of-version-client-saw",
  "mineVersionId": "uuid-of-version-to-promote"
}
```

**Response on success:** `ResolutionAcceptedDto`

```json
{
  "kind": "KEEP_MINE",
  "currentVersionId": "uuid-of-version-now-current"
}
```

After success, `currentVersionId` equals the supplied `mineVersionId`.

### Semantics

The server runs an atomic compare-and-swap:

```sql
UPDATE files
   SET currentVersionId = :mineVersionId, …
 WHERE id = :fileId
   AND ownerId = :userId
   AND currentVersionId = :baseVersionId
```

- **rows affected = 1** ⇒ success. The server emits `FILE_VERSION_CONFLICT_RESOLVED` with `kind = KEEP_MINE`.
- **rows affected = 0** ⇒ stale base. The server reads the new state, builds a fresh `ConflictDetectedPayload`, emits `FILE_VERSION_CONFLICT_DETECTED`, and returns 409.
- **already at `mineVersionId`** ⇒ idempotent success (no SSE event re-emitted).

**Errors:**

- `404 FILE_NOT_FOUND` — file missing or `mineVersionId` doesn't belong to this file.
- `409 FILE_VERSION_CONFLICT` — stale `baseVersionId`.

---

## KEEP_THEIRS — validate and broadcast

> "Discard my pending change; the server's current version wins."

### POST `/files/{fileId}/versions/resolve/keep-theirs`

- **Auth:** Required
- **Status:** `200 OK` (success), `409 FILE_VERSION_CONFLICT` (stale base)

**Request:** `ResolveKeepTheirsRequest`

```json
{ "baseVersionId": "uuid-of-version-client-saw" }
```

**Response on success:** `ResolutionAcceptedDto`

```json
{
  "kind": "KEEP_THEIRS",
  "currentVersionId": "uuid-of-version-already-current"
}
```

### Semantics

No state mutation on the success path — `currentVersionId` is unchanged. The endpoint exists for SSE fan-out: other connected devices learn that the conflict was resolved and clear their conflict UI.

- `currentVersionId == baseVersionId` ⇒ success. Emits `FILE_VERSION_CONFLICT_RESOLVED` with `kind = KEEP_THEIRS`.
- otherwise ⇒ stale base, 409 with a fresh `ConflictDetectedPayload`.

The client's pending `FileVersion` (if it was uploaded) is **not** deleted — version history is durable per Constitution §XIII. The user can delete it later via `DELETE /content-items/{fileId}/versions/{versionId}`.

**Errors:**

- `404 FILE_NOT_FOUND` — file missing, or no current version (anomalous).
- `409 FILE_VERSION_CONFLICT` — stale `baseVersionId`.

---

## KEEP_BOTH — coordinated re-upload

> "Save my version as a separate file alongside theirs."

This is the spec-016 replacement for the legacy `/fork` endpoint. Because content is end-to-end encrypted (spec 011 + Constitution §XV AAD binding), the server **cannot** re-encrypt or copy ciphertext between files. The client must re-upload with a new file ID.

### POST `/files/{fileId}/versions/resolve/keep-both`

- **Auth:** Required
- **Status:** `200 OK`

**Request:** `ResolveKeepBothRequest`

```json
{
  "baseVersionId": "uuid-of-version-client-saw",
  "sourceVersionId": "uuid-of-version-to-save-as-new-file"
}
```

`sourceVersionId` is typically the user's race-loser `FileVersion`.

**Response:** `KeepBothCoordinationDto`

```json
{
  "keepBothToken": "opaque-string",
  "sourceFileId": "uuid",
  "sourceVersionId": "uuid",
  "suggestedFileName": "report (2).pdf"
}
```

### Orchestration (client)

```
1. POST /resolve/keep-both
   → keepBothToken, suggestedFileName

2. GET /content-items/{sourceFileId}/versions/{sourceVersionId}/download-url
   → presigned URL

3. download → decrypt → re-encrypt under a fresh nonce per chunk

4. POST /uploads/initiate
   {
     fileName: <use suggestedFileName or user-chosen>,
     ...,
     keepBothToken: "<the opaque token>"
   }
   → uploadId

5. PUT chunks, POST /complete as for any normal upload
```

The server validates the `keepBothToken` at step 4. Tokens have a configurable TTL (`foldio.conflicts.keep-both-token.ttl-hours`) and are owner-scoped.

### SSE fan-out

- Immediately after step 1: `FILE_VERSION_CONFLICT_RESOLVED` with `kind = KEEP_BOTH, keepBothState = PENDING`.
- After the orchestrated upload completes: `FILE_VERSION_CONFLICT_RESOLVED` with `kind = KEEP_BOTH, keepBothState = FINALIZED, newFileId = <uuid>`.

Other devices use the `PENDING → FINALIZED` transition to render the new file in the listing.

**Errors:**

- `400 KEEP_BOTH_TOKEN_INVALID` — at step 4, if the supplied token is missing, expired, or belongs to another user.
- `404 FILE_NOT_FOUND` — file missing, or `sourceVersionId` doesn't belong to this file.
- `409 FILE_VERSION_CONFLICT` — stale base on the resolve call itself (rare).

---

## Decision matrix

| If the user wants… | Use |
|---|---|
| "Mine wins — promote my upload to current." | `POST /resolve/keep-mine` |
| "Theirs wins — drop my upload." | `POST /resolve/keep-theirs` |
| "Save mine as a new file alongside." | `POST /resolve/keep-both`, then re-upload |
| "Roll back to a specific old version." | `POST /content-items/{fileId}/versions/{versionId}/restore` (no conflict event emitted) |

## Idempotency and replays

- KEEP_MINE: replays where `currentVersionId == mineVersionId` already return 200 with no SSE re-emission.
- KEEP_THEIRS: each call always emits `FILE_VERSION_CONFLICT_RESOLVED` for fan-out — clients should de-duplicate by `(fileId, kind)` if needed.
- KEEP_BOTH tokens are single-use; the orchestrated upload either consumes it or it expires.

## What `FILE_VERSION_CONFLICT_RESOLVED` looks like

```json
{
  "_type": "ConflictResolved",
  "fileId": "uuid",
  "kind": "KEEP_MINE",
  "keepBothState": null,
  "newFileId": null
}
```

For `KEEP_BOTH` see the orchestration section above. `kind = RESTORE` is reserved on the enum but never emitted.
