# Wave 4 -- Versioning + Conflict Resolution + Preview (Specs 005, 007, 004)

**Goal:** Version history browsing, conflict resolution on upload, file preview for images/PDF/video/audio.
**Steps:** 7 code + 1 review

---

## Step 4.1 -- Version Domain & API

**Agents:** spec-analyzer (checklist), shared-dev (code)
**Scope:** `versioning/domain/`, `versioning/data/`
**Parallel with:** Step 4.5

**Deliverables:**
- Acceptance checklist AC-005-xxx
- `Version` domain model (id, contentItemId, versionNumber, size, createdAt, deviceName, isPinned, isCurrent)
- `VersionRepository` interface (getVersions, restore, pin, unpin, delete, cleanup, fork)
- `VersionApiService` -- Ktor calls to 7 version endpoints
- DTOs + mappers

**API:** `GET /content-items/{id}/versions`, `GET .../download-url`, `POST .../restore`, `PATCH .../pin`, `DELETE .../version`, `POST .../fork`, `POST .../cleanup`

---

## Step 4.2 -- Conflict Detection & Resolution Logic

**Agents:** spec-analyzer (checklist), shared-dev (code)
**Scope:** `conflict/domain/`, `conflict/data/`
**Skill refs:** `kmp-file-sync` (OCC, ConflictResolution patterns)
**Depends on:** Step 4.1, Step 3.2 (upload-complete handler)

**Deliverables:**
- Acceptance checklist AC-007-xxx
- `ConflictState` model (conflictVersionId, currentVersionId, contentItemId, detectedAt)
- `ConflictRepository` interface (getPendingConflicts, resolve)
- `ConflictEntity` Room entity (persists conflict state across app restarts)
- 409 `VERSION_CONFLICT` handler in upload-complete path -> creates ConflictEntity
- Resolution logic:
  - Keep local -> `POST .../restore` (conflictVersionId becomes current)
  - Keep remote -> dismiss (remote already current)
  - Keep both -> `POST .../fork` (creates new item from conflict version)
- Conflict resolved -> remove ConflictEntity, clear indicator

**Note:** Spec 007 says fork endpoint "does not exist yet" but `docs/backend-api/06-versions.md` documents it. Build against API docs, add graceful 404 fallback.

---

## Step 4.3 -- Version History UI

**Agents:** designer (Figma), presentation-dev (code)
**Scope:** `versioning/presentation/`
**Depends on:** Step 4.1
**Parallel with:** Step 4.2

**Deliverables:**
- Design cache: `docs/design-cache/versioning.md`
- `VersionHistoryState/Action/Event/ViewModel/Screen`
- Version list: timestamp, size, device name per entry
- Pin/unpin toggle per version
- Delete non-current, non-pinned version (with confirmation)
- Current version: delete button hidden
- Restore -> `RestoreConfirmDialog` (creates new version, does not remove intermediates)
- Preview button -> navigates to file preview with specific versionId

---

## Step 4.4 -- Conflict Resolution UI

**Agents:** designer (Figma), presentation-dev (code)
**Scope:** `conflict/presentation/`
**Depends on:** Step 4.2

**Deliverables:**
- Design cache: `docs/design-cache/conflict-resolution.md`
- `ConflictBanner` -- persistent notification when unresolved conflicts exist
- `ConflictResolutionDialog` -- local vs remote metadata, three choices:
  - Keep local (restore local version as current)
  - Keep remote (dismiss -- remote already current)
  - Keep both (fork -> creates new item with local version)
- Conflict indicator disappears after resolution
- Navigation: banner tap -> resolution dialog

---

## Step 4.5 -- Image & PDF Preview

**Agents:** spec-analyzer (checklist), designer (Figma), android-dev, ios-dev, presentation-dev
**Scope:** `preview/` feature (image + PDF)
**Depends on:** Step 3.2 (DownloadManager)
**Parallel with:** Steps 4.1-4.4

**Deliverables:**
- Acceptance checklist AC-004-xxx
- Design cache: `docs/design-cache/file-preview.md`
- `ImagePreviewScreen` -- pinch-to-zoom for JPEG, PNG, WebP
- `PdfPreviewScreen` -- single and multi-page PDF rendering
- Android `actual`: `PdfRenderer` API
- iOS `actual`: PDFKit
- Offline preview from encrypted cache -> decrypt before rendering
- Uncached file -> show "unavailable offline" state (not generic error)
- Unsupported type -> offer external app; if no app -> clear message

**Parallel:** android-dev and ios-dev work on PDF renderers simultaneously.

---

## Step 4.6 -- Video & Audio Preview

**Agents:** android-dev, ios-dev, presentation-dev
**Scope:** `preview/` extension (video + audio)
**Depends on:** Step 4.5

**Deliverables:**
- `VideoPlayerScreen` -- play/pause/seek with progress bar
- `AudioPlayerScreen` -- play/pause/seek + duration display
- Android `actual`: ExoPlayer
- iOS `actual`: AVKit / AVPlayer
- External app handoff for unsupported formats

**Parallel:** android-dev and ios-dev work simultaneously.

---

## Step 4.R -- Wave 4 Review

**Agents:** code-reviewer, acceptance-verifier

**Checklist:**
- [ ] Version records never auto-deleted (data durability -- spec 016)
- [ ] Restore creates NEW version (doesn't remove intermediates)
- [ ] Current version cannot be deleted
- [ ] Conflict state persists across app restarts (Room entity)
- [ ] All three resolution choices work: keep local, keep remote, keep both
- [ ] No resolution produces unrecoverable state (at least one copy always accessible)
- [ ] Preview: decrypt before render, offline unavailable state (not error)
- [ ] PDF multi-page, video seek, audio duration all functional
- [ ] AC-004-xxx, AC-005-xxx, AC-007-xxx full mapping
