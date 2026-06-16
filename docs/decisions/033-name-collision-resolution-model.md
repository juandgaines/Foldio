# ADR-033: Name-collision resolution model (upload / move / rename)

**Status:** Accepted.
**Date:** 2026-06-16.
**Specs:** 002 (File & Folder Management), 003 (Upload & Download), 005 (Versioning), 016 (Data Durability).
**Related:** [ADR-025](./025-client-local-conflict-resolution.md) (OCC edit-edit conflict — the *version* conflict, distinct from the *name* conflict here), [ADR-011](./011-worker-accessible-master-key.md) (the Worker-accessible key the new-version upload uses), [ADR-026](./026-two-cache-decrypt-on-access.md) (decrypt-on-access — how Replace gets the renamed file's plaintext). Shipped as PRs #329 (upload) + #331 (move/rename).

## Context

A "name collision" is creating/placing an item whose name already exists in the target folder — distinct from an OCC *version* conflict (ADR-025). It arises on **upload** (new file), **move** (item into a folder with a same-named item), and **rename**.

Detection is **server-authoritative**: the backend returns `409 FILE_DUPLICATE_NAME`. `POST /uploads/initiate`, `PATCH /files/{id}` (rename/move) return the **rich** form with `details: { existingFileId, existingName, currentVersionId, size }`; `POST /files` (create) and single-file copy return a bare 409. Async batch move/copy drop `details` (per-item `errorCode` only). The client does **not** pre-check the local cache — a stale cache must not mask a server-side collision.

## Decision

One shared dialog (`FoldioNameCollisionDialog`: Replace / Keep both / Skip), driven off the typed 409. Resolution differs per operation because "Replace" means different things:

### §1 — Keep both = client-computed `name (n)`, server is the backstop
Compute the next free `name (n)` from **all** cached children (`FileRepository.getCachedChildren`, NOT the folders-only `observeFolderChildren`) **seeded with the colliding name itself** — so the candidate always differs even on a cold/stale cache. If the guess still collides, the server 409s again and the dialog re-opens. (A folders-only set caused an infinite re-prompt loop — fixed in #329.)

### §2 — Upload Replace = a new version of the existing file
Re-upload the picked content with `existingFileId` + `baseVersionId` (the 409's `currentVersionId`). The server appends a `FileVersion`; old bytes stay in history (Data-Durability). **Invariant:** never originate an existing-file upload (`existingFileId != null`) with a null `baseVersionId` — the server rejects `/uploads/complete` with `400 INVALID_COMPLETE_REQUEST "baseVersionId is required for existing files"`, and the Worker retries it forever.

### §3 — Rename Replace = MIGRATE content as a new version, NOT a destructive delete
The backend has no replace-on-rename ("Replace stays on the upload flow"). Rather than delete the colliding file (losing its history), Replace **migrates the renamed file's content as a new version of the existing file**, then removes the now-redundant renamed file:
1. decrypt the renamed file's plaintext (`FileContentResolver.loadPlaintext`)
2. upload it as a new version of the existing file (`UploadRepository.uploadExternalEdit`, sealed under the existing `fileId`; OCC base = the existing file's head)
3. delete the renamed file **only on the migration upload's terminal `Completed`** (tracked by uploadId in the terminal observer)

A failed migration never loses data — worst case is an **orphan renamed file** (no deletion happened). The existing file keeps its full version history and gains the renamed content as its current version — identical outcome to upload Replace.

### §4 — Move offers Keep both / Cancel only (no Replace)
For a move the colliding name *is* the moved item's own name, so the client needs only the `FILE_DUPLICATE_NAME` code, not the rich details. Keep both re-issues the move under `name (n)` via `FileRepository.moveItemRenamed` (PATCH `name` + `parentId` together). Replace is not offered (no content is being introduced — a move is just a re-parent).

### §5 — Scope boundaries
Batch move/copy keep ignoring the dup (per-item `errorCode`, async path drops details). Create + single-file copy stay bare 409s → generic conflict message.

## Consequences

- **Rename Replace pulls the whole file into memory** (`ByteArraySourceFile` over `loadPlaintext` bytes) — large files (well beyond the edit threshold) could pressure memory. Accepted v1 constraint, matching Keep Mine / Keep Both. Streaming through a temp file is the future fix.
- **Rename Replace needs network** (downloads + decrypts the renamed file if not cached) before the new-version upload — same as edit/view.
- **Delete-on-terminal-success** has a process-death window (app dies between upload-complete and delete-renamed-file → orphan, never data loss). Acceptable: safe-by-construction.
- `FileManagementError.DuplicateName` became a data class carrying the rich `details`; the move path doesn't use them but rename Replace does.
- Detection is per-operation server round-trips; a stale cache costs one extra dialog round, never a silent duplicate.
