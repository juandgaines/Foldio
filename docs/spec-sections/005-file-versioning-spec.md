# 5. File Versioning

## 5.1 Overview

**Problem statement**
Users overwrite files by accident. They also make changes they later want to undo, or upload to a file and only realize afterward that the previous version had something they needed. Without version history, there is no recovery path — the previous state is simply gone.

**Goals**
- Create a new version entry on every upload to an existing file
- Allow users to browse, preview, and restore any past version
- Allow users to pin versions to prevent automatic removal
- Allow users to manually delete specific versions

**Out of scope**
- Automatic merging of conflicting file contents
- Diff views between versions

---

## 5.2 Behavioral Requirements

> **Why this matters:** Users store files they cannot recreate. An accidental overwrite with no recovery path is a permanent loss. Version history gives users a way back from mistakes without requiring them to think about it in advance.

- The system must create a new version entry every time an existing file is uploaded — no prior version is ever silently overwritten
- The system must allow users to view the full version history of any file, showing the timestamp, file size, and originating device per version
- The system must allow users to preview any past version before deciding to restore it
- The system must allow users to restore any past version; restoring creates a new version entry and does not remove any intermediate versions
- The system must allow users to pin a version to protect it from automatic removal
- The system must allow users to manually delete any version they own; manual deletion is the only mechanism by which a version is permanently removed
- The current version of a file may not be deleted directly — it can only be superseded by a new upload or a restore operation

---

## 5.3 Acceptance Checklist

**Version creation**
- [ ] Uploading a new version of an existing file creates a new entry in the version history
- [ ] The previous version remains fully accessible after a new version is uploaded

**Browse version history**
- [ ] Opening the version history for a file lists all versions
- [ ] Each version entry shows the timestamp, file size, and originating device name

**Preview and restore**
- [ ] A past version can be opened in the file viewer before committing to a restore
- [ ] Restoring a past version creates a new version entry at the top of the history
- [ ] All intermediate versions remain intact after a restore

**Pin and delete**
- [ ] Pinning a version protects it from automatic removal
- [ ] A pinned version remains accessible in the version history after cleanup runs
- [ ] A user can manually delete an unpinned, non-current version; it is permanently removed
- [ ] All other versions remain intact after a single version is manually deleted

**Deletion restrictions**
- [ ] Attempting to delete the current version is prevented with a clear explanatory message
- [ ] Attempting to delete a pinned version is prevented with a message explaining it must be unpinned first

**Bulk cleanup**
- [ ] The user can trigger a bulk cleanup that deletes all non-current, non-pinned versions for a file
- [ ] A confirmation dialog is shown before the cleanup executes (destructive action — user-initiated deletion is the only permanent removal mechanism)
- [ ] After cleanup, only the current version and any pinned versions remain in the history
- [ ] The UI reports how many versions were deleted (server returns `deletedCount`)

---

## 5.4 Implementation Notes

### API Endpoints

All version endpoints are under `/api/v1/content-items/{contentItemId}/versions` and require authentication. See `docs/backend-api/06-versions.md` for full request/response details.

| Endpoint | Method | Purpose |
|---|---|---|
| `/content-items/{id}/versions` | GET | List version history (paginated: `page`, `limit`) |
| `/content-items/{id}/versions/{vId}/download-url` | GET | Get presigned download URL for preview/download of a specific version (15-min TTL) |
| `/content-items/{id}/versions/{vId}/restore` | POST | Restore a past version as the new current version (creates a new version entry — copy-on-restore). Triggers SSE `ITEM_UPDATED` |
| `/content-items/{id}/versions/{vId}` | PATCH | Pin or unpin a version (set `isPinned`). Pinned versions are protected from cleanup |
| `/content-items/{id}/versions/{vId}` | DELETE | Delete a specific non-current, non-pinned version. Returns `409 VERSION_IS_CURRENT` or `409 VERSION_IS_PINNED` if constraints are violated |
| `/content-items/{id}/versions/cleanup` | POST | Bulk delete all non-current, non-pinned versions for a file. Returns `deletedCount` |

> **Note (2026-06-01, supersedes 2026-05-11 note):** Per ADR-023 "Per-version DEK envelope encryption", the per-chunk AAD authenticates **chunk position only** — `fileId` and `versionId` are no longer bound into the AAD. Envelope identity is carried by a **per-version `wrappedDek`** stored on the version row. The server-side restore endpoint (`POST /content-items/{id}/versions/{vId}/restore`) is therefore implemented as a **byte-copy of the source version's ciphertext + `wrappedDek` into a new version row**. The new version's plaintext is bit-identical to the source by construction; the client does **no** re-encryption. The earlier "AAD binding prevents server-side ciphertext copy" claim is now false and is lifted by ADR-023. The previous standalone `POST /fork` endpoint stays removed (restore subsumes it for cross-version cases); "keep both" conflict resolution continues to use a client-orchestrated re-upload via `keepBothToken` for cross-file divergence — see conflict resolution spec 007 §7.4 and `docs/backend-api/10-conflict-resolution.md`.

### Version DTO Fields

Each version entry includes: `versionId`, `versionNumber`, `sizeBytes`, `deviceName`, `isPinned`, `isCurrent`, `createdAt`. These map to the version history UI (timestamp, file size, originating device per the behavioral requirements in 5.2).

### Cleanup Endpoint

The `POST /content-items/{id}/versions/cleanup` endpoint is a user-initiated bulk deletion of all non-current, non-pinned versions. This is consistent with the data durability cross-cutting requirement: user-initiated deletion is the only mechanism by which versions are permanently removed. The server never auto-deletes versions. The UI must show a confirmation dialog before calling this endpoint because the operation is irreversible.

---
