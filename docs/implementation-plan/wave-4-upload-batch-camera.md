# Wave 4 -- Upload/Download + Batch Ops + Camera (Specs 003, 002-batch, 010)

> **⚠️ Superseded (2026-05-11)** by **R5** in `replan-2026-05-07.md` (per-chunk AES-256-GCM, `/uploads/initiate` rewrite with `plaintextSize`/`chunkSize`/`chunkCount`/`expectedCiphertextSha256`, `keepBothToken` plumbing, decrypt-on-download, `GET /operations`). Kept as historical record only.

**Goal:** Chunked upload (resumable, background), download for offline, batch delete/move, file share/export, in-app camera.
**Blocks:** Wave 5 (upload creates versions; conflict detected at upload-complete)
**Steps:** 7 code + 1 review
**Complexity:** XL (upload is the hardest single feature)

---

## Step 4.1 -- Upload Domain & API Service

**Agents:** spec-analyzer (checklist), shared-dev (code)
**Scope:** `upload/domain/`, `upload/data/` (API only)
**Depends on:** Step 2.1 (FileRepository)
**Size:** M (~500 lines)

**Deliverables:**
- Acceptance checklist AC-003-xxx (cross-ref AC-014, AC-015)
- `UploadSession` model (id, fileId, fileName, totalChunks, completedChunks, status, chunkSize)
- `UploadManager` interface (initiate, uploadChunk, complete, cancel, getStatus, resumeFromCheckpoint)
- `DownloadManager` interface (downloadToCache, getCachedFile, evictCache)
- `UploadApiService` -- Ktor: initiate, PUT chunk, status, complete, cancel
- DTOs + mappers

**API:** `POST /uploads/initiate`, `PUT /uploads/{id}/chunks/{idx}`, `GET /uploads/{id}/status`, `POST /uploads/{id}/complete`, `DELETE /uploads/{id}`, `GET /items/{id}/download`

---

## Step 4.2 -- Upload State Machine & Encrypted Cache

**Agents:** shared-dev
**Scope:** `upload/data/` (repository + Room persistence)
**Depends on:** Step 4.1, Step 0.3 (encryption), Step 0.4 (NetworkObserver)
**Size:** L (~700 lines)

**Deliverables:**
- `UploadSessionEntity` Room entity (persists upload state for resume across app kill)
- `UploadManagerImpl` -- resume state machine:
  ```
  pending -> uploading -> paused (wifi-gate / storage-full) -> completing -> done/failed
  ```
  - `paused` has two sub-reasons: `PausedWifiRequired` and `PausedStorageFull`
  - Storage-full: upload pauses immediately, session preserved, user can resume after freeing space
- Resume from last confirmed chunk after connectivity loss
- Session expiry detection (24h TTL) → auto-reinitiate with new session
- Max retries exhausted → clear error state for manual retry
- `DownloadManagerImpl` -- download file bytes, encrypt via CryptoProvider, store in app-private cache
- Wi-Fi gate: reads DataStore preference, pauses mid-upload on mobile data switch

---

## Step 4.3 -- Background Upload Workers

**Agents:** android-dev, ios-dev
**Scope:** platform actuals for background task execution
**Depends on:** Step 4.2
**Parallel:** android-dev and ios-dev work simultaneously
**Size:** L (~500 lines total, ~250 per platform)

**Deliverables:**
- Android: `UploadWorker` (CoroutineWorker), `ForegroundInfo` with progress notification, constraints (NetworkType.CONNECTED, battery), `FilePickerContract`
- iOS: `BGProcessingTask` registration, URLSession background upload config, UNUserNotificationCenter progress, PHPickerViewController
- Both: survive app kill + device restart, resume from checkpoint

**Key Risk:** iOS URLSession background upload has fundamentally different lifecycle from Android WorkManager.

---

## Step 4.4 -- Upload & Download UI

**Agents:** designer (Figma), presentation-dev (code)
**Scope:** `upload/presentation/`
**Depends on:** Step 4.2
**Parallel with:** Step 4.3
**Size:** M (~500 lines)

**Deliverables:**
- Design cache: `docs/design-cache/upload-download.md`
- `UploadProgressSheet` -- active uploads with per-file progress bars, cancel button
- `DownloadProgressIndicator` -- inline indicator on file items being downloaded
- Wi-Fi gate banner -- "Upload paused: Wi-Fi required" with settings link
- Storage full warning dialog -- "Not enough space" with clear cache option
- File source picker (gallery, file picker, camera entry point)
- Wire upload FAB entry into `FileBrowserScreen` (extends the FAB from Wave 2 with "Upload file" option)

**Human verification after this step (combined with 4.1-4.3):**
- Tap FAB → "Upload file" → pick from gallery → upload starts → progress bar visible
- Cancel an in-progress upload → upload stops
- Upload completes → file appears in file browser
- Kill app mid-upload → reopen → upload resumes from last chunk
- Switch to mobile data (Wi-Fi-only enabled) → upload pauses → switch back → resumes
- Tap a file → download → progress indicator → file cached

---

## Step 4.5 -- Batch Operations

**Agents:** shared-dev, presentation-dev
**Scope:** `filemanagement/presentation/browser/` (multi-select mode), `filemanagement/data/` (batch API)
**Depends on:** Wave 2 CRUD (2.1-2.3), Step 3.1 (SSE for async progress)
**Size:** S (~400 lines)

**Deliverables:**
- Multi-select mode in `FileBrowserScreen` (long-press to enter, checkboxes, top bar action bar)
- `ItemsApiService` extension:
  - `POST /items/batch-delete-async { itemIds }` → 202 `{ operationId }`
  - `POST /items/batch-move-async { itemIds, targetParentId }` → 202 `{ operationId }`
  - `GET /items/batch-delete-async/{operationId}` (polling fallback)
  - `GET /items/batch-move-async/{operationId}` (polling fallback)
- `BatchProgressSheet` -- async operation progress via SSE events (OPERATION_PROGRESS, OPERATION_COMPLETED, OPERATION_FAILED)
- Fallback polling if SSE misses events (5-min retention window)

**Human verification after this step:**
- Long-press a file → enter multi-select → select 3+ items
- Tap delete → confirmation → items disappear, progress shown
- Select items → move → pick target folder → items move, progress shown
- Try batch-deleting items including one with active upload → appropriate error

---

## Step 4.6 -- Share / Export

**Agents:** android-dev, ios-dev, presentation-dev
**Scope:** `filemanagement/presentation/` (UI entry), platform actuals
**Depends on:** Step 4.2 (DownloadManager — need cached file to share)
**Parallel with:** Step 4.5
**Size:** S (~200 lines)

**Deliverables:**
- `expect/actual ShareHandler`:
  - Android: `ACTION_SEND` + `Intent.createChooser`
  - iOS: `UIActivityViewController`
- Context menu entry: "Share" on file items (not folders)
- Flow: tap share → download if not cached → open OS share sheet
- Disable share action when offline

**Human verification after this step:**
- Long-press a file → "Share" → OS share sheet opens → send to another app
- File opens correctly in receiving app
- Try sharing while offline → action disabled

---

## Step 4.7 -- Camera Capture

**Agents:** spec-analyzer, designer (Figma), android-dev, ios-dev, presentation-dev
**Scope:** `camera/` feature
**Depends on:** Step 4.1 (upload flow)
**Parallel:** android-dev and ios-dev work on platform camera simultaneously
**Size:** M (~600 lines)

**Deliverables:**
- Acceptance checklist AC-010-xxx
- Design cache: `docs/design-cache/camera.md`
- `expect/actual CameraCapture` -- in-app camera (NOT system camera app)
- Android `actual`: CameraX (photo + video capture)
- iOS `actual`: AVFoundation / AVCaptureSession
- `CameraScreen` -- viewfinder, capture button, photo/video toggle
- Permission handling: denied → disable entry + explanation + settings link
- Permission granted in settings → re-enable on return
- Captured output → feed directly into upload flow

**Human verification after this step:**
- FAB → "Take Photo" → camera opens (in-app, not system camera)
- Take photo → preview → confirm → uploads to current folder
- Deny camera permission → camera entry disabled with explanation
- Grant permission in settings → return to app → camera available again

---

## Step 4.R -- Wave 4 Review

**Agents:** code-reviewer, acceptance-verifier

**Architecture & code checklist:**
- [ ] Upload survives app kill and device restart (WorkManager / BGTaskScheduler)
- [ ] Resume from last confirmed chunk (not from beginning)
- [ ] Wi-Fi gate pauses mid-upload on mobile data switch
- [ ] Encrypted cached bytes (CryptoProvider used on download)
- [ ] Session expiry (24h) → auto-reinitiate
- [ ] Max retries → clear error + manual retry from checkpoint
- [ ] No main-thread blocking during upload
- [ ] Batch ops: async only, progress via SSE, polling fallback
- [ ] Batch delete blocked for items with active uploads (409 from server)
- [ ] Share: download → share sheet → correct MIME type
- [ ] Camera: in-app (not system app), permission handling correct
- [ ] AC-003-xxx, AC-010-xxx, AC-002-xxx (batch + share) full mapping

**Human verification checklist (ordered test script):**

> Requires actual device for camera tests. Two devices for SSE upload progress.

1. **Upload a file** — FAB → Upload → pick file → progress bar → file appears in browser
2. **Upload resume** — Start large upload → kill app → reopen → resumes from last chunk
3. **Wi-Fi gate** — Enable Wi-Fi-only → switch to mobile data → upload pauses → Wi-Fi → resumes
4. **Download** — Tap a file → download indicator → file cached
5. **Batch delete** — Multi-select 3 files → delete → progress → all removed
6. **Batch move** — Multi-select → move to folder → progress → items relocated
7. **Batch + active upload** — Start upload → try batch-delete that file → error shown
8. **Share** — Long-press file → Share → OS sheet → opens in another app correctly
9. **Share offline** — Disconnect → share action disabled
10. **Camera photo** — FAB → Camera → take photo → uploads to current folder
11. **Camera video** — Switch to video → record → uploads
12. **Camera permissions** — Deny → entry disabled with explanation → grant in settings → works
13. **Cross-device upload** — Upload on device A → progress visible on device B via SSE → file appears
