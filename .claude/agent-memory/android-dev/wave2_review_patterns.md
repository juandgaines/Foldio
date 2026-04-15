---
name: Wave 2 review patterns — Android actuals
description: Review findings from the Wave 2 retrofit (PRs #8–#15, 2026-04-15) that touch Android-specific actual implementations. The data-layer + error patterns from the shared-dev memory also apply; this file covers the Android-only bits.
type: feedback
---

Most findings are cross-platform (see `.claude/agent-memory/shared-dev/wave2_review_patterns.md`
and main memories `feedback_data_layer_patterns`, `feedback_error_layer_boundaries`,
`feedback_presentation_patterns`). This file is the Android-specific delta.

## SQLCipher wiring: `openHelperFactory(SupportOpenHelperFactory(passphrase))`

`DatabaseFactory.android.kt` wires SQLCipher into Room via the zetetic
`SupportOpenHelperFactory`. The passphrase comes from
`DatabasePassphraseProvider` (injected) which wraps/unwraps via the
`CryptoProvider` Keystore-backed implementation.

```kotlin
actual class DatabaseFactory(
    private val context: Context,
    private val passphraseProvider: DatabasePassphraseProvider,
) {
    actual fun create(): RoomDatabase.Builder<FoldioDatabase> {
        System.loadLibrary("sqlcipher")
        val dbFile = context.getDatabasePath(DB_NAME)
        val passphrase = passphraseProvider.getPassphrase()
        return Room.databaseBuilder<FoldioDatabase>(...)
            .openHelperFactory(SupportOpenHelperFactory(passphrase))
    }
}
```

## `System.loadLibrary("sqlcipher")` — convention is Application.onCreate

Currently called from `DatabaseFactory.create()` each time Room rebuilds.
Idempotent, so it works — but the convention is `Application.onCreate` or
a class `init` block so it runs exactly once at process start. Low-stakes
refactor; do it if you're in the file.

## `PlatformModule.android.kt` DI chain ordering

Registration order in the module:

```kotlin
single { CryptoProvider() }
single { DatabasePassphraseProvider(androidContext(), get()) }
single { DatabaseFactory(androidContext(), get()) }
```

`DatabasePassphraseProvider` depends on `CryptoProvider`; `DatabaseFactory`
depends on `DatabasePassphraseProvider`. Koin resolves by type regardless of
declaration order, but keep the chain written top-down for readability.

## `adb run-as` for debug DB inspection — no `adb root` needed

Production-signed builds and Google Play emulator images block `adb root`.
Debug-signed builds are debuggable, and `run-as` works on any debuggable
install:

```bash
adb exec-out run-as com.plcoding.foldio cat databases/foldio.db | xxd | head -1
adb exec-out run-as com.plcoding.foldio ls -la databases/
adb exec-out run-as com.plcoding.foldio cat databases/foldio.db > /tmp/foldio.db
sqlite3 /tmp/foldio.db ".schema"   # must fail for encrypted DB
```

See memory: `feedback_android_db_inspection`.

## Related

- Shared-dev memory: data-layer + error boundary patterns (main-safety,
  cancellation, paging error wrapping, Room indices, remote_keys hygiene)
- Presentation-dev memory: onStart, LaunchedEffect, strings, semantic colors
- Main memories: `feedback_data_layer_patterns`, `feedback_error_layer_boundaries`,
  `feedback_android_db_inspection`
