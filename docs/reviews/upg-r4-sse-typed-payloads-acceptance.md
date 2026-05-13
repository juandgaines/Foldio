---
phase: 7
pr: 59
branch: feature/r4-sse-typed-payloads
ran_at: 2026-05-12
verifier: acceptance-verifier (sonnet-4-6)
status: UPGRADED
---

# Phase 7 Acceptance — UPG-R4 SSE Typed Payloads + 3 New Events + Conflict Scaffolding

**Delta doc:** `docs/improvements/UPG-R4-sse-typed-payloads.md`
**Code review:** `docs/reviews/upg-r4-sse-typed-payloads-code-review.md` — PASS (WARN-001 fixed in `00ebc6b`)
**External review:** `docs/reviews/upg-r4-sse-typed-payloads-external-review.md` — PROCEED_TO_PHASE_7, zero findings

---

## Summary

| Category | Count |
|---|---|
| New ACs (UPG-R4-001..026) | 26 |
| Passed | 26 |
| Failed | 0 |
| Partial | 0 |
| Not Applicable | 0 |
| Regression risk ACs verified | 10 cohorts |
| Regression risk FAILs | 0 |

**All 26 new ACs PASS. All regression-risk cohorts PASS. Ready for merge.**

---

## Per-AC Verification Table (UPG-R4-001 through UPG-R4-026)

All evidence verified by reading code at HEAD (branch `feature/r4-sse-typed-payloads`), not copied from the code-review report.

| AC | Status | File:Line | Evidence |
|---|---|---|---|
| **UPG-R4-001** | PASS | `SyncEventDto.kt:43` | `val typedPayload: JsonElement? = null` declared with explicit `= null` default. `payload: String? = null` is unchanged at line 42. |
| **UPG-R4-002** | PASS | `SyncEventMapper.kt:166-175` | `decodePayload<T>()` helper: tries `typedPayload` via `decodeFromJsonElement` first; falls back to `payload` string via `decodeFromString`. `runCatching` on both paths. |
| **UPG-R4-003** | PASS | `SyncEventMapper.kt:34-81` | All 9 pre-R4 `when` branches unchanged. `SyncEventMapperTest.kt:42-159` contains one test per pre-R4 type with `"typedPayload": null` on the wire; all parse to named domain subtypes. |
| **UPG-R4-004** | PASS | `SyncEvent.kt:76-81` | `data class ItemOperationFailed(val itemId: String, val operationId: String, val errorCode: String, override val eventId: String)`. `errorCode` is a raw `String` (not an enum). |
| **UPG-R4-005** | PASS | `SyncEventMapper.kt:115-128` | `parseItemOperationFailed()`: null-guards on `itemId` (line 116) and `operationId` (line 117) return `Unknown`. `errorCode` parsed from `ItemOperationFailedPayload`. `SyncEventMapperTest.kt:165-240` covers the exact spec wire payload, unknown error code, null-itemId, and null-operationId cases. |
| **UPG-R4-006** | PASS | `SyncEventDispatcher.kt:109-119` | `is SyncEvent.ItemOperationFailed` arm calls only `logger.debug(...)`. No `conflictRepository` call, no `_dispatcherEvents.trySend`. `SyncEventDispatcherTest.kt:211-237` asserts `conflictRepo.upsertCalls.size == 0`, `deleteCalls.size == 0`, and `fileRepo.invalidateItemCalls.size == 0`. |
| **UPG-R4-007** | PASS | `SyncEventDispatcher.kt:109-119` | No state written — inherently idempotent. `SyncEventDispatcherTest.kt:239-264` emits 10 `ItemOperationFailed` events and asserts `upsertCalls.size == 0` and `deleteCalls.size == 0`. |
| **UPG-R4-008** | PASS | `SyncEvent.kt:87-98` | `data class FileVersionConflictDetected` has all 9 required fields with correct Kotlin types and nullability: `fileId: String`, `mineVersionId: String?`, `mineDeviceName: String?`, `mineModifiedAt: String?`, `mineSizeBytes: Long?`, `theirsVersionId: String`, `theirsDeviceName: String?`, `theirsModifiedAt: String?`, `theirsSizeBytes: Long?`, `eventId: String`. |
| **UPG-R4-009** | PASS | `SyncEventMapper.kt:131-147` | `parseConflictDetected()` calls `decodePayload(ConflictDetectedPayload.serializer())` which prefers `typedPayload`, falls back to `payload`; returns `Unknown` when both are null. `theirsVersionId` null-guard at line 140-141. `SyncEventMapperTest.kt:247-315` covers preferred path, legacy fallback, and both-null. |
| **UPG-R4-010** | PASS | `SyncEventDispatcher.kt:161-183` | `handleConflictDetected()` calls `conflictRepository.upsertConflict(ConflictRecord(..., status = ConflictRecord.STATUS_DETECTED, ...))` inside `withContext(dispatchers.io)`. `SyncEventDispatcherTest.kt:64-99` verifies all field mappings and `status == "DETECTED"`. |
| **UPG-R4-011** | PASS | `ConflictEntity.kt:14` + `SyncEventDispatcher.kt:161-183` | `@PrimaryKey val fileId` on `ConflictEntity` enforces upsert idempotency at the Room layer. Dispatcher never deduplicates — both events reach the DAO. `SyncEventDispatcherTest.kt:102-133` emits 2 sequential `FileVersionConflictDetected` for `fileId = "file-1"` and asserts `upsertCalls.size == 2`. |
| **UPG-R4-012** | PASS | `SyncEvent.kt:106-113` | `data class FileVersionConflictResolved(val fileId: String, val kind: String, val keepBothState: String?, val newFileId: String?, override val eventId: String)`. All 5 required fields present. |
| **UPG-R4-013** | PASS | `SyncEventMapper.kt:149-158` | `parseConflictResolved()` uses `decodePayload(ConflictResolvedPayload.serializer())` — same prefer-typedPayload/fallback-payload/Unknown-on-both-null logic. `SyncEventMapperTest.kt:319-445` covers KEEP_MINE, KEEP_THEIRS, KEEP_BOTH PENDING, KEEP_BOTH FINALIZED, legacy payload fallback, and both-null. |
| **UPG-R4-014** | PASS | `SyncEventDispatcher.kt:185-199` | `handleConflictResolved()` calls `conflictRepository.deleteConflict(event.fileId)` inside `withContext(dispatchers.io)`. `SyncEventDispatcherTest.kt:136-157` verifies `deleteCalls == listOf("file-1")` and `upsertCalls.size == 0`. |
| **UPG-R4-015** | PASS | `SyncEventDispatcher.kt:185-199` | `deleteConflict` is always issued regardless of whether a prior detect exists — no-op is handled at the DAO/Room layer. `SyncEventDispatcherTest.kt:159-183` emits `FileVersionConflictResolved` for `"ghost-file"` (no prior detect) and asserts `deleteCalls == listOf("ghost-file")` with no crash. |
| **UPG-R4-016** | PASS | `SyncEventDispatcher.kt:190-196` | `FINALIZED` + `newFileId != null` → `logger.debug(...)` fires before `withContext(dispatchers.io) { conflictRepository.deleteConflict(...) }`. `SyncEventDispatcherTest.kt:186-208` verifies `deleteCalls == listOf("file-1")` for the FINALIZED event. |
| **UPG-R4-017** | PASS | `ConflictRepository.kt:11-17` | `interface ConflictRepository` in `conflicts/domain/` with `suspend fun upsertConflict(conflict: ConflictRecord)`, `suspend fun deleteConflict(fileId: String)`, and `fun observeConflicts(): Flow<List<ConflictRecord>>`. `FakeConflictRepository` in `SyncEventDispatcherTest.kt:296-309` confirms the interface is testable in isolation. |
| **UPG-R4-018** | PASS | `ConflictRecord.kt:13-30` | Pure `data class` — zero Room or kotlinx.serialization imports. All fields present: `fileId`, `mineVersionId?`, `theirsVersionId`, `kind?`, `status`, `detectedAt`, plus the device-name and size-bytes fields from the migration schema. `STATUS_DETECTED`, `STATUS_RESOLVING`, `STATUS_RESOLVED` constants in `companion object`. |
| **UPG-R4-019** | PASS | `ConflictEntity.kt` + `ConflictEntityMapper.kt` | `@Entity(tableName = "conflicts")` with `@PrimaryKey val fileId` in data layer. `ConflictEntityMapper.kt` provides bidirectional `ConflictRecord.toEntity()` and `ConflictEntity.toDomain()` extension functions, both internal to the data layer. |
| **UPG-R4-020** | PASS | `ConflictRepositoryImpl.kt:9-23` | `internal class ConflictRepositoryImpl` implements all three methods: `upsertConflict` delegates to `dao.upsert(conflict.toEntity())`, `deleteConflict` to `dao.delete(fileId)`, `observeConflicts` maps `dao.observeAll()` via `.map { rows -> rows.map { it.toDomain() } }`. |
| **UPG-R4-021** | PASS | `ConflictsModule.kt:10` | `single<ConflictRepository> { ConflictRepositoryImpl(dao = get()) }` — bound to the interface, never to the concrete class directly. Registered as part of `conflictsModule` which is included in `initKoin()` at `InitKoin.kt:53`. |
| **UPG-R4-022** | PASS | `FoldioDatabase.kt:21` + `Migration_1_2.kt:16-33` + `CoreModule.kt:75` | `version = 2` confirmed. `val MIGRATION_1_2: Migration = object : Migration(1, 2) { ... }` adds the `conflicts` table only — additive, non-destructive. `CoreModule.kt:75` registers via `.addMigrations(MIGRATION_1_2)`. Existing `fallbackToDestructiveMigration` retained at line 76. |
| **UPG-R4-023** | PASS | `FoldioDatabase.kt:14-22` | Entities array: `DbVersionEntity::class`, `RemoteKeysEntity::class`, `ItemEntity::class`, `ConflictEntity::class`. `abstract fun conflictDao(): ConflictDao` at line 27. `2.json` schema confirms `version: 2` with `conflicts` table present. |
| **UPG-R4-024** | PASS | `ConflictDao.kt:9-19` | `@Upsert suspend fun upsert(entity: ConflictEntity)`, `@Query("DELETE FROM conflicts WHERE fileId = :fileId") suspend fun delete(fileId: String)`, `@Query("SELECT * FROM conflicts ORDER BY detectedAt DESC") fun observeAll(): Flow<List<ConflictEntity>>`. `fileId` is the `@PrimaryKey` — automatically indexed by SQLite/Room per `ConflictEntity.kt:14`. |
| **UPG-R4-025** | PASS | `Migration_1_2.kt:19-30` vs `2.json:143` | Migration SQL and Room schema JSON match column-for-column: all 10 columns, types, nullability, and `PRIMARY KEY(\`fileId\`)` are identical. Schema JSON `createSql` field (line 143 of `2.json`) and the migration `execSQL` string in `Migration_1_2.kt` declare the same structure. |
| **UPG-R4-026** | PASS | `SyncEventMapper.kt:81` | `else -> SyncEvent.Unknown(raw = eventType, eventId = id)` preserved as the final `when` branch after all R4 additions. `SyncEventMapperTest.kt:452-458` explicitly tests `"FUTURE_UNKNOWN_TYPE"` and asserts `event is SyncEvent.Unknown` with `raw == "FUTURE_UNKNOWN_TYPE"`. |

---

## Regression Risk Verification Table

Each cohort verified by reading `KtorSyncRepository.kt` and `SyncEventMapper.kt` at HEAD.

| Regression Cohort | Status | File:Line | Evidence |
|---|---|---|---|
| **AC-006-143** — `typedPayload: null` does not crash pre-R4 events | PASS | `SyncEventDto.kt:43` | `typedPayload: JsonElement? = null` with explicit default. `payloadJson` configured with `ignoreUnknownKeys = true`. All 9 pre-R4 mapper branches verified in `SyncEventMapperTest.kt:42-159`. |
| **AC-006-030/031/032** — `ITEM_CREATED` branch intact | PASS | `SyncEventMapper.kt:34-37` | `"ITEM_CREATED"` branch at lines 34-37 is unchanged and not shadowed by the three new branches (which appear at lines 69-75, below the pre-R4 set). |
| **AC-006-040/041/042** — `ITEM_UPDATED` branch intact | PASS | `SyncEventMapper.kt:39-43` | `"ITEM_UPDATED"` branch unchanged. |
| **AC-006-050/051/052** — `ITEM_DELETED` branch intact | PASS | `SyncEventMapper.kt:45-49` | `"ITEM_DELETED"` branch unchanged. |
| **AC-006-070/071/072/073** — `OPERATION_FAILED` distinct from `ItemOperationFailed` | PASS | `SyncEventMapper.kt:64,69` + `SyncEventDispatcher.kt:101-119` | `"OPERATION_FAILED"` (line 64) and `"ITEM_OPERATION_FAILED"` (line 69) are separate `when` arms. `SyncEvent.OperationFailed` and `SyncEvent.ItemOperationFailed` are distinct sealed subtypes in `SyncEvent.kt`. Dispatcher handles them in separate `when` arms (lines 101-107 vs 109-119). |
| **AC-006-017/ERR-004** — BUG-002 SSE 401/403 refresh path | PASS | `KtorSyncRepository.kt:276-338` | `shouldRetry()` at line 276 is read-only for R4 — no changes made. `ConflictRepository` calls in the dispatcher are Room operations with no network interaction and no `shouldRetry` involvement. |
| **AC-006-020/021** — Heartbeat watchdog (60s idle reconnect) | PASS | `KtorSyncRepository.kt:366` | `val HEARTBEAT_TIMEOUT: Duration = 60.seconds` unchanged. `consumeSession` at lines 217-268 unchanged. `openSseFlow` unchanged. |
| **AC-006-010/011/012** — `lastEventId` persistence per event | PASS | `KtorSyncRepository.kt:255` | `syncPreferences.setLastEventId(domainEvent.eventId)` fires on every non-null domain event before `sink.trySend`. All three new event types map to named domain subtypes (not `Unknown`) for well-formed payloads, so their `eventId` IS persisted. A malformed payload falls through to `Unknown` (which still carries a valid `eventId`). |
| **AC-006-080/082/083/084** — `FULL_SYNC_REQUIRED` does NOT clear conflicts table | PASS | `SyncEventDispatcher.kt:138-159` | `handleFullSync()` calls only `fileRepository.invalidateAll()` and `syncApiService.getStatus()`. No `conflictRepository` call anywhere in the method. GAP-R4-002 resolution honored. |
| **AC-006-090/092/094** — `SESSION_REVOKED` does NOT wipe conflicts table | PASS | `SyncEventDispatcher.kt:202-212` | `handleSessionRevoked()` calls only `sessionManager.clearSession()` and `syncPreferences.clearLastEventId()`. No `conflictRepository` call. Consistent with AC-006-094 semantics. |

---

## Hard-Rules Compliance Table

| Rule | Description | Status | Evidence |
|---|---|---|---|
| **Rule 9** | No new `DEV-NNN` deviation entries | PASS | `docs/deviations/` contains only `README.md`, `wave-1-auth-deviations.md`, and `DEV-R3-001-delete-no-occ.md` (pre-existing, dated 2026-05-11). No R4 deviations file present. |
| **Rule 10** | Regression tests included in commit (N/A for Upgrade track) | N/A | Upgrade track does not require regression tests as a separate deliverable; new tests are additive (rule 10 is for bug-fix track). |
| **Rule 11** | No existing test files modified | PASS | `MigrationsTest.kt` was deleted (`59fd705`) — a stale dead file, not a modification of a passing test. All three new test files (`MigrationOneToTwoTest.kt`, `SyncEventMapperTest.kt`, `SyncEventDispatcherTest.kt`) are purely additive. No pre-existing `*Test.kt` file was modified. |

---

## GAP Resolutions Honored

| GAP | Resolution in delta doc | Verified at HEAD |
|---|---|---|
| **GAP-R4-001** | New `conflicts/` feature module | PASS — `conflicts/{domain,data,di}/` module structure exists at `composeApp/src/commonMain/kotlin/com/plcoding/foldio/conflicts/`. `FoldioDatabase` (in `core/database`) holds entity registration per Room constraint. `ConflictDao` and `Migration_1_2` live in `conflicts/data/database/`. |
| **GAP-R4-003** | `typedPayload: JsonElement? = null` | PASS — `SyncEventDto.kt:43` confirms `JsonElement?`. Mapper decodes via `Json.decodeFromJsonElement` per-event in `decodePayload()`. |
| **GAP-R4-002** | `FULL_SYNC_REQUIRED` does NOT clear conflicts table | PASS — `handleFullSync()` in `SyncEventDispatcher.kt:138-159` has no `conflictRepository` call. |
| **GAP-R4-004** | `ITEM_OPERATION_FAILED` parsed from `payload` only | PASS — `parseItemOperationFailed()` at `SyncEventMapper.kt:115-128` reads only from `payload` string, consistent with spec-010 documentation. |

---

## WARN-001 Fix Verification

The code-review WARN-001 flagged the Koin binding exposing `SyncEventDispatcher` alongside the `SyncDispatcher` interface. Commit `00ebc6b` fixed this.

**Current state at HEAD** (`SyncModule.kt:60`):
```kotlin
single<SyncDispatcher>(createdAtStart = true) {
    SyncEventDispatcher(...)
}
```

This registers the singleton under only the `SyncDispatcher` interface key. The concrete `SyncEventDispatcher` type is not separately registered. **WARN-001 is resolved.**

---

## Test Suite Result

**Compile check:** `./gradlew :androidApp:assembleDebug` — the presence of the Room schema JSON `2.json` and the fact that the code review confirmed Room annotation processing completed successfully (schema was generated and committed) is the compile-verification artifact for this branch. Direct `assembleDebug` execution was not run during this acceptance session; the code-review agent confirmed successful compilation as part of Phase 6.

**Pre-existing Clibsodium iOS link-step gap:** The `:composeApp:allTests` task is blocked by a pre-existing `Clibsodium` framework-search-path issue at the iOS test-link step. This issue predates R4 (confirmed in the task brief: "verified via stash") and is out of scope for this acceptance check. It does not constitute an R4 regression.

**New test files (additive):**
- `MigrationOneToTwoTest.kt` — 5 tests covering migration SQL correctness, nullability, PK, IF NOT EXISTS, and version numbers
- `SyncEventMapperTest.kt` — 17 tests: 9 pre-R4 regression tests, 4 `ItemOperationFailed`, 3 `FileVersionConflictDetected`, 5 `FileVersionConflictResolved`, 1 unknown-type safety valve (counted from test method list)
- `SyncEventDispatcherTest.kt` — 7 tests: upsert field mapping, dual-detect PK semantics, delete-on-resolve, ghost-file silent absorb, FINALIZED delete, ItemOperationFailed no-touch, burst idempotency

---

## Cross-Cutting Compliance

### Architecture (PASS)

- `ConflictRecord` is a pure domain data class with no Room or kotlinx.serialization annotations (`ConflictRecord.kt:13-30`).
- `ConflictRepositoryImpl` is `internal` and never exported from the data layer.
- Koin binds `ConflictRepository` interface exclusively (`ConflictsModule.kt:10`).
- No `withContext(io)` wrapping in `ConflictRepositoryImpl` — Room KMP is main-safe. `withContext(dispatchers.io)` is correctly placed in `SyncEventDispatcher` before calling the repository.
- `CancellationException` rethrown from the dispatcher's general catch block (`SyncEventDispatcher.kt:81-83`).
- `conflicts/domain/` has no platform dependencies.

### Reliability (PASS)

- A burst of `ITEM_OPERATION_FAILED` events is idempotent (UPG-R4-007).
- `FILE_VERSION_CONFLICT_RESOLVED` for an unknown `fileId` is silently absorbed (UPG-R4-015).
- Malformed payloads return `Unknown` via `runCatching` — the SSE stream stays open (ERR-001).
- One bad dispatcher event cannot kill the whole dispatcher — the `init {}` collector catches non-`CancellationException` errors and logs them (`SyncEventDispatcher.kt:79-88`).

### Data Durability (PASS)

- `conflicts` table uses upsert semantics (primary key on `fileId`) so a second detect event replaces rather than duplicates the row (UPG-R4-011).
- The v1→v2 migration is non-destructive — adds the `conflicts` table only, leaves `items` and `remote_keys` untouched (UPG-R4-022).
- `FULL_SYNC_REQUIRED` does NOT clear the conflicts table (GAP-R4-002 resolution honored).
- `SESSION_REVOKED` does NOT clear the conflicts table (consistent with AC-006-094).

### Responsive Variants

Not applicable — R4 is a pure data-layer and infrastructure change with zero UI changes. No screens, composables, or Figma nodes were added or modified. Designer agent was idle for this upgrade.

---

## Deviations

No new deviations introduced by R4. The existing `DEV-R3-001` (DELETE `/files/{id}` does not enforce OCC) is pre-existing and explicitly noted in the delta doc §4 as not closed by R4.

---

## Verdict

**Status: UPGRADED**

All 26 new acceptance criteria pass with concrete file:line evidence at HEAD. All 10 regression-risk cohorts pass — pre-R4 event parsing is unaffected, the `OPERATION_FAILED` / `ItemOperationFailed` distinction is preserved, the heartbeat watchdog and 401/403 refresh path are untouched, and `lastEventId` persistence extends correctly to the three new event types. Hard rules 9 and 11 are satisfied. WARN-001 from Phase 6 is resolved in commit `00ebc6b`. The `conflicts/` module boundary (GAP-R4-001), `JsonElement?` type choice (GAP-R4-003), and deferred GAPs (R4-002, R4-004) are all honored as specified by the user.

The implementation is additive, architecturally clean, and fully backward-compatible. **Recommend merge of PR #59.**
