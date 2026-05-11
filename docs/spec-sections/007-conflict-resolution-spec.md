# 7. Conflict Resolution

## 7.1 Overview

**Problem statement**
Conflicts arise when two devices modify the same file and one of them is disconnected at the time. This is rare but inevitable. When it happens, silently discarding either version is a critical defect. The user must always know a conflict occurred and must be in complete control of which copy survives.

**Goals**
- Detect conflicts before they silently overwrite data
- Notify the user clearly when a conflict exists
- Present three resolution options: keep local, keep remote, keep both
- Ensure at least one full copy is always recoverable regardless of the resolution chosen

**Out of scope**
- Automatic content merging for any file type
- Three-way diff views

---

## 7.2 Behavioral Requirements

> **Why this matters:** When two versions of the same file exist and neither device knows about the other, one of them has to be wrong — but the system cannot know which. Silently picking one and discarding the other means losing data the user created. The only safe default is to keep both and let the user decide.

- When two devices modify the same file and a conflict is detected, the system must never silently discard either version
- The system must notify the user that a conflict exists and identify the affected file clearly
- The system must present the user with three resolution choices: keep the local copy, keep the remote copy, or keep both
- When the user chooses to keep both, the client must re-upload the local copy as a new file (named via the `keepBothToken` flow described in §7.4) so both versions remain independently accessible
- Both copies must remain stored and accessible until the user explicitly removes one
- After the user resolves a conflict, no conflict indicator must remain for that file

---

## 7.3 Acceptance Checklist

**Conflict detection**
- [ ] When two devices modify the same file concurrently and one reconnects, a conflict is detected and the user is clearly notified
- [ ] Neither version is silently overwritten when a conflict occurs

**Resolution options**
- [ ] Choosing "keep local" makes the local version current on the server and removes the conflict indicator
- [ ] Choosing "keep remote" keeps the remote version current and removes the conflict indicator
- [ ] Choosing "keep both" retains both copies; the client re-uploads the local copy via `keepBothToken`, producing a new file named `"originalName (copy)"`
- [ ] After choosing "keep both", both files are independently accessible and downloadable

**Post-resolution state**
- [ ] After resolution by any method, no conflict indicator remains for that file
- [ ] The file appears in a normal, non-conflicted state after resolution

---

## 7.4 Implementation Notes: Backend API Mapping

**How conflicts are detected**

The server uses Optimistic Concurrency Control (OCC). When a client completes an upload
(`POST /api/v1/uploads/{uploadId}/complete`), the server compares the `baseVersionId`
supplied at session initiation against the file's current `currentVersionId`. A mismatch
means another device uploaded a new version while this upload was in flight.

- Server returns **409 Conflict** with error code `VERSION_CONFLICT`
- Both versions are preserved in version history — the conflicting upload's bytes are
  stored on S3 and a `ContentVersion` record exists, but it is **not** the current version
- The 409 response body includes `details: { currentVersionId }` — only the ID of the
  remote version that won. It does **not** include a `conflictVersionId` field.

**Deriving the conflict version ID:** The error response does not return the version ID of
the just-uploaded (non-current) version. To obtain it, the client must call
`GET /api/v1/content-items/{contentItemId}/versions` and find the most recent non-current
version (i.e., the version with the highest `versionNumber` where `isCurrent == false`).
This is the version the client just uploaded. The client should persist this ID locally
alongside the `currentVersionId` from the error response to enable conflict resolution.

**Resolution actions by choice**

> **Note (2026-05-11):** Per spec 015 + replan §Move 4, the legacy server-side `/fork` endpoint is **removed**. Stateless conflict-resolution endpoints replace it. "Keep both" is now a client-orchestrated re-upload using `keepBothToken`. See `docs/backend-api/10-conflict-resolution.md`.

| User choice | Client action | Endpoint |
|---|---|---|
| Keep remote | Resolve the conflict in favor of the remote (current) version | `POST /api/v1/files/{id}/resolve/keep-remote` |
| Keep local | Restore the local (conflict) version as the new current | `POST /api/v1/files/{id}/resolve/keep-local { conflictVersionId }` |
| Keep both | Re-upload the local copy as a new file using the issued `keepBothToken` | `POST /api/v1/files/{id}/resolve/keep-both` returns `{ keepBothToken }` → client re-runs the upload flow with that token |

**"Keep both" uses a client re-upload**

The `keep-both` endpoint issues a `keepBothToken` that the client passes to
`POST /api/v1/uploads/initiate` (per R5). The server names the resulting file
`"originalName (copy)"` (e.g., `"document (copy).pdf"`) and emits `ITEM_CREATED` once the
upload completes. The server never copies ciphertext directly because per-chunk AAD
binds the ciphertext to the original `contentItemId` — a fresh client upload is required
to produce ciphertext bound to the new file's identity.

**Client state after conflict detection**

The client must persist the following locally when it receives a 409 from complete:
- `currentVersionId` — from the 409 error `details`, identifies the remote version that won
- `contentItemId` — required for all resolution calls (already known by the client)
- `conflictVersionId` — derived by calling `GET /api/v1/content-items/{contentItemId}/versions`
  and selecting the most recent non-current version (see "Deriving the conflict version ID" above).
  Needed to call `keep-local` (restore the local version)

Both versions can be previewed before resolution using:
`GET /api/v1/content-items/{id}/versions/{versionId}/download-url`

---
