# ADR-013: Persistent temp ciphertext store for Worker-driven upload resume

**Status:** Accepted (R5.2c PR #105 — landed via post-merge hotfix `f05b464`)
**Date:** 2026-05-21
**Context PR:** #105 (R5.2c — UploadWorker + BGTaskScheduler)
**Companion ADR:** [ADR-011](./011-worker-accessible-master-key.md) (Worker-accessible master key)

---

## Context

R5.1 shipped the encrypted upload pipeline with a **two-pass** design:

- **Pass 1 (encrypt-to-temp):** read plaintext from the source, AES-GCM-seal each chunk, write the sealed bytes to a temp buffer. Accumulate a running SHA-256 of the ciphertext along the way.
- **Pass 2 (PUT chunks):** read the already-sealed chunks back from the temp buffer and `PUT /uploads/{id}/chunks/{idx}`.

Two passes are required because the backend contract puts `expectedCiphertextSha256` in the body of `POST /uploads/initiate` — *before* the first chunk PUT. SHA-256 can only be computed after every chunk is sealed, so the sealed bytes need to live somewhere between Pass 1 and Pass 2.

R5.1 wired that "somewhere" as `InMemoryTempCipherStore` — literally a `mutableMap<String, ByteArray>` keyed by `tmp-<fileId>`. The KDoc called this out as a R5.2 TODO; the production-ready file-backed store was deferred behind the platform actuals.

R5.2c then split the two passes across a process boundary:

- Pass 1 runs in the foreground (`UploadRepositoryImpl.upload()`).
- Pass 2 runs in a background `CoroutineWorker` (`UploadWorker.doWork()` → `UploadRepository.resumeUpload`).

The Worker survives process death by design (WorkManager re-invokes the same `workSpecId` after `am force-stop`). But the in-memory map didn't survive process death — it lived in the foreground process heap, which evaporated on kill. So the first time a user tested the ADR-011 reliability promise on a real device (PR #105 manual testing), the Worker re-invoked, the master key resolved silently, the foreground notification re-posted, and then:

```
22:07:11.335  E WM-WorkerWrapper: java.lang.IllegalStateException:
              unknown handle: mem://tmp-872f1891-...
              at InMemoryTempCipherStore.read(TempCipherStore.kt:76)
              at UploadRepositoryImpl.streamChunksFrom(UploadRepositoryImpl.kt:438)
              at UploadRepositoryImpl.streamResume(UploadRepositoryImpl.kt:354)
22:07:11.336  WM-WorkerWrapper: Worker result FAILURE for Work [...]
22:07:11.354  WM-Processor: ... reschedule = false   ← terminal failure, no retry
```

The map was empty because the process had died. ADR-011 reliability promise broken in the most embarrassing way possible: the Worker resumed perfectly into a guaranteed-failure state.

## Decision

Replace `InMemoryTempCipherStore` with platform file-backed actuals — `AndroidFileTempCipherStore` and `IosFileTempCipherStore`. Wire them via the existing platform DI modules (`PlatformModule.{android,ios}.kt`). Retire the in-memory binding from production DI; keep the in-memory class around for `commonTest` only.

## Why the Worker needs the master key in the first place

A natural question reading ADR-011 + this ADR: if the **ciphertext** is already on disk in the temp store, why does the Worker need the **master key** at all? Pass 2 is just PUT-ing pre-sealed bytes to the server — no encryption happens there.

The answer is that **resume is allowed to skip Pass 1's sealing for chunks already on disk, but it MUST be able to re-seal any chunk whose temp bytes are missing or corrupt** (e.g., partial flush before kill, half-written file from a power-off). The Worker also needs the key to:

1. **Re-derive the per-chunk AAD** when verifying recovered temp bytes (the AAD binds `fileId`, `versionId`, `chunkIndex` — needed to detect a swapped or corrupted chunk on resume).
2. **Encrypt any chunks Pass 1 didn't get to finish** — if the foreground process died mid-encryption (which CAN happen, since Pass 1 also runs in the same process as the FAB tap), the Worker picks up the partially-sealed temp file and finishes the encryption pass before starting PUTs.
3. **Decrypt-on-download** in R5.4 (planned) — same Worker abstraction will be used for download decryption, and the key has to come from the same Worker-accessible slot.

So the key isn't redundant with the temp store: the temp store holds *already-sealed* bytes for the happy path; the key is the only way to *create more sealed bytes* or *re-verify existing sealed bytes* when the Worker can't trust them. ADR-011 covers how the key gets to the Worker silently; this ADR covers where the sealed bytes live.

## Android implementation: `AndroidFileTempCipherStore`

### Path

```
context.filesDir / upload_temp_cipher / <uploadId>.bin
```

### Why `filesDir` and not `cacheDir`

The Android docs nudge "temporary" content toward `cacheDir`, but `cacheDir` is reclaimable by the OS under storage pressure — possibly *mid-flight* in our case. A user uploading a 50 MB video over a flaky cell connection has the OS-reclaim event probability go up while the upload is running (battery drain → background trimming → cache eviction). Losing the temp file mid-upload is unrecoverable; we'd re-encrypt everything from scratch, which defeats Pass 1's whole point.

`filesDir` is app-private and only removed by:

- our own `delete(handle)` call (`UploadRepositoryImpl.finalize()` on success, `cancel(uploadId)` on user cancel),
- app uninstall.

Excluded from cloud backup via the production manifest's `android:allowBackup="false"` — the temp blob is per-device ephemeral state, must never leave the device.

### Handle format

`allocate(uploadId)` returns `file://<absoluteFilePath>`. That handle is what gets persisted in `PendingUploadEntity.temporaryCipherFilePath`, so a relaunched Worker can re-open the *same* file. Same handle shape on iOS so `UploadRepositoryImpl` is platform-agnostic.

### The four operations

All dispatched onto `DispatcherProvider.io`. The store is intentionally NOT chunk-aware — it's a flat append-then-random-read byte buffer. Chunk boundary arithmetic lives in `UploadRepositoryImpl`. From the `TempCipherStore` interface KDoc:

> *"The store does NOT need to know about chunk boundaries — it is an append-then-random-read buffer keyed by an upload-scoped identifier."*

| Operation | Behavior |
|---|---|
| `allocate(uploadId)` | Creates `upload_temp_cipher/` if missing. Deletes any pre-existing `<uploadId>.bin` so a re-allocate after a partial crash starts clean. Creates a fresh empty file. Returns `"file://<absolute path>"`. |
| `append(handle, bytes)` | Opens the file in `"rw"` via `RandomAccessFile`, seeks to `raf.length()` (end), writes the bytes. Pass 1 calls this once per sealed chunk in order, so the file grows: `[sealedChunk0][sealedChunk1]…[sealedChunkN-1]`. |
| `read(handle, offset, length)` | Opens in `"r"`, `seek(offset)`, `readFully` into `ByteArray(length)`. Pass 2 computes each chunk's byte range from `chunkIndex * sealedChunkSize` and pulls it out. That's how resume-from-`lastSuccessfulChunk + 1` works without re-encrypting. |
| `delete(handle)` | `file.delete()`, idempotent (missing file = already deleted). Called by `UploadRepositoryImpl.finalize()` on success and `cancel(uploadId)` on user cancel. |

### What's on disk

A single contiguous byte stream of sealed chunks concatenated in order:

```
[ nonce₀ ‖ ciphertext₀ ‖ tag₀ ][ nonce₁ ‖ ciphertext₁ ‖ tag₁ ] … [ nonceN-1 ‖ ciphertextN-1 ‖ tagN-1 ]
```

Each chunk is `nonce (12 B) ‖ encrypted bytes ‖ GCM auth tag (16 B)` per R5.1's `SealedChunk.toWireBytes()` (ZK-guide §10). The store doesn't know about that structure — it just sees opaque bytes. **No plaintext ever touches the store.**

## iOS implementation: `IosFileTempCipherStore`

Same contract, same handle format (`file://...`), same lifecycle. Two iOS-specific details:

- **Location:** `NSDocumentDirectory / upload_temp_cipher / <uploadId>.bin`. Same reasoning as Android `filesDir` vs `cacheDir` — `NSTemporaryDirectory` (the obvious choice) can be reclaimed by the OS between launches, which would invalidate any mid-flight upload. `NSDocumentDirectory` is app-private and only removed by our `delete` or app uninstall.
- **IO backend:** POSIX `fopen` / `fread` / `fwrite` / `fseek` instead of `NSFileHandle`. The throwing NSFileHandle API (iOS 13+) has fragile cinterop bindings; POSIX is stable and well-tested for chunk-sized reads/writes (5 MiB default chunk).
- **iCloud opt-out:** `allocate` sets `NSURLIsExcludedFromBackupKey = true` on the file URL so the temp blob never sneaks into iCloud backups. Critical — the file is per-device ephemeral state, not user data.

## End-to-end lifecycle

1. **R5.2a/c upload entry:** `UploadRepositoryImpl.upload()` calls `tempCipherStore.allocate("tmp-$fileId")` → gets `file://...`.
2. **Encryption pass (still in foreground process):** loop over plaintext chunks, `chunkCipher.seal(chunk)` → `tempCipherStore.append(handle, sealedChunk.toWireBytes())`. Running SHA-256 accumulates over the same bytes.
3. **Handle persisted:** the returned path goes into `PendingUploadEntity.temporaryCipherFilePath` along with `chunkSize`, `chunkCount`, `expectedCiphertextSha256`, etc. This row is the canonical "this upload should be running" marker.
4. **Worker / BGTask Pass 2:** `streamResume` reads `pending_uploads.lastSuccessfulChunk`, computes the byte offset of `lastSuccessfulChunk + 1`, calls `tempCipherStore.read(handle, offset, sealedChunkSize)` per chunk, `PUT`s to server. Increments `lastSuccessfulChunk` after each 2xx.
5. **Success:** `POST /uploads/{id}/complete` returns 200 → `UploadRepositoryImpl.finalize()` → `pendingUploadDao.delete(uploadId)` + `tempCipherStore.delete(handle)`. The file goes away.
6. **Cancel:** `UploadRepository.cancel(uploadId)` does the same delete + a `DELETE /uploads/{id}` server-side cancel.
7. **Retry / failure mid-flight:** on `Result.retry()` or `Result.failure()` the file STAYS so the next attempt can resume from `lastSuccessfulChunk + 1`. Only success or explicit user cancel removes the file.

## Consequences

- **Pro:** the ADR-011 reliability promise now holds — uploads survive `am force-stop` + relaunch because the sealed ciphertext is on disk where the Worker can re-read it.
- **Pro:** zero re-encryption on resume. The `lastSuccessfulChunk + 1` cursor + random-access read mean a 50 MB upload killed at 30 MB resumes from byte 30 MB, not byte 0.
- **Pro:** the chunk-loop code in `UploadRepositoryImpl` is unchanged — only the binding moved from in-memory to file-backed. Same `read(offset, length)` contract.
- **Con:** for a max-size upload (1 GB encrypted), the temp blob occupies ~1 GB of app-private storage for the duration of the upload. The `setRequiresStorageNotLow(true)` constraint on the Worker mitigates the "low storage at start" case, but not the "upload starts fine, storage fills up mid-flight from another app" case. Mitigation: R5.2d will add a soft cap on concurrent uploads + surface storage-full failures to the snackbar.
- **Con:** if `delete(handle)` fails (rare — file already deleted by user via storage manager, etc.), the orphan file stays until app uninstall. Acceptable — the file is encrypted, contains no plaintext, and represents at most ~1 GB.
- **Con:** Pass 1 still runs in the foreground process. If the user picks a 50 MB file and force-stops the app during Pass 1 (before any bytes have been appended), there's nothing on disk for the Worker to resume from — the row exists with `lastSuccessfulChunk = -1` and an empty temp file, and the Worker fails on first read. Mitigation: Pass 1 also belongs in the Worker (architecturally cleaner); deferred to R5.2d / W8 because it requires re-opening the `SourceFile` from inside the Worker (which currently relies on the foreground `takePersistableUriPermission` grant — see R5.2c "Android 13+ Photo Picker URIs" follow-up).

## Alternatives considered

| Option | Why rejected |
|---|---|
| Keep `InMemoryTempCipherStore` and forbid uploads > a few MB | Defeats the whole upload feature. Also wouldn't fix process-death resume even for small files. |
| Store in `Context.cacheDir` | OS can reclaim under storage pressure mid-upload → unrecoverable corruption. |
| Store in `getExternalFilesDir(...)` | Visible to file managers / scoped-storage migrators; introduces ambient surface for the temp blob. App-private `filesDir` keeps it out of sight. |
| Encrypt the temp blob with a *separate* per-upload key derived from the master key | The temp bytes ARE already ciphertext (AES-GCM-sealed chunks). Encrypting ciphertext-with-fresh-key adds zero security and doubles CPU cost. |
| Use Room (TempCipherChunk entity, `BLOB` column per chunk) | Row-level overhead and migration risk for ~no benefit. Random-access raw file IO is faster and matches the existing chunk-arithmetic in `UploadRepositoryImpl`. |
| Stream-encrypt-and-PUT in one pass (no temp file) | Backend contract requires `expectedCiphertextSha256` in `/uploads/initiate` BEFORE the first chunk PUT. SHA-256 isn't known until all chunks are sealed. Two-pass is forced by the protocol. |

## References

- `composeApp/src/androidMain/kotlin/com/plcoding/foldio/upload/data/AndroidFileTempCipherStore.kt`
- `composeApp/src/iosMain/kotlin/com/plcoding/foldio/upload/data/IosFileTempCipherStore.kt`
- `composeApp/src/commonMain/kotlin/com/plcoding/foldio/upload/data/TempCipherStore.kt` — interface + the retained `InMemoryTempCipherStore` for `commonTest`
- `composeApp/src/commonMain/kotlin/com/plcoding/foldio/upload/data/UploadRepositoryImpl.kt` — Pass 1 (`encryptAllChunks`) + Pass 2 (`streamResume`, `streamChunksFrom`)
- `composeApp/src/commonMain/kotlin/com/plcoding/foldio/upload/data/database/PendingUploadEntity.kt` — `temporaryCipherFilePath` column
- [ADR-011](./011-worker-accessible-master-key.md) — Worker master key slot (the OTHER thing that has to survive process death for ADR-011's reliability promise to hold)
- `docs/zero-knowledge-auth-guide-v5.md` §10 — `SealedChunk(nonce, ct, tag)` wire format
- `docs/backend-api/04-upload-flow.md` — two-pass design rationale (`expectedCiphertextSha256` contract on `/uploads/initiate`)
