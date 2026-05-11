# Wave 5 -- Versioning + Conflict Resolution + Preview (Specs 005, 007, 004)

> **⚠️ Rewritten (2026-05-11)** as **W5'** in `replan-2026-05-07.md` (drops `/fork`; stateless conflict resolution via three resolve endpoints; KEEP_BOTH is client-orchestrated re-upload). Kept as historical record only.

**Goal:** Version history browsing, conflict resolution on upload, file preview for images/PDF/video/audio.
**Steps:** 6 code + 1 review

---

## Step 5.1 -- Version Domain & API

**Agents:** spec-analyzer (checklist), shared-dev (code)
**Scope:** `versioning/domain/`, `versioning/data/`
**Depends on:** Step 4.2 (upload state machine)
**Parallel with:** Step 5.5
**Size:** S (~400 lines)

**Deliverables:**
- Acceptance checklist AC-005-xxx
- `Version` domain model (id, contentItemId, versionNumber, size, createdAt, deviceName, isPinned, isCurrent)
- `VersionRepository` interface (getVersions, restore, pin, unpin, delete, cleanup, fork)
- `VersionApiService` -- Ktor calls to 7 version endpoints
- DTOs + mappers

**API:** `GET /content-items/{id}/versions`, `GET .../download-url`, `POST .../restore`, `PATCH .../pin`, `DELETE .../version`, `POST .../fork`, `POST .../cleanup`

---

## Step 5.2 -- Conflict Detection & Resolution Logic

**Agents:** spec-analyzer (checklist), shared-dev (code)
**Scope:** `conflict/domain/`, `conflict/data/`
**Skill refs:** `kmp-file-sync` (OCC, ConflictResolution patterns)
**Depends on:** Step 5.1, Step 4.2 (upload-complete handler)
**Size:** M (~500 lines)

**Deliverables:**
- Acceptance checklist AC-007-xxx
- `ConflictState` model (conflictVersionId, currentVersionId, contentItemId, detectedAt)
- `ConflictRepository` interface (getPendingConflicts, resolve)
- `ConflictEntity` Room entity (persists conflict state across app restarts)
- 409 `VERSION_CONFLICT` handler in upload-complete path → creates ConflictEntity
- Resolution logic:
  - Keep local → `POST .../restore` (conflictVersionId becomes current)
  - Keep remote → dismiss (remote already current)
  - Keep both → `POST .../fork` (creates new item from conflict version)
- Conflict resolved → remove ConflictEntity, clear indicator

**Note:** Spec 007 says fork endpoint "does not exist yet" but `docs/backend-api/06-versions.md` documents it. Build against API docs, add graceful 404 fallback.

---

## Step 5.3 -- Version History UI

**Agents:** designer (Figma), presentation-dev (code)
**Scope:** `versioning/presentation/`
**Depends on:** Step 5.1
**Parallel with:** Step 5.2
**Size:** M (~450 lines)

**Deliverables:**
- Design cache: `docs/design-cache/versioning.md`
- `VersionHistoryState/Action/Event/ViewModel/Screen`
- Version list: timestamp, size, device name per entry
- Pin/unpin toggle per version
- Delete non-current, non-pinned version (with confirmation)
- Current version: delete button hidden
- Restore → `RestoreConfirmDialog` (creates new version, does not remove intermediates)
- Preview button → navigates to file preview with specific versionId

---

## Step 5.4 -- Conflict Resolution UI

**Agents:** designer (Figma), presentation-dev (code)
**Scope:** `conflict/presentation/`
**Depends on:** Step 5.2
**Size:** S (~300 lines)

**Deliverables:**
- Design cache: `docs/design-cache/conflict-resolution.md`
- `ConflictBanner` -- persistent notification when unresolved conflicts exist
- `ConflictResolutionDialog` -- local vs remote metadata, three choices:
  - Keep local (restore local version as current)
  - Keep remote (dismiss — remote already current)
  - Keep both (fork → creates new item with local version)
- Conflict indicator disappears after resolution
- Navigation: banner tap → resolution dialog

---

## Step 5.5 -- Image & PDF Preview

**Agents:** spec-analyzer (checklist), designer (Figma), android-dev, ios-dev, presentation-dev
**Scope:** `preview/` feature (image + PDF)
**Depends on:** Step 4.2 (DownloadManager)
**Parallel with:** Steps 5.1-5.4
**Size:** M (~500 lines)

**Deliverables:**
- Acceptance checklist AC-004-xxx
- Design cache: `docs/design-cache/file-preview.md`
- `ImagePreviewScreen` -- pinch-to-zoom for JPEG, PNG, WebP
- `PdfPreviewScreen` -- single and multi-page PDF rendering
- Android `actual`: `PdfRenderer` API
- iOS `actual`: PDFKit
- Offline preview from encrypted cache → decrypt before rendering
- Uncached file → show "unavailable offline" state (not generic error)
- Unsupported type → offer external app; if no app → clear message

**Parallel:** android-dev and ios-dev work on PDF renderers simultaneously.

---

## Step 5.6 -- Video & Audio Preview

**Agents:** android-dev, ios-dev, presentation-dev
**Scope:** `preview/` extension (video + audio)
**Depends on:** Step 5.5
**Size:** M (~450 lines)

**Deliverables:**
- `VideoPlayerScreen` -- play/pause/seek with progress bar
- `AudioPlayerScreen` -- play/pause/seek + duration display
- Android `actual`: ExoPlayer
- iOS `actual`: AVKit / AVPlayer
- External app handoff for unsupported formats

**Parallel:** android-dev and ios-dev work simultaneously.

---

## Step 5.R -- Wave 5 Review

**Agents:** code-reviewer, acceptance-verifier

**Architecture & code checklist:**
- [ ] Version records never auto-deleted (data durability — spec 016)
- [ ] Restore creates NEW version (doesn't remove intermediates)
- [ ] Current version cannot be deleted
- [ ] Conflict state persists across app restarts (Room entity)
- [ ] All three resolution choices work: keep local, keep remote, keep both
- [ ] No resolution produces unrecoverable state (at least one copy always accessible)
- [ ] Preview: decrypt before render, offline unavailable state (not error)
- [ ] PDF multi-page, video seek, audio duration all functional
- [ ] AC-004-xxx, AC-005-xxx, AC-007-xxx full mapping

**Human verification checklist (ordered test script):**

> Requires files with multiple versions. Upload same file twice to create versions.

1. **Version history** — Upload file → upload modified version → open version history → see both entries
2. **Restore** — Restore older version → it becomes current (new entry, old ones preserved)
3. **Pin** — Pin a version → pin icon visible → try delete → blocked
4. **Delete version** — Delete non-current, non-pinned version → removed from list
5. **Conflict** — Upload from device A and B simultaneously → conflict banner appears on one
6. **Resolve: keep local** — Choose "keep local" → local version becomes current
7. **Resolve: keep remote** — Trigger new conflict → choose "keep remote" → remote stays current
8. **Resolve: keep both** — Trigger conflict → choose "keep both" → new file created with local version
9. **Image preview** — Tap image file → full-screen with pinch-to-zoom
10. **PDF preview** — Tap PDF → multi-page, swipe between pages
11. **Video** — Tap video → plays with seek bar
12. **Audio** — Tap audio file → plays with duration
13. **Offline preview** — Disconnect → cached file preview works → uncached shows "unavailable offline"
14. **Unsupported type** — Tap .zip file → "Open with..." or clear unsupported message
