# Code Review: UPG-R4 — SSE Typed Payloads + 3 New Events + Conflict Scaffolding

**Branch:** `feature/r4-sse-typed-payloads`
**Commits reviewed:** `59fd705`, `c01ca93`, `c8c0839`
**Reviewer:** code-reviewer agent
**Date:** 2026-05-12
**Status: PASS**

---

## Summary

All 26 acceptance criteria from the delta doc are satisfied. Architecture is clean — domain
layer has no framework imports, data layer maps correctly, Koin binds the interface. Room
migration SQL matches the schema JSON exactly. The three new event types map to named domain
subtypes (never `Unknown` for well-formed payloads). The `_type` discriminator is handled
transparently by `ignoreUnknownKeys = true`. No existing test files were modified. No
`DEV-NNN` deviations were created. One warning is raised about the `SyncEventDispatcher`
Koin binding exposing the concrete class alongside the interface.

---

## Issues Found

### Critical (Must Fix)

None.

### Warning (Should Fix)

- **[WARN-001]** `SyncModule.kt:60-72` — The Koin binding uses `single<SyncEventDispatcher>(createdAtStart = true) { ... } bind SyncDispatcher::class`. In Koin 4.x this registers the singleton under **both** the concrete `SyncEventDispatcher` type and the `SyncDispatcher` interface. Any caller that does `get<SyncEventDispatcher>()` would succeed and bypass the interface contract, even though `SyncEventDispatcher` is `internal`.

  The idiomatic pattern for this project (per `kmp-architecture` skill: "DI wiring uses interfaces: `singleOf(::Impl) bind Interface::class`") is to register only under the interface key. With `createdAtStart` the correct form is:

  ```kotlin
  single<SyncDispatcher>(createdAtStart = true) {
      SyncEventDispatcher(
          ...
      )
  }
  ```

  This prevents accidental coupling to the concrete class. The current form is not broken — there are zero callers of `get<SyncEventDispatcher>()` outside `SyncModule` — but it creates an open door for future regressions.

### Note (Consider)

- **[NOTE-001]** `SyncEventDispatcher.kt:190-198` — In `handleConflictResolved`, the `FINALIZED` branch logs `newFileId` **before** calling `withContext(dispatchers.io)`, so the log fires on whatever context `handle()` was called from (the application scope's IO dispatcher in production, but `UnconfinedTestDispatcher` in tests). This works correctly today but is a subtle ordering dependency. Moving the debug log inside the `withContext` block alongside the `deleteConflict` call would make the dispatch context uniform and easier to reason about.

- **[NOTE-002]** `MigrationOneToTwoTest.kt:51-58` — The nullable-column assertions check for substrings like `` `mineVersionId` TEXT, `` (with a trailing comma). This works for the current column ordering but would produce a false-positive if a future column were appended between `mineVersionId` and its neighbour — the comma would still be there but from the next column declaration, not from nullability. Consider asserting the absence of `NOT NULL` after the type name instead, e.g.:

  ```kotlin
  assertFalse("`mineVersionId` TEXT NOT NULL" in stmt)
  assertTrue("`mineVersionId` TEXT" in stmt)
  ```

  This is a test-robustness suggestion, not a correctness bug.

- **[NOTE-003]** `SyncEventDto.kt:53-57` — `ConflictDetectedPayload` declares `mine: ConflictSidePayload? = null` (nullable). The spec table for UPG-R4-008 treats `mine` fields as individually nullable (e.g., `mineVersionId: String?`), not the whole `mine` object. The nullable `mine` object is more permissive and safe, but it means a server-side bug that omits the `mine` key entirely would silently yield `mineVersionId = null` rather than surfacing a parse error. This is deliberate (resilience-first) and consistent with the `ignoreUnknownKeys` policy — just noting it.

---

## Upgrade-Specific Checklist

### 1. Additive-only (no breaking changes to existing public APIs)

| File | Verdict | Evidence |
|---|---|---|
| `SyncEvent.kt` | PASS | New sealed subtypes added (`ItemOperationFailed`, `FileVersionConflictDetected`, `FileVersionConflictResolved`). No existing subtypes removed or renamed. |
| `SyncEventDto.kt` | PASS | `typedPayload: JsonElement? = null` added with default `null` — fully backward-compatible. Existing `payload: String?` and all other fields unchanged. |
| `SyncEventMapper.kt` | PASS | New `when` branches added; all 9 pre-R4 branches preserved verbatim. `else -> Unknown` branch preserved at line 81. |
| `SyncEventDispatcher.kt` | PASS | New constructor param `conflictRepository: ConflictRepository` (internal class, not a public API). New `when` arms added; existing `OperationFailed` arm is distinct and not collapsed with `ItemOperationFailed`. |
| `FoldioDatabase.kt` | PASS | Version bumped 1→2, `ConflictEntity::class` added to entities array, `conflictDao()` abstract accessor added. No existing entities or accessors removed. |
| `CoreModule.kt` | PASS | `MIGRATION_1_2` registered via `.addMigrations(MIGRATION_1_2)`. `fallbackToDestructiveMigration` retained as developer safety net. No removals. |
| `InitKoin.kt` | PASS | `conflictsModule` added to module list. No modules removed. |

### 2. No existing tests modified (rule 11)

- `MigrationsTest.kt` deleted — stale file (PR #58 follow-up cleanup per commit `59fd705`). PASS — this is deletion of a dead file, not modification of a passing test.
- All three new test files (`MigrationOneToTwoTest.kt`, `SyncEventMapperTest.kt`, `SyncEventDispatcherTest.kt`) are additive. PASS.

### 3. No new DEV-NNN deviation entries

`docs/deviations/` not touched in this branch. PASS.

### 4. GAP resolutions honored

| GAP | Resolution | Evidence |
|---|---|---|
| GAP-R4-001 | New `conflicts/` module at `conflicts/{domain,data,di}/` | `ConflictRecord.kt`, `ConflictRepository.kt`, `ConflictRepositoryImpl.kt`, `ConflictsModule.kt` all present in the correct package hierarchy. |
| GAP-R4-003 | `typedPayload: JsonElement? = null` in `SyncEventDto` | `SyncEventDto.kt:43`. |

---

## Per-AC Table

| AC | Status | File:Lines | Notes |
|---|---|---|---|
| **UPG-R4-001** | PASS | `SyncEventDto.kt:43` | `typedPayload: JsonElement? = null` declared. `payload: String? = null` unchanged at line 42. |
| **UPG-R4-002** | PASS | `SyncEventMapper.kt:166-175` | `decodePayload()` prefers `typedPayload`; falls back to `payload` string. |
| **UPG-R4-003** | PASS | `SyncEventMapper.kt:34-81` | All 9 pre-R4 branches unchanged. `SyncEventMapperTest.kt:42-159` covers all 9 with `typedPayload: null` on the wire. |
| **UPG-R4-004** | PASS | `SyncEvent.kt:76-81` | `ItemOperationFailed` sealed subtype with `itemId`, `operationId`, `errorCode: String` (raw, not enum), `eventId`. |
| **UPG-R4-005** | PASS | `SyncEventMapper.kt:115-128` | `itemId` and `operationId` guarded null-checks; `errorCode` from `ItemOperationFailedPayload`. Null guards return `Unknown`. `SyncEventMapperTest.kt:165-240` covers the wire payload from the spec exactly. |
| **UPG-R4-006** | PASS | `SyncEventDispatcher.kt:109-119` | `ItemOperationFailed` arm calls `logger.debug` only — no `conflictRepository` call, no `_dispatcherEvents.trySend`. `SyncEventDispatcherTest.kt:211-237` verifies no upsert, no delete, no file-cache invalidation. |
| **UPG-R4-007** | PASS | `SyncEventDispatcher.kt:109-119` | No state written — burst is inherently idempotent. `SyncEventDispatcherTest.kt:239-264` sends 10 events and asserts zero repo calls. |
| **UPG-R4-008** | PASS | `SyncEvent.kt:87-98` | All 9 required fields present with correct Kotlin types and nullability per the spec table. |
| **UPG-R4-009** | PASS | `SyncEventMapper.kt:131-147` | Prefers `typedPayload` via `decodePayload()`. Falls back to `payload`. Both-null returns `Unknown`. `theirsVersionId` null guard at line 140 returns `Unknown`. `SyncEventMapperTest.kt:247-315` covers preferred path, legacy fallback, and both-null. |
| **UPG-R4-010** | PASS | `SyncEventDispatcher.kt:161-183` | `handleConflictDetected` calls `conflictRepository.upsertConflict(...)` inside `withContext(dispatchers.io)`. `SyncEventDispatcherTest.kt:64-99` verifies field mapping and `status = "DETECTED"`. |
| **UPG-R4-011** | PASS | `ConflictEntity.kt:14` + `SyncEventDispatcher.kt:161-183` | `@PrimaryKey val fileId` enforces upsert idempotency at the Room layer. The dispatcher never dedupes — both events reach the DAO. `SyncEventDispatcherTest.kt:102-133` sends 2 sequential detects and asserts 2 upsert calls. |
| **UPG-R4-012** | PASS | `SyncEvent.kt:106-113` | `FileVersionConflictResolved` with `fileId`, `kind`, `keepBothState?`, `newFileId?`, `eventId`. |
| **UPG-R4-013** | PASS | `SyncEventMapper.kt:149-158` | Prefers `typedPayload`; falls back to `payload`. Both-null returns `Unknown`. `SyncEventMapperTest.kt:319-445` covers KEEP_MINE, KEEP_THEIRS, KEEP_BOTH PENDING+FINALIZED, legacy fallback, both-null. |
| **UPG-R4-014** | PASS | `SyncEventDispatcher.kt:185-199` | `handleConflictResolved` calls `conflictRepository.deleteConflict(event.fileId)`. `SyncEventDispatcherTest.kt:136-157` verifies. |
| **UPG-R4-015** | PASS | `SyncEventDispatcher.kt:185-199` | `deleteConflict` always called — no-op on empty table handled by DAO/Room. `SyncEventDispatcherTest.kt:159-183` verifies ghost-file delete doesn't crash. |
| **UPG-R4-016** | PASS | `SyncEventDispatcher.kt:190-196` | `FINALIZED` + `newFileId != null` logs at debug. Delete still fires. `SyncEventDispatcherTest.kt:186-208` verifies delete on FINALIZED. |
| **UPG-R4-017** | PASS | `ConflictRepository.kt:11-17` | Interface in `conflicts/domain/` with `upsertConflict`, `deleteConflict`, `observeConflicts`. `FakeConflictRepository` in test file (line 296-309) confirms the interface is testable without the impl. |
| **UPG-R4-018** | PASS | `ConflictRecord.kt:13-30` | Pure `data class` — no Room, no kotlinx.serialization imports. All required fields plus additional device name and size fields from the schema. `STATUS_*` constants in companion object. |
| **UPG-R4-019** | PASS | `ConflictEntity.kt` + `ConflictEntityMapper.kt` | Entity with Room annotations in data layer. Bidirectional mappers (`toEntity()` / `toDomain()`) at the data layer boundary. |
| **UPG-R4-020** | PASS | `ConflictRepositoryImpl.kt` | `upsertConflict`, `deleteConflict`, `observeConflicts` all implemented. `observeConflicts` maps entities to domain via `toDomain()`. |
| **UPG-R4-021** | PASS | `ConflictsModule.kt:10` | `single<ConflictRepository> { ConflictRepositoryImpl(dao = get()) }` — bound to interface, never concrete class directly. |
| **UPG-R4-022** | PASS | `FoldioDatabase.kt:22` + `Migration_1_2.kt` + `CoreModule.kt:75` | Version = 2. `Migration(1, 2)` provided. `.addMigrations(MIGRATION_1_2)` registered. Non-destructive (adds table only, existing tables untouched). |
| **UPG-R4-023** | PASS | `FoldioDatabase.kt:19` | `ConflictEntity::class` in entities array alongside `DbVersionEntity`, `RemoteKeysEntity`, `ItemEntity`. |
| **UPG-R4-024** | PASS | `ConflictDao.kt` | `@Upsert suspend fun upsert(entity)`, `@Query DELETE ... suspend fun delete(fileId)`, `@Query SELECT * ... fun observeAll(): Flow`. Primary key on `fileId` auto-indexed by SQLite. |
| **UPG-R4-025** | PASS | `Migration_1_2.kt:17-32` + `2.json:143` | Migration SQL and Room schema JSON are structurally identical (same columns, types, nullability, PRIMARY KEY). Room uses `${TABLE_NAME}` placeholder in JSON; migration uses literal `conflicts`. Column order matches. See schema verification note below. |
| **UPG-R4-026** | PASS | `SyncEventMapper.kt:81` | `else -> SyncEvent.Unknown(raw = eventType, eventId = id)` preserved after R4 additions. `SyncEventMapperTest.kt:452-458` explicitly tests `FUTURE_UNKNOWN_TYPE`. |

---

## Schema Verification Note (UPG-R4-025)

Migration SQL (`Migration_1_2.kt:19-32`) — column-by-column comparison with schema JSON (`2.json:143`):

| Column | Migration SQL | Schema JSON createSql |
|---|---|---|
| `fileId` | `TEXT NOT NULL` | `TEXT NOT NULL` |
| `mineVersionId` | `TEXT` (nullable) | `TEXT` (nullable) |
| `theirsVersionId` | `TEXT NOT NULL` | `TEXT NOT NULL` |
| `kind` | `TEXT` (nullable) | `TEXT` (nullable) |
| `status` | `TEXT NOT NULL` | `TEXT NOT NULL` |
| `detectedAt` | `TEXT NOT NULL` | `TEXT NOT NULL` |
| `mineDeviceName` | `TEXT` (nullable) | `TEXT` (nullable) |
| `theirsDeviceName` | `TEXT` (nullable) | `TEXT` (nullable) |
| `mineSizeBytes` | `INTEGER` (nullable) | `INTEGER` (nullable) |
| `theirsSizeBytes` | `INTEGER` (nullable) | `INTEGER` (nullable) |
| `PRIMARY KEY` | `PRIMARY KEY(\`fileId\`)` | `PRIMARY KEY(\`fileId\`)` |

**MATCH — no discrepancy.** Column order, types, nullability, and PK declaration are identical.

---

## Regression Risk Verification Table

| Regression Risk AC | Status | Evidence |
|---|---|---|
| **AC-006-143** — `typedPayload: null` does not crash pre-R4 events | PASS | `typedPayload: JsonElement? = null` with explicit `= null` default (`SyncEventDto.kt:43`). `ignoreUnknownKeys = true` on `payloadJson`. All 9 pre-R4 events tested in `SyncEventMapperTest.kt:42-159`. |
| **AC-006-030/031/032** — `ITEM_CREATED` branch intact | PASS | `SyncEventMapper.kt:34-37` — `ITEM_CREATED` branch unchanged; not shadowed by new branches above it. |
| **AC-006-040/041/042** — `ITEM_UPDATED` branch intact | PASS | `SyncEventMapper.kt:39-43` — unchanged. |
| **AC-006-050/051/052** — `ITEM_DELETED` branch intact | PASS | `SyncEventMapper.kt:45-49` — unchanged. |
| **AC-006-070/071/072/073** — `OPERATION_FAILED` distinct from `ItemOperationFailed` | PASS | `SyncEventMapper.kt:64` (`OPERATION_FAILED`) and `SyncEventMapper.kt:69` (`ITEM_OPERATION_FAILED`) are separate `when` arms. `SyncEvent.OperationFailed` and `SyncEvent.ItemOperationFailed` are distinct sealed subtypes. `SyncEventDispatcher.kt:101-119` handles them in separate branches. |
| **AC-006-017/ERR-004** — BUG-002 SSE 401/403 refresh path | PASS | `KtorSyncRepository.kt` is read-only in this branch. `shouldRetry()` at line 276 is unchanged. `ConflictRepository` calls inside the dispatcher are Room operations (no network interaction). |
| **AC-006-020/021** — Heartbeat watchdog (60s HEARTBEAT_TIMEOUT) | PASS | `KtorSyncRepository.kt:368` — `HEARTBEAT_TIMEOUT = 60.seconds` unchanged. `consumeSession` unchanged. |
| **AC-006-010/011/012** — `lastEventId` persistence per event | PASS | All three new event types (`ItemOperationFailed`, `FileVersionConflictDetected`, `FileVersionConflictResolved`) map to named domain subtypes (not `Unknown`) for well-formed payloads. `parseToDomain()` in `KtorSyncRepository.kt:341-352` calls `setLastEventId(domainEvent.eventId)` before emit — applies to all non-null domain events including the three new ones. |
| **AC-006-080/082/083/084** — `FULL_SYNC_REQUIRED` does NOT clear conflicts table | PASS | `SyncEventDispatcher.kt:138-159` — `handleFullSync` calls only `fileRepository.invalidateAll()` and `syncApiService.getStatus()`. No `conflictRepository` call. GAP-R4-002 resolution honored. |
| **AC-006-090/092/094** — `SESSION_REVOKED` does NOT wipe conflicts table | PASS | `SyncEventDispatcher.kt:202-212` — `handleSessionRevoked` calls only `sessionManager.clearSession()` and `syncPreferences.clearLastEventId()`. No `conflictRepository` call. |

---

## Architecture Compliance Table

| Item | Status | File:Lines |
|---|---|---|
| `ConflictRecord` is a pure domain data class — no Room or kotlinx.serialization annotations | PASS | `ConflictRecord.kt:13-30`. Zero framework imports in the file. |
| `ConflictEntity` has Room annotations; mapping happens in data layer | PASS | `ConflictEntity.kt` — `@Entity`, `@PrimaryKey` from `androidx.room`. `ConflictEntityMapper.kt` — mappers in `conflicts/data/`. Domain models never exposed from `conflicts/data/database/`. |
| Koin binds `ConflictRepository` interface, never `ConflictRepositoryImpl` directly | PASS | `ConflictsModule.kt:10` — `single<ConflictRepository> { ... }`. |
| No `withContext(io)` wrapping around Room calls in `ConflictRepositoryImpl` | PASS | `ConflictRepositoryImpl.kt:13-22` — Room KMP is main-safe; no `withContext` needed and none present. `withContext(dispatchers.io)` is correctly placed in `SyncEventDispatcher` before calling the repository (consistent with existing `invalidate` pattern). |
| `CancellationException` rethrown from general catch blocks | PASS | `SyncEventDispatcher.kt:81-83` — `catch (e: CancellationException) { throw e }` before the general `catch (e: Exception)`. |
| No `withContext(io)` on Room from `ConflictRepositoryImpl` | PASS | Confirmed — zero `withContext` calls in `ConflictRepositoryImpl.kt`. |
| `conflicts/domain/` is in `commonMain` with no platform dependencies | PASS | Package `com.plcoding.foldio.conflicts.domain`. No Android/iOS/Ktor/Room imports. |
| `FoldioDatabase` in `core/database` holds entity registration (Room constraint) | PASS | `FoldioDatabase.kt:14-22` — all entities including `ConflictEntity` registered in one `@Database` class. `ConflictDao` accessor at line 27. |
| `ConflictDao` and `Migration_1_2` in `conflicts/data/database/` (module boundary) | PASS | `ConflictDao.kt` and `Migration_1_2.kt` in `conflicts/data/database/`. |
| `MIGRATION_1_2` imported and registered in `core/di/CoreModule.kt` | PASS | `CoreModule.kt:8,75` — imported from `conflicts.data.database`; registered via `.addMigrations(MIGRATION_1_2)`. |

---

## Commendations

- The `decodePayload()` generic helper (`SyncEventMapper.kt:166-175`) elegantly implements the "prefer typedPayload, fallback to payload" contract with a single call site per event type. `runCatching` at both decode paths ensures a malformed JSON doesn't kill the SSE stream — consistent with the project's ERR-001 resilience policy.

- `ConflictRecord.STATUS_DETECTED` / `STATUS_RESOLVING` / `STATUS_RESOLVED` constants in the companion object prevent magic strings from spreading across the codebase.

- The `CapturingConnection` fake in `MigrationOneToTwoTest.kt` is an elegant solution for schema-SQL verification in `commonTest` without needing `room-testing` (Android instrumented only) or a bundled SQLite driver. The test precisely verifies the SQL string Room would execute at runtime.

- Test coverage is thorough: 9 pre-R4 regression tests, 4 `ItemOperationFailed` tests, 3 `FileVersionConflictDetected` tests (preferred/fallback/both-null), 5 `FileVersionConflictResolved` tests (KEEP_MINE, KEEP_THEIRS, KEEP_BOTH two-step, fallback, both-null), 1 unknown-type test, 7 dispatcher tests. Total: 29 new tests for 26 ACs.

---

## Final Verdict

**PASS.** One warning (WARN-001: concrete type exposed alongside interface in Koin binding) should be addressed before merge but is non-blocking. The upgrade is additive, architecturally sound, and all 26 ACs are satisfied with evidence.
