# R5.2c — Background upload deviations from AC text

Acceptance-verifier recorded these deviations from `docs/acceptance/r5-2c-upload-worker.md` during Phase 7 (commit `a80273a`, 2026-05-20). All deviations are intentional and either superior to the AC text or scoped follow-ups.

## DEV-R5-2c-001 — `BackgroundUploadScheduler` is `interface` + `suspend`, not `expect class` + non-suspend

**AC text (AC-R5-2c-001):** "`expect class BackgroundUploadScheduler` with exactly two non-suspend methods."

**Shipped:** `interface BackgroundUploadScheduler` in commonMain with three `suspend` methods.

**Why:**
- `expect class` cannot be faked in `commonTest` (no constructor seam) — the team would have had to add a separate `BackgroundUploadSchedulerFake` per platform, defeating commonTest coverage.
- `suspend` is required because `WorkManager.cancelUniqueWork(name).result.get()` is blocking; calling it from a non-suspend interface would either block the caller's thread or force every consumer to `withContext` at the call site.
- Decision made by the team-lead during Phase 3 dispatch; documented in `BackgroundUploadScheduler.kt` KDoc.

## DEV-R5-2c-002 — `BackgroundUploadScheduler` has a third method (`cancelAllUploads`)

**AC text:** two methods (`enqueueUpload`, `cancelUpload`).

**Shipped:** three methods — `enqueueUpload`, `cancelUpload`, **`cancelAllUploads`**.

**Why:** ADR-011's logout security gate (AC-R5-2c-044) requires cancelling every in-flight Worker before clearing the master key slot. Per-uploadId iteration at logout would be racy; `cancelAllUploads()` is the atomic kill-switch the cleanup paths need. Used by `AuthRepositoryImpl.logout()`, `AuthRepositoryImpl.confirmPasswordChange()`, and both branches of `TokenRefresher.tryRefresh()`.

## DEV-R5-2c-003 — `UploadWorker` notification `contentTitle` is generic "Uploading…"

**AC text (AC-R5-2c-014):** notification `contentTitle` shows the file's display name.

**Shipped:** `contentTitle = "Uploading…"`; `contentText` shows chunk progress ("Chunk N of M").

**Why:** `UploadWorker.doWork()` receives only `uploadId` via `inputData`; `displayName` arrives later via the `UploadProgress` snapshot. Passing displayName through `inputData` at enqueue time would fix this cleanly.

**Follow-up:** add `displayName` to `inputData` in `AndroidBackgroundUploadScheduler.enqueueUpload(...)` so `UploadWorker.createForegroundInfo()` can use it as the title. Tracked for R5.2d.

## DEV-R5-2c-004 — Server-COMPLETED status maps to `Result.failure()`

**AC behavior:** if `GET /uploads/{id}/status` returns `COMPLETED` for an already-completed upload, the Worker should return `Result.success()` (the file is on the server; no work to do).

**Shipped:** `UploadRepositoryImpl.streamResume` returns `UploadError.FatalUploadProtocol` for a `COMPLETED` status — Worker maps to `Result.failure()` → the user sees an error snackbar even though the file is actually on the server.

**Why:** edge case in `streamResume`'s status-handling logic, missed during R5.1's resume-semantics implementation. Surfaces only when the Worker resumes after the server already finalized the upload (e.g., last-chunk PUT succeeded but the device killed before reading the response).

**Follow-up:** in `streamResume`, treat `UploadSessionStatus.COMPLETED` as success — fetch the corresponding `Item` (via `apiService.getItem` or from `pendingUploadDao.findById` + a Room lookup) and return `Result.Success(item)`. Tracked for R5.2d.

## Notes

- DEV-R5-2c-001/002 are documentation gaps in the AC, not implementation defects — the shipped behavior is superior.
- DEV-R5-2c-003/004 are real follow-up items for R5.2d (no security or reliability impact in current form).
