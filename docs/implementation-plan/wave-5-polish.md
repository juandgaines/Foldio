# Wave 5 -- Settings + Storage + Compatibility + Performance (Specs 011, 009, 012, 013)

**Goal:** Polish wave. Settings screen, storage management, adaptive layouts for tablets, performance audit.
**Steps:** 5 code + 1 review
**All four tracks run fully in parallel.**

---

## Step 5.1 -- User Settings

**Agents:** spec-analyzer (checklist), designer (Figma), shared-dev, presentation-dev
**Scope:** `settings/` feature
**Parallel with:** Steps 5.2, 5.3

**Deliverables:**
- Acceptance checklist AC-011-xxx
- Design cache: `docs/design-cache/settings.md`
- `SettingsState/Action/Event/ViewModel/Screen`
- Account info display + edit (email, password via `PATCH /account`)
- Wi-Fi-only sync toggle (DataStore, consumed by upload + SSE)
- Manual sync trigger (visible progress -> completed)
- Cache clear (confirmation, cloud unaffected)
- Logout (server invalidation via `POST /auth/logout`, local clear, navigate to auth)

**API:** `GET /account`, `PATCH /account`, `POST /auth/logout`, `GET /sync/status`

---

## Step 5.2 -- Storage Management

**Agents:** spec-analyzer (checklist), designer (Figma), shared-dev, android-dev, ios-dev, presentation-dev
**Scope:** `storage/` feature
**Parallel with:** Steps 5.1, 5.3

**Deliverables:**
- Acceptance checklist AC-009-xxx
- Design cache: `docs/design-cache/storage.md`
- `StorageState/Action/Event/ViewModel/Screen`
- 5-category breakdown: cloud usage (API), downloaded files, upload queue, app cache, device free space
- `expect/actual DeviceStorageProvider` (StatFs / FileManager)
- Low-storage warning BEFORE upload attempt
- Upload blocked + explained when device full
- Manual clear: chunk cache, downloaded files, all local data (each with confirmation)
- Cloud copies unaffected by local clears
- Re-opening cleared file triggers re-download

**API:** `GET /storage/usage`

---

## Step 5.3 -- Device Compatibility / Adaptive Layouts

**Agents:** spec-analyzer (checklist), presentation-dev
**Scope:** Cross-cutting layout changes
**Parallel with:** Steps 5.1, 5.2

**Deliverables:**
- Acceptance checklist AC-012-xxx
- `WindowSizeClass` integration for adaptive layouts
- Phone: BottomNavigation (existing)
- Tablet portrait: NavigationRail
- Tablet landscape: NavigationRail + two-pane layout (file browser + preview side-by-side)
- Rotation: no navigation state lost, no data reload (ViewModel + SavedStateHandle)
- No content clipped in landscape on phones

---

## Step 5.4 -- Performance Audit

**Agents:** code-reviewer, acceptance-verifier
**Scope:** Read-only audit across entire codebase

**Deliverables:**
- Acceptance checklist AC-013-xxx
- Verify: 100+ item scroll (no dropped frames, LazyColumn with stable keys)
- Verify: Search debounce (300ms+, no perceptible delay)
- Verify: Thumbnail placeholders (Coil with placeholder, no layout shift)
- Verify: UI responsive during upload (all I/O on background dispatcher)
- Verify: Pagination seamless (first page immediate, next page appends, never blank)
- Report: PERF-xxx findings with file:line evidence

---

## Step 5.R -- Wave 5 Final Review

**Agents:** code-reviewer, acceptance-verifier, designer (audit)
**Scope:** All Wave 5 code + full-app audit

**Checklist:**
- [ ] Settings: Wi-Fi toggle consumed by upload + SSE correctly
- [ ] Storage: 5 categories accurate, clear doesn't affect cloud
- [ ] Adaptive layouts: tablet two-pane, rotation safe
- [ ] Performance: all PERF-xxx criteria pass
- [ ] Designer audit: all screens match Figma designs
- [ ] AC-009, AC-011, AC-012, AC-013 full mapping
- [ ] Full cross-cutting compliance: Reliability (014), Security (015), Offline (008), Data Durability (016)
