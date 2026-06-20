# A08 — Error Reference

Every error uses the envelope `{ code, message, details }` (`details` may be null or structured). A resource that exists but isn't the caller's returns **404**, never 403.

## Authentication
| Code | HTTP | When |
|---|---|---|
| `AUTH_INVALID_CREDENTIALS` | 401 | login failure (generic: unknown / unverified / wrong key); wrong old key on change |
| `AUTH_TOKEN_INVALID` | 401 | bad/garbage refresh token |
| `AUTH_TOKEN_EXPIRED` | 401 | refresh token past TTL |
| `AUTH_INACTIVITY_EXPIRED` | 401 | refresh token inactive too long |
| `AUTH_TOKEN_REUSE` | 401 | consumed refresh token replayed (revokes all) |
| `AUTH_EMAIL_CONFLICT` | 409 | registering an existing email |
| `AUTH_KDF_MISMATCH` | 400 | client KDF params don't match server policy |
| `AUTH_VERIFICATION_TOKEN_INVALID` | 400 | bad/expired verification token |
| `INVALID_PASSWORD_CHANGE_TOKEN` | 401 | bad/expired password-change token (generic) |

## Files & Versions
| Code | HTTP | When |
|---|---|---|
| `FILE_NOT_FOUND` | 404 | missing or not owned |
| `FILE_DUPLICATE_NAME` | 409 | name collision in the same parent |
| `FILE_CIRCULAR_MOVE` | 409 | moving a folder into its own descendant |
| `FILE_ACTIVE_UPLOAD` | 409 | deleting an item with an in-flight upload |
| `FILE_VERSION_CONFLICT` | 409 | OCC mismatch (`details:{currentVersionId,…}`) |
| `FILE_QUOTA_EXCEEDED` | 409 | per-item quota fail in folder copy (delivered via SSE `ITEM_OPERATION_FAILED`) |
| `VERSION_IS_CURRENT` | 409 | deleting the current version |
| `VERSION_IS_PINNED` | 409 | deleting a pinned version |
| `INVALID_LIST_PARAM` | 400 | bad sort/order/kind/cursor (`details:{parameter}`) |

## Upload
| Code | HTTP | When |
|---|---|---|
| `FILE_TOO_LARGE` | 400 | declared size > 1 GB (`details:{maxBytes}`) |
| `CHUNK_CHECKSUM_MISMATCH` | 400 | chunk body checksum mismatch |
| `INVALID_CHUNK_SIZE` | 400 | wrong chunk size (`details:{expectedSize,…}`) |
| `CHUNK_INDEX_OUT_OF_RANGE` | 400 | index ≥ totalChunks |
| `CIPHERTEXT_CHECKSUM_MISMATCH` | 400 | assembled ciphertext hash mismatch |
| `INVALID_COMPLETE_REQUEST` | 400 | malformed complete request |
| `FILE_CHECKSUM_MISMATCH` | 409 | declared vs computed file checksum mismatch |
| `WRONG_CHUNK_INDEX` | 409 | out-of-order chunk (`details:{expectedChunkIndex,…}`) |
| `STORAGE_QUOTA_EXCEEDED` | 409 | upload exceeds quota (`details:{quotaBytes,…}`) |
| `SESSION_ALREADY_COMPLETED` | 409 | chunk/complete after completion |
| `UPLOAD_SESSION_EXPIRED` | 410 | session past TTL |

## Generic
| Code | HTTP | When |
|---|---|---|
| `VALIDATION_ERROR` | 400 | invalid body/params, malformed JSON |
| `RATE_LIMITED` | 429 | throttled (`Retry-After`, `details:{retryAfterMillis}`) |
| `INTERNAL_ERROR` / `S3_ERROR` | 500 | server-side failure |

## Examples

### 401 — AUTH_INVALID_CREDENTIALS
```json
{ "code": "AUTH_INVALID_CREDENTIALS", "message": "Invalid credentials", "details": null }
```

### 409 — FILE_DUPLICATE_NAME
```json
{ "code": "FILE_DUPLICATE_NAME", "message": "An item with this name exists in the target folder", "details": null }
```

### 409 — STORAGE_QUOTA_EXCEEDED (with details)
```json
{
  "code": "STORAGE_QUOTA_EXCEEDED",
  "message": "Upload would exceed the per-user quota",
  "details": { "quotaBytes": 10737418240, "storedBytes": 6442450944, "reservedBytes": 524288000, "requestedBytes": 52428872, "reclaimableBytes": 524288000 }
}
```

### 400 — VALIDATION_ERROR (field map)
```json
{ "code": "VALIDATION_ERROR", "message": "Validation failed", "details": { "email": "Invalid email format", "authKey": "authKey is required" } }
```

### 429 — RATE_LIMITED (`Retry-After: 30`)
```json
{ "code": "RATE_LIMITED", "message": "Rate limit exceeded", "details": { "retryAfterMillis": 30000 } }
```
