# ADR-004: At-Rest Encryption Strategy (Android + iOS)

**Status:** Accepted — primary path built AND runtime-verified on BOTH platforms
**Date:** 2026-04-14
**iOS verification:** 2026-04-14 — simulator container `xxd` + `sqlite3` confirmed ciphertext. First 16 bytes: `20 62 e2 77 5b cd 78 e3 f0 9e 98 f4 79 5f 38 d8`. `sqlite3 foldio.db .schema` → "file is not a database". Desquared linkOnly pattern works on Kotlin 2.3.20 + iOS 16 + SQLCipher pod 4.6.1.
**Android verification:** 2026-04-14 — emulator `adb exec-out run-as com.plcoding.foldio cat databases/foldio.db` extracted via the debug build (no root needed). First 16 bytes: `9e 5d 00 83 f4 1b 96 d2 90 fe bc 4e 29 42 91 2a`. `sqlite3 foldio.db .schema` → "file is not a database". `SupportOpenHelperFactory` + `net.zetetic:sqlcipher-android:4.6.1` + Keystore-wrapped passphrase works end-to-end.
**Context:** Wave 2 retrofit (Paging 3 + SQLCipher + Screenshot tests)

## Context

Wave 2 shipped without encryption at rest on either platform — `DatabaseFactory.{android,ios}.kt` called plain `Room.databaseBuilder(...)`. This violates CLAUDE.md §Security ("All locally cached files encrypted at rest") and AC-002-085 ("Room-cached item names encrypted at rest"). Foldio has no HIPAA / PCI / other regulatory framework, so the threat model is the usual device-theft and backup-extraction scenarios.

Goal for the retrofit: AES-256 at rest on both platforms, app-controlled keys stored in platform hardware-backed secure storage (Android Keystore + iOS Keychain) — parity across platforms using the same `CryptoProvider` infrastructure from Wave 0.

## Options considered

1. **Column-level `@TypeConverter` encryption on iOS.** Rejected — breaks `LIKE name` search and `ORDER BY name` on encrypted columns. Sacrificing query functionality for encryption theater.
2. **Switch both platforms to SQLDelight + SQLCipher.** Rejected — multi-week rewrite of the entire data layer (Room entities → SQLDelight .sq files) for a retrofit wave. Outside scope.
3. **Custom CInterop SQLite driver built from SQLCipher C sources.** Rejected — 10–15 day effort per research agent. AndroidX's "correct path" but too risky for this wave.
4. **Desquared cocoapod + `linkOnly` + custom `SQLiteDriver`.** Selected — ~40-LOC driver, reuses `NativeSQLiteDriver`, SQLCipher CocoaPod provides symbol override at link time. With Kotlin 2.3.20 + `isStatic = true` framework, the `linkOnly = true` flag is ignored (static linking is default), but the pod is still integrated via cinterop + static link. Reference: [Desquared/kmp-encrypted-room-database](https://github.com/Desquared/kmp-encrypted-room-database).
5. **iOS Data Protection (NSFileProtectionComplete) only.** Reserved as fallback. OS-controlled AES-256 keyed from device passcode + Secure Enclave. Equivalent protection for our threat model, but asymmetric with Android (app-controlled key vs OS-controlled key).

## Decision

**Primary path — Desquared pattern on both platforms:**

- **Android:** `net.zetetic:sqlcipher-android:4.6.1` wired via `.openHelperFactory(SupportOpenHelperFactory(passphrase))` in `DatabaseFactory.android.kt`. Passphrase = random 32 bytes, wrapped with `CryptoProvider` (Android Keystore), ciphertext persisted to app files directory.
- **iOS:** `SQLCipher` CocoaPod 4.6.1 linked statically into the ComposeApp framework via `kotlin-cocoapods` plugin. `SqlCipherNativeDriver` (in `composeApp/src/iosMain/.../SqlCipherNativeDriver.kt`) wraps `NativeSQLiteDriver` and executes `PRAGMA key = "x'<hex>'"` immediately after `open()`. iOS source set uses `androidx.sqlite:sqlite-framework` (not `sqlite-bundled` — avoids duplicate static SQLite symbols).
- **Passphrase provider:** `DatabasePassphraseProvider` expect/actual generates random bytes on first launch, wraps via `CryptoProvider`, persists ciphertext to app-private file storage, recovers on subsequent launches.

**Fallback path — documented but not activated:**

If runtime verification (below) shows the Android/iOS DB file is still plaintext despite the above wiring (known symbol-collision risk, see [Zetetic forum thread #6875](https://discuss.zetetic.net/t/sqlcipher-encryption-not-applied-to-room-database-for-ios/6875)):

- Revert iOS cocoapod + `SqlCipherNativeDriver` + `sqlite-framework` changes.
- Apply `NSFileProtectionComplete` to the DB file (plus `-wal` / `-shm`) via `NSURL.setResourceValues(NSURLFileProtectionKey, NSFileProtectionComplete)` in `DatabaseFactory.ios.kt`.
- Keep Android SQLCipher unchanged.
- Update this ADR to "fallback-active" status and document the observed symptom.

## Build-level verification (DONE)

- Android: `./gradlew :androidApp:assembleDebug` green. App installs on emulator, `System.loadLibrary("sqlcipher")` does not throw at startup. DB file creation is lazy — deferred until user logs in.
- iOS: `./gradlew :composeApp:linkDebugFrameworkIosSimulatorArm64` green. CocoaPods integration working:
  - `podGenIos` + `podInstallSyntheticIos` + `podInstall` all succeeded.
  - `podSetupBuildSQLCipherIosSimulator` + `podBuildSQLCipherIosSimulator` compiled SQLCipher from source.
  - `cinteropSQLCipherIosSimulatorArm64` generated Kotlin/Native bindings.
  - Framework linked without undefined-symbol errors.
- `linkOnly = true` was removed from the pod declaration — Kotlin warns it's ignored when `isStatic = true`. Static linking is the default behavior for static frameworks and achieves the same symbol-integration result.

## Runtime verification (BOTH PLATFORMS VERIFIED 2026-04-14)

**iOS — VERIFIED:**
- Simulator container: `~/Library/Developer/CoreSimulator/Devices/<UDID>/data/Containers/Data/Application/<APP-UUID>/Documents/foldio.db`
- `xxd foldio.db | head -1` → `00000000: 2062 e277 5bcd 78e3 f09e 98f4 795f 38d8` — random, NOT `SQLite format 3\0`.
- `sqlite3 foldio.db ".schema"` → `Error: file is not a database`.
- Companion files `foldio.db-wal` / `foldio.db-shm` present (WAL mode active) and also encrypted.
- Passphrase file `foldio.db.key` present (ciphertext only — wrapped by `CryptoProvider`/Keychain).

**Android — VERIFIED:**
- Debug build on Play-Store emulator image. `adb root` is blocked on Play images, but `adb exec-out run-as com.plcoding.foldio cat databases/foldio.db` works because the debug variant is debuggable.
- First 16 bytes: `9e 5d 00 83 f4 1b 96 d2 90 fe bc 4e 29 42 91 2a` — random, NOT `SQLite format 3\0`.
- `sqlite3 /tmp/foldio.db ".schema"` (after copy to host) → `Error: file is not a database`.
- Passphrase file `foldio.db.key` present in `/data/data/com.plcoding.foldio/files/` (wrapped by `CryptoProvider`/Keystore).

**For repeat verification going forward:**

The symbol-override trick has a known silent-failure mode: if the linker resolves system SQLite's `sqlite3_*` over SQLCipher's, the app still compiles + runs + queries succeed, but the DB is plaintext. The ONLY way to confirm encryption is active is to inspect the actual on-disk file bytes.

Required verification steps (deferred to next testing pass):

**Android:**
1. Log into the app, navigate to the file browser, create at least one folder.
2. `adb root && adb shell "cat /data/data/com.plcoding.foldio/databases/foldio.db" | xxd | head -1`.
3. First 16 bytes MUST NOT equal `53 51 4c 69 74 65 20 66 6f 72 6d 61 74 20 33 00` ("SQLite format 3\0").
4. `sqlite3 /path/to/foldio.db .schema` MUST fail with "file is encrypted or is not a database".

**iOS — already verified above.** Repeat procedure:
1. Launch app on simulator, log in, create at least one folder.
2. `xcrun simctl get_app_container booted com.plcoding.foldio.Foldio data` → container path.
3. `xxd "<container>/Documents/foldio.db" | head -1` — first 16 bytes must not match the plaintext magic.
4. `sqlite3 "<container>/Documents/foldio.db" ".schema"` must fail with "file is not a database".

**If Android verification reveals plaintext** — switch the Android side to unencrypted fallback, update this ADR, file a follow-up issue. iOS is confirmed working and stays on the Desquared primary path.

## Consequences

- **Positive:** Symmetric AES-256 at-rest encryption on both platforms. App controls the keys. Queries (including `LIKE` and `ORDER BY`) work normally on encrypted data because SQLCipher decrypts pages transparently at the storage layer.
- **Positive:** No data layer rewrite. Existing Room DAOs, entities, repositories all continue to work unchanged.
- **Positive:** CocoaPods plugin is now available for any future iOS native library integrations.
- **Negative:** New iOS build-time dependency on CocoaPods. Developer machines + CI need CocoaPods installed (`sudo gem install cocoapods`).
- **Negative:** First clean iOS build is slower — SQLCipher compiles from source (~1–2 minutes one-time cost, cached afterwards).
- **Negative:** The silent-symbol-collision risk cannot be eliminated at build time. The deferred manual verification step is a genuine quality gate that must be completed before shipping.
- **Migration note:** For any existing dev installs with plaintext DBs, the SQLCipher-wrapped DB cannot open them. Local data will be wiped on next install. No production users affected.

## Related

- Plan: `/Users/juandroiddev/.claude/plans/synthetic-dreaming-creek.md` Step 2.6e
- ADR-003 (Column-root layout) — referenced in screenshot tests (Step 2.6f)
- Reference: [Desquared/kmp-encrypted-room-database](https://github.com/Desquared/kmp-encrypted-room-database)
- Reference: [Touchlab — SQLCipher and KMM](https://touchlab.co/sqlcipher-kotlin-multiplatform-mobile)
- Reference: [Zetetic forum thread #6875](https://discuss.zetetic.net/t/sqlcipher-encryption-not-applied-to-room-database-for-ios/6875)
