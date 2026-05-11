# DEV-R3-001: DELETE `/files/{id}` does not enforce OCC

**Date:** 2026-05-11
**Spec:** `docs/spec-sections/002-file-folder-management-spec.md` §2.4 "Optimistic concurrency on writes"
**Severity:** Moderate
**Timeline:** Future Consideration (revisit if spec 016 adds DELETE OCC)

## Spec Says

Spec 002 §2.4 reads:

> `DELETE /api/v1/files/{id}` likewise requires `baseVersionId` (R3 — pending
> backend confirmation, see `docs/backend-api/03-items.md` and replan §R3).
> Conflicts return `409 FILE_VERSION_CONFLICT`.

This was written when the UPG-002 R3 plan still treated DELETE OCC as a
"to be confirmed with backend" item (GAP-002-001 in
`docs/improvements/UPG-002-r3-files-api-migration.md`).

## Implementation Does

DELETE `/files/{id}` is sent without a `baseVersionId` request body. The
client only handles the documented response codes (204, 404, 409 with
`FILE_ACTIVE_UPLOAD`); it does not send the current version or react to
a `FILE_VERSION_CONFLICT` on the DELETE path.

Concretely, in `FilesApiService.deleteItem` and `FileRepositoryImpl.deleteItem`:

- no `baseVersionId` parameter is plumbed through
- no `FILE_VERSION_CONFLICT` branch exists in the DELETE path's
  `parseConflictError` mapping (only `FILE_ACTIVE_UPLOAD` is mapped)

## Reason

Backend `docs/backend-api/03-items.md` lines 137–149 document
`DELETE /files/{id}` with:
- no request body
- no `baseVersionId` field
- no `409 FILE_VERSION_CONFLICT` in the error table (only
  `404 FILE_NOT_FOUND` and `409 FILE_ACTIVE_UPLOAD`)

User confirmed against backend `main` on 2026-05-11 that DELETE does not
accept `baseVersionId`; only PATCH enforces OCC. UPG-002-024 and
UPG-002-025 (the acceptance criteria that would have implemented DELETE
OCC) were dropped from the PR2 scope as part of this resolution.

Implementing DELETE OCC speculatively against an unsupported backend
contract would either be dead code (server ignores the body) or
generate spurious `400 BAD_REQUEST` responses depending on the server's
unknown-field policy. Either failure mode is worse than the conscious
gap documented here.

## Resolution Plan

Revisit if spec 016 (Data Durability) or a future backend change adds
DELETE OCC. Implementation when that happens is mechanical:

1. Add `baseVersionId: String?` parameter to `FilesApiService.deleteItem`
   and `FileRepositoryImpl.deleteItem`; thread through to the request
   body.
2. Extend the DELETE `parseConflictError` branch with
   `FILE_VERSION_CONFLICT` -> `FileManagementError.VersionConflict`.
3. Have `FileBrowserViewModel.deleteItem` forward
   `state.value.selectedItem?.currentVersionId`.
4. Update spec 002 §2.4 to drop the "pending backend confirmation"
   qualifier on the DELETE OCC sentence.
5. Reopen UPG-002-024 / UPG-002-025 as acceptance criteria.

Until then, the move and rename paths (PATCH) carry OCC; DELETE is
last-write-wins, consistent with the documented backend contract.
