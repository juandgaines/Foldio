# ADR-025: Client-local conflict resolution + ciphertext durability

## Status

Accepted — 2026-06-03.

## Context

Two architectural drifts surfaced on PR #198 device-test 3.7:

1. **CLAUDE.md data-durability rule violated by the unconditional temp wipe
   at `UploadRepositoryImpl:314`.** Any `/uploads/initiate` failure —
   including the recoverable D1 `VersionConflict` and D2 deleted-elsewhere
   cases — destroyed the user's encrypted plaintext before the UI could
   offer a preservation choice. Device-test 3.7 confirmed: on a 409, the
   user's edited bytes were silently destroyed, forcing the user to lose
   work.

2. **The client carries a phantom `ConflictApiService` calling endpoints
   the server doesn't expose.** `docs/backend-api/10-conflict-resolution.md:3`
   declares the server has no resolve endpoints — resolution is purely
   client-local via the `overwrite` flag on `/uploads/initiate`. The three
   endpoints the client was calling (`POST /files/{id}/versions/resolve/
   keep-mine` / `keep-theirs` / `keep-both`) 404'd silently. The phantom
   was modeled against an early-spec draft that was simplified before
   ship.

## Decision

1. **Three client-local resolution paths**, all routed through
   `/uploads/initiate` (or no server call at all):

   - **Keep my edits** — `overwrite=true`, same fileName, decrypted-then-re-encrypted preserved temp. Server skips OCC and advances `currentVersionId` unconditionally on `/uploads/complete`.
   - **Save as new** — `overwrite=false`, new fileName (with `(recovered)` suffix), no `baseVersionId`, same preserved bytes. Creates a brand-new file alongside the server's current version.
   - **Discard / Use Server** — no server call, wipe local state. Used for both D1 "Use Server" (accept the server's current) and D2 "Discard" (file gone server-side, nothing to accept) — the repository action is semantically identical in both cases.

2. **No `ConflictApiService`.** Three endpoints (`/resolve/keep-mine`,
   `/resolve/keep-theirs`, `/resolve/keep-both`), five DTOs
   (`ResolveKeepMineRequest`, `ResolveKeepTheirsRequest`,
   `ResolveKeepBothRequest`, `ResolutionAcceptedDto`,
   `KeepBothCoordinationDto`), the `ResolveOutcome` envelope, and the
   `KeepBothTokenInvalid` `ConflictResolutionError` variant are all
   deleted from the client. The matching string resource
   `conflict_keep_both_token_invalid_snackbar` is also deleted (no code
   path can surface it anymore).

   The `keepBothToken` parameter on `UploadRepository.upload` is
   vestigial-pending-removal — kept for one merge cycle to minimise blast
   radius, scheduled for deletion in a follow-up.

3. **Recoverable upload errors preserve the temp.** Two error classes are
   recoverable from `/uploads/initiate`:

   - [`UploadError.VersionConflict`](../../composeApp/src/commonMain/kotlin/com/plcoding/foldio/upload/domain/UploadError.kt) — D1 EditEdit at initiate-stage 409.
   - [`UploadError.FileNotFound`](../../composeApp/src/commonMain/kotlin/com/plcoding/foldio/upload/domain/UploadError.kt) — D2 DeletedElsewhere at initiate-stage 404 against an UPDATE upload (`baseVersionId != null && keepBothToken == null`).

   All other errors wipe the temp (under `NonCancellable`). The recoverable
   set is curated — adding to it requires updating this ADR.

4. **`pending_uploads.status` is the contract.** Single source of truth
   for whether a row + temp pair is in-flight or quarantined.

   | Status | Worker behaviour | Cold-start sweep | Resolution UI |
   |---|---|---|---|
   | `IN_FLIGHT` | Resume normally | Re-enqueue | — |
   | `AWAITING_CONFLICT_RESOLUTION` | **Skip** (early-exit with `Result.success`) | **Skip** | Read row + temp; show D1 / D2 dialog |

   Room v11 → v12 migration adds the column with `DEFAULT 'IN_FLIGHT'` so
   every pre-existing row backfills to the normal state. See
   [`Migration_11_12.kt`](../../composeApp/src/commonMain/kotlin/com/plcoding/foldio/core/database/migrations/Migration_11_12.kt).

5. **`AWAITING_CONFLICT_RESOLUTION` is a terminal background state.** No
   timer, no automatic retry, no SSE-triggered reconcile flips it back to
   `IN_FLIGHT`. Owned by `ConflictRepository` at the moments listed
   below:

   | Transition | Where it happens | Why |
   |---|---|---|
   | (no row) → `AWAITING_…` | `UploadRepositoryImpl.persistConflictAwaitingRow` after `/initiate` 409 / 404 | New conflict at initiate-stage; no Worker ever ran for this row |
   | `IN_FLIGHT` → `AWAITING_…` | `UploadRepositoryImpl.finalize` on chunk-stage `VersionConflict` | 409 at `/uploads/complete`; row already existed, transition it |
   | `IN_FLIGHT` → `AWAITING_…` | `UploadRepositoryImpl.reinitiate` on recoverable failure | Re-initiate hit D1 / D2; flip + clear retry-loop |
   | `AWAITING_…` → (row deleted) | `ConflictRepositoryImpl.{keepMine|saveAsNew|discardLocal}` via `cancelPendingUploadFor` | User explicitly resolved; wipe row + temp |

   No other transition is permitted. A fresh upload for the same `fileId`
   while an old row is `AWAITING_…` gets a fresh `uploadId` + fresh temp;
   the old row stays quarantined. No silent merging.

6. **Worker / BGTask filter at every entry point.** Three call sites, all
   required (belt-and-braces):

   - Android `UploadWorker.doWork()` — first lookup → status check →
     `Result.success()` short-circuit.
   - iOS `UploadBGTaskHandler.handle()` — drain batch via
     `findAllByStatus(STATUS_IN_FLIGHT)`.
   - iOS BGTask reschedule path — same status filter in the
     `invokeOnCompletion` resubmit-if-remaining branch.

7. **`saveAsNew` reads the preserved temp ciphertext, not the base
   version.** Decryption uses the row's `wrappedDek` + current master key
   via `PreservedTempDecoder`; plaintext re-uploaded under a fresh DEK via
   the regular `/uploads/initiate` path. This fixes a latent semantic bug
   in the pre-ADR-025 implementation, which called
   `FileContentResolver.loadPlaintext(fileId, baseVersionId)` and uploaded
   the **base** version (already-superseded) instead of the user's
   edits.

8. **TTL.** Conflict-awaiting rows inherit a 30-day `expiresAt` default
   from `persistConflictAwaitingRow`. A cold-start sweep — separate from
   the IN_FLIGHT re-enqueue sweep — should delete rows whose `expiresAt`
   has passed AND whose `status = AWAITING_CONFLICT_RESOLUTION`. **The
   temp file goes with the row.** Implementation of the sweep itself is
   tracked as a follow-up.

## Consequences

- **Pro** — user's plaintext is never destroyed by the system for a
  recoverable conflict.
- **Pro** — ~400 lines of phantom client API code deleted.
- **Pro** — D1 and D2 share one `saveAsNew` + one `discardLocal`.
- **Pro** — `canResolveAsMine` UX gate from fix-1j is no longer
  necessary (any preserved temp can be re-uploaded as Mine).
- **Con** — disk usage grows by the size of unresolved conflicted
  ciphertext blobs. Bounded by the 30-day TTL + conflicts being rare.
- **Con** — Room migration v11 → v12 must succeed on every existing
  install. Single `ALTER TABLE … ADD COLUMN` with a non-null DEFAULT —
  safest shape. The schema JSON file ensures Room's startup verification
  matches.
- **Con** — Phase A.2 wraps `persistConflictAwaitingRow` in
  `applicationScope.async{…}.await()` to make the persist survive a
  Worker cancellation racing with the caller's `Result.Failure` return.
  The caller still awaits, so the dialog opens AFTER the row is
  committed. Adds an explicit `applicationScope` constructor parameter on
  `UploadRepositoryImpl`.

## Cross-references

- [ADR-013](013-persistent-temp-cipher-store.md) — persistent temp store
  (file-backed on both platforms). ADR-025 builds on that contract —
  AWAITING rows continue to point at the same `filesDir/upload_temp_cipher/`
  blobs that the encrypt pass produced.
- [ADR-020](020-external-edit-saf.md) — External Edit + SAF Save As. The
  Save As New rename helper (`{stem} (recovered).{ext}`) is reused from
  fix-1h's `versionedDisplayName` pattern.
- [ADR-023](023-per-version-dek-envelope.md) — per-version DEK envelope
  is the key material on `pending_uploads.wrappedDek`. The Keep Mine /
  Save As New paths unwrap it under the master key to decrypt the
  preserved temp blob.
- `docs/backend-api/04-upload-flow.md:101` — server contract for the
  `overwrite` flag on `/uploads/initiate`.
- `docs/backend-api/10-conflict-resolution.md` — source-of-truth note
  that resolution is client-local; there are no dedicated resolve
  endpoints.
