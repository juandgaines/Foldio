---
name: Wave 2 review patterns — iOS build + SQLCipher hygiene
description: iOS-specific findings from the Wave 2 SQLCipher review (PR #14, 2026-04-15). Apply proactively when editing iOS build config, pbxproj, Podfile, SqlCipherNativeDriver, or any passphrase / keychain flow on iOS.
type: feedback
---

Full rationale in the main Claude-level memory entry `feedback_ios_build_hygiene`.

## `DEVELOPMENT_TEAM = "$(TEAM_ID)"` — never hardcoded

`iosApp/iosApp.xcodeproj/project.pbxproj` must use the env-resolved form for
both Debug and Release configs. Hardcoded strings break every contributor
not on that Apple Developer Team.

Re-verify before committing pbxproj changes (Xcode and `pod install` can
silently rewrite this):

```bash
grep DEVELOPMENT_TEAM iosApp/iosApp.xcodeproj/project.pbxproj
# Must all show: DEVELOPMENT_TEAM = "$(TEAM_ID)";
```

## Deployment target lives in three places — keep them aligned

1. `iosApp/Podfile` → `platform :ios, 'X.Y'`
2. `composeApp/build.gradle.kts` cocoapods block → `ios.deploymentTarget = "X.Y"`
3. `iosApp.xcodeproj/project.pbxproj` → `IPHONEOS_DEPLOYMENT_TARGET = X.Y`

Any mismatch produces CocoaPods warnings and makes the generated podspec
advertise a floor that doesn't match what the app supports. When raising,
bump all three in one commit.

## `SqlCipherNativeDriver.open()` must verify the key

`PRAGMA key` returns success even on a wrong passphrase. Silent corruption
risk between `open()` and the first real query. Always probe `sqlite_master`
immediately after keying:

```kotlin
override fun open(fileName: String): SQLiteConnection {
    val conn = base.open(fileName)
    conn.execSQL("PRAGMA key = \"x'$hexKey'\";")
    try {
        conn.execSQL("SELECT count(*) FROM sqlite_master;")
    } catch (t: Throwable) {
        conn.close()
        throw IllegalStateException("SQLCipher key verification failed", t)
    }
    if (enableWal) conn.execSQL("PRAGMA journal_mode = WAL;")
    return conn
}
```

A wrong-key / keystore-unwrap / tampered-ciphertext / version-mismatch now
surfaces from `open()` itself instead of as an opaque "file is not a
database" on a later query.

## Exclude encryption material from iCloud / iTunes backup

Anything under `NSDocumentDirectory` backs up by default. Keychain entries
(where the unwrap key lives in Foldio) don't sync unless
`kSecAttrSynchronizable = true` — `CryptoProvider.ios` does NOT set that by
design.

If the passphrase ciphertext backs up but the unwrap key doesn't,
restore-to-new-hardware hands the app ciphertext it can't decrypt. Silent
decrypt failure at next launch.

Fix: mark the file excluded from backup right after writing:

```kotlin
import platform.Foundation.NSURL
import platform.Foundation.NSURLIsExcludedFromBackupKey
import platform.Foundation.fileURLWithPath

val url = NSURL.fileURLWithPath(path)
url.setResourceValue(true, forKey = NSURLIsExcludedFromBackupKey, error = null)
```

Apply this pattern to any other device-local encryption state that would
otherwise leak cross-device via iCloud.

## `NSData.writeToFile` returns success boolean — check it

```kotlin
val wrote = ciphertextData.writeToFile(path, atomically = true)
check(wrote) { "Failed to persist ciphertext to $path" }
```

Silent failure on a passphrase-persist means the next launch can't reopen
the encrypted DB (unwrap source gone). Fail fast at the write site — it's
always better than a corruption-shaped error at the first query.

## iOS passphrase provider should eventually be suspend

`CryptoProvider` on iOS wraps/unwraps via CCCrypt + Keychain calls, which
are blocking. `DatabasePassphraseProvider.getPassphrase()` is currently a
non-suspend function, called from the DI-time `DatabaseFactory`
initialization chain. Noted as a follow-up refactor rather than a
Wave 2 blocker — if you're doing meaningful iOS work and this file is in
scope, flip it to `suspend` and move the call off the main dispatcher.

## Related

- Memory: `feedback_ios_embedandsign_vs_cocoapods` — CocoaPods onboarding checklist
- Memory: `feedback_encryption_byte_verification` — how to prove the DB is actually encrypted
- Memory: `feedback_kmp_paging_versions` — sqlite-bundled vs sqlite-framework on iOS
- ADR: `docs/decisions/004-at-rest-encryption-strategy.md`
- Skill: `kmp-data-encryption`
