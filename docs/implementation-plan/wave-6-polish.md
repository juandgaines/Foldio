# Wave 6 -- Settings + Storage + Compatibility + Performance (Specs 011, 009, 012, 013)

> **⚠️ Adapted (2026-05-11)** as **W6** in `replan-2026-05-07.md` (Storage UI adapted to per-`FileKind` breakdown; new "Biometric unlock" toggle and "Background tasks" entry from `GET /operations`). Kept as historical record only.

**Goal:** Polish wave. Settings screen, storage management, adaptive layouts for tablets, performance audit.
**Steps:** 4 code + 1 review
**All four tracks run fully in parallel.**

---

## Step 6.1 -- User Settings

**Agents:** spec-analyzer (checklist), designer (Figma), shared-dev, presentation-dev
**Scope:** `settings/` feature
**Depends on:** Step 1.2 (auth tokens), Step 3.1 (SSE sync control)
**Parallel with:** Steps 6.2, 6.3
**Size:** S (~400 lines)

**Deliverables:**
- Acceptance checklist AC-011-xxx
- Design cache: `docs/design-cache/settings.md`
- `SettingsState/Action/Event/ViewModel/Screen`
- Account info display + edit (email, password via `PATCH /account`)
- Wi-Fi-only sync toggle (DataStore, consumed by upload + SSE)
- Manual sync trigger (visible progress → completed)
- Cache clear (confirmation, cloud unaffected)
- Logout (server invalidation via `POST /auth/logout`, local clear, navigate to auth)

**API:** `GET /account`, `PATCH /account`, `POST /auth/logout`, `GET /sync/status`

---

## Step 6.2 -- Storage Management

**Agents:** spec-analyzer (checklist), designer (Figma), shared-dev, android-dev, ios-dev, presentation-dev
**Scope:** `storage/` feature
**Depends on:** Step 4.2 (upload cache)
**Parallel with:** Steps 6.1, 6.3
**Size:** M (~500 lines)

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

## Step 6.3 -- Device Compatibility / Adaptive Layouts

**Agents:** spec-analyzer (checklist), presentation-dev
**Scope:** Cross-cutting layout changes
**Depends on:** Step 2.2 (file browser), Step 5.5 (preview)
**Parallel with:** Steps 6.1, 6.2
**Size:** S (~350 lines)

**Deliverables:**
- Acceptance checklist AC-012-xxx
- `WindowSizeClass` integration for adaptive layouts
- Phone: BottomNavigation (existing)
- Tablet portrait: NavigationRail
- Tablet landscape: NavigationRail + two-pane layout (file browser + preview side-by-side)
- Rotation: no navigation state lost, no data reload (ViewModel + SavedStateHandle)
- No content clipped in landscape on phones

---

## Step 6.4 -- Performance Audit

**Agents:** code-reviewer, acceptance-verifier
**Scope:** Read-only audit across entire codebase
**Depends on:** All prior waves
**Size:** -- (audit only)

**Deliverables:**
- Acceptance checklist AC-013-xxx
- Verify: 100+ item scroll (no dropped frames, LazyColumn with stable keys)
- Verify: Search debounce (300ms+, no perceptible delay)
- Verify: Thumbnail placeholders (Coil with placeholder, no layout shift)
- Verify: UI responsive during upload (all I/O on background dispatcher)
- Verify: Pagination seamless (first page immediate, next page appends, never blank)
- Report: PERF-xxx findings with file:line evidence

---

## Step 6.R -- Wave 6 Final Review

**Agents:** code-reviewer, acceptance-verifier, designer (audit)
**Scope:** All Wave 6 code + full-app audit

**Architecture & code checklist:**
- [ ] Settings: Wi-Fi toggle consumed by upload + SSE correctly
- [ ] Storage: 5 categories accurate, clear doesn't affect cloud
- [ ] Adaptive layouts: tablet two-pane, rotation safe
- [ ] Performance: all PERF-xxx criteria pass
- [ ] Designer audit: all screens match Figma designs
- [ ] AC-009, AC-011, AC-012, AC-013 full mapping
- [ ] Full cross-cutting compliance: Reliability (014), Security (015), Offline (008), Data Durability (016)

**Human verification checklist (ordered test script):**

> Test on both phone and tablet if possible.

1. **Settings screen** — Navigate to settings → see account info, sync toggle, cache clear, logout
2. **Wi-Fi toggle** — Enable Wi-Fi-only → verify uploads + SSE respect it
3. **Manual sync** — Tap "Sync now" → progress → "Up to date"
4. **Cache clear** — Clear downloaded files → open previously cached file → triggers re-download
5. **Logout** — Tap logout → navigated to login → other devices get SESSION_REVOKED
6. **Storage breakdown** — See 5 categories with accurate numbers
7. **Low storage** — Fill device near capacity → warning before upload attempt
8. **Tablet layout** — Rotate tablet → NavigationRail + two-pane layout (browser + preview)
9. **Phone rotation** — Rotate phone → no state lost, no reload
10. **Performance** — Scroll 100+ items → smooth, no jank → search → fast results
