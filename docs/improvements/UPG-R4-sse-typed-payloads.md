---
id: UPG-R4
slug: sse-typed-payloads
severity: High
reported_at: 2026-05-12
---

# UPG-R4 — SSE Retrofit: Typed Payloads + 3 New Events + Conflict Scaffolding

**Feature:** Multi-Device Sync (Wave 3 SSE)
**Primary spec:** `docs/spec-sections/006-multi-device-sync-spec.md`
**Secondary spec:** `docs/spec-sections/007-conflict-resolution-spec.md` (data-layer half)
**API reference:** `docs/backend-api/05-sse-events.md`
**AC baseline:** `docs/acceptance-criteria/AC-006-multi-device-sync.md`
**AC-007 baseline:** none — this upgrade creates the first conflict data-layer ACs

---

## 1. New ACs

All criteria below are ADDITIVE. Every existing AC-006-NNN entry remains binding and is
not re-listed here — see the baseline doc for the complete set.

### Typed Payload Parsing

- [ ] **UPG-R4-001** [MUST] `SyncEventDto` gains a `typedPayload: JsonElement?` field (or
  `kotlinx.serialization.json.JsonObject?`) that deserialises the structured object when
  present and accepts `null` for pre-015 events. The existing `payload: String?` field is
  retained unchanged. Testable: unit-test round-trip of a `FILE_VERSION_CONFLICT_DETECTED`
  wire JSON confirms both `payload` (JSON string) and `typedPayload` (JsonObject) parse
  without error from the same DTO.
  — `05-sse-events.md §SyncEventDto`

- [ ] **UPG-R4-002** [MUST] The mapper (`SyncEventMapper.kt`) prefers `typedPayload` when
  it is non-null; falls back to parsing `payload` only when `typedPayload` is absent.
  Testable: a unit test providing only the legacy `payload` string for
  `ITEM_OPERATION_FAILED` and only `typedPayload` for `FILE_VERSION_CONFLICT_DETECTED`
  both produce correct domain events.
  — `05-sse-events.md §Client implementation guide` item 8

- [ ] **UPG-R4-003** [MUST] All 9 pre-R4 event types (`ITEM_CREATED`, `ITEM_UPDATED`,
  `ITEM_DELETED`, `UPLOAD_PROGRESS`, `OPERATION_PROGRESS`, `OPERATION_COMPLETED`,
  `OPERATION_FAILED`, `FULL_SYNC_REQUIRED`, `SESSION_REVOKED`) continue to parse
  correctly when `typedPayload: null` is present in the wire JSON. Testable: existing
  mapper unit tests pass without modification after the `typedPayload` field is added to
  `SyncEventDto`.
  — `05-sse-events.md §SyncEventDto` ("For pre-015 events this is `null`")

### New Domain Event: ItemOperationFailed

- [ ] **UPG-R4-004** [MUST] `SyncEvent` sealed hierarchy gains a new subtype
  `ItemOperationFailed` with fields: `itemId: String`, `operationId: String`,
  `errorCode: String`, and `eventId: String`. The `errorCode` string must accept any of the
  six documented values (`FILE_NOT_FOUND`, `FILE_DUPLICATE_NAME`, `FILE_CIRCULAR_MOVE`,
  `FILE_ACTIVE_UPLOAD`, `FILE_VERSION_CONFLICT`, `GENERIC`) without crashing for
  future unknown codes.
  — `05-sse-events.md §ITEM_OPERATION_FAILED`

- [ ] **UPG-R4-005** [MUST] The mapper maps `eventType == "ITEM_OPERATION_FAILED"` to
  `SyncEvent.ItemOperationFailed`. The `itemId` and `operationId` fields are read from the
  top-level DTO fields (not from `payload`); `errorCode` and `name` are parsed from
  `payload`'s `ItemOperationFailedPayload` JSON object. If either `itemId` or `operationId`
  is null, the event maps to `SyncEvent.Unknown` (same null-guard pattern as existing types).
  Testable: unit test with the following wire payload produces the correct domain event:

  ```json
  {
    "eventId": 99,
    "eventType": "ITEM_OPERATION_FAILED",
    "itemId": "uuid-item",
    "operationId": "uuid-op",
    "payload": "{\"errorCode\":\"FILE_VERSION_CONFLICT\",\"name\":\"Q3-report.pdf\"}",
    "typedPayload": null,
    "timestamp": "2026-05-12T10:00:00Z"
  }
  ```
  — `05-sse-events.md §ITEM_OPERATION_FAILED`

- [ ] **UPG-R4-006** [MUST] `SyncEventDispatcher` handles `SyncEvent.ItemOperationFailed`
  by logging at debug level and emitting no Room write and no UI signal. The existing
  `OPERATION_FAILED` deferred-log branch must not swallow `ItemOperationFailed` — the two
  event types are distinct. Testable: unit test verifies the dispatcher calls `logger.debug`
  and does not invoke `fileRepository` or `_dispatcherEvents` for this event type.
  — `05-sse-events.md §ITEM_OPERATION_FAILED`, replan R4

- [ ] **UPG-R4-007** [MUST] A burst of `ITEM_OPERATION_FAILED` events for the same
  `operationId` is handled idempotently — each is logged independently, and no Room write
  or crash occurs.
  — `014-reliability-spec.md §14.2`, `05-sse-events.md §ITEM_OPERATION_FAILED`

### New Domain Event: FileVersionConflictDetected

- [ ] **UPG-R4-008** [MUST] `SyncEvent` sealed hierarchy gains `FileVersionConflictDetected`
  with fields:

  | Field | Kotlin type | Nullable | Notes |
  |---|---|---|---|
  | `fileId` | `String` | No | From `typedPayload._type == "ConflictDetected"` |
  | `mineVersionId` | `String?` | Yes | `mine.versionId` — null for initiate-time conflicts |
  | `mineDeviceName` | `String?` | Yes | `mine.deviceName` |
  | `mineModifiedAt` | `String?` | Yes | ISO 8601, `mine.modifiedAt` |
  | `mineSizeBytes` | `Long?` | Yes | `mine.sizeBytes` |
  | `theirsVersionId` | `String` | No | `theirs.versionId` |
  | `theirsDeviceName` | `String?` | Yes | `theirs.deviceName` |
  | `theirsModifiedAt` | `String?` | Yes | ISO 8601, `theirs.modifiedAt` |
  | `theirsSizeBytes` | `Long?` | Yes | `theirs.sizeBytes` |
  | `eventId` | `String` | No | |

  Testable: unit test with the full `ConflictDetectedPayload` JSON below parses all fields
  and nullable fields are correctly absent when not sent.
  — `05-sse-events.md §FILE_VERSION_CONFLICT_DETECTED`

- [ ] **UPG-R4-009** [MUST] The mapper maps `eventType == "FILE_VERSION_CONFLICT_DETECTED"`
  to `SyncEvent.FileVersionConflictDetected` by deserialising `typedPayload` (preferred) or
  `payload` (fallback). The `_type` discriminator field (`"ConflictDetected"`) is present but
  does not need to be stored in the domain model; it is used only to confirm the correct
  payload shape. If `typedPayload` and `payload` are both null, the event maps to
  `SyncEvent.Unknown`. Testable: unit test with the following wire payload:

  ```json
  {
    "eventId": 200,
    "eventType": "FILE_VERSION_CONFLICT_DETECTED",
    "itemId": "uuid-file",
    "operationId": null,
    "payload": "{\"_type\":\"ConflictDetected\",\"fileId\":\"uuid-file\",\"mine\":{\"versionId\":null,\"deviceName\":\"iPhone 15\",\"modifiedAt\":\"2026-05-12T10:00:00Z\",\"sizeBytes\":52428872},\"theirs\":{\"versionId\":\"uuid-v2\",\"deviceName\":\"MacBook\",\"modifiedAt\":\"2026-05-12T10:01:00Z\",\"sizeBytes\":52428872}}",
    "typedPayload": {
      "_type": "ConflictDetected",
      "fileId": "uuid-file",
      "mine": { "versionId": null, "deviceName": "iPhone 15", "modifiedAt": "2026-05-12T10:00:00Z", "sizeBytes": 52428872 },
      "theirs": { "versionId": "uuid-v2", "deviceName": "MacBook", "modifiedAt": "2026-05-12T10:01:00Z", "sizeBytes": 52428872 }
    },
    "timestamp": "2026-05-12T10:01:00Z"
  }
  ```
  — `05-sse-events.md §FILE_VERSION_CONFLICT_DETECTED`

- [ ] **UPG-R4-010** [MUST] `SyncEventDispatcher` handles `SyncEvent.FileVersionConflictDetected`
  by writing a conflict row to the Room `conflicts` table via `ConflictRepository.upsertConflict`.
  Testable: integration test (or ViewModel unit test with a fake `ConflictRepository`) verifies
  that receiving this event results in one `conflicts` row with the correct `fileId`,
  `mineVersionId`, `theirsVersionId`, and `status = "DETECTED"`.
  — `007-conflict-resolution-spec.md §7.2`, replan R4

- [ ] **UPG-R4-011** [MUST] Receiving `FileVersionConflictDetected` for a `fileId` that already
  has an open conflict row replaces (upserts) the existing row rather than inserting a duplicate.
  The primary key constraint on `fileId` in the `conflicts` table enforces this at the Room layer.
  Testable: two sequential `FileVersionConflictDetected` events for the same `fileId` produce
  exactly one row in the `conflicts` table.
  — `016-data-durability-spec.md §16.2`, `007-conflict-resolution-spec.md §7.3`

### New Domain Event: FileVersionConflictResolved

- [ ] **UPG-R4-012** [MUST] `SyncEvent` sealed hierarchy gains `FileVersionConflictResolved`
  with fields:

  | Field | Kotlin type | Nullable | Notes |
  |---|---|---|---|
  | `fileId` | `String` | No | From `typedPayload.fileId` |
  | `kind` | `String` | No | One of `KEEP_MINE`, `KEEP_THEIRS`, `KEEP_BOTH` |
  | `keepBothState` | `String?` | Yes | `PENDING` or `FINALIZED`; only for `kind=KEEP_BOTH` |
  | `newFileId` | `String?` | Yes | Populated when `keepBothState=FINALIZED` |
  | `eventId` | `String` | No | |

  Testable: unit tests cover the three `kind` variants, including the two-step
  `KEEP_BOTH` progression (`PENDING` then `FINALIZED`).
  — `05-sse-events.md §FILE_VERSION_CONFLICT_RESOLVED`

- [ ] **UPG-R4-013** [MUST] The mapper maps `eventType == "FILE_VERSION_CONFLICT_RESOLVED"`
  to `SyncEvent.FileVersionConflictResolved` by deserialising `typedPayload` (preferred)
  or `payload` (fallback). If `typedPayload` and `payload` are both null, the event maps to
  `SyncEvent.Unknown`. Testable: unit test with the following wire payloads for each `kind`:

  `KEEP_MINE` / `KEEP_THEIRS`:
  ```json
  {
    "_type": "ConflictResolved",
    "fileId": "uuid-file",
    "kind": "KEEP_MINE",
    "keepBothState": null,
    "newFileId": null
  }
  ```

  `KEEP_BOTH` (FINALIZED):
  ```json
  {
    "_type": "ConflictResolved",
    "fileId": "uuid-file",
    "kind": "KEEP_BOTH",
    "keepBothState": "FINALIZED",
    "newFileId": "uuid-new-file"
  }
  ```
  — `05-sse-events.md §FILE_VERSION_CONFLICT_RESOLVED`

- [ ] **UPG-R4-014** [MUST] `SyncEventDispatcher` handles `SyncEvent.FileVersionConflictResolved`
  by deleting the matching conflict row via `ConflictRepository.deleteConflict(fileId)`.
  Testable: a conflict row inserted by a prior `FileVersionConflictDetected` is removed
  after the dispatcher processes a matching `FileVersionConflictResolved`.
  — `007-conflict-resolution-spec.md §7.3`, replan R4

- [ ] **UPG-R4-015** [MUST] Receiving `FileVersionConflictResolved` for a `fileId` that has
  no open conflict row is silently ignored (no crash, no Room error). Testable: dispatcher
  processes the event on an empty `conflicts` table without throwing.
  — `014-reliability-spec.md §14.2`

- [ ] **UPG-R4-016** [MUST] For `kind = KEEP_BOTH` with `keepBothState = FINALIZED`, the
  dispatcher deletes the conflict row AND logs the `newFileId` at debug level. The new file
  item itself is surfaced via a separate `ITEM_CREATED` SSE event (existing AC-006-030 path);
  R4 does not duplicate that logic.
  — `05-sse-events.md §Trigger map` (KEEP_BOTH orchestrated re-upload completes →
  `FILE_VERSION_CONFLICT_RESOLVED` + `ITEM_CREATED`)

### ConflictRepository Domain Interface

- [ ] **UPG-R4-017** [MUST] A `ConflictRepository` interface exists in `commonMain` under
  `filemanagement/domain/` (or a new `conflicts/domain/` package — see GAP-R4-001 for the
  module boundary question). The interface exposes at minimum:
  - `suspend fun upsertConflict(conflict: ConflictRecord)` — write on `DETECTED`
  - `suspend fun deleteConflict(fileId: String)` — clear on `RESOLVED`
  - `fun observeConflicts(): Flow<List<ConflictRecord>>` — future UI binding; must exist in the
    interface now so W5' binds without rework
  Testable: a `FakeConflictRepository` can be written against the interface for dispatcher unit tests.
  — `007-conflict-resolution-spec.md §7.2`, replan R4

- [ ] **UPG-R4-018** [MUST] `ConflictRecord` is a domain model (plain data class in `domain/`,
  no Room annotations) with at minimum:
  `fileId: String`, `mineVersionId: String?`, `theirsVersionId: String`, `kind: String?` (null
  until resolved), `status: String` (`"DETECTED"` / `"RESOLVING"` / `"RESOLVED"`),
  `detectedAt: String` (ISO 8601). The domain model must not import any Room or kotlinx.serialization
  annotations — those belong in the data layer entity.
  — `kmp-architecture` skill §Domain layer constraints, `007-conflict-resolution-spec.md §7.4`

- [ ] **UPG-R4-019** [MUST] A Room entity `ConflictEntity` exists in the data layer with the
  same fields as `ConflictRecord` plus `@Entity(tableName = "conflicts")` and `@PrimaryKey`
  on `fileId`. A bidirectional mapper between `ConflictEntity` and `ConflictRecord` exists
  in the data layer (same pattern as `ItemEntity` / `ItemDto` mappers).
  — `016-data-durability-spec.md §16.2`, Room KMP patterns

- [ ] **UPG-R4-020** [MUST] A `ConflictRepositoryImpl` (data layer) implements
  `ConflictRepository` using a `ConflictDao` backed by the Room `conflicts` table.
  The impl is the stub for R4 — no resolution logic, only the `upsertConflict` /
  `deleteConflict` / `observeConflicts` methods. Testable: a Room in-memory database test
  (or a fake DAO test) verifies upsert idempotency and delete on an empty table.
  — replan R4

- [ ] **UPG-R4-021** [MUST] `ConflictRepository` is registered in the Koin DI module
  (`syncModule` or a new `conflictsModule` per GAP-R4-001 resolution) as a singleton bound
  to the `ConflictRepository` interface, never as `ConflictRepositoryImpl` directly.
  Testable: the Koin graph resolves `ConflictRepository` without error (verifiable via a
  Koin test or a smoke `get<ConflictRepository>()` in a test module).
  — `kmp-architecture` skill §DI constraints (AC-006-142 pattern)

### Room Migration

- [ ] **UPG-R4-022** [MUST] `FoldioDatabase` version is bumped from 1 to 2. A `Migration(1, 2)`
  object is provided that creates the `conflicts` table. The migration must not use destructive
  fallback for version 1→2 (destructive fallback was acceptable at v1 creation per PR #58; once
  real data is in the v1 schema the migration must be lossless for the `items` and `remote_keys`
  tables).
  — `016-data-durability-spec.md §16.2`, Room KMP migration docs

- [ ] **UPG-R4-023** [MUST] The `conflicts` entity is listed in `FoldioDatabase`'s `@Database`
  entities array alongside `ItemEntity`, `RemoteKeysEntity`, and `DbVersionEntity`. Testable:
  `./gradlew :composeApp:assembleDebug` succeeds with version 2 and the new entity present
  (Room generates the schema JSON for v2).
  — `FoldioDatabase.kt` current state

- [ ] **UPG-R4-024** [MUST] `ConflictDao` provides at minimum:
  - `@Upsert fun upsert(entity: ConflictEntity)` — for `upsertConflict`
  - `@Query("DELETE FROM conflicts WHERE fileId = :fileId") suspend fun delete(fileId: String)`
  - `@Query("SELECT * FROM conflicts") fun observeAll(): Flow<List<ConflictEntity>>`
  An index on `fileId` is declared via `@Entity(indices = [Index("fileId")])` (or equivalent)
  to support O(1) look-up on `deleteConflict`. Since `fileId` is already the primary key, this
  is automatically indexed by Room; confirm explicitly in the entity declaration.
  — Room KMP patterns, performance req PERF-001

- [ ] **UPG-R4-025** [MUST] The `conflicts` table schema (as Room would generate it) matches
  the Migration declaration declared in UPG-R4-022. Testable: Room's `MigrationTestHelper`
  (or equivalent schema-validation approach) confirms the post-migration schema matches the
  entity definition.
  — `016-data-durability-spec.md §16.2`

### Unknown Event Safety Valve

- [ ] **UPG-R4-026** [MUST] `SyncEvent.Unknown` continues to catch any event type not matched
  by the mapper's `when` branches, including future server event types beyond the 12 currently
  documented. Adding `ITEM_OPERATION_FAILED`, `FILE_VERSION_CONFLICT_DETECTED`, and
  `FILE_VERSION_CONFLICT_RESOLVED` to the `when` must not remove the `else -> Unknown` branch.
  Testable: mapper unit test for `eventType = "FUTURE_UNKNOWN_TYPE"` still returns `Unknown`.
  — AC-006-140, ERR-001

---

## 2. Regression Risk List

The following existing AC-006 criteria are at elevated risk of regression during R4 and MUST
be verified against HEAD after implementation.

| AC | Description | Why at risk | Backward-compat requirement |
|---|---|---|---|
| **AC-006-143** | `SyncEventDto` deserialises all 9 event types; `itemId`, `operationId`, `payload` gracefully null | Adding `typedPayload: JsonElement?` to the DTO changes the DTO's serialization shape. A missing `@SerialName` annotation or a non-nullable `typedPayload` declaration would crash the stream on events where the server sends `"typedPayload": null`. | `typedPayload` must be `= null` defaulted; `@Serializable` `JsonElement?` (or `JsonObject?`) with a default of `null`; `ignoreUnknownKeys = true` on the decoder already covers this in most cases but the field must be explicitly nullable. |
| **AC-006-030 / 031 / 032** | `ITEM_CREATED` triggers fetch and cache insert | The `when` block in the mapper will grow. Verify `ITEM_CREATED` branch is not displaced or shadowed. | No change to the `ITEM_CREATED` branch. |
| **AC-006-040 / 041 / 042** | `ITEM_UPDATED` triggers re-fetch and cache update | Same risk as `ITEM_CREATED`. | No change to the `ITEM_UPDATED` branch. |
| **AC-006-050 / 051 / 052** | `ITEM_DELETED` removes item from Room cache | Same risk. | No change to the `ITEM_DELETED` branch. |
| **AC-006-070 / 071 / 072 / 073** | `OPERATION_PROGRESS / COMPLETED / FAILED` deferred log-only path | The existing `OperationFailed` deferred branch must not be merged with or accidentally consume `ItemOperationFailed` (a different event type). The dispatcher's `when` arms must be distinct. | `ITEM_OPERATION_FAILED` and `OPERATION_FAILED` remain separate event types. `SyncEvent.OperationFailed` (existing) and `SyncEvent.ItemOperationFailed` (new) are distinct sealed subtypes — never collapse them. |
| **AC-006-017 / ERR-004** | BUG-002 401/403 refresh path — `shouldRetry` in `KtorSyncRepository` | R4 adds no new network calls inside the SSE stream itself; the `shouldRetry` method is untouched. However, `ConflictRepository` methods called by the dispatcher on a conflict event are Room operations (no network). Confirm the Room IO stays on `dispatchers.io` and does not interact with the SSE retry logic. | `ConflictRepository` calls inside the dispatcher use `withContext(dispatchers.io)` consistent with the existing `invalidate` and `handleFullSync` pattern; no `shouldRetry` interaction. |
| **AC-006-020 / 021** | Heartbeat watchdog — 60s idle reconnect | `KtorSyncRepository` is unchanged by R4 (parsing is in the mapper, not the repository). Confirm no new code is inserted into `consumeSession` or `openSseFlow`. | `KtorSyncRepository` is read-only for R4. Only `SyncEventDto`, `SyncEventMapper`, `SyncEvent`, `SyncEventDispatcher`, and `FoldioDatabase`/new conflict classes are modified. |
| **AC-006-010 / 011 / 012** | `lastEventId` persistence per event | `parseToDomain` is called inside `consumeSession`; it returns `null` on `Unknown`. The new event types must map to non-null domain events (not `Unknown`) so `eventId` is persisted. A bug where `FILE_VERSION_CONFLICT_DETECTED` falls through to `Unknown` would silently stop advancing the `lastEventId` cursor for those events. | All three new event types must map to named domain subtypes (not `Unknown`) when the payload is well-formed. |
| **AC-006-080 / 082 / 083 / 084** | `FULL_SYNC_REQUIRED` full-tree re-fetch + `lastEventId` anchor | `SyncEventDispatcher.handleFullSync` calls `fileRepository.invalidateAll()` and `syncApiService.getStatus()`. The new `ConflictRepository` is a separate dependency; confirm `handleFullSync` does not need to clear the conflicts table on full sync. | A `FULL_SYNC_REQUIRED` does NOT clear the `conflicts` table in R4. Conflict state is an independent domain concept; clearing it on a file-tree full-sync would discard unconsumed conflict rows. This is a deliberate scope decision — revisit in W5' if needed. [AMBIGUOUS — see GAP-R4-002] |
| **AC-006-090 / 092 / 094** | `SESSION_REVOKED` auth teardown — does not wipe cached files or Room item records | `handleSessionRevoked` calls `sessionManager.clearSession()` and `syncPreferences.clearLastEventId()`. R4 must decide whether `SESSION_REVOKED` also clears the `conflicts` table. | The `conflicts` table is NOT cleared on `SESSION_REVOKED` in R4; it is tied to file content state, not the session, consistent with AC-006-094 ("locally-cached file content and Room item records are not wiped"). |

---

## 3. Agent Scope Declaration

| Agent | Role | Status |
|---|---|---|
| **shared-dev** | MANDATORY. Owns the entirety of R4's code changes: `SyncEvent` sealed hierarchy additions; `SyncEventDto` `typedPayload` field; `SyncEventMapper` parser extensions; `ConflictRepository` domain interface + `ConflictRecord` domain model; `ConflictEntity` + `ConflictDao`; `ConflictRepositoryImpl`; `FoldioDatabase` v1→v2 migration; `SyncEventDispatcher` new branches; Koin DI binding; all unit tests. | Active |
| **presentation-dev** | IDLE. R4 has zero UI changes. `ConflictRepository.observeConflicts()` is wired to the interface for future W5' use, but no ViewModel or screen consumes it in R4. | Idle |
| **android-dev** | IDLE. No new platform `actual` implementations. `FoldioDatabase` is defined in `commonMain` using Room KMP; the platform-specific `FoldioDatabaseConstructor` `actual` objects (`androidMain` / `iosMain`) do not change because the database name and constructor pattern are unchanged — only the schema version increments in `commonMain`. No new Keystore bindings. | Idle |
| **ios-dev** | IDLE. Same rationale as android-dev. No new Keychain bindings, no new BGTaskScheduler work, no platform `actual` gaps introduced. | Idle |
| **designer** | IDLE. R4 is purely a data-layer and infrastructure change. No new UI surfaces, no new design tokens, no new Figma nodes to reference. | Idle |

**Compression:** Upgrade Phase 2 (DESIGN) is skipped. Upgrade Phase 3 dispatches only
`shared-dev`. The Phase 3 TeamCreate team contains a single agent.

---

## 4. Deviation Resolution

No `resolves:` entries are declared in this upgrade's frontmatter. The existing deviation
`DEV-R3-001` (DELETE `/files/{id}` does not enforce OCC) is not closed by R4. R4 adds
SSE-level conflict _detection_ data plumbing; DELETE OCC enforcement remains a separate
backend contract question documented in `DEV-R3-001`.

---

## 5. GAPs — Require Human Resolution Before Phase 3

> **Resolutions (2026-05-12, user decision):**
> - **GAP-R4-001 → RESOLVED:** New `conflicts/` feature module. Place `ConflictRepository`, `ConflictRecord` in `commonMain/conflicts/domain/`; `ConflictEntity`, `ConflictDao`, `ConflictRepositoryImpl`, mappers in `commonMain/conflicts/data/`; Koin bindings in a new `commonMain/conflicts/di/conflictsModule`. `FoldioDatabase` (in `core/database`) keeps the entity registration since Room requires all entities in one `@Database` class, but the `ConflictDao` accessor and the `Migration(1, 2)` live in `conflicts/data/database/`. Rationale: W5' ships full conflict-resolution UI; clean module boundary now avoids refactoring `filemanagement/` imports later.
> - **GAP-R4-003 → RESOLVED:** `typedPayload: JsonElement?` (kotlinx.serialization). Decode per-event in the mapper via `Json.decodeFromJsonElement(PayloadSerializer, element)`. Rationale: forward-flexible if backend later ships arrays/primitives; matches the existing kotlinx.serialization usage in `SyncEventDto`.
> - **GAP-R4-002 → DEFER (non-blocking, user default):** `FULL_SYNC_REQUIRED` does NOT clear the `conflicts` table. Rationale: conflicts are independent of file-data resync; clearing them would silently lose user state. Revisit when W5' lands the resolution UI.
> - **GAP-R4-004 → DEFER (non-blocking):** `ITEM_OPERATION_FAILED` parses from legacy `payload` only for R4. Revisit if backend later adds `typedPayload` for this event.

> **Phase 6c amendment (2026-05-12, post-PR-#59 review):** two reviewer comments were accepted as in-scope contract refinements before merge. Per hard rule 11, the corresponding test edits are documented here so the change is traceable:
>
> - **PR-#59 review comment 1 → ACCEPTED:** `SyncEvent.FileVersionConflictResolved.kind` (currently `String?` + side fields `keepBothState: String?`, `newFileId: String?`) is refactored into a domain sealed type `ConflictKind { KeepMine; KeepTheirs; KeepBoth { Pending; Finalized(newFileId) } }` in `commonMain/conflicts/domain/ConflictKind.kt`. The wire DTO `ConflictResolvedPayload` keeps `kind: String` for forward-compat; the mapper translates. `keepBothState` and `newFileId` are folded into `KeepBoth.Finalized(newFileId)` — `KEEP_BOTH FINALIZED` without a `newFileId` is now structurally rejected to `SyncEvent.Unknown` instead of being silently logged as a half-formed event. Tests `SyncEventMapperTest` and `SyncEventDispatcherTest` updated in the same commit (rule-11 exception: contract intentionally changed; the new R4 surface has no other consumers).
> - **PR-#59 review comment 2 → ACCEPTED:** `SyncEventMapper.toDomain()` switches from `when (eventType: String)` to `when (SyncEventType.fromWire(eventType))` (new `internal enum class SyncEventType` mirroring all 11 wire values). The wire DTO `eventType` stays `String` to preserve forward-compat — unknown values resolve to `null` and the `null` arm of the `when` is the safety valve for `SyncEvent.Unknown`. Compiler enforces exhaustiveness across the known event types; AC-006-140 / UPG-R4-026 (unknown safety valve) is unaffected.

### GAP-R4-001 [BLOCKING] — ConflictRepository module boundary

**Question:** Should `ConflictRepository` and its supporting types (`ConflictRecord`,
`ConflictEntity`, `ConflictDao`) live inside `filemanagement/domain/` and
`filemanagement/data/` (alongside `ItemEntity`, `FileRepository`, etc.) or should they
be scaffolded in a new `conflicts/` feature module (per the `kmp-feature-module` skill
pattern)?

**Evidence for `filemanagement/` placement:**
- The data these types represent (`fileId`, `mineVersionId`, `theirsVersionId`) is deeply
  entangled with file management domain concepts.
- `FoldioDatabase` already holds `ItemEntity`; adding `ConflictEntity` to the same
  database class is simpler than introducing a new module with its own database accessor.
- R4 is a stub — no UI, no navigation; the module would be nearly empty.

**Evidence for new `conflicts/` module:**
- W5' ships a full conflict-resolution UI; a clean module boundary now means W5' does not
  need to refactor imports across the entire `filemanagement/` module.
- The `kmp-feature-module` skill convention favors feature-scoped isolation.
- Prevents `filemanagement/presentation/` from accidentally importing conflict domain types.

**Resolution needed from:** user / architecture lead.
**If unresolved:** Phase 3 cannot be dispatched. The module boundary decision determines
every import path in the implementation.

---

### GAP-R4-002 [NON-BLOCKING] — Should FULL_SYNC_REQUIRED clear the conflicts table?

**Question:** When `FULL_SYNC_REQUIRED` is received (expired `Last-Event-ID`), the
dispatcher clears the file-management Room cache and re-fetches from the server. Should it
also clear the `conflicts` table?

**Arguments for clearing:**
- The conflicts table contains server-side conflict state. After a full sync, the client
  cannot know whether those conflicts are still active or were resolved during the offline
  window. Stale conflict rows could drive incorrect UI in W5'.
- The 5-minute SSE retention window means any conflict event emitted during the gap would
  not be replayed.

**Arguments against clearing:**
- The conflicts table is separate from the file-cache; `FULL_SYNC_REQUIRED` semantics in
  AC-006-082 / AC-006-084 are scoped to the item tree.
- In R4 there is no conflict UI, so stale rows have no user-visible effect.
- W5' will implement `GET /api/v1/files/{id}` re-fetch logic that can reconcile conflict
  state from the server's conflict-detection endpoint.

**Recommended default for R4:** Do NOT clear the `conflicts` table on `FULL_SYNC_REQUIRED`.
Flag in the W5' prompt to reconcile conflict state during that wave's full-sync flow.

**Resolution needed from:** user (confirm or override the recommended default). Non-blocking
for Phase 3 — shared-dev should implement the "do not clear" default and add a TODO comment
referencing this GAP.

---

### GAP-R4-003 [BLOCKING] — `typedPayload` Kotlin type

**Question:** The API doc specifies `typedPayload` as `object?` (a JSON object). Two
implementation options:

**Option A — `JsonElement?` (kotlinx.serialization):**
- Parse the top-level `SyncEventDto` with `typedPayload: JsonElement? = null`.
- In the mapper, detect the event type, then deserialise the `JsonElement` into the
  appropriate payload data class (`ConflictDetectedPayload`, `ConflictResolvedPayload`).
- Requires `@Contextual` or explicit `Json.decodeFromJsonElement`.

**Option B — `JsonObject?` (kotlinx.serialization):**
- Narrower type; fails if the server ever sends a non-object `typedPayload`.
- Simpler mapper extraction: `jsonObject["field"]?.jsonPrimitive?.content`.

**Option C — Inline `@Polymorphic` / `@SerialName` discriminator on a sealed class:**
- The `_type` field in the payload (`"ConflictDetected"`, `"ConflictResolved"`) is a
  natural polymorphic discriminator.
- Requires kotlinx.serialization `@SerialName` on each subclass; more upfront boilerplate
  but cleanest long-term if more `typedPayload` shapes are added.

**Resolution needed from:** user / shared-dev to confirm the preferred serialization
approach. Each option is valid but they affect the DTO and mapper code paths.
**If unresolved:** Phase 3 can proceed with Option B (narrowest safe default) if the user
does not respond. The trade-off is that a non-object `typedPayload` from a future server
event would cause a silent `Unknown` fallback (which is acceptable per ERR-001 semantics).

---

### GAP-R4-004 [NON-BLOCKING] — ITEM_OPERATION_FAILED: payload vs typedPayload

**Question:** The API doc (`05-sse-events.md §ITEM_OPERATION_FAILED`) documents
`ITEM_OPERATION_FAILED` under "spec 010" with only a `payload` field — no `typedPayload`.
However, the SyncEventDto table notes that `typedPayload` is the preferred field for
"spec 015+ events." `ITEM_OPERATION_FAILED` predates spec 015, so its `typedPayload`
is expected to be `null`. This is consistent with the existing pattern (`ITEM_CREATED`,
`ITEM_UPDATED`, `ITEM_DELETED` all have `payload: null`). However, the `ItemOperationFailedPayload`
fields (`errorCode`, `name`) currently live only in the `payload` string — there is no
`typedPayload` shape documented for this event.

**Ambiguity:** Will the server ever begin sending `typedPayload` for `ITEM_OPERATION_FAILED`
in a future spec bump? If so, the current implementation (parse from `payload` string only)
would need to add a `typedPayload` path at that point.

**Recommended default for R4:** Parse `ITEM_OPERATION_FAILED` from `payload` only (as
documented). Add a TODO noting that `typedPayload` support should be checked when
`ITEM_OPERATION_FAILED` is next touched.

**Resolution needed from:** user (confirm whether the backend team plans to add `typedPayload`
for this event type before Phase 3 is complete). Non-blocking — the recommended default
is unambiguously correct per the current API doc.

---

## 6. Migration Declaration

### Room schema bump: v1 → v2

**Motivation:** PR #58 established `FoldioDatabase` at version 1 with a destructive fallback
(no migration objects were registered, only the schema was seeded). R4 is the first schema
change after v1 shipped to users (or to the test environment with real data). The v1→v2
migration must be non-destructive for the `items` and `remote_keys` tables.

**New table**

Table name: `conflicts`

| Column | SQLite type | Kotlin type | Constraints |
|---|---|---|---|
| `fileId` | `TEXT` | `String` | `PRIMARY KEY NOT NULL` |
| `mineVersionId` | `TEXT` | `String?` | nullable |
| `theirsVersionId` | `TEXT` | `String` | `NOT NULL` |
| `kind` | `TEXT` | `String?` | nullable; populated on resolution |
| `status` | `TEXT` | `String` | `NOT NULL`; `"DETECTED"` / `"RESOLVING"` / `"RESOLVED"` |
| `detectedAt` | `TEXT` | `String` | `NOT NULL`; ISO 8601 timestamp |
| `mineDeviceName` | `TEXT` | `String?` | nullable; from `mine.deviceName` |
| `theirsDeviceName` | `TEXT` | `String?` | nullable; from `theirs.deviceName` |
| `mineSizeBytes` | `INTEGER` | `Long?` | nullable |
| `theirsSizeBytes` | `INTEGER` | `Long?` | nullable |

**Primary key:** `fileId` (one row per file in conflict; upsert semantics)

**Index:** `fileId` is the primary key and is therefore automatically indexed by SQLite.
No additional secondary indices are required for R4's access patterns
(`delete(fileId)`, `upsert(entity)`, `observeAll()`).

**Migration SQL (for the `Migration(1, 2)` object):**

```sql
CREATE TABLE IF NOT EXISTS `conflicts` (
    `fileId` TEXT NOT NULL,
    `mineVersionId` TEXT,
    `theirsVersionId` TEXT NOT NULL,
    `kind` TEXT,
    `status` TEXT NOT NULL,
    `detectedAt` TEXT NOT NULL,
    `mineDeviceName` TEXT,
    `theirsDeviceName` TEXT,
    `mineSizeBytes` INTEGER,
    `theirsSizeBytes` INTEGER,
    PRIMARY KEY(`fileId`)
)
```

**`FoldioDatabase` changes required:**

1. `@Database(version = 1)` → `@Database(version = 2)`
2. Add `ConflictEntity::class` to the `entities` array.
3. Add `abstract fun conflictDao(): ConflictDao` abstract accessor.
4. Register the `Migration(1, 2)` object in the platform-specific database builder
   (the `actual` database builder in `androidMain` and `iosMain` — or via the
   `RoomDatabaseBuilder.addMigrations(MIGRATION_1_2)` call in the
   `FoldioDatabaseConstructor` factory, wherever the existing v1 builder is wired).

**Destructive fallback:** Retain the existing `fallbackToDestructiveMigration()` call as
a developer safety net for emulators that pre-date v1. The migration object takes
precedence for v1→v2; destructive fallback only fires for schema versions not covered by
any registered migration (e.g., a dev machine at an ad-hoc version). Do NOT remove it.
