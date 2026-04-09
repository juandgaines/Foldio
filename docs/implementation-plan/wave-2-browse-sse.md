# Wave 2 -- File Browsing + SSE Sync (Specs 002R, 006)

**Goal:** Users can browse folders, see recents, search files. SSE provides real-time sync. Offline folder structure cached locally.
**Blocks:** Wave 3 (upload needs folder selection; SSE needed for cross-device propagation)
**Steps:** 7 code + 1 review

---

## Step 2.1 -- SSE Domain & Client

**Agents:** spec-analyzer (checklist), shared-dev (code)
**Scope:** `sync/domain/`, `sync/data/`

**Deliverables:**
- Acceptance checklist AC-006-xxx
- `SyncEvent` sealed hierarchy (ITEM_CREATED, ITEM_UPDATED, ITEM_DELETED, UPLOAD_PROGRESS, SESSION_REVOKED, FULL_SYNC_REQUIRED, etc.)
- `SyncRepository` interface (connect, disconnect, events Flow, lastEventId)
- SSE client implementation with `Last-Event-ID` reconnect replay
- Wi-Fi gate (reads DataStore preference, pauses SSE on mobile data)

**API:** `GET /sync/events` (SSE), `GET /sync/status`

---

## Step 2.2 -- SSE Platform Actuals

**Agents:** android-dev, ios-dev
**Scope:** `androidMain/sync/`, `iosMain/sync/`
**Depends on:** Step 2.1
**Parallel:** android-dev and ios-dev work simultaneously

**Deliverables:**
- Android: OkHttp EventSource or Ktor SSE with lifecycle-aware connection
- iOS: URLSession-based SSE, background reconnect handling
- Both: Automatic reconnect with exponential backoff

---

## Step 2.3 -- File Management Domain & API


**Agents:** spec-analyzer (checklist), shared-dev (code)
**Scope:** `filemanagement/domain/`, `filemanagement/data/` (API + Room)
**Skill refs:** `kmp-feature-module` (scaffolding), `kmp-file-sync` (OCC, offline-first patterns), `kmp-api-service`, `kmp-room-database`
**Parallel with:** Step 2.1

**Deliverables:**
- Acceptance checklist AC-002-xxx (read-only subset)
- `Item` domain model (id, name, type: File/Folder, parentId, size, mimeType, thumbnailUrl, updatedAt, version)
- `FileRepository` interface (getItems, getItem, getRecents, search)
- `ItemsApiService` -- Ktor: `GET /items`, `GET /items/{id}`, `GET /items/recents`, `GET /search`
- `ItemEntity` Room entity + `ItemDao` (insert, query by parentId, query recents, search)
- `FileRepositoryImpl` -- offline-first: read from Room, refresh from API, SSE-driven invalidation
- DTOs + mappers (API <-> Entity <-> Domain)

**API:** `GET /items`, `GET /items/{id}`, `GET /items/recents`, `GET /search`, `GET /storage/usage`

---

## Step 2.4 -- File Browser UI: List & Folders

**Agents:** designer (Figma), presentation-dev (code)
**Scope:** `filemanagement/presentation/browser/`
**Depends on:** Step 2.3, Step 0.7

**Deliverables:**
- Design cache: `docs/design-cache/file-browser.md`
- `FileBrowserState`, `FileBrowserAction`, `FileBrowserEvent`, `FileBrowserViewModel`, `FileBrowserScreen`
- List/Grid toggle (client-side, persisted in DataStore)
- Folder navigation (tap folder -> navigate into, breadcrumb or back)
- Cursor-based pagination with Paging 3
- Thumbnail placeholders (no layout shift on load)
- Storage usage indicator
- Offline indicator when disconnected
- Write actions disabled when offline (greyed out FAB, disabled context menus)

---

## Step 2.5 -- Search & Recents UI

**Agents:** presentation-dev
**Scope:** `filemanagement/presentation/search/`, `filemanagement/presentation/recents/`
**Depends on:** Step 2.3

**Deliverables:**
- `SearchState/Action/Event/ViewModel/Screen` -- debounced search, cursor-paginated results
- `RecentsState/Action/Event/ViewModel/Screen` -- up to 20 items by updatedAt DESC
- Navigation: Home tabs (Files, Recents) + Search accessible from top bar

---

## Step 2.6 -- Sync DI & Integration

**Agents:** shared-dev, presentation-dev
**Scope:** `sync/di/`, `filemanagement/di/`
**Depends on:** Steps 2.1-2.5

**Deliverables:**
- `syncModule` Koin module (SSE client, SyncRepository)
- `fileManagementModule` Koin module (ItemsApiService, FileRepository, DAOs, ViewModels)
- Wire both into root `appModule`
- SSE events -> FileRepository invalidation (ITEM_CREATED -> re-fetch folder, etc.)
- FULL_SYNC_REQUIRED handler -> full item tree re-fetch
- SESSION_REVOKED -> logout + navigate to auth
- Sync status indicator in UI (initializing/synced/paused/error)

---

## Step 2.R -- Wave 2 Review

**Agents:** code-reviewer, acceptance-verifier

**Checklist:**
- [ ] SSE reconnect with Last-Event-ID replay
- [ ] Offline: folder structure served from Room, write actions disabled (not warned)
- [ ] Pagination: no blank list, seamless append
- [ ] 100+ item scroll performance (LazyColumn with keys)
- [ ] Thumbnail placeholders (no layout shift)
- [ ] Search debounce (no perceptible delay)
- [ ] Encrypted Room data (file/folder names)
- [ ] AC-002-xxx (read path) + AC-006-xxx full mapping
