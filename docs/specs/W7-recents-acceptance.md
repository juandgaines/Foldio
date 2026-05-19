# Feature: W7 — Recents (Standalone Tab)
## Primary Spec: docs/spec-sections/002-file-folder-management-spec.md
## Related Specs:
- docs/spec-sections/008-offline-access-spec.md (offline cached list behavior)
- docs/spec-sections/013-performance-spec.md (skeleton loading, jank-free scroll)
- docs/spec-sections/014-reliability-spec.md (never blank screen on cached data)
- docs/spec-sections/015-security-spec.md (at-rest encryption of cached records)
- docs/backend-api/03-items.md (GET /files/recents endpoint)
- docs/design-cache/recents.md (Figma node 1279:7381, Screens 1–6)

## Implementation Notes

- **Data source:** `GET /api/v1/files/recents?limit=20` — dedicated endpoint, NOT
  `GET /files?sort=updatedAt`. Already wired: `FilesApiService.getRecents()` at
  `filemanagement/data/FilesApiService.kt:81`.
- **Existing scaffold reused:** `RecentsViewModel`, `RecentsScreen`, `RecentsState`,
  `RecentsAction`, `RecentsEvent` all exist at
  `filemanagement/presentation/recents/`. `RecentsRoute` is in `navigation/Routes.kt:79`
  and already composable at `navigation/HomeNavGraph.kt:244`.
- **Bottom-bar entry:** `RecentsRoute` is tab index 2 in `foldioNavItems`
  (`navigation/FoldioNavItems.kt:46`). The tab is already wired — W7 validates
  the full-screen experience behind it.
- **Section grouping:** Four buckets — TODAY / YESTERDAY / THIS WEEK / EARLIER —
  matching `RecentSection` enum at `filemanagement/presentation/util/FileFormatting.kt:71`
  and confirmed by Figma Screen 1.
- **Out of scope:** server-side `/recents` with user-activity tracking (reading a
  file does NOT move it to recents per spec §2.4). The dedicated endpoint returns
  items ordered by `updatedAt DESC`.

---

## Acceptance Criteria

### Functional Requirements

- [ ] **AC-W7-001** Tapping the "Recents" tab in the bottom bar navigates to `RecentsRoute` and the full-screen `RecentsScreen` is rendered. — `navigation/FoldioNavItems.kt:46`, `navigation/HomeNavGraph.kt:244`

- [ ] **AC-W7-002** On first load, `RecentsViewModel.onStart()` is called exactly once (idempotent guard at `RecentsViewModel.kt:27`); `GET /api/v1/files/recents?limit=20` is issued. — `filemanagement/data/FilesApiService.kt:81`

- [ ] **AC-W7-003** The screen title reads "Recents" in the `app-bar / browse` top bar. — `RecentsScreen.kt:39`, design-cache Screen 1

- [ ] **AC-W7-004** When items are returned, they are grouped into sections: TODAY, YESTERDAY, THIS WEEK, EARLIER. Only non-empty sections are rendered. — `RecentsScreen.kt:124`, `FileFormatting.kt:71`

- [ ] **AC-W7-005** Each section is preceded by a sticky section header label (uppercase: "TODAY", "YESTERDAY", "THIS WEEK", "EARLIER") that pins while scrolling within that section. — `RecentsScreen.kt:80`, design-cache Screen 1

- [ ] **AC-W7-006** Items within each section are displayed as `FileItemRow` rows with: file/folder icon, item name, and relative timestamp metadata (e.g. "Just now", "3 min ago", "Yesterday 2:30 PM"). — `RecentsScreen.kt:87`, `FileFormatting.kt:46`

- [ ] **AC-W7-007** Tapping a file row fires `RecentsAction.OnItemClick(item)`, which emits `RecentsEvent.NavigateToItem(itemId, parentId)`, navigating to `FileBrowserRoute(openParentId = parentId)` so the item is visible in its parent folder. — `RecentsViewModel.kt:37`, `HomeNavGraph.kt:256`

- [ ] **AC-W7-008** Tapping a folder row fires `RecentsAction.OnItemClick(item)`, navigating to `FileBrowserRoute(openParentId = item.id)` so the folder opens directly. — `RecentsViewModel.kt:37`, `HomeNavGraph.kt:256`

- [ ] **AC-W7-009** Pull-to-refresh (swipe down from top of list) triggers `RecentsAction.Refresh`, re-fetches `GET /files/recents`, and updates the list without a full navigation reset. — `RecentsAction.kt`, `RecentsViewModel.kt:46`

- [ ] **AC-W7-010** The screen title "Recents" is accessible via content description / semantics so screen-reader users know which tab they are on. — `RecentsScreen.kt:39`

- [ ] **AC-W7-011** The "Recents" bottom-bar tab item shows as selected (primary color highlight) when `RecentsRoute` is the active destination, and unselected on all other tabs. — `FoldioBottomBar.kt:96`, `FoldioNavItems.kt:46`

- [ ] **AC-W7-012** Navigating away from Recents (to another bottom-bar tab) and returning restores the exact same list state without re-fetching (back-stack state restoration via `saveState = true` in `FoldioBottomBar.kt:68`). — `FoldioBottomBar.kt:66`

- [ ] **AC-W7-013** The "See all Recents" button on `HomeScreen` navigates to `RecentsRoute` (existing `HomeEvent.NavigateToRecents` wired in `HomeNavGraph.kt:61`) — confirmed that both entry points reach the same destination. — `HomeNavGraph.kt:61`

- [ ] **AC-W7-014** Items are displayed in `updatedAt DESC` order within each section (most recently modified first). — `002-file-folder-management-spec.md §2.4`, `FilesApiService.kt:81`

- [ ] **AC-W7-015** Reading (viewing) a file does NOT cause it to appear higher in Recents; only actual modifications (`updatedAt` changes) affect ordering. — `002-file-folder-management-spec.md §2.4` ("modification-only — no write-on-read")

---

### Loading State

- [ ] **AC-W7-016** While `isLoading = true` and no items are cached, the loading state is shown. Figma Screen 5 specifies 6 × `skeleton · Kind=ListRow` rows (72h each). Current implementation renders a centered `FoldioLoadingIndicator` spinner — W7 should upgrade to 6 skeleton rows using `Modifier.foldioShimmer()` or the `skeleton` DS component. — `RecentsScreen.kt:54`, design-cache Screen 5 `[AMBIGUOUS: confirm whether FoldioLoadingIndicator is acceptable or skeleton rows are required per Figma]`

- [ ] **AC-W7-017** The loading state does not show a blank white/black screen — a visible skeleton or spinner is always present during the initial fetch. — `CLAUDE.md` Reliability cross-cutting

---

### Empty State

- [ ] **AC-W7-018** When the server returns zero items and loading is complete, the empty state is displayed with an appropriate icon (`Icons.Default.Schedule`) and the message "No recent files yet". — `RecentsScreen.kt:65`

- [ ] **AC-W7-019** The empty state uses the `FoldioEmptyState` DS component matching Figma Screen 2 (`empty-state`, Scenario=NoRecent). — `RecentsScreen.kt:65`, design-cache Screen 2

---

### Error State

- [ ] **AC-W7-020** When the network call fails and no cached data exists, an error state is displayed with a retry button. — `RecentsScreen.kt:57`

- [ ] **AC-W7-021** Tapping the retry button in the error state calls `LazyPagingItems.retry()` (consistent with `FileBrowserScreen` precedent — Paging 3 owns the retry-after-error path; the VM-routed `RecentsAction.Refresh` signal is reserved for pull-to-refresh and other non-error transitions). — `RecentsScreen.kt:60`, `RecentsViewModel.kt:46`

- [ ] **AC-W7-022** If cached data exists from a previous successful load and a subsequent refresh fails, the previously loaded list is shown (not a blank screen), and the error is surfaced as an inline banner (not a full-screen error). — `CLAUDE.md` Reliability: "Never show blank screen for previously loaded data"; `RecentsState.kt` — `[AMBIGUOUS: RecentsState has a single error field that clears items; verify the ViewModel does not overwrite items on refresh failure]`

---

### Cross-Cutting: Offline

- [ ] **AC-W7-023** When the device is offline, previously fetched recents cached in Room (`ItemDao.upsertAll` at `FileRepositoryImpl.kt:171`) are displayed in the list. The screen does not show an error state if cached data exists. — `008-offline-access-spec.md`, `FileRepositoryImpl.kt:165`

- [ ] **AC-W7-024** When offline, an `inline-card` Kind=Info banner is displayed at the top of the list body (above the first section header) per Figma Screen 6. — design-cache Screen 6, `008-offline-access-spec.md`

- [ ] **AC-W7-025** The offline banner does NOT appear when the device is online, even if the last API call failed. — design-cache Screen 6 (banner is connectivity-state-driven, not error-driven)

- [ ] **AC-W7-026** When offline, item rows are still tappable and navigate to `FileBrowserRoute(openParentId)` — the folder browser serves cached items. — `008-offline-access-spec.md`

- [ ] **AC-W7-027** `RecentsState` is extended with an `isOffline: Boolean` field; `RecentsViewModel` observes connectivity and updates it so `RecentsScreen` can conditionally render the offline banner. — `RecentsState.kt:6` `[AMBIGUOUS: isOffline field not present in current RecentsState — must be added in W7]`

---

### Cross-Cutting: Performance

- [ ] **AC-W7-028** Scrolling through 20 recents rows produces no janky frames (>16 ms frame time) on a Pixel 4 or equivalent mid-range device. — `013-performance-spec.md`, `CLAUDE.md` Performance

- [ ] **AC-W7-029** Sticky section headers do not cause layout recomposition of the entire list on scroll — `stickyHeader` keys are stable (`section.name`). — `RecentsScreen.kt:80`

- [ ] **AC-W7-030** `FileTypeIcon` per row renders with a placeholder if the icon asset is not immediately available; no layout shift occurs. — `CLAUDE.md` Performance: "Thumbnails load with placeholders (no layout shift)"

---

### Cross-Cutting: Reliability

- [ ] **AC-W7-031** If the app is killed mid-fetch and relaunched, the ViewModel's `started = false` guard causes a fresh fetch on next `onStart()` call — no stale partial state is presented. — `RecentsViewModel.kt:27`

- [ ] **AC-W7-032** Error messages surfaced to the user are human-readable UiText (not raw exception messages or error codes). — `RecentsViewModel.kt:60`, `core/presentation/util/toUiText()`

---

### Cross-Cutting: Security

- [ ] **AC-W7-033** Recents item records cached in Room are stored in the SQLCipher-encrypted database (`kmp-data-encryption` pattern) — the plaintext of file names and metadata is not accessible without the master key. — `015-security-spec.md`, `CLAUDE.md` Security

- [ ] **AC-W7-034** No file content (bytes) is cached by the Recents feature — only metadata (`ItemEntity` fields: id, name, type, parentId, mimeType, sizeBytes, updatedAt). Cached bytes require explicit download action. — `filemanagement/data/database/ItemEntity.kt`, `015-security-spec.md`

---

### Cross-Cutting: Data Durability

- [ ] **AC-W7-035** Recents records in Room are upserted (`itemDao.upsertAll`) on each successful fetch — existing entries are updated, not deleted. A successful partial fetch does not delete items from prior fetches. — `FileRepositoryImpl.kt:170`

---

## Platform-Specific Requirements

### Android

- [ ] **AND-001** The back gesture / back button from `RecentsRoute` pops to the previous back-stack entry (typically `HomeRoute`) without clearing the entire back stack. — `HomeNavGraph.kt:244`, Android BackHandler

- [ ] **AND-002** `RecentsViewModel` survives configuration change (screen rotation) without re-fetching — the `started` idempotency guard at `RecentsViewModel.kt:27` prevents a second call. — `RecentsViewModel.kt:27`

### iOS

- [ ] **IOS-001** Swipe-back gesture from RecentsScreen navigates back correctly without leaving orphaned ViewModels. — `kmp-navigation` Compose Multiplatform back gesture

- [ ] **IOS-002** Section header sticky behavior (using `LazyColumn.stickyHeader`) renders correctly on iOS — Compose Multiplatform sticky headers use the same API. — `RecentsScreen.kt:80`

---

## Edge Cases & Error Paths

- [ ] **ERR-001** When `GET /files/recents` returns `401 UNAUTHORIZED` (session expired mid-session), the error is surfaced as a retriable error state and the session refresh flow is triggered by the Ktor auth plugin — the user is not silently stuck on an empty screen. — `015-security-spec.md`, Ktor Bearer auth plugin

- [ ] **ERR-002** When `GET /files/recents` returns `400 INVALID_LIST_PARAM` (unlikely since no sort/order params are sent), the error is surfaced with the generic retry action. — `docs/backend-api/03-items.md`

- [ ] **ERR-003** When all 20 returned items have `updatedAt` in the same calendar day, only the "TODAY" section header is rendered (no empty YESTERDAY / THIS WEEK / EARLIER headers). — `RecentsScreen.kt:124` (filters by `grouped.containsKey(it)`)

- [ ] **ERR-004** When a returned item has `parentId = null` (root-level file), tapping it navigates to `FileBrowserRoute(openParentId = null)`, which opens the file browser at root. — `RecentsEvent.kt`, `HomeNavGraph.kt:256`

- [ ] **ERR-005** When the server returns fewer than the requested 20 items (e.g. the user has 3 recent files), all returned items are displayed without "load more" controls — pagination is not exposed in this iteration per spec §2.4. — `FilesApiService.kt:77`, `002-file-folder-management-spec.md §2.4`

- [ ] **ERR-006** When `RecentsAction.Refresh` is dispatched while a load is already in flight, the second call proceeds (no deduplication guard in current VM) — verify no double-fetch race condition corrupts state. — `RecentsViewModel.kt:50` `[AMBIGUOUS: the VM does not guard against concurrent refresh; consider adding a loading-guard]`

- [ ] **ERR-007** If the user taps a Recents item that was deleted on the server since the last fetch, `FileBrowserRoute` will load its parent folder and the item will not appear — no crash or undefined navigation. The File browser's own error handling covers the missing item.
