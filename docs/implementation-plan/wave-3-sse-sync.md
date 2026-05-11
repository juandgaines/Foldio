# Wave 3 -- Real-Time Sync / SSE (Spec 006)

> **⚠️ Superseded (2026-05-11)** by **R4** in `replan-2026-05-07.md` (12 events with `typedPayload`, three new conflict-detection events, conflict repository + Room table). Kept as historical record only.

**Goal:** Automatic cross-device sync via Server-Sent Events. Changes on one device appear on all others without manual refresh. Offline/reconnect handled gracefully.
**Blocks:** Wave 4 batch ops (need SSE for async operation progress)
**Steps:** 3 code + 1 review

---

## Step 3.1 -- SSE Domain & Client

**Agents:** spec-analyzer (checklist), shared-dev (code)
**Scope:** `sync/domain/`, `sync/data/`
**Size:** M (~350 lines)

**Deliverables:**
- Acceptance checklist AC-006-xxx
- `SyncEvent` sealed hierarchy (ITEM_CREATED, ITEM_UPDATED, ITEM_DELETED, UPLOAD_PROGRESS, OPERATION_PROGRESS, OPERATION_COMPLETED, OPERATION_FAILED, FULL_SYNC_REQUIRED, SESSION_REVOKED)
- `SyncEventDto` + mapper (eventId, eventType, itemId, operationId, payload, timestamp)
- `SyncRepository` interface (connect, disconnect, events Flow, lastEventId)
- SSE client implementation with `Last-Event-ID` reconnect replay
- Heartbeat detection (30s comment, ignore in domain layer)
- Wi-Fi gate (reads DataStore preference, pauses SSE on mobile data)

**API:** `GET /sync/events` (SSE stream), `GET /sync/status`

---

## Step 3.2 -- SSE Platform Actuals

**Agents:** android-dev, ios-dev
**Scope:** `androidMain/sync/`, `iosMain/sync/`
**Depends on:** Step 3.1
**Parallel:** android-dev and ios-dev work simultaneously
**Size:** M (~300 lines total, ~150 per platform)

**Deliverables:**
- Android: OkHttp EventSource or Ktor SSE with lifecycle-aware connection
- iOS: URLSession-based SSE, background reconnect handling
- Both: Automatic reconnect with exponential backoff (1s, 2s, 4s, 8s, max 30s)
- Both: Token refresh before reconnect (SSE authenticates once at connect time)

---

## Step 3.3 -- SSE Integration & Sync Wiring

**Agents:** shared-dev, presentation-dev
**Scope:** `sync/di/`, wiring into `fileManagementModule` from Wave 2
**Depends on:** Steps 3.1-3.2, Wave 2 (FileRepository to invalidate)
**Size:** S (~300 lines)

**Deliverables:**
- `syncModule` Koin module (SSE client, SyncRepository, platform SSE actual)
- Wire into root `appModule`
- SSE event → FileRepository invalidation:
  - `ITEM_CREATED` → re-fetch parent folder
  - `ITEM_UPDATED` → re-fetch affected item
  - `ITEM_DELETED` → remove from Room
  - `FULL_SYNC_REQUIRED` → full item tree re-fetch via paginated `GET /items`
  - `SESSION_REVOKED` → clear auth state, navigate to login
- Sync status indicator in UI (connecting / synced / paused / error)
- Replace pull-to-refresh as primary update mechanism (pull-to-refresh remains as manual fallback)
- Persist `lastEventId` in DataStore for reconnect across app restarts

---

## Step 3.R -- Wave 3 Review

**Agents:** code-reviewer, acceptance-verifier

**Architecture & code checklist:**
- [ ] SSE reconnect with `Last-Event-ID` replay
- [ ] Exponential backoff on reconnect (1s→2s→4s→8s→30s cap)
- [ ] Token refresh before reconnect
- [ ] FULL_SYNC_REQUIRED triggers paginated item tree fetch
- [ ] SESSION_REVOKED clears auth + navigates to login
- [ ] Wi-Fi gate pauses SSE on mobile data
- [ ] Heartbeat comments ignored
- [ ] Sync status visible in UI
- [ ] `lastEventId` persisted across app restarts
- [ ] AC-006-xxx full mapping

**Human verification checklist (ordered test script):**

> Requires two devices (or device + emulator) on same account.

1. **Auto-refresh** — Create folder on device A → appears on device B automatically (no pull-to-refresh needed)
2. **Rename sync** — Rename folder on device A → name updates on device B
3. **Delete sync** — Delete folder on device A → disappears from device B
4. **Move sync** — Move item on device A → reflected on device B
5. **Sync indicator** — Observe sync status: "connecting" on app launch → "synced" after connected
6. **Offline** — Disconnect device B → indicator shows paused → reconnect → sync resumes, changes caught up
7. **App kill recovery** — Kill app → reopen → SSE reconnects with Last-Event-ID, no missed events
8. **Session revocation** — Log out on device A → device B navigates to login screen
9. **Wi-Fi gate** — Enable Wi-Fi-only sync → switch to mobile data → sync pauses → switch to Wi-Fi → resumes
