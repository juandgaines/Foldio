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
- When the user chooses to keep both, the conflicting copy must be renamed with a suffix that includes the originating device name and timestamp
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
- [ ] Choosing "keep both" retains both copies; the conflicting copy is renamed with the originating device name and timestamp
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

- Server returns **409 Conflict**
- Both versions are preserved in version history — the conflicting upload's bytes are
  stored on S3 and a `ContentVersion` record exists, but it is **not** the current version
- The 409 response body includes the `conflictVersionId` (the just-uploaded, non-current
  version) and the `currentVersionId` (the remote version that won)

**Resolution actions by choice**

| User choice | Client action | Endpoint |
|---|---|---|
| Keep remote | Do nothing. Current version remains unchanged. | — |
| Keep local | Restore the conflict version | `POST /api/v1/content-items/{id}/versions/{conflictVersionId}/restore` |
| Keep both | Fork the conflict version as a new file | `POST /api/v1/items/{id}/versions/{conflictVersionId}/fork` ⚠ |

**⚠ "Keep both" requires a new backend endpoint (`fork`)**

This endpoint does not exist yet. It must:
1. Call `CopyObject` on S3 to duplicate the conflict version's object to a new path
   under a new `ContentItem` UUID
2. Create a new `ContentItem` (type FILE) with a name derived from the original:
   `{originalName}_{deviceName}_{timestamp}.{ext}`
3. Create a `ContentVersion` record for the new item
4. Return the new item's metadata

Until this endpoint is implemented, the mobile conflict resolution UI should present
only "keep local" and "keep remote" options, or implement "keep both" client-side via
a separate upload of the locally cached copy.

**Client state after conflict detection**

The client must persist the following locally when it receives a 409 from complete:
- `conflictVersionId` — to call restore or fork
- `currentVersionId` — to show the remote version in the conflict UI
- `contentItemId` — required for all resolution calls

Both versions can be previewed before resolution using:
`GET /api/v1/content-items/{id}/versions/{versionId}/download-url`

---

---

---
