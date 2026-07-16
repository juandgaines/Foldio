# ADR-035: iOS background upload/download via background `URLSession` (not BGTaskScheduler + in-process Ktor)

**Status:** Accepted
**Specs:** 003 (Upload & Download), 008 (Offline Access), 014 (Reliability)
**Date:** 2026-07-14
**Supersedes on iOS:** the transfer-execution half of ADR-013/ADR-014 (BGTaskScheduler + in-process Ktor for upload/download). The persistent temp-cipher store (ADR-013) and the pill concept (ADR-014) are retained/adapted, not the byte-transfer mechanism.

## Context

Android moves upload/download bytes with WorkManager Workers (foreground service + ongoing notification), which start immediately, continue while the app is backgrounded, survive process death, and re-run after reboot. The iOS side had been built with `BGTaskScheduler` (`BGProcessingTaskRequest` / `BGContinuedProcessingTaskRequest`) whose handler ran an **in-process Ktor** transfer. On a real device this produced two user-visible failures:

1. **Transfers did not start immediately.** `submitTaskRequest` only *queues* work for the OS to run opportunistically — it does not move bytes. iOS defers the window arbitrarily (often only while charging/overnight), so "Available offline" sat in `QUEUED` indefinitely.
2. **Transfers paused/died when backgrounded.** In-process Ktor is frozen when the app suspends; `BGTaskScheduler` is a *scheduler for your code*, not a transfer engine, so nothing carried the bytes while suspended.

The only iOS mechanism that transfers bytes **out-of-process** — surviving app suspension and system termination — is a **background `URLSession`** (`URLSessionConfiguration.background(withIdentifier:)`), handed to the `nsurlsessiond` daemon. This pattern already shipped in the `externaledit` Files-export feature (`IosExportUrlSession`) but had not been applied to upload/download.

## Decision

Move the upload and download **byte transfer** onto a shared background-`URLSession` foundation (`IosTransferSession` base extracted from `IosExportUrlSession`), and demote `BGTaskScheduler` to what it is actually for (opportunistic wakes + periodic reconcile).

- **Download** = a single background `downloadTask` per file (bare presigned S3 URL, no auth headers). `nsurlsessiond` carries the whole file. Interruption recovery via `NSURLSessionDownloadTaskResumeData` (offset resume).
- **Upload** = one `uploadTask(with:fromFile:)` **per chunk** (never `Data`/stream — those fail after suspension and can crash `nsurlsessiond` with `-997`). Chunks are strictly ordered (server `409 WRONG_CHUNK_INDEX`), so the app enqueues chunk N+1 only after chunk N's delegate reports 2xx. Auth headers (`Bearer`/`x-api-key`/`X-Chunk-Checksum`) are injected via a swappable `ChunkRequestFactory` seam (so a future presigned-per-chunk-URL backend deletes the shim).
- **Foreground-initiated start**: the task is enqueued while the app is foreground, so the rate-limiter delay is 0 and `isDiscretionary` is honored → it starts now, then `nsurlsessiond` continues it.
- `BGTaskScheduler` retains: silent periodic reconcile/refresh drains, and re-enqueue nets. The `BGContinuedProcessingTask` becomes a **progress-pill observer** (reflects the URLSession transfer's progress into the system pill; does NOT move bytes — moving bytes there double-PUTs and 409s).

### Non-obvious requirements this surfaced (the load-bearing bits)

- **DI must initialize on background relaunch.** iOS relaunches the app *into the background* (no SwiftUI scene) to deliver `handleEventsForBackgroundURLSession`. Koin was started only from the Compose scene (`MainViewController`), so a background relaunch had no graph → the completion bridge early-returned → the finished transfer was never promoted/notified until the user next foregrounded. **Fix: start Koin in `AppDelegate.application(_:didFinishLaunchingWithOptions:)`** (runs on every launch, including background), idempotently. This is the single most important correctness fix in the migration.
- **Single-flight per upload.** `resumeUploads()` fires on every foreground; without a per-`uploadId` guard it starts a *second* concurrent enqueue chain while the delegate-driven chain is still running → every chunk uploaded twice → `409`s. One chain per upload; `resumeUploads` is a no-op if a chain is already active in-process; a cold relaunch (no in-memory chain) starts exactly one from the durable cursor.
- **Upload background-continuation needs a handoff assertion.** Between chunk N completing and N+1 being handed to `nsurlsessiond`, the completion handler can let iOS re-suspend the app. A `UIApplication.beginBackgroundTask` assertion around the handoff (and deferring `finishEvents()` until N+1 is resumed) keeps the chain alive chunk-to-chunk while backgrounded.

## Platform limits (documented so they are not re-litigated)

These are iOS platform behaviors, not bugs, and **no API/entitlement/trick changes them**:

- **User force-quit** (swipe the app away in the app switcher) → iOS **cancels** all background transfers and will **not** relaunch the app. Android's WorkManager survives force-stop; iOS does not. Best achievable: the durable cursor survives, and the transfer resumes when the user next opens the app.
- **Reboot** → iOS background `URLSession` does **not** survive a device reboot. WorkManager reschedules on boot; iOS has no equivalent.
- **Live progress while suspended** → iOS does **not** deliver `didWriteData`/`didSendBodyData` to a suspended app, so a download's in-app progress bar *freezes* while suspended even though the transfer continues. There is no foreground-service-style ongoing UI.
- **`BGContinuedProcessingTask` pill** → runs on iOS 26 but the prominent Dynamic-Island pill requires a Dynamic-Island device (iPhone 14 Pro+). On notch devices (e.g. iPhone 13) the presentation is a limited/buggy in-app banner. It is treated as best-effort, not a success metric.
- **Notifications have no progress bar.** `UNUserNotificationCenter` has no `setProgress` equivalent; the compensation is a text notification ("Uploading <name> · N%") posted on the **foreground→background transition** (progress callbacks don't fire while suspended, so posting only from callbacks never delivers) and updated silently in place. Text matches the Android worker strings verbatim.

## Consequences

- iOS now homologates Android's practical behavior for the common cases: starts immediately, continues on background/lock, survives system-kill + relaunches to finish, resumes from cursor after reopen, no duplicate chunks, Android-parity notifications.
- Two genuine gaps remain vs Android — **force-quit survival** and **reboot survival** — which are structurally impossible on iOS and should be communicated to product, not chased.
- `commonMain` is untouched; the iOS engines call `internal` commonMain APIs directly (as `IosExportEngine` does). Android's WorkManager path (`DownloadWorker`/`UploadWorker`, in-process Ktor via `DownloadRepositoryImpl.resumeDownload`) is unchanged.
- The `ChunkRequestFactory` seam keeps a presigned-per-chunk-URL backend change a one-line DI swap that deletes the auth shim entirely — recommended future backend work.

## Verification

Device-verified on a physical iPhone 13 / iOS 26.5.2 (simulator cannot test any of this — background `URLSession`/`BGTaskScheduler` are non-functional there). `[FoldioBG]` NSLog markers instrument the background-launch → Koin-ready → session-rebuilt → finalize → notify path for on-device diagnosis.
