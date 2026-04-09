# Inconsistency Report

> **Date:** 2026-04-09 | **Audited by:** 5 parallel agents | **Documents scanned:** 16 specs, 10 API docs, 21 skills, 8 agents, 8 plan files

**Total inconsistencies found: 56** (after deduplication across agents)
- Critical: 14
- High: 20
- Medium: 15
- Low: 7

---

## Category A: Encryption & Security (5 issues)

### INC-A01 | CRITICAL | AES-256-GCM vs AES-256-CBC algorithm mismatch

**Plan says:** AES-256-GCM everywhere (wave-0 step 0.3, step 0.R checklist, wave-1 step 1.2, appendices.md)
**Skill says:** AES-256-CBC with PKCS7 padding (`kmp-encryption/SKILL.md` lines 21, 47-48, all examples in `crypto-implementations.md`)

**Why inconsistent:** The plan specifies GCM in 6+ locations. The skill defines CBC in its routing table, examples, and IV handling (16-byte for CBC vs 12-byte for GCM). A developer following the skill produces CBC ciphertext; the review checklist in 0.R rejects anything that isn't GCM.

**Resolution needed:** Choose one algorithm. Update all plan files AND the kmp-encryption skill + examples to match. GCM is authenticated encryption (no separate HMAC needed); CBC requires HMAC for integrity. GCM is more modern but CBC has broader multiplatform compatibility (the skill's stated rationale).

---

### INC-A02 | CRITICAL | Token storage architecture divergence: SecureTokenStorage vs SessionStorage

**Plan says (wave-1 step 1.2):** `expect class SecureTokenStorage` with platform actuals (Android Keystore encrypt/decrypt, iOS Keychain), custom `TokenInterceptor` with Mutex-serialized refresh
**Skill says (kmp-token-management):** `interface SessionStorage` backed by DataStore (plain JSON), uses Ktor's built-in `Auth { bearer { } }` plugin (no custom interceptor, no explicit Mutex)

**Why inconsistent:** These are architecturally incompatible. The plan requires platform-specific expect/actual encryption code. The skill uses a single cross-platform DataStore with no encryption layer. The plan writes a custom Ktor interceptor; the skill uses Ktor's native Auth plugin.

**Resolution needed:** Decide which approach. If security spec 015 mandates encrypted tokens at rest (it does), the skill must be updated to pipe DataStore writes through CryptoProvider. The interceptor approach (custom vs native) also needs a decision — Ktor's native Auth plugin handles refresh serialization internally.

---

### INC-A03 | HIGH | Token management skill describes encryption as optional

**Skill (kmp-token-management/SKILL.md line 109):** "kmp-encryption -- Reference for encrypting sensitive data **if additional security is needed**"
**Spec 015 (security):** "Session tokens: short-lived in memory, long-lived encrypted on disk"
**Plan (wave-1 step 1.2):** Encryption is mandatory (Keystore/Keychain)

**Why inconsistent:** The skill's "if additional security is needed" language implies token encryption is optional. The spec and plan make it mandatory.

---

### INC-A04 | MEDIUM | kmp-data-encryption example uses deprecated MasterKeys in worktrees

**Files:** `.claude/worktrees/*/skills/kmp-data-encryption/examples/sqlcipher-full-db.md` and `.claude/worktrees/*/skills/kmp-encryption/examples/crypto-implementations.md`

Worktree copies still contain `MasterKeys.getOrCreate()` and `EncryptedSharedPreferences` references. Main branch is clean, but worktree agents loading these skills get deprecated patterns.

---

### INC-A05 | LOW | Appendices platform inventory says "AES-256-GCM" — follows plan's incorrect algorithm

**File:** `docs/implementation-plan/appendices.md` line 42
Mirrors the plan's GCM claim. Will need updating once INC-A01 is resolved.

---

## Category B: Chunked Upload Skill vs API (11 issues)

The `kmp-chunked-upload` skill was written against a completely different upload API architecture (S3 presigned URLs, multipart form-data). Every DTO, endpoint path, HTTP method, and response schema diverges from `docs/backend-api/04-upload-flow.md`.

### INC-B01 | CRITICAL | Initiate endpoint path: `/uploads/init` vs `/uploads/initiate`

**Skill:** `POST /uploads/init` (`upload-template.md` line 387)
**API:** `POST /uploads/initiate` (`04-upload-flow.md` line 49)
**Impact:** 404 on every upload attempt.

---

### INC-B02 | CRITICAL | Initiate request DTO: wrong field names, missing fields, extra fields

**Skill:** `filename` (lowercase n), `checksumSha256`, extra `totalChunks`
**API:** `fileName` (capital N), `checksum` (with `sha256:` prefix), no `totalChunks` (server-computed), missing required `parentId`
**Impact:** Server rejects or misparses the request. Uploads go to root (no parentId).

---

### INC-B03 | CRITICAL | Initiate response DTO: skill invents `preSignedUrls`, API returns `chunkSize`/`totalChunks`/`expiresAt`

**Skill:** `InitiateUploadResponse(uploadId, preSignedUrls: List<String>)`
**API:** `{ uploadId, chunkSize, totalChunks, expiresAt }`
**Impact:** Skill is built around S3 presigned URL architecture. Foldio uses server-proxied chunked upload. Entire upload flow design is wrong.

---

### INC-B04 | CRITICAL | Chunk upload: wrong HTTP method, missing chunk index in path

**Skill:** `POST /uploads/{uploadId}/chunks` (multipart form-data)
**API:** `PUT /uploads/{uploadId}/chunks/{chunkIndex}` (raw binary `application/octet-stream`)
**Impact:** 405 Method Not Allowed + wrong URL structure.

---

### INC-B05 | CRITICAL | Chunk upload: checksum as form field vs HTTP header

**Skill:** Checksum sent as form field `checksumSha256`
**API:** Checksum sent as HTTP header `X-Chunk-Checksum` with `sha256:` prefix
**Impact:** Server cannot find checksum, returns `CHUNK_CHECKSUM_MISMATCH`.

---

### INC-B06 | CRITICAL | Chunk indexing: 1-based `partNumber` vs 0-based `chunkIndex`

**Skill:** Sends `partNumber` starting from 1
**API:** Expects `chunkIndex` in path starting from 0
**Impact:** `WRONG_CHUNK_INDEX` error on first chunk (expects 0, gets 1).

---

### INC-B07 | HIGH | Chunk response DTO: all fields wrong

**Skill:** `{ uploadId, partNumber, checksumSha256 }`
**API:** `{ chunkIndex, nextExpectedChunk, lastSuccessfulChunk }`
**Impact:** No resume logic possible — `lastSuccessfulChunk` field missing from skill model.

---

### INC-B08 | CRITICAL | Complete request DTO: wrong body structure

**Skill:** `{ uploadId, chunks: [{ partNumber, checksumSha256 }] }`
**API:** `{ totalChunks, fileChecksum, deviceName?, baseVersionId? }` (uploadId in URL path, not body)
**Impact:** Server rejects completion. Missing `baseVersionId` breaks versioning integration.

---

### INC-B09 | HIGH | Complete response DTO: all fields wrong

**Skill:** `{ uploadId, fileUrl, fileSize, completedAt }`
**API:** `{ contentItemId, fileName, sizeBytes, currentVersionId, versionNumber, downloadUrl, downloadUrlExpiresAt }`
**Impact:** No access to created `contentItemId` or version info after upload.

---

### INC-B10 | HIGH | Resume logic: skill uses local DB, API requires server status check

**Skill:** Resumes from local Room DAO `chunksCompleted`
**API:** Resume requires `GET /uploads/{uploadId}/status` to read `lastSuccessfulChunk` from server
**Impact:** After reinstall or device switch, local DB has no state. Only server knows the true last chunk.

---

### INC-B11 | HIGH | Checksum format: plain hex vs `sha256:` prefix

**Skill:** Returns plain hex string (e.g., `"abc123..."`)
**API:** Requires `sha256:` prefix (e.g., `"sha256:abc123..."`)
**Impact:** `CHUNK_CHECKSUM_MISMATCH` on every chunk.

---

## Category C: Token Management Skill vs API (3 issues)

### INC-C01 | CRITICAL | Token DTO: skill invents nested `user` object that doesn't exist

**Skill (token-template.md):** `AuthInfoSerializable { accessToken, refreshToken, user: UserSerializable }`
**API (00-overview.md TokenDto):** `{ userId, accessToken, refreshToken, onboardingCompleted }` -- flat, no nested user
**Impact:** Deserialization fails on login/register/refresh. Missing `userId` and `onboardingCompleted` fields.

---

### INC-C02 | HIGH | User model fields don't exist in any API endpoint

**Skill:** `User { id, email, username, hasVerifiedEmail, profilePictureUrl }`
**API (02-account.md):** Account returns only `{ email, createdAt }`
**Impact:** `username`, `hasVerifiedEmail`, `profilePictureUrl` cannot be populated from any endpoint.

---

### INC-C03 | CRITICAL | Refresh maps to wrong DTO -- causes logout on every token refresh

**Skill:** Refresh response deserialized as `AuthInfoSerializable` (with nested user)
**API:** Refresh returns flat `TokenDto` -- deserialization fails, auth state cleared, user logged out
**Impact:** Every 2-hour token refresh logs the user out. App is unusable.

---

## Category D: SSE Skill vs API (4 issues)

### INC-D01 | CRITICAL | SSE event type names completely wrong

**Skill (sse-template.md):** Parses `"update"`, `"delete"`, `"complete"`
**API (05-sse-events.md):** Event types are `ITEM_CREATED`, `ITEM_UPDATED`, `ITEM_DELETED`, `UPLOAD_PROGRESS`, `OPERATION_PROGRESS`, `OPERATION_COMPLETED`, `OPERATION_FAILED`, `FULL_SYNC_REQUIRED`, `SESSION_REVOKED`
**Impact:** All events silently dropped. Zero sync functionality.

---

### INC-D02 | CRITICAL | SyncEventDto schema entirely wrong

**Skill:** Parses `{ id, data, version }` from SSE data field
**API:** SyncEventDto is `{ eventId, eventType, itemId, operationId, payload, timestamp }` (payload is double-encoded JSON string)
**Impact:** Complete deserialization failure.

---

### INC-D03 | HIGH | FULL_SYNC_REQUIRED event not handled in skill

**API:** Sent when client reconnects after >5 min disconnect. Client must re-fetch full item tree.
**Skill:** No handler exists.
**Impact:** App shows stale data indefinitely after long disconnects.

---

### INC-D04 | HIGH | SESSION_REVOKED event not handled in skill

**API:** Sent on logout from another device. Client must clear auth and navigate to login.
**Skill:** No handler exists.
**Impact:** User stays authenticated with invalid tokens after remote logout. Security defect.

---

## Category E: Specs vs API Docs (16 issues)

### INC-E01 | HIGH | Password rules contradiction within API docs

**01-authentication.md (register):** Minimum 9 chars + special character
**01-authentication.md (password reset):** Says "same as registration" but describes min 8 chars, no special char mention
**02-account.md (update):** Min 9 chars + all four character classes
**Impact:** Inconsistent validation across register, reset, and update flows.

---

### INC-E02 | CRITICAL | Recents response shape: spec says paginated envelope, API returns plain array

**Spec 002 section 2.4:** `{ items: [...], nextCursor, hasMore }`
**API (GET /items/recents):** Returns `ContentItemDto[]` -- plain array, no pagination envelope
**Impact:** Deserializing array as paginated envelope fails.

---

### INC-E03 | CRITICAL | SESSION_REVOKED missing from spec 006's SSE event catalogue

**Spec 006 section 6.4:** Lists 8 event types
**API (05-sse-events.md):** Defines 9 event types (includes SESSION_REVOKED)
**Impact:** Developers building from spec miss mandatory logout-on-remote-revoke handling.

---

### INC-E04 | CRITICAL | Sync status response fields all wrong in spec

**Spec 006:** `{ lastEventId, connectedDevices, serverTime }`
**API:** `{ pendingEventCount, latestEventTimestamp, latestEventId }`
**Impact:** `connectedDevices` doesn't exist. `lastEventId` -> `latestEventId`. `serverTime` -> `latestEventTimestamp`.

---

### INC-E05 | CRITICAL | OPERATION_PROGRESS payload field names wrong in spec

**Spec 006:** `processedCount`, `totalCount`
**API:** `processed`, `total`, `failed` (failed field missing from spec entirely)
**Impact:** Progress values always zero. Partial-failure count invisible.

---

### INC-E06 | HIGH | OPERATION_FAILED payload schema wrong in spec

**Spec 006:** `failedItems: [{ id, reason }]` (per-item array)
**API:** `{ processed, failed, total, error }` (aggregated counts + single error string)
**Impact:** Per-item failure details don't exist in SSE. Must poll status endpoint instead.

---

### INC-E07 | CRITICAL | Fork endpoint path wrong in spec 007

**Spec 007:** `POST /items/{id}/versions/{conflictVersionId}/fork`
**API:** `POST /content-items/{contentItemId}/versions/{versionId}/fork`
**Impact:** 404 on "keep both" conflict resolution. `/items/` vs `/content-items/` is a different resource.

---

### INC-E08 | HIGH | Fork endpoint marked "not implemented" in spec but fully documented in API

**Spec 007:** "This endpoint does not exist yet"
**API (06-versions.md):** Fully documented with request/response/SSE side effects
**Impact:** Developers may build unnecessary client-side workaround. Fork naming convention also differs (spec: `{name}_{device}_{ts}.ext`, API: `"originalName (copy)"`).

---

### INC-E09 | CRITICAL | conflictVersionId not in 409 VERSION_CONFLICT error response

**Spec 007:** Says client persists `conflictVersionId` from 409 response
**API (09-errors.md, 04-upload-flow.md):** VERSION_CONFLICT details only contain `currentVersionId` -- no `conflictVersionId`
**Impact:** "Keep local" resolution requires `conflictVersionId` to call restore. If it's not in the error response, the entire conflict resolution flow breaks.

---

### INC-E10 | CRITICAL | Account update requires currentPassword -- not mentioned in spec 011

**Spec 011:** "User can update account info and change is reflected immediately"
**API (PATCH /account):** Requires `currentPassword` field on every update (even email-only)
**Impact:** Settings screen missing password confirmation field. All updates fail with 403.

---

### INC-E11 | HIGH | No "manual sync trigger" endpoint exists

**Spec 011:** "Triggering a manual sync shows progress"
**API:** No `POST /sync/trigger` endpoint. Manual sync must be: disconnect SSE, reconnect, or call `GET /sync/status` + `GET /items`.
**Impact:** Developers look for an endpoint that doesn't exist.

---

### INC-E12 | HIGH | Spec 005 has zero API endpoint references

**Spec 005:** Describes versioning operations (list, restore, pin, delete) but cites no endpoints
**API (06-versions.md):** 7 endpoints exist. Also `POST .../versions/cleanup` (bulk delete unpinned) has no spec at all.
**Impact:** Developers implementing versioning from the spec have no API guidance.

---

### INC-E13 | HIGH | Upload chunk size constraints absent from spec 003

**Spec 003:** No mention of chunk sizes
**API:** Default 5 MB, min 5 MB (except last), max 10 MB, server-dictated in initiate response
**Impact:** Client may split chunks incorrectly, causing `WRONG_CHUNK_INDEX` or checksum errors.

---

### INC-E14 | HIGH | Download URL 15-min TTL not mentioned in any spec

**API (03-items.md):** Presigned download URLs expire in 15 minutes
**Specs:** No mention of URL expiry
**Impact:** Large file downloads on slow connections may fail without retry logic.

---

### INC-E15 | HIGH | Batch delete 100-item hard limit not specified in spec 002

**Spec 002:** Says "small selections" vs "large selections" (guideline language)
**API:** Hard 100-item limit on sync batch endpoints; >100 returns error
**Impact:** Developer may treat threshold as flexible, causing API errors.

---

### INC-E16 | HIGH | SSE event DTO has no userId field; spec's event table lists it

**Spec 006:** Event table lists `userId` as key payload field
**API (05-sse-events.md SyncEventDto):** Fields are `eventId, eventType, itemId, operationId, payload, timestamp` -- no `userId`
**Impact:** Any UI showing "who made this change" will have null userId.

---

## Category F: API Service & Pagination Skills vs API (4 issues)

### INC-F01 | HIGH | Search endpoint path wrong in skill

**Skill (kmp-api-service service-template.md):** `/items/search` with `offset` parameter
**API (07-search.md):** `/search` (top-level) with `cursor` parameter (cursor-based, not offset)
**Impact:** 404 on search. Offset pagination logic won't work.

---

### INC-F02 | HIGH | updateItem uses PUT instead of PATCH

**Skill (service-template.md):** `httpClient.put("/items/$id")`
**API (03-items.md):** `PATCH /items/{id}`
**Impact:** 404 or 405 on rename/move.

---

### INC-F03 | HIGH | Pagination DTO includes `prevCursor` that doesn't exist in API

**Skill (paging3-cached.md):** `PaginatedResponse { items, nextCursor, prevCursor }`
**API:** Response has `items`, `nextCursor`, `hasMore` -- no `prevCursor`
**Impact:** `prevCursor` always null. `hasMore` field ignored by skill.

---

### INC-F04 | HIGH | Search result DTO uses wrong field names

**Skill (paging3-remote.md):** `SearchResultDto { id, title, snippet }`
**API (07-search.md):** Returns full `ContentItemDto { id, type, name, parentId, mimeType, sizeBytes, ... }`
**Impact:** `title` and `snippet` don't exist. Search UI shows blank items.

---

## Category G: Password Validation (1 issue)

### INC-G01 | MEDIUM | Password min length: skill says 8, API says 9; missing special char check

**Skill (kmp-error-handling validation-pattern.md):** `password.length < 8`
**API (01-authentication.md):** Minimum 9 characters + special character required
**Skill also missing:** `MISSING_SPECIAL_CHARACTER` enum variant
**Impact:** 8-char passwords pass client validation but fail server-side.

---

## Category H: Plan vs Skills Structure (10 issues)

### INC-H01 | HIGH | UploadManager interface shape: method-per-step (plan) vs Flow-based (skill)

**Plan (step 3.1):** `UploadManager { initiate(), uploadChunk(), complete(), cancel(), getStatus(), resumeFromCheckpoint() }`
**Skill (kmp-chunked-upload):** `interface UploadManager { fun uploadFile(filePath: String): Flow<UploadProgress> }`
**Impact:** WorkManager workers and UI observation code will be incompatible depending on which source the dev follows.

---

### INC-H02 | MEDIUM | safeDatabaseUpdate: plan adds dispatcher param, skill doesn't have it

**Plan (step 0.4):** `safeDatabaseUpdate(dispatcher, update)`
**Skill (kmp-error-handling):** `safeDatabaseUpdate(update)` -- no dispatcher param
**Impact:** Call sites will compile differently.

---

### INC-H03 | MEDIUM | safeDatabaseUpdate vs safeDatabaseCall -- two names

**Plan + kmp-error-handling:** `safeDatabaseUpdate`
**kmp-room-database:** `safeDatabaseCall`
**Impact:** Developers loading different skills create duplicate utilities with different names.

---

### INC-H04 | LOW | Plan omits `typealias EmptyResult<E> = Result<Unit, E>`

**Plan step 0.1:** Defines Result but no EmptyResult typealias
**Skill (kmp-error-handling):** Defines and uses `EmptyResult<E>` extensively
**Impact:** Compilation fails when skill examples reference `EmptyResult`.

---

### INC-H05 | MEDIUM | Plan omits `DataError.Connection` category

**Plan step 0.1:** Only defines `DataError.Remote` and `DataError.Local`
**Skill (kmp-error-handling):** Also defines `DataError.Connection { NOT_CONNECTED, MESSAGE_SEND_FAILED }`
**Impact:** SSE connection errors (steps 2.1, 2.2) have no semantic DataError variant.

---

### INC-H06 | MEDIUM | FoldioTextField uses UiText but UiText defined in later step

**Plan step 0.7:** `FoldioTextField(value, onValueChange, error: UiText? = null)`
**Plan step 0.8:** UiText is defined here
**Impact:** Step 0.7 cannot compile if it references UiText before step 0.8.

---

### INC-H07 | MEDIUM | TextFieldState vs value/onValueChange

**Plan step 0.7:** Uses `value: String, onValueChange: (String) -> Unit` pattern
**Skill (kmp-architecture):** Mandates `TextFieldState` (modern Compose 1.7+ pattern)
**Impact:** Incompatible text field APIs across components.

---

### INC-H08 | HIGH | File share/export missing from plan entirely

**Spec 002 section 2.3:** "User can share a file to another app" (explicit AC)
**Plan:** No step in any wave covers share/export. Not in appendix C platform inventory.
**Impact:** Spec AC with no implementation owner. Requires platform actuals (Android `ACTION_SEND`, iOS `UIActivityViewController`).

---

### INC-H09 | MEDIUM | Upload state machine missing "storage-full" pause state

**Spec 003 section 3.3:** "When device storage fills during upload, upload pauses; session preserved for manual resume"
**Plan step 3.2:** State machine is `pending -> uploading -> paused -> completing -> done/failed` (no storage-full variant)
**Skill (kmp-background-task):** `BackgroundTaskStatus` has no `Paused` variant at all
**Impact:** Mid-upload storage-full pause behavior has no state representation.

---

### INC-H10 | MEDIUM | Three orphaned skills never referenced in any plan step

- `kmp-file-sync` -- covers OCC, FullSyncManager, ConflictResolution (needed in steps 2.3, 4.2)
- `kmp-architecture` -- defines Clean Architecture rules checked in every review
- `kmp-feature-module` -- defines module scaffolding steps needed for every feature
**Impact:** Developers implementing those steps won't know the skills exist.

---

## Category I: Agent Configuration (2 issues)

### INC-I01 | MEDIUM | shared-dev missing kmp-data-encryption skill

**Agent:** `.claude/agents/shared-dev.md`
**Plan:** Step 0.3 (encryption) assigns shared-dev to build Room encryption
**Impact:** shared-dev cannot load the skill that defines encrypted TypeConverters and SQLCipher patterns.

---

### INC-I02 | MEDIUM | code-reviewer missing kmp-architecture skill

**Agent:** `.claude/agents/code-reviewer.md`
**Review checklist:** References Clean Architecture boundaries, MVVM compliance, expect/actual patterns -- all covered by kmp-architecture
**Impact:** Reviewer has no skill reference for the rules it's checking.

---

## Priority Resolution Order

### Must fix before Wave 0 starts (blocks all development):
1. **INC-A01** -- Choose GCM or CBC, update plan + skill + examples
2. **INC-A02** -- Resolve SecureTokenStorage vs SessionStorage architecture
3. **INC-B01 through INC-B11** -- Rewrite kmp-chunked-upload skill to match API
4. **INC-C01 through INC-C03** -- Fix token management DTOs to match TokenDto
5. **INC-D01 through INC-D04** -- Rewrite kmp-sse-client event parsing to match API
6. **INC-H04, INC-H05** -- Add EmptyResult + DataError.Connection to plan step 0.1
7. **INC-H06** -- Move UiText to step 0.1 or remove it from step 0.7's FoldioTextField

### Must fix before Wave 1 starts:
8. **INC-E10** -- Add currentPassword requirement to spec 011 or plan step 5.1
9. **INC-G01** -- Fix password validation (min 9 + special char)
10. **INC-I01, INC-I02** -- Add missing skills to agent definitions

### Must fix before Wave 2 starts:
11. **INC-E03, INC-E04, INC-E05** -- Fix spec 006 SSE event catalogue and field names
12. **INC-F01 through INC-F04** -- Fix API service and pagination skill DTOs

### Must fix before Wave 3 starts:
13. **INC-E02** -- Fix recents response shape in spec 002
14. **INC-H01** -- Decide UploadManager interface shape (method-per-step vs Flow)
15. **INC-H08** -- Add file share/export step to the plan

### Must fix before Wave 4 starts:
16. **INC-E07, INC-E08, INC-E09** -- Fix fork endpoint path, remove stale warning, resolve conflictVersionId gap
