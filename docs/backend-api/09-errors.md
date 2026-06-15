# Error Reference

All errors return the same envelope:

```json
{
  "code": "ERROR_CODE",
  "message": "Human-readable message",
  "details": null
}
```

`details` is optional and only populated for errors that carry context (validation field maps, conflict payloads, retry hints, …).

## Authentication errors

| HTTP | Code | When | `details` |
|------|------|------|-----------|
| 401 | `AUTH_INVALID_CREDENTIALS` | Login failed: unknown email, pending account, or wrong `authKey`. Single generic response per FR-011. | — |
| 401 | `AUTH_TOKEN_INVALID` | Refresh token shape unparseable, signature mismatch, or no matching record. | — |
| 401 | `AUTH_TOKEN_EXPIRED` | Refresh token past `expiresAt`. | — |
| 401 | `AUTH_INACTIVITY_EXPIRED` | Refresh token's `lastUsedAt` more than 30 days ago. | — |
| 401 | `AUTH_TOKEN_REUSE` | Already-consumed refresh token presented again. **All refresh tokens for the user are revoked.** | — |
| 409 | `AUTH_EMAIL_CONFLICT` | Registration: email already in use. | — |
| 400 | `AUTH_KDF_MISMATCH` | Submitted KDF parameters don't match the server-issued canonical set. | — |
| 400 | `AUTH_VERIFICATION_TOKEN_INVALID` | `GET /auth/verify`: token unknown, expired, or consumed. | — |
| 401 | `INVALID_PASSWORD_CHANGE_TOKEN` | `/auth/password-change/confirm`: token unknown, expired, or consumed. | — |
| 500 | `EMAIL_DISPATCH_FAILED` | Outbound email transport returned a hard failure that wasn't queueable. | — |

## Account errors

| HTTP | Code | When |
|------|------|------|
| 403 | `ACCOUNT_INVALID_PASSWORD` | `PATCH /account` legacy endpoint: `currentPassword` did not verify. |
| 400 | `ACCOUNT_NO_FIELDS` | Neither `email` nor `newPassword` provided. |
| 400 | `ACCOUNT_UPDATE_FAILED` | New email is already in use. |

## File errors

| HTTP | Code | When | `details` |
|------|------|------|-----------|
| 404 | `FILE_NOT_FOUND` | Item missing or not owned by the user. | — |
| 409 | `FILE_DUPLICATE_NAME` | An item with this name exists in the target folder. | — |
| 409 | `FILE_CIRCULAR_MOVE` | Move would place a folder inside its own subtree. | — |
| 409 | `FILE_ACTIVE_UPLOAD` | Operation blocked by an in-progress upload session. | — |
| 409 | `FILE_VERSION_CONFLICT` | OCC conflict (initiate-time, complete-time, or resolution). | `{ "currentVersionId", "conflictVersionId"?, "conflictDetected": ConflictDetectedPayload }` |
| 409 | `FILE_QUOTA_EXCEEDED` | Per-file quota check failed inside a folder copy. Surfaces only as a per-item code inside `failedItemsDetail` / `ITEM_OPERATION_FAILED` during async folder copy (the request itself returns 202; aggregate quota is `STORAGE_QUOTA_EXCEEDED`). | — |

### Conflict-detected example

```json
{
  "code": "FILE_VERSION_CONFLICT",
  "message": "File was modified by another device",
  "details": {
    "currentVersionId": "uuid-server-current",
    "conflictVersionId": "uuid-client-tried",
    "conflictDetected": {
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
  }
}
```

The same `conflictDetected` payload is also pushed over SSE as `FILE_VERSION_CONFLICT_DETECTED`. Use [Conflict Resolution](10-conflict-resolution.md) to resolve.

## Upload errors

| HTTP | Code | When | `details` |
|------|------|------|-----------|
| 400 | `FILE_TOO_LARGE` | `fileSize` exceeds 1 GB. | `{ "maxBytes": 1073741824 }` |
| 400 | `CHUNK_CHECKSUM_MISMATCH` | Body SHA-256 ≠ `X-Chunk-Checksum`. | — |
| 400 | `INVALID_CHUNK_SIZE` | Chunk body length doesn't match `chunkSize + 28` (non-final) or exceeds it (final). | `{ "expectedSize", "receivedSize", "isFinalChunk" }` |
| 400 | `CHUNK_INDEX_OUT_OF_RANGE` | `chunkIndex ≥ totalChunks`. | `{ "totalChunks", "receivedChunkIndex" }` |
| 400 | `CIPHERTEXT_CHECKSUM_MISMATCH` | Assembled-ciphertext SHA-256 ≠ `expectedCiphertextSha256`. | — |
| 400 | `INVALID_COMPLETE_REQUEST` | `totalChunks` mismatch or other malformed complete request. | — |
| 404 | `NOT_DOWNLOADABLE` | Folder (or item with no associated content). | — |
| 409 | `FILE_CHECKSUM_MISMATCH` | Declared `fileChecksum` doesn't match the assembled-ciphertext SHA-256. | — |
| 409 | `WRONG_CHUNK_INDEX` | Out-of-order chunk. | `{ "expectedChunkIndex", "receivedChunkIndex" }` |
| 409 | `STORAGE_QUOTA_EXCEEDED` | Upload would exceed the per-user quota (`POST /uploads/initiate`). | `{ "quotaBytes", "storedBytes", "reservedBytes", "requestedBytes", "reclaimableBytes" }` — usage = `storedBytes + reservedBytes`. `storedBytes >= quotaBytes` ⇒ genuinely full (delete files); else `reclaimableBytes > 0` ⇒ cancel in-flight uploads (`GET /uploads`). See [upload flow](04-upload-flow.md#list-active-uploads). |
| 409 | `SESSION_ALREADY_COMPLETED` | Session has been finalized. | — |
| 410 | `UPLOAD_SESSION_EXPIRED` | Past 24h. | `{ "uploadId" }` |

## Version errors

| HTTP | Code | When |
|------|------|------|
| 409 | `VERSION_IS_CURRENT` | Cannot delete the current version. |
| 409 | `VERSION_IS_PINNED` | Unpin before deleting. |

## List parameter errors

| HTTP | Code | When | `details` |
|------|------|------|-----------|
| 400 | `INVALID_LIST_PARAM` | Invalid `sort`, `order`, or `kind` value on `GET /files`. | `{ "parameter": "<name>" }` |

## Async operation errors

| HTTP | Code | When |
|------|------|------|
| 404 | `OPERATION_NOT_FOUND` | Operation ID not found for this user. |

## Validation errors

| HTTP | Code | `details` |
|------|------|-----------|
| 400 | `VALIDATION_ERROR` | `{ "<fieldName>": "<error message>", … }` |

Example:

```json
{
  "code": "VALIDATION_ERROR",
  "message": "Validation failed",
  "details": {
    "email": "Invalid email format",
    "authKey": "authKey is required"
  }
}
```

`VALIDATION_ERROR` is also returned for malformed JSON bodies (`HttpMessageNotReadableException`) and type-mismatch path/query parameters.

## Rate-limit errors

| HTTP | Code | `details` | Header |
|------|------|-----------|--------|
| 429 | `RATE_LIMITED` | `{ "retryAfterMillis": <number> }` | `Retry-After: <seconds>` |

See [Authentication](01-authentication.md#rate-limit-configuration) for which endpoints are rate-limited and the bucket/threshold/backoff schedule.

## Infrastructure errors

| HTTP | Code | When |
|------|------|------|
| 413 | `FILE_TOO_LARGE_FOR_STORAGE` | Storage provider rejected the request as too large. |
| 500 | `S3_ERROR` | Unhandled storage backend error. The `message` field carries the AWS error description. |
| 500 | `INTERNAL_ERROR` | Unhandled server error. |
