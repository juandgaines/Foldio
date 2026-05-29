# Issue #178 — restore-then-edit race triage

## Symptom
Create file → external edit → v2 → restore v1 (mints v3) → tap Edit → editor opens then immediately reports "file not found".

## What that means in code

`FoldioDocumentsProvider.openDocument` is the single throw site:

```kotlin
val temp = runBlocking { coordinator.decryptToTemp(documentId) }
    ?: throw java.io.FileNotFoundException("cannot open $documentId for edit")
```

So `ExternalEditCoordinator.decryptToTemp(docId)` is returning `null`. The three paths to `null`:

1. `cachedItem(docId) == null` — would need the row to be gone; restore doesn't delete the row.
2. `item.currentVersionId == null` — the row exists but its current-pointer is missing.
3. `resolvePlaintext(docId, versionId) == null` — cache miss + `loadPlaintext` failure, OR cache hit + non-VAULT_LOCKED `DecryptionException`.

## The race the issue describes

#178's framing — "doesn't account for a `versionId` swap" — points at the open-time `versionId` reflecting a *stale* `currentVersionId` because the restore-driven Room upsert in `FileRepository.refreshItem(fileId)` has not yet won the visibility race against the Edit tap. Concretely:

1. Step 2 (external edit → v2) leaves a `downloads` row keyed on `(fileId, v2)`.
2. Step 3 (restore v1) — `VersionRepositoryImpl.restoreVersion`:
   - POST `/restore` returns `{ newVersionId: v3 }`.
   - `refreshVersions(fileId)` runs (replaces the versions list in Room).
   - `runCatching { fileRepository.refreshItem(fileId) }` runs — this is the line the issue body calls "fire-and-forget", but on the current HEAD `runCatching` is wrapping a `suspend` call so it IS awaited. Room's `items` row is upserted with `currentVersionId = v3` before `restoreVersion` returns Success.
   - Returns `Result.Success(Unit)` → VM dispatches the success snackbar.
3. Step 4 (tap Edit) — `FileBrowserViewModel.onEditClick(item)`:
   - Reads `versionId = item.currentVersionId`. The Item snapshot here comes from the VM's pagedItems flow, which is wired to a Paging 3 source on top of Room. **Paging 3's emissions are asynchronous w.r.t. the Room upsert** — there's a real window where the VM still holds the pre-restore Item snapshot (`currentVersionId = v2`) at the moment of click. The snackbar from step 2 has already rendered before this snapshot is refreshed.
   - `isDownloaded(item.id)` returns `true` (the v2-keyed downloads row is COMPLETED).
   - `externalEditor.edit(fileId, versionId = <whatever the VM snapshot was>, ...)`.
4. SAF → `FoldioDocumentsProvider.openDocument` → `ExternalEditCoordinator.decryptToTemp(fileId)`:
   - `cachedItem(docId)` reads Room. By the time openDocument runs (binder thread, after the editor app launch round-trip), Room MAY be either v2 (still pre-upsert visible from a stale read replica) or v3 (upsert landed).
   - **If Room is still v2:** decrypts the cached v2 envelope. Edit "works", but the user has just edited the wrong content (the pre-restore version), not the just-restored v3.
   - **If Room is v3:** cache miss on `(docId, v3)` → falls back to `loadPlaintext(docId, v3)`. On the bug's repro this fails, surfacing as `null` → `FileNotFoundException`. Most likely cause: the just-minted v3 row isn't ready to serve a download URL in the window between SSE arrival and the tap (server-side eventual consistency on the version row vs. the items row).

The user sees "file not found" on the v3 branch. The unobserved silent-corruption case (v2 branch) is arguably worse but is invisible without the explicit symptom.

The fix needs to: **deterministically force `decryptToTemp` to operate on the absolutely-current `versionId` server-side**, NOT a snapshot the VM happened to hold at click time, AND NOT a Room read whose timing is left to chance.

## Picked fix shape

**Make `ExternalEditCoordinator.cachedItem(docId)` (the metadata read every `decryptToTemp` already routes through) refresh the item against the server BEFORE the open-time `versionId` is read** — not just on cache miss (today's #14 defence), but on every edit-open path.

Implementation:

- Split the existing `cachedItem(docId)` into two: keep the existing rename-race defence for the `queryDocument` metadata path (unchanged — query is cheap and runs constantly), and add a new `freshItemForOpen(docId)` that ALWAYS calls `fileRepository.refreshItem(docId)` first and falls back to the cached row only on refresh failure.
- Use `freshItemForOpen` exclusively in `decryptToTemp` (the open path). `queryDocument` stays on the cheap `cachedItem`.

Why this is the right shape:

- **Fixes the data race at its source.** The race is "Edit-tap sees stale `currentVersionId`"; forcing a server refresh at open-time makes the open authoritative.
- **Single-file, in-scope change.** Lives entirely in `ExternalEditCoordinator.kt`. No new commonMain `expect`, no `DownloadRepository` interface widening, no SSE wiring change, no Room migration.
- **No iOS parity gap.** External-Edit is Android-only (#153); the change touches only `androidMain`.
- **One extra network call per edit-open** (a `GET /content-items/{fileId}`) — bounded, predictable, and only on the user-initiated edit-open path. Metadata queries are unaffected.
- **Side-effect: catches the v2-silent-corruption case too.** Even if the v3 download-url fetch DOES succeed on the timing race, the open-time refresh guarantees we never open against a stale `currentVersionId`.

Rejected alternatives:

- **`expect fun invalidateExternalEditCache(fileId)`** (parent suggestion): `ExternalEditCoordinator` has no per-doc Item cache today — `cachedItem` is a method, not a `Map`. The only stale state is `pinnedVersionIds`, which is overwritten on the next `decryptToTemp` and is irrelevant to the FileNotFoundException symptom. Adding an `expect`+`actual` no-op-on-iOS hook to invalidate something that isn't cached would be theatre.
- **Make `restoreVersion` await `refreshItem` and return only after Room is upserted**: it ALREADY does — `runCatching { … }` on a `suspend` call is synchronous. The user's read of "fire-and-forget" in the issue body is incorrect for current HEAD.
- **Invalidate the downloads row + cache on restore**: would touch `DownloadRepository` (cross-feature scope expansion); also wouldn't help the case where the user re-edits AFTER a sibling tab triggered the restore (no client-side invalidation hook on the receiving tab).
- **Adding versionId to the SAF URI**: SAF document URIs are stable identifiers for an entity; encoding versionId in the URI would break the editor's view of the document across versions and bloat ACTION_EDIT grant management.

## Regression test

`ExternalEditCoordinatorRestoreRaceTest` (commonTest is not available since `ExternalEditCoordinator` is androidMain — test goes under `androidDeviceTest`, alongside `ExternalEditInstrumentedTest`). The test:

1. Seeds `FakeFileRepository` cache with Item(currentVersionId = "v-2") + an envelope at `(docId, "v-2")` in the cache store.
2. Sets the fake's `refreshItem` behaviour to upsert Item(currentVersionId = "v-3") when called (simulating a restore mid-flight on the server).
3. Calls `coordinator.decryptToTemp(docId)`.
4. Asserts the decrypt that happened resolved against `v-3`, not `v-2` — proves the open-time refresh ran. (Without the fix, the test pins against `v-2`.)
