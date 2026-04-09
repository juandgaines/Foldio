# Error Reference

All errors return the standard envelope:

```json
{
  "code": "ERROR_CODE",
  "message": "Human-readable message",
  "details": {}
}
```

`details` is optional and only present for errors that carry additional context.

## Error Code Table

### Authentication Errors

| HTTP | Code | Description |
|------|------|-------------|
| 401 | `INVALID_CREDENTIALS` | Wrong email or password |
| 401 | `TOKEN_REUSE_DETECTED` | Refresh token was already used (all tokens revoked as security measure) |
| 401 | `UNAUTHORIZED` | Generic unauthorized (expired token, invalid JWT, session inactivity) |
| 409 | `AUTH_CONFLICT` | Email already registered |
| 400 | `INVALID_RESET_TOKEN` | Password reset token is invalid or expired |

### Account Errors

| HTTP | Code | Description |
|------|------|-------------|
| 403 | `INVALID_CURRENT_PASSWORD` | Current password verification failed |
| 400 | `NO_FIELDS_TO_UPDATE` | Neither `email` nor `newPassword` provided |
| 400 | `EMAIL_ALREADY_IN_USE` | New email is already taken by another account |

### Item Errors

| HTTP | Code | Description |
|------|------|-------------|
| 404 | `ITEM_NOT_FOUND` | Item doesn't exist or isn't owned by user |
| 409 | `DUPLICATE_NAME` | An item with this name already exists in the target folder |
| 409 | `CIRCULAR_MOVE` | Cannot move a folder into its own subtree |
| 409 | `ACTIVE_UPLOAD` | Cannot modify item while an upload is in progress |
| 409 | `VERSION_CONFLICT` | Optimistic concurrency conflict. `details: { currentVersionId }` |

### Upload Errors

| HTTP | Code | Description | Details |
|------|------|-------------|---------|
| 400 | `FILE_TOO_LARGE` | File exceeds 1 GB limit | `{ maxSize, requestedSize }` |
| 409 | `STORAGE_QUOTA_EXCEEDED` | User's storage quota is full | |
| 400 | `CHUNK_CHECKSUM_MISMATCH` | SHA-256 of chunk data doesn't match `X-Chunk-Checksum` header | |
| 409 | `WRONG_CHUNK_INDEX` | Chunks must be uploaded in order | `{ expected, received }` |
| 400 | `CHUNK_INDEX_OUT_OF_RANGE` | Chunk index exceeds `totalChunks - 1` | `{ max, received }` |
| 409 | `FILE_CHECKSUM_MISMATCH` | Assembled file SHA-256 doesn't match the checksum from initiate | |
| 410 | `UPLOAD_SESSION_EXPIRED` | Upload session older than 24 hours | |
| 409 | `SESSION_ALREADY_COMPLETED` | Cannot modify a completed upload session | |
| 404 | `NOT_DOWNLOADABLE` | Item is a folder (only files can be downloaded) | |
| 400 | `INVALID_COMPLETE_REQUEST` | Complete request has wrong `totalChunks` or missing fields | |

### Version Errors

| HTTP | Code | Description |
|------|------|-------------|
| 409 | `VERSION_IS_CURRENT` | Cannot delete the current version |
| 409 | `VERSION_IS_PINNED` | Unpin the version before deleting |

### Async Operation Errors

| HTTP | Code | Description |
|------|------|-------------|
| 404 | `OPERATION_NOT_FOUND` | Async operation ID not found |

### Validation Errors

| HTTP | Code | Description | Details |
|------|------|-------------|---------|
| 400 | `VALIDATION_ERROR` | Request body failed validation | `{ "fieldName": "error message", ... }` |

Example validation error:

```json
{
  "code": "VALIDATION_ERROR",
  "message": "Validation failed",
  "details": {
    "email": "Invalid email format",
    "password": "Password must be at least 9 characters"
  }
}
```

### Infrastructure Errors

| HTTP | Code | Description |
|------|------|-------------|
| 413 | `FILE_TOO_LARGE_FOR_STORAGE` | File exceeds storage provider limit (S3 level) |
| 500 | `S3_ERROR` | Storage backend error |
| 500 | `INTERNAL_ERROR` | Unhandled server error |
