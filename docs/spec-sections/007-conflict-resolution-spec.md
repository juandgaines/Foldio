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
- When the user chooses to keep both, the conflicting copy must be forked as a new file named `"originalName (copy)"` (server-determined naming convention per the fork endpoint)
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
- [ ] Choosing "keep both" retains both copies; the conflicting copy is created as a new file named `"originalName (copy)"` by the server's fork endpoint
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

| User choice | Client action | Endpoint |
|---|---|---|
| Keep remote | Do nothing. Current version remains unchanged. | — |
| Keep local | Restore the conflict version | `POST /api/v1/content-items/{contentItemId}/versions/{conflictVersionId}/restore` |
| Keep both | Fork the conflict version as a new file | `POST /api/v1/content-items/{contentItemId}/versions/{conflictVersionId}/fork` |

**"Keep both" uses the fork endpoint**

The fork endpoint duplicates the specified version as an independent new file in the
same folder. The server names the new file using the pattern `"originalName (copy)"`
(e.g., `"document (copy).pdf"`). The endpoint returns `{ newItemId, newItemName, createdAt }`
and emits an `ITEM_CREATED` SSE event. See `docs/backend-api/06-versions.md` for full
request/response details.

**Client state after conflict detection**

The client must persist the following locally when it receives a 409 from complete:
- `currentVersionId` — from the 409 error `details`, identifies the remote version that won
- `contentItemId` — required for all resolution calls (already known by the client)
- `conflictVersionId` — derived by calling `GET /api/v1/content-items/{contentItemId}/versions`
  and selecting the most recent non-current version (see "Deriving the conflict version ID" above).
  Needed to call restore or fork

Both versions can be previewed before resolution using:
`GET /api/v1/content-items/{id}/versions/{versionId}/download-url`

---
