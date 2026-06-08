# Strict-scope criteria — when does a PR need a manual-test protocol?

Decide YES if **any** row matches:

| Surface | Indicator (look for in the diff) | Why it's strict-scope |
|---|---|---|
| **Crypto / DEK / KEK** | Touches `MasterKeyStore`, `ChunkCipher`, `wrappedDek`, `DEK`, AEAD AAD, `CiphertextDigest`, libsodium / BouncyCastle | Silent ciphertext corruption is undetectable by green tests; only end-to-end decrypt on a fresh install catches AAD/DEK drift. |
| **Worker survival** | New / changed `CoroutineWorker`, BGTask, `setRequiredNetworkType`, `WorkerMasterKeyProvider`, `trySetForeground` wrapper, `Result.retry()` vs `Result.failure()` path | Worker behaviour across process-death + network constraints is OS-mediated; emulators can't reproduce reliably. |
| **Upload / Download path** | `UploadRepositoryImpl`, `DownloadRepositoryImpl`, `/uploads/initiate`/`/complete`/`/chunks`, presigned URL fetch, `tempCipherStore`, partial-write primitives | These touch persisted bytes that the user can lose. Even a "harmless" refactor can wipe a temp blob mid-flight. |
| **Room migration** | `FoldioDatabase` version bump, `MIGRATION_N_M`, new `@Entity`, schema-level `ALTER TABLE` | Migrations run once on real installs; broken migration = bricked existing user. CI tests run on fresh DBs. |
| **On-disk cache** | `download_cipher_cache/`, `edit_envelope_cache/`, `upload_temp_cipher/`, `no_backup/edit_temp/`, `cache/decrypt_cache/`, atomic `.tmp` + rename | Cache lifecycle bugs leak ciphertext or break offline reads in ways unit tests can't surface. |
| **OCC / conflict resolution** | `baseVersionId`, `409 VersionConflict`, `AWAITING_CONFLICT_RESOLUTION`, `ConflictRepository.keepMine/saveAsNew/discardLocal`, the OCC pin (`pinnedVersionIds`) | Requires two-device coordination; only manual test can prove the round trip + recovery work. |
| **SSE-driven state mutation** | `EditEnvelopeAligner`, `SyncEventDispatcher` `ITEM_VERSION_CREATED` / `ITEM_DELETED` handler, anything that reaps rows on SSE | Server timing affects local state; emulator network is too well-behaved. |
| **External Edit / SAF** | `FoldioDocumentsProvider`, `openDocument`, the SAF two-FD pattern, `ExternalEditCoordinator.discard`, the pin-lifecycle fix-loops (1s, 1t) | External editor apps (Google Docs, third-party text editors) drive the call sequence; only a real device with a real editor proves it. |
| **Biometric / KeyStore / Keychain** | `MasterKeyStore.android.kt`, `MasterKeyStore.ios.kt`, `setUserAuthenticationRequired`, `kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly` | Hardware-bound keys can only be verified on real hardware. |
| **Cross-device sync** | `KtorSyncRepository`, anything tested via "Device A does X, Device B sees Y" | Two-device protocol is the test by definition. |

Decide NO when:

| Surface | Why pipeline tests suffice |
|---|---|
| Pure UI / Compose layout / DS atom | Designer audit + screenshot golden gate catch this. |
| String / resource changes | Same — golden tests + designer audit. |
| Pure refactor (rename / move file / inline / extract) with green build + unchanged test results | Compile + tests are the gate. |
| Documentation only (`docs/**`, `*.md`) | No runtime impact. |
| Dependency version bump where the change is metadata-only (no API delta) | Pipeline build covers it. |
| Build script changes (`.gradle.kts`) that don't change compile output | Pipeline build covers it. |
| Test-only changes (new tests, fake refactors) | Tests are the change. |

## The override gate

If you're uncertain, **default to YES**. The cost of writing a 50-line manual-test block is small; the cost of merging a corrupted upload path is large. Memory `feedback_pipeline_verdict_is_not_merge_authorization` exists because pipelines have been green and the merge has still destroyed user data — multiple times.

## What happens if a PR is in-scope but you ship without a protocol

Three failure modes seen this session:

1. **Maintainer device-tests blind.** Without the protocol, they're freestyle-poking; reproducibility drops; bugs that need a precise sequence (Test 3's two-device opens-before-close) go undetected.
2. **Acceptance-verifier reports "pipeline clean"** and you trust it. Then a fix-loop discovers a corruption that ships to main. PR #186 precedent → memory `feedback_pipeline_verdict_is_not_merge_authorization`.
3. **Fix-loops accumulate after merge** instead of before. PR #198 caught 6 fix-loops pre-merge precisely because the protocol made the device-test reproducible. Without it, those would have shipped as separate hotfix PRs over the following week.
