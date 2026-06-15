# Feature: W6 — Search
## Primary Spec: docs/spec-sections/002-file-folder-management-spec.md
## Related Specs: docs/backend-api/07-search.md, docs/backend-api/00-overview.md, docs/spec-sections/008-offline-access-spec.md, docs/spec-sections/014-reliability-spec.md, docs/spec-sections/015-security-spec.md, docs/spec-sections/013-performance-spec.md
## Design Cache: docs/design-cache/search.md (W6 refresh 2026-05-19)
## Replan Reference: docs/implementation-plan/replan-2026-05-07.md §W6

**Out of scope — explicitly excluded from all criteria below:**
Search history persistence and recent-searches suggestions (per replan W6: "parking until W8 if user demand surfaces").
`FoldioRecentSearchesList` is a DS atom that must not be consumer-wired in W6.

---

## Acceptance Criteria

### Group: Query Input

- [ ] AC-W6-001: Tapping the search icon in the Files top bar navigates to `SearchScreen` — the keyboard focuses the query field automatically on arrival — `002-file-folder-management-spec.md §2.2`, `navigation/HomeNavGraph.kt:127`
- [ ] AC-W6-002: Tapping a search icon/entry point in the Home screen navigates to `SearchScreen` — `replan-2026-05-07.md §W6` (Home entry point not yet wired; this is new work)
- [ ] AC-W6-003: The query field renders a leading search icon and placeholder text "Search files…" when empty — `docs/design-cache/search.md §Variant B`
- [ ] AC-W6-004: Typing a character into the query field updates `SearchState.query` immediately without debounce delay — `filemanagement/presentation/search/SearchViewModel.kt:47`
- [ ] AC-W6-005: API call for `GET /search` is not issued until 300ms have elapsed since the last keystroke (debounce) — `SearchViewModel.kt:48 DEBOUNCE=300ms`
- [ ] AC-W6-006: When the user changes the query while a prior search is in-flight, the prior request is cancelled before the new one is issued — `SearchViewModel.kt:49 flatMapLatest`
- [ ] AC-W6-007: A clear (X) button appears in the query field trailing slot when `query.isNotEmpty()` — `docs/design-cache/search.md §Variant C`
- [ ] AC-W6-008: Tapping the clear button sets `query = ""` and the results list returns to the empty/no-input state — `SearchAction.ClearQuery`
- [ ] AC-W6-009: A blank query (empty string or whitespace-only) emits `PagingData.empty()` and does not call `GET /search` — `SearchPagingSource.kt:34`, `SearchViewModel.kt:50`
- [ ] AC-W6-010: The back/up button or system back gesture from `SearchScreen` navigates back to the originating screen — `SearchAction.GoBack`, `SearchEvent.NavigateBack`

### Group: Scope Chips

- [ ] AC-W6-011: The scope-chips strip ("Current" and "Everywhere") renders immediately below the query field in all non-error screen states — `docs/design-cache/search.md §Token vocabulary`
- [ ] AC-W6-012: Exactly one scope chip is selected at all times (radio-group behavior) — `FoldioScopeChips.kt:28 SearchScope enum`
- [ ] AC-W6-013: The "Current" chip is selected by default on screen entry — `SearchState.searchEverywhere = false`
- [ ] AC-W6-014: Tapping "Everywhere" selects it and deselects "Current", and vice versa — `SearchAction.ToggleSearchEverywhere`
- [ ] AC-W6-015: When offline, the "Everywhere" chip is shown in a disabled visual state and is non-interactive, and an `inline-card` Kind=Info banner reads "You're offline — Search everywhere is unavailable." — `docs/design-cache/search.md §Variant H`.

### Group: Results List

- [ ] AC-W6-016: Each result row renders as `FoldioSearchListItem` — file-type icon, file/folder name (primary text), parent-path breadcrumb as subtitle (e.g. "Documents > Reports"), and a trailing chevron — `docs/design-cache/search.md §Variant C`, `FoldioSearchListItem.kt:34`
- [ ] AC-W6-017: The inline `SearchResultRow` in `SearchScreen.kt:253` is removed and replaced by `FoldioSearchListItem` — this is a rework item, not currently satisfied
- [ ] AC-W6-018: Results list is paginated using cursor-based Paging 3; scrolling to the bottom of the current page triggers loading of the next page — `SearchPagingSource.kt:32`, `07-search.md §GET /search`
- [ ] AC-W6-019: While an additional page is loading (append state), a centered `CircularProgressIndicator` (24dp) appears at the bottom of the list — `SearchScreen.kt:165`
- [ ] AC-W6-020: Paging state survives configuration changes (rotation, split-screen) without re-fetching already-loaded pages — `SearchViewModel.kt:53 cachedIn`
- [ ] AC-W6-021: Results are scoped to the authenticated user's items only (server-enforced) — `07-search.md §Results are scoped to the authenticated user's items only`
- [ ] AC-W6-022: Items of type `REGULAR` and `FOLDER` both appear in results — `07-search.md §type: REGULAR`
- [ ] AC-W6-023: The `q` query parameter sent to `GET /search` equals the current `SearchState.query` value exactly (no client-side transformation) — `FilesApiService.kt:96`

### Group: Empty and Loading States

- [ ] AC-W6-024: When the query is blank, the screen shows a search-icon empty state with message "Start typing to search" and body "Find files and folders by name" — `docs/design-cache/search.md §Variant B`, `SearchScreen.kt:141`
- [ ] AC-W6-025: While the initial search request is in-flight (refresh state Loading, 0 items), the screen shows a skeleton list of 5 rows (72dp each, shimmer animation via `Modifier.foldioShimmer()`) — `docs/design-cache/search.md §Variant F`
- [ ] AC-W6-026: When the server returns 0 results for a non-blank query, the screen shows an empty state with `search_off` icon, title `No results for "<query>"` (with query interpolated), and body "Try a different spelling or search everywhere" — `docs/design-cache/search.md §Variant D`, `SearchScreen.kt:151`
- [ ] AC-W6-027: The blank-query empty state (AC-W6-024) and the no-results empty state (AC-W6-026) are visually distinct — different icon, title, and body text

### Group: Error States

- [ ] AC-W6-028: When the search API returns a network or server error (non-2xx, connection timeout, DNS failure), the screen shows an error state with `cloud_off` icon, title "Can't reach search", body "Check your connection and try again.", and a "Retry" primary button — `docs/design-cache/search.md §Variant G`
- [ ] AC-W6-029: Tapping "Retry" re-issues `GET /search` with the same query and cursor position from the start — standard Paging 3 `retry()` behavior
- [ ] AC-W6-030: The "Current" scope chip sends `GET /search?q=...&parentId=<currentFolderId>` so results are recursively scoped to the subtree rooted at the user's current folder; the "Everywhere" chip omits `parentId` and searches the entire user tree. `FilesApiService.search(q, parentId?)` must add the optional param; `SearchPagingSource` must pass through the current `parentId` on every page request. The root folder itself is excluded by the server when `parentId` is provided. `docs/backend-api/07-search.md §parentId`. When the user is at root (no current folder), the "Current" chip is hidden/disabled and the screen behaves as "Everywhere" only.

### Group: Navigation

- [ ] AC-W6-031: Tapping a file result (`type=REGULAR`) navigates to `FileBrowserRoute(openParentId = item.parentId)`, placing the user in the result's parent folder — `navigation/HomeNavGraph.kt:310`, `SearchEvent.NavigateToItem`
- [ ] AC-W6-032: Tapping a folder result (`type=FOLDER`) navigates to `FileBrowserRoute(openParentId = item.parentId)` so the user can see the folder in its parent — `SearchEvent.NavigateToItem`, `SearchViewModel.kt:64`
- [ ] AC-W6-033: Navigation from a result uses `popUpTo<FileBrowserRoute>(inclusive=true)` so the existing FileBrowser back-stack entry is replaced (not stacked twice) — `navigation/HomeNavGraph.kt:312`
- [ ] AC-W6-034: Pressing back from `SearchScreen` when it was opened from the Files top bar returns to the Files browser with no state change to the file list — `SearchEvent.NavigateBack -> popBackStack()`
- [ ] AC-W6-035: Pressing back from `SearchScreen` when it was opened from Home returns to the Home screen — same `popBackStack()` behavior

---

## Cross-Cutting: Reliability

- [ ] REL-001: If the search request fails mid-pagination (append error), the already-loaded pages remain visible; the list does not go blank — `CLAUDE.md §Reliability: Never show blank screen for previously loaded data`
- [ ] REL-002: An error on refresh (first load) shows the error state UI (Variant G) rather than a blank screen — `docs/design-cache/search.md §Variant G`
- [ ] REL-003: The search field remains interactive and editable during an in-flight request — user can refine the query without waiting
- [ ] REL-004: A `SearchPagingSource` factory is recreated (new `Pager`) on every distinct query; `flatMapLatest` ensures no stale pages from a prior query appear in results — `SearchViewModel.kt:49`

---

## Cross-Cutting: Security

- [ ] SEC-001: `GET /search` is called with a valid Bearer access token in the `Authorization` header — `docs/backend-api/00-overview.md §Authentication`
- [ ] SEC-002: When the access token is expired, the Ktor auth plugin transparently refreshes it before retrying the search request — existing auth plugin behavior
- [ ] SEC-003: Search results do not expose any items belonging to other users (server-enforced; client must not cache cross-user results) — `07-search.md §Results are scoped to the authenticated user's items only`
- [ ] SEC-004: Search results are not persisted to Room or any local cache (search is transient per `SearchPagingSource` KDoc) — `SearchPagingSource.kt:9` KDoc

---

## Cross-Cutting: Offline

- [ ] OFF-001: When the device has no network connection, the search screen opens but any query attempt surfaces the error state (Variant G) or an offline indicator — `docs/spec-sections/008-offline-access-spec.md`
- [ ] OFF-002: The "Search everywhere" scope chip is disabled (non-interactive, visually grayed) when offline — `docs/design-cache/search.md §Variant H`
- [ ] OFF-003: The `inline-card` Kind=Info banner appears when offline with text "You're offline — Search everywhere is unavailable." — `docs/design-cache/search.md §Variant H`
- [ ] OFF-004: Navigating back from `SearchScreen` while offline does not crash or leave the nav stack in a broken state — standard `popBackStack()` behavior

---

## Cross-Cutting: Performance

- [ ] PERF-001: The search results list scrolls at 60fps on a 100+ item result set (Jank-free per `CLAUDE.md §Performance`) — verified via systrace or frame-time logging
- [ ] PERF-002: File-type icons in `FoldioSearchListItem` render with a placeholder immediately; no layout shift occurs when the icon loads — `CLAUDE.md §Performance: Thumbnails load with placeholders`
- [ ] PERF-003: The debounce (AC-W6-005) prevents more than one API call per 300ms of continuous typing — reduces burst traffic
- [ ] PERF-004: `cachedIn(viewModelScope)` ensures paging state is not re-fetched on recomposition or screen rotation — `SearchViewModel.kt:53`

---

## Cross-Cutting: Data Durability

- [ ] DUR-001: Search results are transient (not persisted); clearing the query or navigating away discards them with no side effect on the local database — `SearchPagingSource.kt:9` KDoc
- [ ] DUR-002: No search result action (tapping a result to navigate) modifies any local cached file record — navigation only

---

## Platform-Specific Requirements

### Android

- [ ] AND-001: The query `TextField` uses `ImeAction.Search` so the software keyboard shows a search action key — allows keyboard-submit search
- [ ] AND-002: The system Back gesture (predictive back on Android 14+) from `SearchScreen` correctly calls `popBackStack()` without double-navigation — `SearchAction.GoBack`
- [ ] AND-003: `SearchScreen` correctly receives window insets (status bar + navigation bar) via `FoldioScaffold` so no content is hidden behind system chrome

### iOS

- [ ] IOS-001: The search keyboard type is `.search` (UIKeyboardType) and the return key type is `.search` so the iOS keyboard shows a "Search" action — platform text field configuration
- [ ] IOS-002: Dismissing the iOS keyboard via swipe-down does not clear the query field — query persists until explicit clear or back action
- [ ] IOS-003: The `SearchScreen` composable observes safe-area insets on iOS so the bottom nav bar and status bar do not overlap content

---

## Edge Cases and Error Paths

- [ ] ERR-001: A query string of only whitespace is treated as blank — no API call issued, empty/no-input state shown — `SearchPagingSource.kt:34 query.isBlank()`
- [ ] ERR-002: A query string of exactly 1 character triggers an API call after 300ms debounce — no minimum-length guard in the current implementation (matches spec: no minimum stated)
- [ ] ERR-003: A query returning 401 UNAUTHORIZED routes the user to the login screen — standard Ktor auth plugin token-refresh + logout behavior
- [ ] ERR-004: A query returning 429 TOO_MANY_REQUESTS surfaces the error state (Variant G) with "Retry" rather than crashing — `DataErrorException` + Paging 3 error state
- [ ] ERR-005: Rapid successive queries (faster than debounce) result in exactly one in-flight request at a time; no concurrent requests for different queries — `flatMapLatest` guarantee
- [ ] ERR-006: Scrolling to the end of a page where `hasMore=false` does not issue another `GET /search` call — `SearchPagingSource.kt:52 nextKey = if (page.hasMore) page.nextCursor else null`
- [ ] ERR-007: If `nextCursor` is null in the API response but `hasMore=true`, the paging source does not loop or crash — treat as terminal page (defensive: `nextKey = null`)
- [ ] ERR-008: Navigating away from `SearchScreen` while a debounce timer is pending cancels the timer — `viewModelScope` cancellation on ViewModel clear
- [ ] ERR-009: Tapping a result for an item whose `parentId = null` (root-level item) navigates to `FileBrowserRoute(openParentId = null)`, landing at root — `SearchEvent.NavigateToItem(parentId=null)`
- [ ] ERR-010: Network timeout on `GET /search` (>30s or platform socket timeout) surfaces the error state (Variant G) rather than hanging indefinitely — Ktor client timeout config

---

## Group: Recent Searches (fix-loop item #6)

- [ ] AC-W6-036: When the query field is blank AND `state.recentSearches` is non-empty, the screen renders `FoldioRecentSearchesList` (Figma `recent-searches` 1206:6756) in place of the no-input empty state — `SearchScreen.kt SearchContent` `isBlankQuery && recentSearches.isNotEmpty()` branch
- [ ] AC-W6-037: When the query field is blank AND `state.recentSearches` is empty, the screen still renders the search-icon no-input empty state (AC-W6-024) — no regression of the existing blank-no-history path
- [ ] AC-W6-038: Submitting a non-blank query via the IME Search action persists the trimmed query string via `RecentSearchesRepository.save(query)` — `SearchAction.SubmitQuery` → `recentSearchesRepository.save(query.trim())`
- [ ] AC-W6-039: A blank or whitespace-only query submission is a no-op — no row is added to the recent-searches table — `SearchViewModel.onAction` `SubmitQuery` early-return guard
- [ ] AC-W6-040: Tapping a recent-search row populates the query field with that string and re-saves it so its `lastUsedAt` is bumped to the front of the list — `SearchAction.PickRecent`
- [ ] AC-W6-041: Tapping the "Clear all" trailing action on the recent-searches header empties the table (subsequent observations emit `[]` and the blank-no-history empty state returns) — `SearchAction.ClearAllRecents` → `recentSearchesRepository.clearAll()`
- [ ] AC-W6-042: The recent searches list is observed via `RecentSearchesRepository.observeRecent(limit=10)` — emissions are automatic on save/delete/clearAll because the repo wraps a Room `Flow`
- [ ] AC-W6-043: `SearchAction.RemoveRecent(query)` exists in the action surface and delegates to `recentSearchesRepository.delete(query)` for future per-row delete affordance — the DS atom does not yet expose a per-row delete control, so no screen-side trigger ships in this iteration
- [ ] AC-W6-044: Recent searches survive process death — persistence is backed by Room (`recent_searches` table); after killing and relaunching the app the list is restored from disk
- [ ] AC-W6-045: The recent-searches table is capped at `MAX_RECENTS` (20) rows server-side in the repo on every `save()` — the oldest entries are trimmed first so the list never grows unbounded
- [ ] AC-W6-046: Tapping a search result persists the active trimmed query via `RecentSearchesRepository.save(query)` — `SearchAction.OnResultClick` → `recentSearchesRepository.save(query.trim())`. This is the primary seed path for recents on a search-as-you-type screen, where users rarely press the IME Search key (AC-W6-038); a blank/whitespace query is a no-op (symmetric with AC-W6-039)
