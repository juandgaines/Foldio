package com.plcoding.foldio.core.database

import androidx.sqlite.SQLiteConnection
import androidx.sqlite.SQLiteDriver
import androidx.sqlite.driver.NativeSQLiteDriver
import androidx.sqlite.execSQL

/**
 * `SQLiteDriver` that enables SQLCipher encryption on iOS Room databases.
 *
 * Design (per ADR-004):
 *  - Delegates connection opening to `NativeSQLiteDriver`, the standard KMP
 *    iOS driver from `androidx.sqlite:sqlite-framework`.
 *  - Immediately after opening, executes `PRAGMA key = "x'<hex>'"` with the
 *    raw passphrase hex-encoded. The passphrase is not a bound parameter —
 *    SQLCipher does not support parameterized keys — so we format it inline.
 *  - Hex encoding avoids any single-quote escaping edge case that a string
 *    passphrase would require.
 *  - Optionally enables WAL mode (default) for better write concurrency.
 *
 * Why this actually encrypts despite using a built-in driver: the SQLCipher
 * CocoaPod is added to `composeApp/build.gradle.kts` `cocoapods` block with
 * `linkOnly = true`. That statically links SQLCipher's `sqlite3_*` symbol
 * implementations into the iOS framework. The `NativeSQLiteDriver` then
 * invokes those symbols (not the system SQLite3.framework's) because the
 * static symbols resolve first at link time. `PRAGMA key` therefore reaches
 * SQLCipher's key-setup code, not a no-op in plain SQLite.
 *
 * Security notes:
 *  - The [passphrase] is kept only as long as this driver instance lives.
 *    The bytes are hex-encoded into [hexKey] once at construction time; we
 *    do not re-touch [passphrase] after.
 *  - [passphrase] is expected to be ≥16 bytes (ideally 32). Callers should
 *    obtain it via `DatabasePassphraseProvider`, which uses hardware-backed
 *    `CryptoProvider` to persist + retrieve.
 *  - Rotating the key: not handled here. Re-keying would require issuing
 *    `PRAGMA rekey = "x'<new>'"` while the DB is open with the current key.
 *
 * Verification gate: Step 2.6e requires running `xxd` on the simulator DB
 * file to confirm the first 16 bytes are NOT "SQLite format 3\0". If they
 * are, the `linkOnly` symbol override failed and we fall back to
 * `NSFileProtectionComplete` per ADR-004.
 */
class SqlCipherNativeDriver(
    passphrase: ByteArray,
    private val enableWal: Boolean = true,
) : SQLiteDriver {

    private val base = NativeSQLiteDriver()

    private val hexKey: String = buildString(passphrase.size * 2) {
        for (byte in passphrase) {
            append(HEX_CHARS[(byte.toInt() ushr 4) and 0x0F])
            append(HEX_CHARS[byte.toInt() and 0x0F])
        }
    }

    override fun open(fileName: String): SQLiteConnection {
        val conn = base.open(fileName)
        conn.execSQL("PRAGMA key = \"x'$hexKey'\";")
        // SQLCipher's `PRAGMA key` returns success even on a wrong passphrase —
        // the failure only surfaces on the first real query, which may be far
        // from `open()` and caller-invisible. Probe `sqlite_master` right after
        // keying so a bad key becomes an immediate, well-located exception
        // (keystore unwrap failure / tampered ciphertext / version mismatch).
        // Canonical SQLCipher practice; see https://www.zetetic.net/sqlcipher/sqlcipher-api/
        try {
            conn.execSQL("SELECT count(*) FROM sqlite_master;")
        } catch (t: Throwable) {
            conn.close()
            throw IllegalStateException("SQLCipher key verification failed", t)
        }
        if (enableWal) {
            conn.execSQL("PRAGMA journal_mode = WAL;")
        }
        return conn
    }

    private companion object {
        val HEX_CHARS = "0123456789abcdef".toCharArray()
    }
}
