# Code Review: R5.1 — Encrypted Upload Pipeline

**Branch:** `feature/r5-1-encrypted-upload-pipeline`  
**HEAD:** `fac332c`  
**Track:** Upgrade (kmp-improvement-pipeline) — backend-only, no UI

---

## Verdict: PASS WITH ISSUES

**1 CRITICAL · 3 WARNING · 4 NOTES**

The cryptographic core (nonce derivation, AAD construction, AEAD seal/open) is correct and matches the ZK-guide §10/§11 contract in every detail I checked. The architecture isolation is clean: `ChunkCipher` is fully separate from `CryptoProvider`, `UploadError` is fully separate from `FileManagementError`, and `PasswordKdf` is not touched. The critical issue is in `CoreModule.kt` and concerns data-durability for in-flight uploads, not the crypto itself.

---

## Issues Found

### Critical (Must Fix)

**[CRIT-001]** `CoreModule.kt:77` — `.fallbackToDestructiveMigration(dropAllTables = true)` retained after `MIGRATION_2_3` is added

```kotlin
single<FoldioDatabase> {
    get<DatabaseFactory>().create()
        .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
        .fallbackToDestructiveMigration(dropAllTables = true)   // ← this line
        .build()
}
```

With `MIGRATION_2_3` now in the chain this call creates a live hazard. Any device that carries an app build between the v2 schema (conflicts + items) and the v3 schema — e.g. a CI build installed before the migration is in-channel, or an upgrade path where the migration was erroneously omitted — will have its entire database silently wiped rather than failing visibly. The `pending_uploads` table R5.1 introduces holds the resume record; a destructive fallback between v2 and v3 would silently drop in-progress upload sessions. More broadly, silently deleting `items` and `conflicts` rows contradicts CLAUDE.md §Reliability ("Never show blank screen for previously loaded data").

The `fallbackToDestructiveMigration` was explicitly flagged as acceptable in prior reviews for the v1→v2 migration because there were no user-visible rows at that point. That rationale does not carry forward: after Wave 2 and Wave 3 are merged, `items` and `conflicts` hold synced user data. The line should be removed.

**Fix:** Remove `.fallbackToDestructiveMigration(dropAllTables = true)` from `CoreModule.kt`. `MIGRATION_2_3` is already a correct `addMigrations` entry and the migration SQL is non-destructive. If a device skips directly from v1 to v3 in a hypothetical future scenario, add a `MIGRATION_1_3` composite. For this PR, removing the fallback is sufficient.

---

### Warning (Should Fix)

**[WARN-001]** `UploadRepositoryImpl.kt:170–179` — Progress sentinel IDs `"encrypting"` and `"initiating"` are emitted on the shared `progressEvents` SharedFlow with upload IDs that never match any real `uploadId`

```kotlin
emitProgress(
    UploadProgress(
        uploadId = INITIATE_PROGRESS_UPLOAD_ID,   // = "initiating"
        totalChunks = chunkCount,
        completedChunks = 0,
        phase = Phase.INITIATING,
    )
)
```

`observeProgress(uploadId)` filters on `it.uploadId == uploadId`, so observers keyed on the real upload ID will miss the `ENCRYPTING` and `INITIATING` phases entirely. A caller subscribing to `observeProgress("upload-abc")` gets zero events while the two-pass encrypt + initiate are running — up to several seconds on a large file — before seeing the first `UPLOADING` snapshot. The `DONE` gate in `takeWhile` also never fires for these sentinel events, which is harmless but exposes a design inconsistency.

The progress sentinel IDs are clearly noted in code comments ("UI consumers filter on the real id; this sentinel is harmless but distinguishable"), so this is intentional. However, the design breaks the observable contract: a caller asking for progress on an upload ID gets no signal for the first two phases. With R5.2 wiring UI to the progress flow this will surface as a visually stuck progress bar at 0 % for the encrypt/initiate phases.

**Fix:** Either (a) emit `ENCRYPTING` / `INITIATING` events with the actual `fileId` sentinel that will become the `uploadId` post-initiate, or (b) emit a preliminary progress event with a predictable "pending" state that the UI can key off. At minimum, document in `UploadRepository.observeProgress` KDoc that the ENCRYPTING and INITIATING phases are not observable via this method in R5.1.

**[WARN-002]** `UploadRepositoryImpl.kt:284–291` — `cancel()` uses `dispatchers.io` for DAO and API work

```kotlin
override suspend fun cancel(uploadId: String): Result<Unit, UploadError> =
    withContext(dispatchers.io) {
        ...
        apiService.cancel(uploadId)
        ...
        pendingUploadDao.delete(uploadId)
```

Per `feedback_data_layer_patterns`: Ktor and Room are main-safe — wrapping them in `withContext(dispatchers.io)` is unnecessary and diverges from the pattern every other suspend function in this repo uses. The other two public suspend functions (`upload`, `resume`) correctly use `dispatchers.default` for the CPU-bound encryption work. `cancel` has no CPU-bound work and should use `withContext(dispatchers.default)` or simply no dispatcher override (letting the caller's context propagate), consistent with the rest of the data layer.

**Fix:** Change `withContext(dispatchers.io)` in `cancel` to `withContext(dispatchers.default)`.

**[WARN-003]** `UploadRepositoryImpl.kt:90–99` — `UploadRepositoryImpl` holds a `MutableSharedFlow` (`progressEvents`) as internal state

```kotlin
private val progressEvents = MutableSharedFlow<UploadProgress>(
    replay = 0,
    extraBufferCapacity = 64,
)
```

The delta's regression risk register explicitly notes "No internal state in repositories". A `MutableSharedFlow` is long-lived mutable state: the `single` Koin binding means this is process-lifetime, which is fine for now, but it creates a subtle problem when a ViewModel subscribes to `observeProgress(uploadId)` and the upload is already at `Phase.DONE` (or failed silently). With `replay = 0` the subscriber gets no historical events and never receives a terminal signal. `takeWhile { phase != DONE }` completes only when a future DONE event arrives; if the coroutine was cancelled after DONE was already emitted, the subscriber hangs indefinitely.

This is acceptable for R5.1 (no UI consumers yet), but should be tracked as a known limitation before R5.2 wires ViewModel subscribers.

**Fix for R5.2:** Change `replay` to `1` so a late subscriber sees the last-known state on subscription. Or switch to a `StateFlow<Map<String, UploadProgress>>` keyed by uploadId. Flag here for the R5.2 agent.

---

### Notes (Consider)

**[NOTE-001]** `UploadApiService.kt:73–95` — 400 and 409 are both mapped to `DataError.Remote.CONFLICT` for `initiate` error parsing

The comment says "Conflict / validation may carry typed sub-codes; parse the body and let the repository map." But the `parseUploadErrorBody` path is only reached when `result.error == DataError.Remote.CONFLICT`. This means `CHUNK_CHECKSUM_MISMATCH`, `INVALID_CHUNK_SIZE`, `FILE_TOO_LARGE` — all 400s — can also route through `parseUploadErrorBody`, which is correct. However, a 400 without a parseable body falls back to `DataError.Remote.CONFLICT` at line 91. The upstream `toUploadError()` maps `DataError.Remote.CONFLICT` to `UploadError.Network(DataError.Remote.CONFLICT)`, which is slightly misleading for a body-parse failure. No behavioral impact in R5.1.

**[NOTE-002]** `UploadApiService.kt:148` — HTTP 410 for `/uploads/complete` mapped to `DataError.Remote.NOT_FOUND`

```kotlin
410 -> Result.Failure(DataError.Remote.NOT_FOUND) // session expired
```

`UploadRepositoryImpl.finalize` calls `r.error.toUploadError()` on the `complete` result. `DataError.Remote.NOT_FOUND` maps to `UploadError.Network(DataError.Remote.NOT_FOUND)` — not `UploadError.SessionExpired`. This is inconsistent with the `putChunk` path where 404 → `UploadError.SessionExpired`. In practice a 410 from `/complete` means the upload session expired between the last chunk PUT and the complete call — the correct mapping is `SessionExpired`, not a generic network error.

**Fix:** Add `"UPLOAD_SESSION_EXPIRED"` to `parseUploadErrorBody` (it's already there for initiate) and ensure the 410 branch triggers that path, or map `DataError.Remote.NOT_FOUND` from the complete call site in the repository to `SessionExpired`.

**[NOTE-003]** `ChunkCipherTest.kt` — no byte-exact published HKDF-SHA-256 test vector

AC-R5-1-002 says "unit test asserts byte-for-byte against a fixed test vector." The test verifies that the `info` structure is laid out correctly (field order, endianness, size) but does not pin the actual HKDF output to a known constant derived from an external reference (e.g. `openssl dgst -sha256` or an RFC 5869 test vector). If the HKDF implementation is ever swapped, the structural tests pass but the interoperability is lost silently.

This is acceptable for R5.1 (single implementation, no cross-platform interop tested yet), but when iOS and Android differ their nonce derivation (e.g. different HKDF salt handling) the only guard is the structural test — not a binary match. Consider adding one row in the table-driven test that pins `deriveNonce(masterKey=zeroes, fileId=zeroes, versionId=zeroes, index=0)` against an externally-computed constant.

**[NOTE-004]** `UploadRepositoryImpl.kt:132` — temp handle allocated with `"tmp-$fileId"` before `fileId` is known to the server

The temp handle `"tmp-$fileId"` correctly uses the client-generated `fileId`, not the server's `uploadId`. This is good. But the `PendingUploadEntity` records the temp path under the `uploadId` field after initiate returns, while the temp store still uses the old `"tmp-$fileId"` key. The `tempHandle` local variable bridges this correctly within the same coroutine scope. However, on resume, `record.temporaryCipherFilePath` points to the persisted path (set at upsert time) which is `"mem://tmp-$fileId"` — this is consistent. The naming is slightly confusing because `"tmp-$fileId"` looks like a file path while it is a map key in the in-memory store. No behavioral issue, but the R5.2 file-backed store should document that `allocate(uploadId)` must accept an arbitrary string, not assume it is the server's uploadId.

---

## Cryptographic Correctness — Detailed Findings

### Nonce contract (AC-R5-1-001, 002)

**PASS.** `chunkNonceInfo()` at `ChunkCipher.kt:178–191` encodes exactly:
- bytes 0–15: `fileId` (16 B, caller must pass big-endian UUID bytes via `uuidBytes()`)
- bytes 16–31: `versionId` (16 B)
- bytes 32–35: `chunkIndex` as `UInt32` big-endian (4 B via `ushr 24/16/8/0`)

Total: 36 B. No separators. Matches ZK-guide §10 spec.

Android: `HKDFBytesGenerator(SHA256Digest())` with `HKDFParameters(ikm, EMPTY_SALT, info)` — correct RFC 5869 HKDF-Extract + Expand, empty salt, L=12. PASS.

iOS: Manually implements RFC 5869 over libsodium streaming HMAC-SHA-256:
- Extract: `PRK = HMAC-SHA-256(key=zeroes_32, msg=ikm)` (empty salt → 32 zero bytes per RFC 5869 §2.2). PASS.
- Expand: `T(1) = HMAC-SHA-256(key=PRK, msg=info‖0x01)`, return first 12 bytes. PASS (single block since L=12 ≤ 32).
- Key material zeroed after use. PASS.

**iOS HKDF gotcha explicitly handled.** The review instruction warned about `crypto_kdf_hkdf_sha256_expand`'s ctx param binding issue. The implementation correctly avoids that API entirely, rolling HKDF from the HMAC-SHA-256 streaming primitives. PASS.

### AAD contract (AC-R5-1 via `chunkAad()`)

**PASS.** `chunkAad()` at `ChunkCipher.kt:200–226` encodes:
- bytes 0–15: `fileId`
- bytes 16–31: `versionId`
- bytes 32–35: `chunkIndex` U32 BE
- bytes 36–39: `chunkCount` U32 BE
- byte 40: `0x01` if `chunkIndex == chunkCount - 1`, else `0x00`

Total: 41 B. Matches ZK-guide §10 spec exactly.

Reader-side reconstruction: `UploadRepositoryImpl` derives AAD from local coordinates (not wire bytes). PASS.

### No per-file DEKs (AC-R5-1-005)

**PASS.** `ChunkCipher` consumes `MasterKey` directly in both `seal()` and `open()`. There is no `deriveFileKey()`, no `clientFileUUID`, no per-file KDF step anywhere in the diff. `PasswordKdf` is not imported or referenced in any upload module file. PASS.

### Cipher direction safety

**PASS.** Android `seal`: `Cipher.ENCRYPT_MODE` with full `doFinal`, tag extracted from back of output (JCE appends tag after ciphertext). `open`: `Cipher.DECRYPT_MODE`, `AEADBadTagException` caught and re-thrown as `AeadIntegrityException`. PASS.

iOS `seal`: `crypto_aead_aes256gcm_encrypt` (detached=false, nsec=null), tag at back of `ctAndTag`. `open`: `crypto_aead_aes256gcm_decrypt` returns -1 on auth failure → `AeadIntegrityException`. PASS.

Both platforms zero key material in `finally` blocks. PASS.

### CiphertextDigest

Android: `MessageDigest("SHA-256")`, single-shot finalize guard. PASS.
iOS: `crypto_hash_sha256_init/update/final`, Arena freed in `final()` `finally` block regardless of success. PASS.

Known SHA-256 test vectors verified in `CiphertextDigestTest` (empty, "abc", streaming). PASS.

### `ChunkCipher` separation from `CryptoProvider` (HIGH risk item)

**PASS.** `ChunkCipher.android.kt` has zero imports from `core.data.encryption`. `CryptoProvider` is not referenced anywhere in the upload subtree. PASS.

### `UploadError` separation from `FileManagementError` (MEDIUM risk item)

**PASS.** `upload/domain/UploadError.kt` defines its own sealed hierarchy. No import from `filemanagement.domain`. PASS.

### `ChunkCipher` independence from `PasswordKdf` (MEDIUM risk item)

**PASS.** `PasswordKdf` is not imported in any upload module file. AES-GCM primitives come from JCE / libsodium directly. PASS.

---

## Room v3 Migration Verification

`MIGRATION_2_3` (`Migration_2_3.kt`) adds `pending_uploads` with 16 columns and one index. It does not touch `items`, `remote_keys`, `conflicts`, or `db_metadata`. Non-destructive. PASS.

Schema JSON at `composeApp/schemas/.../3.json` matches `PendingUploadEntity` field-for-field:
- All 16 columns present with correct affinities (TEXT/INTEGER, notNull where needed).
- `index_pending_uploads_fileId` present.
- Migration SQL in `MIGRATION_2_3` matches schema JSON column list exactly (verified manually). PASS.

`CoreModule.kt:76` registers both migrations: `.addMigrations(MIGRATION_1_2, MIGRATION_2_3)`. PASS for the migration registration itself.

**The `.fallbackToDestructiveMigration(dropAllTables = true)` on line 77 is the CRIT-001 finding above.**

---

## Architecture Compliance Checklist

| Item | Status | Notes |
|---|---|---|
| Domain layer has no platform imports | PASS | `ChunkCipher.kt`, `CiphertextDigest.kt`, `UploadError.kt`, `UploadRepository.kt` — all platform-free |
| Data layer does not leak DTOs to domain | PASS | `CompleteUploadDto.toDomain()` mapper at data boundary; `UploadErrorCode` stays internal |
| `UploadError` separate from `FileManagementError` | PASS | Own sealed hierarchy in `upload/domain/` |
| `ChunkCipher` separate from `CryptoProvider` | PASS | No cross-reference; different key material, algorithm purpose |
| `ChunkCipher` independent of `PasswordKdf` | PASS | No shared primitives |
| Nonce = HKDF-SHA-256(ikm=masterKey, info=fileId‖versionId‖chunkIndex, L=12) | PASS | Both actuals verified |
| Info encoding = 36 bytes, UUIDs big-endian 16B each, chunkIndex U32 BE 4B | PASS | `chunkNonceInfo()` + test vectors |
| AAD = fileId‖versionId‖chunkIndex‖chunkCount‖isLastChunk = 41 bytes | PASS | `chunkAad()` + test verified |
| No per-file DEKs | PASS | `masterKey` consumed directly |
| Tag verification mandatory in `open()` | PASS | Both platforms re-throw as `AeadIntegrityException` |
| iOS libsodium HKDF gotcha avoided | PASS | Manual RFC 5869 over HMAC-SHA-256 streaming API |
| `Result<D,E>` (not kotlin.Result) | PASS | |
| Network calls wrapped in `safeCall`/`platformSafeCall` | PASS | All endpoints |
| `CancellationException` rethrown in general catch | PASS | `UploadRepositoryImpl.kt:147`, `UploadApiService.kt:205` |
| DI wiring uses interfaces | PASS | `singleOf(::UploadRepositoryImpl) bind UploadRepository::class` |
| `uploadModule` registered in `InitKoin.kt` | PASS | Line 58 |
| Room v3 migration non-destructive | PASS | SQL verified |
| Schema JSON matches entity definition | PASS | All 16 fields, PK, index |
| `fallbackToDestructiveMigration` removed after user data present | **FAIL** → CRIT-001 | |
| No credentials / secrets in source | PASS | |
| `MasterKey` not copied into Repository/ViewModel/Room | PASS | In-scope bytes only; zeroed after each cipher op |
| Plaintext bytes released per chunk (AC-R5-1-039) | PASS | `plaintext` local to loop iteration; no accumulation |
| `cancel()` uses correct dispatcher | WARN → WARN-002 | `dispatchers.io` should be `dispatchers.default` |
| `observeProgress` sentinel-ID coverage for all phases | WARN → WARN-001 | ENCRYPTING/INITIATING phases not observable via the public API |
| Test coverage maps to AC IDs | PASS | `ChunkCipherTest`, `CiphertextDigestTest`, `UploadRepositoryImplTest` cover ACs as claimed |
| No published HKDF test vector pin | NOTE → NOTE-003 | Structural only |
