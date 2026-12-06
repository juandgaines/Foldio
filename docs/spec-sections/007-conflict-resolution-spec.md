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
- When the user chooses to keep both, the client must re-upload the local (preserved) copy as a brand-new file (named `"originalName (recovered)"`, see §7.4) so both versions remain independently accessible
- Both copies must remain stored and accessible until the user explicitly removes one
- After the user resolves a conflict, no conflict indicator must remain for that file

---

## 7.3 Acceptance Checklist

**Conflict detection**
- [ ] When two devices modify the same file concurrently and one reconnects, a conflict is detected and the user is clearly notified
- [ ] Neither version is silently overwritten when a conflict occurs

**Resolution options**
- [ ] Choosing "keep local" (Keep Mine) makes the local version current on the server and removes the conflict indicator
- [ ] Choosing "keep remote" (Use Server) keeps the remote version current and removes the conflict indicator
- [ ] Choosing "keep both" (Save As New) retains both copies; the client re-uploads the local copy as a brand-new file named `"originalName (recovered)"` (e.g. `report (recovered).pdf`)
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

- Server returns **409 `FILE_VERSION_CONFLICT`** (the `/uploads/initiate` and
  `/uploads/{id}/complete` paths both surface it)
- Both versions are preserved in version history — the conflicting upload's bytes are
  stored on S3 and a `ContentVersion` record exists, but it is **not** the current version
- On spec-015+ servers the 409 body carries a structured `conflictDetected` block
  (`theirsVersionId`, `mineVersionId`, device names, sizes). The client uses this directly —
  it does **not** need to derive the conflict version by listing versions. Older servers fall
  back to the SSE `FILE_VERSION_CONFLICT_DETECTED` round-trip, which still works.

**Resolution actions by choice — client-local (ADR-025)**

> **Note (2026-06-03, ADR-025):** Conflict resolution is **client-local**. The earlier
> server-side `/resolve/keep-remote`, `/resolve/keep-local`, and `/resolve/keep-both`
> endpoints (and the `keepBothToken` / `/fork` flows) were **never exposed by the backend** and
> the matching `ConflictApiService` was deleted. All three choices route through
> `POST /api/v1/uploads/initiate` (or no server call at all), re-uploading the **preserved temp
> ciphertext** held in the `pending_uploads` row. See `docs/decisions/025-client-local-conflict-resolution.md`
> and `conflicts/domain/ConflictRepository.kt`.

| User choice | Code path | Client action |
|---|---|---|
| Keep local | `ConflictRepository.keepMine(fileId)` | Re-upload the preserved temp via `/uploads/initiate` with `overwrite=true` on the **same** `fileId`. The server skips OCC and advances `currentVersionId` unconditionally on complete. |
| Keep remote | `ConflictRepository.discardLocal(fileId)` | Purely local cleanup — **no server call**. Cancels the pending upload, deletes the temp blob + pending row + conflict row (the server's current version is already what the user wants to keep). |
| Keep both | `ConflictRepository.saveAsNew(fileId)` | Re-upload the preserved temp via `/uploads/initiate` with **no `baseVersionId`** under a renamed display name, minting a brand-new `fileId`. Creates a new file alongside the server's current version. |

**"Keep both" naming**

`saveAsNew` names the new file `"{stem} (recovered){.ext}"` (e.g. `report.pdf` →
`report (recovered).pdf`; no-extension `report` → `report (recovered)`). The
**"(recovered)"** suffix (not "(copy)") is intentional — per ADR-020/ADR-025 the file is the
user's recovered local edits, not a duplicate. The server never copies ciphertext directly
because per-chunk AAD/DEK binds the ciphertext to its version identity — a fresh client upload
is required. The new file gets a fresh `fileId` and the server emits `ITEM_CREATED` on complete.

**Client state after conflict detection**

The client persists a `ConflictRecord` (Room, `fileId` PK) carrying the detection kind
(`EditEdit(theirsVersionId)` or `DeletedElsewhere`) plus the preserved temp ciphertext in the
`pending_uploads` row (status `AWAITING_CONFLICT_RESOLUTION`). This is what the three
resolution paths consume. Both versions can be previewed before resolution using
`GET /api/v1/content-items/{id}/versions/{versionId}/download-url`.

> **DeletedElsewhere (D2):** if the file was deleted on another device while a local edit was
> pending, the client synthesizes a `DeletedElsewhere` conflict (`synthesizeDeletedElsewhere`)
> offering Discard (`discardLocal`) or recover-to-new-file (`saveAsNew`). See ADR-026.

---
