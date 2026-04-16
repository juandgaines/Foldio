# AC-006 — Multi-Device Sync / SSE

> Generated from: `docs/spec-sections/006-multi-device-sync-spec.md`
> Wave: 3 (Real-Time Sync / SSE)
> Date: 2026-04-16

---

## Scope

**In scope:** SSE connection/disconnect lifecycle, `Last-Event-ID` reconnect replay, exponential
backoff, token refresh before reconnect, heartbeat detection, all 9 event types (with Wave 4
consumers DEFERRED), `FULL_SYNC_REQUIRED` full-tree re-fetch, `SESSION_REVOKED` auth teardown,
Wi-Fi gate, sync status indicator (connecting / synced / paused / failed), `lastEventId`
persistence, `GET /sync/status` polling, pull-to-refresh demotion to manual fallback.

**Out of scope for Wave 3 (DEFERRED):** UPLOAD_PROGRESS UI progress bar (Wave 4 upload UI),
OPERATION_PROGRESS / OPERATION_COMPLETED / OPERATION_FAILED UI consumers (Wave 4 batch ops),
conflict detection surfacing (Wave 5), version-restore SSE trigger (Wave 5), Settings Wi-Fi
toggle UI (Wave 6 — settings screen), manual sync trigger UI (Wave 6).

---

## Acceptance Criteria

### SSE Connection & Disconnect

- [ ] AC-006-001: On app launch the client issues `GET /api/v1/sync/events` with a valid `Authorization: Bearer <access_token>` header and establishes an SSE stream. — `006-multi-device-sync-spec.md§6.4`, `05-sse-events.md#Connecting`
- [ ] AC-006-002: The SSE connection is established before the file browser receives its first data so that no item-change events are missed at startup. — `wave-3-sse-sync.md§Step 3.3`
- [ ] AC-006-003: Multiple concurrent SSE connections from different devices on the same account are supported; connecting on device B does not disconnect device A. — `05-sse-events.md#GET /sync/events`
- [ ] AC-006-004: When the SSE stream is closed by the server (e.g., after `SESSION_REVOKED`), the client does not attempt to reconnect. — `05-sse-events.md#SESSION_REVOKED`
- [ ] AC-006-005: When the app is sent to the background and returns to the foreground, the SSE connection is verified as alive; if it has dropped, reconnection is initiated automatically. — `wave-3-sse-sync.md§Step 3.2`

### Reconnect & Last-Event-ID Replay

- [ ] AC-006-010: On reconnect after a network drop, the client sends `Last-Event-ID: <lastKnownEventId>` in the reconnect request header. — `006-multi-device-sync-spec.md§6.4`, `05-sse-events.md#Reconnecting with Last-Event-ID`
- [ ] AC-006-011: The `lastEventId` is updated in local DataStore storage after every received SSE event (not only on disconnect). — `wave-3-sse-sync.md§Step 3.3`
- [ ] AC-006-012: The `lastEventId` is persisted to DataStore on-device so that reconnect replay survives an app kill or device restart. — `wave-3-sse-sync.md§Step 3.3`
- [ ] AC-006-013: On reconnect with a valid `Last-Event-ID`, the server replays all events after that ID; the client processes them in order and the file browser reflects the replayed changes. — `05-sse-events.md#Reconnecting with Last-Event-ID`
- [ ] AC-006-014: If `Last-Event-ID` is omitted (first-ever launch, DataStore empty), the client connects without the header and starts fresh with no replay. — `05-sse-events.md#Server behavior`
- [ ] AC-006-015: Reconnect attempts use exponential backoff: 1 s → 2 s → 4 s → 8 s, capped at 30 s; the sync indicator shows "connecting" during this window. — `wave-3-sse-sync.md§Step 3.2`
- [ ] AC-006-016: A successful reconnect resets the backoff counter back to the initial 1 s delay for any subsequent disconnect. — `wave-3-sse-sync.md§Step 3.2`
- [ ] AC-006-017: Before each reconnect attempt the client refreshes the access token if it is expired or within the refresh window (SSE authenticates once at connect time with the token valid at that moment). — `05-sse-events.md#Client Implementation Guide`, `wave-3-sse-sync.md§Step 3.2`

### Heartbeat Detection

- [ ] AC-006-020: SSE comment lines starting with `:` (e.g., `: heartbeat`) are silently ignored by the client and do not produce any domain event or state change. — `05-sse-events.md#Heartbeat`
- [ ] AC-006-021: If no SSE data or heartbeat comment is received for > 60 s, the client treats the connection as stale and initiates a reconnect. — `wave-3-sse-sync.md§Step 3.1` [AMBIGUOUS: spec says heartbeat is every 30 s but does not define a client-side dead-connection timeout; 60 s (2× heartbeat interval) is a reasonable default — needs human confirmation of the exact threshold]

### Event Type: ITEM_CREATED

- [ ] AC-006-030: Receiving `ITEM_CREATED` triggers a `GET /api/v1/items/{itemId}` fetch and inserts the new item into the Room cache; if the item's parent folder is currently displayed, the list updates automatically without pull-to-refresh. — `05-sse-events.md#ITEM_CREATED`, `wave-3-sse-sync.md§Step 3.3`
- [ ] AC-006-031: A file uploaded on another device triggers `ITEM_CREATED` on this device; the new file appears in the file browser automatically. — `006-multi-device-sync-spec.md§6.3`
- [ ] AC-006-032: A folder created on another device triggers `ITEM_CREATED` on this device; the new folder appears in the file browser automatically. — `006-multi-device-sync-spec.md§6.3`
- [ ] AC-006-033: If the parent folder of the newly created item has not yet been loaded (not in Room cache), the item is stored in cache but the UI does not force-navigate to that folder. — `wave-3-sse-sync.md§Step 3.3`

### Event Type: ITEM_UPDATED

- [ ] AC-006-040: Receiving `ITEM_UPDATED` triggers a `GET /api/v1/items/{itemId}` re-fetch and updates the Room cache entry; the UI reflects the updated name, location, or version. — `05-sse-events.md#ITEM_UPDATED`, `wave-3-sse-sync.md§Step 3.3`
- [ ] AC-006-041: A file renamed on another device triggers `ITEM_UPDATED` on this device; the updated name appears in the file browser automatically without manual refresh. — `006-multi-device-sync-spec.md§6.3`
- [ ] AC-006-042: A file moved on another device triggers `ITEM_UPDATED` on this device; the item moves to its new location in the cache and disappears from its old location in the UI. — `006-multi-device-sync-spec.md§6.3`
- [ ] AC-006-043: `ITEM_UPDATED` received during an in-flight optimistic local rename does not overwrite the optimistic state before the local API call completes; local write wins during its own in-flight window. — `wave-3-sse-sync.md§Step 3.3` [AMBIGUOUS: spec does not define conflict ordering between local optimistic state and a concurrent remote ITEM_UPDATED — human decision needed on "last writer wins" vs "local write wins"]

### Event Type: ITEM_DELETED

- [ ] AC-006-050: Receiving `ITEM_DELETED` removes the item from the Room cache; if the item is currently visible in the file browser, it disappears from the list automatically. — `05-sse-events.md#ITEM_DELETED`, `wave-3-sse-sync.md§Step 3.3`
- [ ] AC-006-051: A file deleted on another device triggers `ITEM_DELETED` on this device; the item disappears from the browser automatically. — `006-multi-device-sync-spec.md§6.3`
- [ ] AC-006-052: If the user is currently viewing a folder that is deleted on another device (receives `ITEM_DELETED` for the current folder), the UI navigates back to the parent folder and shows a brief "This folder was deleted" message. — `wave-3-sse-sync.md§Step 3.3`
- [ ] AC-006-053: If `ITEM_DELETED` is received for an item not present in the local cache, the event is silently ignored (no error shown). — `05-sse-events.md#ITEM_DELETED`

### Event Type: UPLOAD_PROGRESS [DEFERRED — Wave 4]

- [ ] AC-006-060: [DEFERRED — Wave 4] Receiving `UPLOAD_PROGRESS` for an upload initiated on another device updates a visible progress bar showing `(chunkIndex + 1) / totalChunks * 100` percent complete. — `05-sse-events.md#UPLOAD_PROGRESS`
- [ ] AC-006-061: [DEFERRED — Wave 4] `UPLOAD_PROGRESS` events received during `Last-Event-ID` replay are skipped (they are informational only and replaying stale chunk progress has no value). — `006-multi-device-sync-spec.md§6.4`
- [ ] AC-006-062: [DEFERRED — Wave 4] `UPLOAD_PROGRESS` payload is parsed without error even on the device that initiated the upload; the event is handled idempotently regardless of source device. — `05-sse-events.md#UPLOAD_PROGRESS`

### Event Types: OPERATION_PROGRESS / OPERATION_COMPLETED / OPERATION_FAILED [DEFERRED — Wave 4]

- [ ] AC-006-070: [DEFERRED — Wave 4] Receiving `OPERATION_PROGRESS` for an async batch operation updates a progress bar showing `processed / total * 100` percent. — `05-sse-events.md#OPERATION_PROGRESS`
- [ ] AC-006-071: [DEFERRED — Wave 4] Receiving `OPERATION_COMPLETED` dismisses the batch operation progress UI and triggers a refresh of all affected folder listings. — `05-sse-events.md#OPERATION_COMPLETED`
- [ ] AC-006-072: [DEFERRED — Wave 4] Receiving `OPERATION_FAILED` shows a persistent error with the `error` string from the payload and optionally a link to poll `GET /items/batch-{op}-async/{operationId}` for details. — `05-sse-events.md#OPERATION_FAILED`
- [ ] AC-006-073: [DEFERRED — Wave 4] All three operation event types carry `operationId`; UI components key their progress state on `operationId` so concurrent batch ops do not interfere. — `05-sse-events.md#OPERATION_PROGRESS`

### Event Type: FULL_SYNC_REQUIRED

- [ ] AC-006-080: When `FULL_SYNC_REQUIRED` is received, the client calls `GET /api/v1/sync/status` to obtain the `latestEventId`, then fetches the full item tree via paginated `GET /api/v1/items` calls until `hasMore: false`. — `006-multi-device-sync-spec.md§6.4`, `05-sse-events.md#FULL_SYNC_REQUIRED`
- [ ] AC-006-081: During the full-tree re-fetch, the file browser shows the existing cached content (no blank screen) with a "Syncing…" indicator overlay. — CLAUDE.md §Reliability, `006-multi-device-sync-spec.md§6.2`
- [ ] AC-006-082: After the full-tree re-fetch completes, `lastEventId` in DataStore is updated to the `latestEventId` returned by `GET /sync/status` so that subsequent reconnects resume from the correct point. — `05-sse-events.md#FULL_SYNC_REQUIRED`
- [ ] AC-006-083: `FULL_SYNC_REQUIRED` received on reconnect with an expired/unknown `Last-Event-ID` (events older than 5 minutes) correctly triggers the full-sync path (not treated as an error). — `05-sse-events.md#Event retention`
- [ ] AC-006-084: The full-sync re-fetch atomically replaces the Room cache with the freshly fetched data; the user never sees a mix of old-cache and new-server items during the transition. — `wave-3-sse-sync.md§Step 3.3`

### Event Type: SESSION_REVOKED

- [ ] AC-006-090: Receiving `SESSION_REVOKED` immediately clears all local auth state: access token, refresh token, and any session identifiers in secure storage and DataStore. — `006-multi-device-sync-spec.md§6.4`, `05-sse-events.md#SESSION_REVOKED`
- [ ] AC-006-091: After `SESSION_REVOKED` is processed, the app navigates to the login screen within one UI frame; no authenticated screen remains visible. — `006-multi-device-sync-spec.md§6.4`
- [ ] AC-006-092: After `SESSION_REVOKED` the SSE connection is not re-attempted (the server closes it; the client must not reconnect without a new valid session). — `05-sse-events.md#SESSION_REVOKED`
- [ ] AC-006-093: `SESSION_REVOKED` received on device B when the user logs out on device A correctly triggers the logout flow on device B. — `006-multi-device-sync-spec.md§6.4`, `05-sse-events.md#Event Triggering Map`
- [ ] AC-006-094: `SESSION_REVOKED` clears only auth state; locally cached file content and Room item records are not wiped (the user can log back in and resume). — `wave-3-sse-sync.md§Step 3.3`

### Sync Status Indicator

- [ ] AC-006-100: On app launch, before the SSE connection is established, the sync indicator shows "Connecting" (or equivalent). — `006-multi-device-sync-spec.md§6.3`, `wave-3-sse-sync.md§Step 3.3`
- [ ] AC-006-101: Once the SSE connection is established and the first heartbeat or event is received, the sync indicator transitions to "Synced". — `006-multi-device-sync-spec.md§6.3`
- [ ] AC-006-102: When the network drops and SSE disconnects, the sync indicator transitions to "Paused" and the user is notified without a modal interruption. — `006-multi-device-sync-spec.md§6.3`
- [ ] AC-006-103: When sync is paused due to the Wi-Fi-only setting being active on mobile data, the sync indicator shows "Waiting for Wi-Fi" (distinct from generic "Paused"). — `006-multi-device-sync-spec.md§6.3`, `011-user-settings-spec.md§11.3`
- [ ] AC-006-104: When a sync operation fails after exhausting reconnect backoff, the sync indicator transitions to "Failed" and a manual retry control is presented. — `006-multi-device-sync-spec.md§6.3`
- [ ] AC-006-105: Tapping the manual retry control when sync has failed immediately resets the backoff counter and attempts a fresh SSE connection. — `006-multi-device-sync-spec.md§6.3`
- [ ] AC-006-106: When connectivity returns after a drop, the sync indicator transitions from "Paused" → "Connecting" → "Synced" without requiring any user action. — `006-multi-device-sync-spec.md§6.3`, `008-offline-access-spec.md§8.3`
- [ ] AC-006-107: The sync status indicator is visible in the app UI while the app is open (not only in a notification); its location is consistent across screens. — `006-multi-device-sync-spec.md§6.3`

### Wi-Fi Gate

- [ ] AC-006-110: When the Wi-Fi-only sync preference is enabled in DataStore and the device is on mobile data, the SSE connection is not initiated (or is closed if already open). — `006-multi-device-sync-spec.md§6.3`, `011-user-settings-spec.md§11.2`
- [ ] AC-006-111: When the device transitions from mobile data to Wi-Fi with Wi-Fi-only sync enabled, the SSE connection is initiated automatically without requiring any user action. — `006-multi-device-sync-spec.md§6.3`, `011-user-settings-spec.md§11.3`
- [ ] AC-006-112: When the Wi-Fi-only sync preference is disabled while on mobile data, the SSE connection is initiated immediately. — `011-user-settings-spec.md§11.3`
- [ ] AC-006-113: The Wi-Fi gate reads the DataStore preference reactively; a change to the preference takes effect on the active SSE connection without requiring an app restart. — `wave-3-sse-sync.md§Step 3.1`
- [ ] AC-006-114: The Wi-Fi-only gate applies only to the SSE sync connection, not to read operations (browsing Room-cached content) that do not require network. — `006-multi-device-sync-spec.md§6.1`

### Sync Status Endpoint (GET /sync/status)

- [ ] AC-006-120: `GET /api/v1/sync/status` is called with `afterEventId=<lastEventId>` immediately after a `FULL_SYNC_REQUIRED` event to obtain `latestEventId` before starting the full-tree re-fetch. — `05-sse-events.md#Sync Status`, `006-multi-device-sync-spec.md§6.4`
- [ ] AC-006-121: The response fields `pendingEventCount`, `latestEventTimestamp`, and `latestEventId` are all mapped in `SyncStatusDto`; no field is silently dropped. — `05-sse-events.md#GET /sync/status`
- [ ] AC-006-122: `GET /api/v1/sync/status` can be called without `afterEventId` (full window stats); both the with- and without-parameter code paths are exercised in unit tests. — `05-sse-events.md#GET /sync/status`
- [ ] AC-006-123: A non-2xx response from `GET /sync/status` during the `FULL_SYNC_REQUIRED` flow causes the client to retry the status call up to 3 times before surfacing a sync-failed state. — `014-reliability-spec.md§14.2`

### Pull-to-Refresh Demotion

- [ ] AC-006-130: After SSE is active, new changes propagated via SSE events appear in the file browser without requiring a pull-to-refresh. — `wave-3-sse-sync.md§Step 3.3`
- [ ] AC-006-131: Pull-to-refresh remains available as a manual fallback even when SSE is connected; performing a pull-to-refresh triggers a `GET /api/v1/items` re-fetch from the API. — `wave-3-sse-sync.md§Step 3.3`
- [ ] AC-006-132: Pull-to-refresh while SSE is paused (offline or Wi-Fi gate) shows an offline/paused error and does not issue a network request if the device has no connectivity. — `008-offline-access-spec.md§8.3`

### Domain & DI Structure

- [ ] AC-006-140: `SyncEvent` is modeled as a sealed class/hierarchy with one subtype per event type; the `UNKNOWN` case is handled so that future event types from the server do not crash the client. — `wave-3-sse-sync.md§Step 3.1`
- [ ] AC-006-141: `SyncRepository` exposes a `Flow<SyncEvent>` (or equivalent cold/hot stream) from `commonMain`; platform actuals provide the SSE byte-stream implementation. — `wave-3-sse-sync.md§Step 3.1`
- [ ] AC-006-142: The `syncModule` Koin module registers `SyncRepository`, the SSE client, and any platform-specific SSE actual; no sync dependency is registered in `fileManagementModule`. — `wave-3-sse-sync.md§Step 3.3`
- [ ] AC-006-143: `SyncEventDto` is deserialized correctly for all 9 event types; fields `itemId`, `operationId`, and `payload` gracefully accept `null` for event types that omit them. — `05-sse-events.md#SyncEventDto`

---

## Cross-Cutting: Reliability

- [ ] REL-001: When the network drops during an active SSE session, the client transitions to reconnect backoff automatically; no user action is required to resume sync. — `014-reliability-spec.md§14.2`, `006-multi-device-sync-spec.md§6.3`
- [ ] REL-002: During the `FULL_SYNC_REQUIRED` re-fetch or any reconnect attempt, the file browser never shows a blank screen; the last Room-cached state is displayed throughout. — `014-reliability-spec.md§14.2`, CLAUDE.md §Reliability
- [ ] REL-003: If the SSE connection cannot be established after exhausting all backoff retries (permanent failure), the user sees an actionable error message with a manual retry option — not a blank state. — `014-reliability-spec.md§14.3`

---

## Cross-Cutting: Security

- [ ] SEC-001: The SSE connection always uses `Authorization: Bearer <access_token>`; the token is obtained from secure storage (Keystore/Keychain), never from plain SharedPreferences or UserDefaults. — `015-security-spec.md§15.2`, `05-sse-events.md#GET /sync/events`
- [ ] SEC-002: When `SESSION_REVOKED` is processed, both the short-lived access token and long-lived refresh token are deleted from secure storage (Keystore/Keychain); no credential remains on-disk. — `015-security-spec.md§15.3`, `006-multi-device-sync-spec.md§6.4`
- [ ] SEC-003: No auth token, event payload, or user file-name data is written to system logs (Logcat/Console) at any log level in production builds. — `015-security-spec.md§15.2`

---

## Cross-Cutting: Offline

- [ ] OFF-001: When the device is offline (no SSE connection), the file browser continues to serve Room-cached content; the user can navigate previously-loaded folders without error. — `008-offline-access-spec.md§8.3`, CLAUDE.md §Offline
- [ ] OFF-002: When the device is offline, write actions (upload, rename, move, delete) remain disabled in the UI; re-enabling them requires connectivity to be restored and SSE to reconnect. — `008-offline-access-spec.md§8.3`
- [ ] OFF-003: When the device reconnects after being offline, sync resumes automatically; any events missed during the offline window are replayed via `Last-Event-ID` (or a full-sync if the window expired). — `008-offline-access-spec.md§8.3`, `006-multi-device-sync-spec.md§6.3`

---

## Cross-Cutting: Performance

- [ ] PERF-001: SSE event processing (DTO deserialization → domain mapping → Room upsert → UI state update) is performed off the main thread; the UI thread is never blocked by SSE event handling. — CLAUDE.md §Performance, `013-performance-spec.md§13.2`
- [ ] PERF-002: Receiving a burst of rapid SSE events (e.g., batch delete of 50 items) does not cause jank in the file browser list; Room updates are batched or debounced before triggering recomposition. — `013-performance-spec.md§13.3`

---

## Cross-Cutting: Data Durability

- [ ] DUR-001: SSE-driven `ITEM_DELETED` events remove only the Room cache entry; they do not delete any locally-downloaded file bytes from the device file system. — `016-data-durability-spec.md§16.2`
- [ ] DUR-002: A `FULL_SYNC_REQUIRED` re-fetch that overwrites the Room cache does not delete locally-cached file bytes; only the metadata records are replaced. — `016-data-durability-spec.md§16.2`

---

## Platform-Specific Requirements

### Android

- [ ] AND-001: The SSE connection uses OkHttp `EventSource` or Ktor SSE and is managed with lifecycle awareness (paused when app is in the background past a configurable threshold, resumed on foreground). — `wave-3-sse-sync.md§Step 3.2`
- [ ] AND-002: Network connectivity changes are observed via `ConnectivityManager.NetworkCallback`; the SSE connection reacts to network-available / network-lost callbacks without polling. — `wave-3-sse-sync.md§Step 3.2`
- [ ] AND-003: Wi-Fi-only gate reads `NetworkCapabilities.TRANSPORT_WIFI` from `ConnectivityManager` to determine whether the active network is Wi-Fi. — `wave-3-sse-sync.md§Step 3.1`

### iOS

- [ ] IOS-001: The SSE connection uses `URLSession` data stream or equivalent; background reconnect is handled via `URLSessionConfiguration.background` or at minimum an app-foreground lifecycle hook. — `wave-3-sse-sync.md§Step 3.2`
- [ ] IOS-002: Network connectivity changes are observed via `NWPathMonitor`; the SSE connection reacts to path-satisfied / path-unsatisfied events. — `wave-3-sse-sync.md§Step 3.2`
- [ ] IOS-003: Wi-Fi-only gate evaluates `NWPath.usesInterfaceType(.wifi)` to determine whether the active network is Wi-Fi. — `wave-3-sse-sync.md§Step 3.1`

---

## Edge Cases & Error Paths

- [ ] ERR-001: If `SyncEventDto` JSON is malformed or contains an unrecognised `eventType`, the event is silently discarded and a debug-level log entry is written; the SSE connection is not closed. — `wave-3-sse-sync.md§Step 3.1`
- [ ] ERR-002: If `GET /api/v1/items/{itemId}` returns 404 after `ITEM_CREATED` (race condition: item deleted before the re-fetch), the event is discarded silently; no error is shown to the user. — `05-sse-events.md#ITEM_CREATED`
- [ ] ERR-003: If `GET /api/v1/items/{itemId}` returns 404 after `ITEM_UPDATED`, the item is removed from the Room cache (treat as implicitly deleted); the user is not shown an error. — `05-sse-events.md#ITEM_UPDATED`
- [ ] ERR-004: If the access token refresh fails before a reconnect attempt, the client navigates to the login screen rather than indefinitely retrying with an invalid token. — `05-sse-events.md#Client Implementation Guide`
- [ ] ERR-005: Receiving the same `eventId` twice (server duplicate or client replay bug) is handled idempotently; the second occurrence produces no visible change to the UI or Room cache. — `05-sse-events.md#Reconnecting with Last-Event-ID`
- [ ] ERR-006: If `GET /api/v1/sync/status` times out during the `FULL_SYNC_REQUIRED` flow, the client falls back to fetching the full item tree without an `afterEventId` and sets `lastEventId` from the last `ITEM_*` event received in the subsequent stream. — `05-sse-events.md#FULL_SYNC_REQUIRED` [AMBIGUOUS: spec does not define fallback behaviour when `/sync/status` is unavailable — human confirmation needed]

---

## Deferred (out of scope for Wave 3)

| Feature | Wave | Spec reference |
|---|---|---|
| UPLOAD_PROGRESS progress bar UI | Wave 4 | `05-sse-events.md#UPLOAD_PROGRESS` |
| OPERATION_PROGRESS / COMPLETED / FAILED UI consumers | Wave 4 | `05-sse-events.md#OPERATION_PROGRESS` |
| Wi-Fi-only toggle in Settings screen | Wave 6 | `011-user-settings-spec.md§11.3` |
| Manual sync trigger in Settings | Wave 6 | `011-user-settings-spec.md§11.3` |
| Conflict detection & SSE-triggered conflict UI | Wave 5 | `007-conflict-resolution-spec.md` |
| Version-restore `ITEM_UPDATED` consumer | Wave 5 | `005-file-versioning-spec.md` |
