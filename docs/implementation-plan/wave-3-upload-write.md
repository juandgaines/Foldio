# Wave 3 -- Upload/Download + Write Ops + Camera (Specs 003, 002W, 010)

**Goal:** Chunked upload (resumable, background), download for offline, CRUD on files/folders, batch ops, in-app camera.
**Blocks:** Wave 4 (upload creates versions; conflict detected at upload-complete)
**Steps:** 8 code + 1 review
**Complexity:** XL (upload is the hardest single feature)

---

## Step 3.1 -- Upload Domain & API Service

**Agents:** spec-analyzer (checklist), shared-dev (code)
**Scope:** `upload/domain/`, `upload/data/` (API only)

**Deliverables:**
- Acceptance checklist AC-003-xxx (cross-ref AC-014, AC-015)
- `UploadSession` model (id, fileId, fileName, totalChunks, completedChunks, status, chunkSize)
- `UploadManager` interface (initiate, uploadChunk, complete, cancel, getStatus, resumeFromCheckpoint)
- `DownloadManager` interface (downloadToCache, getCachedFile, evictCache)
- `UploadApiService` -- Ktor: initiate, PUT chunk, status, complete, cancel
- DTOs + mappers

**API:** `POST /uploads/initiate`, `PUT /uploads/{id}/chunks/{idx}`, `GET /uploads/{id}/status`, `POST /uploads/{id}/complete`, `DELETE /uploads/{id}`, `GET /items/{id}/download`

---

## Step 3.2 -- Upload State Machine & Encrypted Cache

**Agents:** shared-dev
**Scope:** `upload/data/` (repository + Room persistence)
**Depends on:** Step 3.1, Step 0.3 (encryption), Step 0.4 (NetworkObserver)

**Deliverables:**
- `UploadSessionEntity` Room entity (persists upload state for resume across app kill)
- `UploadManagerImpl` -- resume state machine:
  ```
  pending -> uploading -> paused (wifi-gate / storage-full) -> completing -> done/failed
  ```
  - `paused` has two sub-reasons: `PausedWifiRequired` and `PausedStorageFull`
  - Storage-full: upload pauses immediately, session preserved, user can resume after freeing space
- Resume from last confirmed chunk after connectivity loss
- Session expiry detection (24h TTL) -> auto-reinitiate with new session
- Max retries exhausted -> clear error state for manual retry
- `DownloadManagerImpl` -- download file bytes, encrypt via CryptoProvider, store in app-private cache
- Wi-Fi gate: reads DataStore preference, pauses mid-upload on mobile data switch

---

## Step 3.3 -- Background Upload Workers

**Agents:** android-dev, ios-dev
**Scope:** platform actuals for background task execution
**Depends on:** Step 3.2
**Parallel:** android-dev and ios-dev work simultaneously

**Deliverables:**
- Android: `UploadWorker` (CoroutineWorker), `ForegroundInfo` with progress notification, constraints (NetworkType.CONNECTED, battery), `FilePickerContract`
- iOS: `BGProcessingTask` registration, URLSession background upload config, UNUserNotificationCenter progress, PHPickerViewController
- Both: survive app kill + device restart, resume from checkpoint

**Key Risk:** iOS URLSession background upload has fundamentally different lifecycle from Android WorkManager.

---

## Step 3.4 -- Upload & Download UI

**Agents:** designer (Figma), presentation-dev (code)
**Scope:** `upload/presentation/`
**Depends on:** Step 3.2
**Parallel with:** Step 3.3

**Deliverables:**
- Design cache: `docs/design-cache/upload-download.md`
- `UploadProgressSheet` -- active uploads with per-file progress bars, cancel button
- `DownloadProgressIndicator` -- inline indicator on file items being downloaded
- Wi-Fi gate banner -- "Upload paused: Wi-Fi required" with settings link
- Storage full warning dialog -- "Not enough space" with clear cache option
- File source picker (gallery, file picker, camera entry point)

---

## Step 3.5 -- File Write Operations (CRUD)

**Agents:** shared-dev, presentation-dev
**Scope:** `filemanagement/` (extending read-only from Wave 2)
**Depends on:** Step 2.3 (FileRepository base), Step 3.1 (upload state check)
**Parallel with:** Steps 3.3-3.4

**Deliverables:**
- `FileRepository` extension: createFolder, renameItem, moveItem, deleteItem
- `ItemsApiService` extension: `POST /items`, `PATCH /items/{id}`, `DELETE /items/{id}`
- `CreateFolderDialog` -- name input, validation (no duplicate names)
- `RenameDialog` -- prefilled name, validation
- `MovePickerScreen` -- folder tree picker, confirm destination
- `DeleteConfirmationDialog` -- warning text, confirm/cancel
- 409 `ACTIVE_UPLOAD` handling on delete -> show "file is uploading" message
- **File share/export:** `expect/actual ShareHandler` -- Android: `ACTION_SEND` + `Intent.createChooser`, iOS: `UIActivityViewController`. Entry point from file context menu / long-press action.

---

## Step 3.6 -- Batch Operations

**Agents:** shared-dev, presentation-dev
**Scope:** `filemanagement/` batch extension
**Depends on:** Step 3.5 (single CRUD), Step 2.1 (SSE for async progress)

**Deliverables:**
- Multi-select mode in FileBrowserScreen (long-press to enter, checkboxes)
- `POST /items/batch-delete-async` (always async)
- `POST /items/batch-move-async` (always async)
- `BatchProgressSheet` -- async operation progress via SSE events
- Batch operation polling: `GET /items/batch-delete-async/{operationId}`

---

## Step 3.7 -- Camera Capture

**Agents:** spec-analyzer, designer (Figma), android-dev, ios-dev, presentation-dev
**Scope:** `camera/` feature
**Depends on:** Step 3.1 (upload flow)
**Parallel:** android-dev and ios-dev work on platform camera simultaneously

**Deliverables:**
- Acceptance checklist AC-010-xxx
- Design cache: `docs/design-cache/camera.md`
- `expect/actual CameraCapture` -- in-app camera (NOT system camera app)
- Android `actual`: CameraX (photo + video capture)
- iOS `actual`: AVFoundation / AVCaptureSession
- `CameraScreen` -- viewfinder, capture button, photo/video toggle
- Permission handling: denied -> disable entry + explanation + settings link
- Permission granted in settings -> re-enable on return
- Captured output -> feed directly into upload flow

---

## Step 3.R -- Wave 3 Review

**Agents:** code-reviewer, acceptance-verifier

**Checklist:**
- [ ] Upload survives app kill and device restart (WorkManager / BGTaskScheduler)
- [ ] Resume from last confirmed chunk (not from beginning)
- [ ] Wi-Fi gate pauses mid-upload on mobile data switch
- [ ] Encrypted cached bytes (CryptoProvider used on download)
- [ ] Session expiry (24h) -> auto-reinitiate
- [ ] Max retries -> clear error + manual retry from checkpoint
- [ ] No main-thread blocking during upload
- [ ] Batch delete blocked for items with active uploads (409)
- [ ] Camera: in-app (not system app), permission handling correct
- [ ] AC-003-xxx, AC-010-xxx, AC-002-xxx (write path) full mapping
