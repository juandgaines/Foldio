# Encrypted Database Verification — Android + iOS Runbook

**Purpose:** Confirm at-rest SQLCipher encryption is actually active on the
Foldio DB file on both platforms. The wiring can compile + run + queries
succeed while the DB is silently plaintext (symbol-collision risk on iOS,
misconfigured `SupportOpenHelperFactory` on Android). **The only authoritative
check is to inspect the on-disk file bytes.**

Run this after any change that touches:

- `DatabaseFactory.{android,ios}.kt`
- `DatabasePassphraseProvider.{android,ios}.kt`
- `SqlCipherNativeDriver.kt`
- SQLCipher / SQLite dependency versions in `libs.versions.toml`
- The iOS cocoapods block in `composeApp/build.gradle.kts`
- The Xcode project's Build Phases (framework embedding)

Both checks MUST pass. `xxd` confirms the file is not plaintext; `sqlite3`
confirms the system sqlite can't parse it as a database.

**Pass criteria (both platforms):**

- First 16 bytes are NOT the SQLite plaintext magic
  `53 51 4c 69 74 65 20 66 6f 72 6d 61 74 20 33 00` ("SQLite format 3\0").
- `sqlite3 foldio.db .schema` fails with
  `Error: file is encrypted or is not a database`.

---

## Android

**Prerequisite:** debug build installed on an emulator or device. Release
builds are not debuggable and `run-as` will refuse.

```bash
# 1. Install debug build, launch the app, log in, create at least one folder
#    (DB creation is lazy — nothing to inspect before first write).
./gradlew :androidApp:installDebug

# 2. Confirm the DB file exists inside the app sandbox.
adb exec-out run-as com.plcoding.foldio ls -la databases/

# 3. Dump the first 16 bytes. Must NOT be "SQLite format 3\0".
adb exec-out run-as com.plcoding.foldio cat databases/foldio.db | xxd | head -1

# 4. Copy the file to the host and try to read it with plain sqlite3.
#    Expected: "Error: file is encrypted or is not a database".
adb exec-out run-as com.plcoding.foldio cat databases/foldio.db > /tmp/foldio.db
sqlite3 /tmp/foldio.db ".schema"

# 5. (Optional) Confirm the wrapped passphrase file exists.
adb exec-out run-as com.plcoding.foldio ls -la files/ | grep foldio.db.key
```

**Why `run-as` and not `adb root`:** `adb root` is blocked on Google Play
System Images (the default AVD) and on any production-signed build with
`adbd cannot run as root in production builds`. `run-as` works on any
**debuggable** install — it drops into the app's UID sandbox without root.

**Recorded fingerprint (reference — yours will differ, it's random):**
`9e 5d 00 83 f4 1b 96 d2 90 fe bc 4e 29 42 91 2a` (2026-04-14 emulator run).

**If step 3 shows `53 51 4c 69 74 65 ...`:** SQLCipher is not wired. Check
`DatabaseFactory.android.kt` for `.openHelperFactory(SupportOpenHelperFactory(passphrase))`
and confirm `net.zetetic:sqlcipher-android` is in `libs.versions.toml`.

**Common failure modes:**

- `run-as: Package 'com.plcoding.foldio' is not debuggable` — you installed
  a release build. Run `./gradlew :androidApp:installDebug`.
- `run-as: Package is unknown` — wrong package name. Correct value is
  `com.plcoding.foldio` (see `AndroidManifest.xml`).

---

## iOS

**Prerequisite:** debug app installed on iOS Simulator (booted). Real-device
verification requires a connected device and is out of scope for this runbook.

```bash
# 1. Build + install. Open iosApp/iosApp.xcodeproj in Xcode and run on
#    the booted simulator, OR from CLI:
./gradlew :composeApp:podInstall
# then open Xcode → Run.

# 2. In the app: log in, create at least one folder (DB is lazy-created).

# 3. Resolve the simulator app container path.
xcrun simctl get_app_container booted com.plcoding.foldio.Foldio data
# → /Users/you/Library/Developer/CoreSimulator/Devices/<UDID>/data/Containers/Data/Application/<APP-UUID>/

# 4. Dump the first 16 bytes of the DB. Must NOT be "SQLite format 3\0".
APP_CONTAINER=$(xcrun simctl get_app_container booted com.plcoding.foldio.Foldio data)
xxd "$APP_CONTAINER/Documents/foldio.db" | head -1

# 5. Try to read it with plain sqlite3.
#    Expected: "Error: file is not a database".
sqlite3 "$APP_CONTAINER/Documents/foldio.db" ".schema"

# 6. (Optional) Confirm WAL companion files are also encrypted + the
#    wrapped passphrase file exists.
ls -la "$APP_CONTAINER/Documents/" | grep -E 'foldio\.(db|db-wal|db-shm|db\.key)'
xxd "$APP_CONTAINER/Documents/foldio.db-wal" | head -1
```

**Recorded fingerprint (reference — yours will differ, it's random):**
`20 62 e2 77 5b cd 78 e3 f0 9e 98 f4 79 5f 38 d8` (2026-04-14 simulator run).

**If step 4 shows `53 51 4c 69 74 65 ...`:** the linker resolved system
SQLite symbols over SQLCipher's. This is the silent-bypass failure mode. Fix:

- Confirm `composeApp/build.gradle.kts` has `pod("SQLCipher") { version = "4.6.1" }`
  inside `cocoapods { ... }`.
- Confirm iOS sourceSet uses `androidx.sqlite:sqlite-framework` (NOT
  `sqlite-bundled` — the bundled variant statically links system SQLite and
  wins the symbol race).
- Confirm `SqlCipherNativeDriver.kt` runs `PRAGMA key` immediately after open.
- Re-run `./gradlew :composeApp:podInstall` and rebuild from Xcode.

**Common failure mode — `Incompatible 'embedAndSign' Task with CocoaPods
Dependencies`:** Xcode has two framework-embedding paths active
simultaneously. Fix in Xcode (not Gradle): open `iosApp/iosApp.xcodeproj`,
select the `iosApp` target → Build Phases, delete the **"Compile Kotlin
Framework"** script phase. Keep `[CP] Embed Pods Frameworks`. Full detail:
see `feedback_ios_embedandsign_vs_cocoapods` memory entry.

---

## Interpreting results

| `xxd` head -1 | `sqlite3 .schema` | Meaning |
|---|---|---|
| Random bytes | `file is (encrypted or) not a database` | **Encrypted — pass.** |
| `53 51 4c 69 74 65 20 66 6f 72 6d 61 74 20 33 00` | schema prints successfully | **Plaintext — fail.** SQLCipher not active. |
| Random bytes | schema prints successfully | Not possible — if sqlite3 can parse it, the magic header is present. |
| `53 51 4c 69 74 65 ...` | `file is encrypted` | Not possible — contradictory. Re-check path. |

---

## Related

- ADR-004: `docs/decisions/004-at-rest-encryption-strategy.md`
- Memory: `feedback_android_db_inspection` — why `run-as` over `adb root`
- Memory: `feedback_encryption_byte_verification` — why build-success isn't proof
- Memory: `feedback_ios_embedandsign_vs_cocoapods` — the Xcode build-phase fix
- Memory: `feedback_kmp_paging_versions` — `sqlite-framework` vs `sqlite-bundled` on iOS
